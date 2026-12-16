package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.DaySchedule
import ch.opum.tricktrack.data.PhotonAddressFormatter
import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.data.place.SavedPlace
import ch.opum.tricktrack.ui.FilterState
import ch.opum.tricktrack.ui.MergeValidationResult
import ch.opum.tricktrack.ui.TripGroup
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.util.PolylineUtils
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * The rules for trips that don't need Android: filtering, grouping by day, the odometer chain, merging, approving and
 * the tracking schedule. Kept free of Android classes so unit tests can call them directly.
 */
object TripRules {
    /** Readings closer than this count as the same (the chain tolerance used by TripDao). */
    const val CHAIN_TOLERANCE_KM = 0.05


    const val TYPE_BUSINESS = "Business"
    const val TYPE_PERSONAL = "Personal"

    /** [shown]: the trip as the list shows it (favourite names instead of addresses), also searched by keyword. */
    fun matches(trip: Trip, filter: FilterState, shown: Trip? = null): Boolean {
        val matchesType = filter.type == TripType.ALL ||
            (filter.type == TripType.BUSINESS && trip.type == TYPE_BUSINESS) ||
            (filter.type == TripType.PERSONAL && trip.type == TYPE_PERSONAL)
        val matchesKeyword = filter.keyword.isEmpty() ||
            trip.startLoc.contains(filter.keyword, ignoreCase = true) ||
            trip.endLoc.contains(filter.keyword, ignoreCase = true) ||
            trip.description?.contains(filter.keyword, ignoreCase = true) == true ||
            shown?.startLoc?.contains(filter.keyword, ignoreCase = true) == true ||
            shown?.endLoc?.contains(filter.keyword, ignoreCase = true) == true
        val matchesStartDate = filter.startDate == null || trip.date.time >= filter.startDate
        val matchesEndDate = filter.endDate == null || trip.date.time <= filter.endDate
        val matchesVehicle = filter.vehicleIds.isEmpty() || (trip.vehicleId != null && trip.vehicleId in filter.vehicleIds)
        return matchesType && matchesKeyword && matchesStartDate && matchesEndDate && matchesVehicle
    }

    /** The trips that match [filter], without those waiting to be deleted or discarded ([hiddenIds]). */
    fun filter(
        trips: List<TripWithVehicle>,
        filter: FilterState,
        hiddenIds: Set<Long> = emptySet(),
        shown: Map<Long, Trip> = emptyMap(),
    ): List<TripWithVehicle> =
        trips.filter { it.trip.id !in hiddenIds && matches(it.trip, filter, shown[it.trip.id]) }

    /**
     * The trip to store after editing [shown], the copy the screen showed (favourite names instead of addresses).
     * An address the user left as shown keeps [stored]'s real address; an edited one is taken as typed.
     */
    fun keepStoredAddresses(edited: Trip, shown: Trip, stored: Trip): Trip = edited.copy(
        startLoc = if (edited.startLoc == shown.startLoc) stored.startLoc else edited.startLoc,
        endLoc = if (edited.endLoc == shown.endLoc) stored.endLoc else edited.endLoc,
    )

    fun startOfDay(date: Date): Long = Calendar.getInstance().apply {
        time = date
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Groups trips by day, newest day first. [newestFirstWithinDay] also sorts the trips of each day. */
    fun groupByDay(trips: List<TripWithVehicle>, isOdometerMode: Boolean, newestFirstWithinDay: Boolean): List<TripGroup> =
        trips.groupBy { startOfDay(it.trip.date) }
            .map { (day, tripsOnDay) ->
                TripGroup(
                    date = day,
                    trips = if (newestFirstWithinDay) tripsOnDay.sortedByDescending { it.trip.date } else tripsOnDay,
                    totalDistance = tripsOnDay.sumOf { it.trip.getEffectiveDistance(isOdometerMode) }
                )
            }
            .sortedByDescending { it.date }

    fun totalDistance(trips: List<TripWithVehicle>, isOdometerMode: Boolean): Double =
        trips.sumOf { it.trip.getEffectiveDistance(isOdometerMode) }

    /**
     * The confirmed trip of the same vehicle right before [tripDate]. [allConfirmed] must be every confirmed trip,
     * not a filtered list: a filter must not change the odometer chain.
     */
    fun previousConfirmedTrip(allConfirmed: List<Trip>, trip: Trip?, vehicleId: Int?, tripDate: Date): Trip? {
        if (vehicleId == null) return null
        val currentTripId = trip?.id ?: 0L
        return allConfirmed
            .asSequence()
            .filter {
                it.vehicleId == vehicleId &&
                    it.id != currentTripId &&
                    (it.date.time < tripDate.time ||
                        (it.date.time == tripDate.time && (currentTripId == 0L || it.id < currentTripId)))
            }
            .sortedWith(compareByDescending<Trip> { it.date.time }.thenByDescending { it.id })
            .firstOrNull()
    }

    /** The confirmed trip of the same vehicle right after [tripDate] (the counterpart of [previousConfirmedTrip]). */
    fun nextConfirmedTrip(allConfirmed: List<Trip>, trip: Trip?, vehicleId: Int?, tripDate: Date): Trip? {
        if (vehicleId == null) return null
        val currentTripId = trip?.id ?: 0L
        return allConfirmed
            .asSequence()
            .filter {
                it.vehicleId == vehicleId &&
                    it.id != currentTripId &&
                    (it.date.time > tripDate.time ||
                        (it.date.time == tripDate.time && currentTripId != 0L && it.id > currentTripId))
            }
            .sortedWith(compareBy<Trip> { it.date.time }.thenBy { it.id })
            .firstOrNull()
    }

    /**
     * The odometer reading a trip starts at: its own recorded start, else where the chain puts it
     * ([chainStartOdometer]).
     */
    fun startOdometerForTrip(
        allConfirmed: List<Trip>,
        vehicles: List<VehicleEntity>,
        trip: Trip?,
        vehicleId: Int?,
        tripDate: Date
    ): Double? {
        if (vehicleId == null) return null
        if (trip != null && trip.vehicleId == vehicleId) {
            trip.startOdometer?.let { return it }
            if (trip.endOdometer != null && trip.distance > 0) {
                return (trip.endOdometer - trip.distance).coerceAtLeast(0.0)
            }
        }
        return chainStartOdometer(allConfirmed, vehicles, trip, vehicleId, tripDate)
    }

    /**
     * Where a trip of [vehicleId] at [tripDate] starts by the chain alone, ignoring its own readings: the end of the
     * previous trip of that vehicle, or the vehicle's current reading when there is none.
     *
     * A trip that joins the vehicle (new, from Review, or moved from another vehicle) and becomes its newest trip
     * starts at least at the vehicle's current reading: the user may have set that higher, for example after driving
     * without odometer mode. For a trip already saved on the vehicle, its own end is that reading, so it doesn't count.
     */
    fun chainStartOdometer(
        allConfirmed: List<Trip>,
        vehicles: List<VehicleEntity>,
        trip: Trip?,
        vehicleId: Int?,
        tripDate: Date
    ): Double? {
        if (vehicleId == null) return null
        val vehicleReading = vehicles.find { it.id == vehicleId }?.currentOdometer
        val previous = previousConfirmedTrip(allConfirmed, trip, vehicleId, tripDate)
        val previousEnd = previous?.endOdometer ?: return vehicleReading ?: 0.0
        val joinsVehicle = trip == null || !trip.isConfirmed || trip.vehicleId != vehicleId
        val isNewest = nextConfirmedTrip(allConfirmed, trip, vehicleId, tripDate) == null
        return if (joinsVehicle && isNewest && vehicleReading != null) maxOf(previousEnd, vehicleReading) else previousEnd
    }

    /**
     * The vehicle's reading after a save changed its trips: the newest trip's end ([chainEndAfter]). A reading the
     * user set above the chain ([vehicleReading] above [chainEndBefore], for example when turning on odometer mode)
     * is kept, unless the trips now reach past it.
     */
    fun vehicleOdometerAfterChange(vehicleReading: Double, chainEndBefore: Double?, chainEndAfter: Double): Double {
        val setAboveChain = chainEndBefore != null && vehicleReading > chainEndBefore + CHAIN_TOLERANCE_KM
        return if (setAboveChain && vehicleReading > chainEndAfter) vehicleReading else chainEndAfter
    }

    /**
     * In odometer mode a review trip can only be approved on its own once no older review trip of the same vehicle
     * waits: its start is the previous trip's end, which isn't known before that one is approved.
     */
    fun hasOlderPendingTrip(unconfirmed: List<Trip>, trip: Trip, vehicleId: Int?): Boolean {
        if (vehicleId == null) return false
        return unconfirmed.any {
            it.id != trip.id && it.vehicleId == vehicleId &&
                (it.date.time < trip.date.time || (it.date.time == trip.date.time && it.id < trip.id))
        }
    }

    /**
     * A trip with odometer readings moved to [newVehicleId] (bulk edit): it keeps its odometer distance but starts
     * where the new vehicle's chain puts it. [trip] is the trip as it was, with its old vehicle; [allConfirmed] may
     * already list it under the new vehicle. Null when there is nothing to re-chain.
     */
    fun rechainToVehicle(trip: Trip, newVehicleId: Int?, allConfirmed: List<Trip>, vehicles: List<VehicleEntity>): Trip? {
        val start = trip.startOdometer
        val end = trip.endOdometer
        if (newVehicleId == null || newVehicleId == trip.vehicleId || start == null || end == null) return null
        val distance = (end - start).coerceAtLeast(0.0)
        val newStart = chainStartOdometer(allConfirmed, vehicles, trip, newVehicleId, trip.date) ?: return null
        val newEnd = kotlin.math.round((newStart + distance) * 10000.0) / 10000.0
        return trip.copy(vehicleId = newVehicleId, startOdometer = newStart, endOdometer = newEnd, distance = newEnd - newStart)
    }

    /**
     * Trips can be merged when there are at least two, all of the same vehicle, and no other trip of that vehicle
     * lies between them in [allConfirmed] (every confirmed trip, not a filtered list).
     */
    fun validateMerge(selected: List<Trip>, allConfirmed: List<Trip>): MergeValidationResult {
        if (selected.size < 2) return MergeValidationResult.TooFewTrips
        val vehicleIds = selected.map { it.vehicleId }.toSet()
        if (vehicleIds.size > 1) return MergeValidationResult.DifferentVehicles

        val targetVehicleId = vehicleIds.firstOrNull()
        val relevantTrips = allConfirmed
            .filter { it.vehicleId == targetVehicleId }
            .sortedWith(compareByDescending<Trip> { it.date.time }.thenByDescending { it.id })
        val selectedIds = selected.map { it.id }.toSet()
        val indices = relevantTrips.mapIndexedNotNull { index, trip -> if (trip.id in selectedIds) index else null }
        if (indices.size != selected.size) return MergeValidationResult.NotConsecutive
        return if (indices.zipWithNext().all { (a, b) -> b == a + 1 }) MergeValidationResult.Valid
        else MergeValidationResult.NotConsecutive
    }

    /** One trip from [selected] (at least two): from the first start to the last end, routes joined in order. */
    fun buildMergedTrip(selected: List<Trip>, finalType: String, finalDescription: String?, isOdometerMode: Boolean): Trip {
        require(selected.size >= 2) { "Merging needs at least two trips" }
        val sorted = selected.sortedBy { it.date.time }
        val firstTrip = sorted.first()
        val lastTrip = sorted.last()
        val totalGpsDistance = sorted.sumOf { it.gpsDistance ?: it.distance }

        val totalDistance: Double
        val finalStartOdometer: Double?
        val finalEndOdometer: Double?
        if (isOdometerMode && firstTrip.endOdometer != null && lastTrip.endOdometer != null) {
            val startOdometer = firstTrip.startOdometer ?: (firstTrip.endOdometer - firstTrip.distance).coerceAtLeast(0.0)
            finalStartOdometer = startOdometer
            finalEndOdometer = lastTrip.endOdometer
            totalDistance = (finalEndOdometer - startOdometer).coerceAtLeast(0.0)
        } else {
            totalDistance = totalGpsDistance
            finalStartOdometer = firstTrip.startOdometer
            finalEndOdometer = lastTrip.endOdometer
        }

        val combinedPoints = sorted.flatMap { trip ->
            trip.routePolyline?.takeIf { it.isNotBlank() }?.let { PolylineUtils.decode(it) } ?: emptyList()
        }
        val finalPolyline = if (combinedPoints.size >= 2) PolylineUtils.encode(combinedPoints)
        else sorted.firstNotNullOfOrNull { it.routePolyline }

        val isAllAutomatic = sorted.all { it.isAutomatic }
        return Trip(
            startLoc = firstTrip.startLoc,
            endLoc = lastTrip.endLoc,
            distance = totalDistance,
            gpsDistance = totalGpsDistance,
            type = finalType,
            description = finalDescription?.takeIf { it.isNotBlank() },
            date = firstTrip.date,
            endDate = lastTrip.endDate,
            isConfirmed = firstTrip.isConfirmed,
            startLat = firstTrip.startLat,
            startLon = firstTrip.startLon,
            endLat = lastTrip.endLat,
            endLon = lastTrip.endLon,
            isAutomatic = isAllAutomatic,
            vehicleId = firstTrip.vehicleId,
            startOdometer = finalStartOdometer,
            endOdometer = finalEndOdometer,
            trigger = if (isAllAutomatic) firstTrip.trigger else "MANUAL",
            routePolyline = finalPolyline
        )
    }

    /** The review trips "Accept all" approves: all but [skipIds] (just discarded), oldest first for the odometer chain. */
    fun tripsToApprove(unconfirmed: List<TripWithVehicle>, skipIds: Set<Long>): List<Trip> =
        unconfirmed.map { it.trip }.filter { it.id !in skipIds }.sortedBy { it.date.time }

    /** Applies a bulk edit: each change only when its update flag is set. */
    fun bulkEdit(
        trips: List<Trip>,
        targetType: String?, updateType: Boolean,
        targetVehicleId: Int?, updateVehicle: Boolean,
        targetDescription: String?, updateDescription: Boolean
    ): List<Trip> = trips.map { trip ->
        var updated = trip
        if (updateType && targetType != null) updated = updated.copy(type = targetType)
        if (updateVehicle) updated = updated.copy(vehicleId = targetVehicleId)
        if (updateDescription) updated = updated.copy(description = targetDescription?.takeIf { it.isNotBlank() })
        updated
    }

    /**
     * A trip approved in Review. With an [endOdometer] and the [startOdometer] the chain gives
     * ([chainStartOdometer]), the distance comes from the odometer.
     */
    fun approve(trip: Trip, finalType: TripType, description: String?, endOdometer: Double?, startOdometer: Double?): Trip {
        val typeString = when (finalType) {
            TripType.BUSINESS -> TYPE_BUSINESS
            TripType.PERSONAL -> TYPE_PERSONAL
            TripType.ALL -> trip.type
        }
        val approved = trip.copy(
            type = typeString,
            isConfirmed = true,
            description = description,
            gpsDistance = trip.gpsDistance ?: trip.distance
        )
        if (endOdometer == null || startOdometer == null) return approved
        return approved.copy(
            distance = (endOdometer - startOdometer).coerceAtLeast(0.0),
            startOdometer = startOdometer,
            endOdometer = endOdometer
        )
    }

    /**
     * A trip approved with "Accept all": a missing type becomes the default type; in odometer mode the trip starts
     * where the chain puts it ([startOdometer], see [chainStartOdometer]) and adds its recorded distance.
     */
    /**
     * The trip type that saved places ask for: a favourite with a type at the start or end of the trip. When both ends
     * have a type and they differ (a commute from a personal "Home" to a business "Office"), the places don't decide
     * and null is returned, so the schedule or the default type applies. Only the nearest favourite within
     * [radiusM] of each end counts.
     */
    fun placeTripType(
        startLat: Double?, startLon: Double?,
        endLat: Double?, endLon: Double?,
        places: List<SavedPlace>,
        radiusM: Int
    ): String? {
        val startType = typeOfPlaceNear(startLat, startLon, places, radiusM)
        val endType = typeOfPlaceNear(endLat, endLon, places, radiusM)
        return when {
            startType == null -> endType
            endType == null -> startType
            startType == endType -> startType
            else -> null
        }
    }

    private fun typeOfPlaceNear(lat: Double?, lon: Double?, places: List<SavedPlace>, radiusM: Int): String? {
        if (lat == null || lon == null) return null
        return places
            .map { it to PhotonAddressFormatter.distanceMeters(lat, lon, it.latitude, it.longitude) }
            .filter { (_, distance) -> distance < radiusM }
            .minByOrNull { (_, distance) -> distance }
            ?.first?.tripType
            ?.takeIf { it == TYPE_BUSINESS || it == TYPE_PERSONAL }
    }

    fun approveWithDefaults(trip: Trip, defaultIsBusiness: Boolean, isOdometerMode: Boolean, startOdometer: Double?): Trip {
        val approved = trip.copy(
            type = trip.type.ifBlank { if (defaultIsBusiness) TYPE_BUSINESS else TYPE_PERSONAL },
            isConfirmed = true,
            gpsDistance = trip.gpsDistance ?: trip.distance
        )
        if (!isOdometerMode || startOdometer == null) return approved
        val distance = trip.gpsDistance ?: trip.distance
        return approved.copy(distance = distance, startOdometer = startOdometer, endOdometer = startOdometer + distance)
    }

    /** Which trip type the schedule asks for at [now]. */
    fun activeScheduleTarget(enabled: Boolean, settings: ScheduleSettings, now: Calendar): ScheduleTypeTarget {
        if (!enabled) return ScheduleTypeTarget.NONE
        val dayOfWeek = when (now[Calendar.DAY_OF_WEEK]) {
            Calendar.MONDAY -> DayOfWeek.MONDAY
            Calendar.TUESDAY -> DayOfWeek.TUESDAY
            Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
            Calendar.THURSDAY -> DayOfWeek.THURSDAY
            Calendar.FRIDAY -> DayOfWeek.FRIDAY
            Calendar.SATURDAY -> DayOfWeek.SATURDAY
            Calendar.SUNDAY -> DayOfWeek.SUNDAY
            else -> return ScheduleTypeTarget.NONE
        }
        val daySchedule = settings.dailySchedules[dayOfWeek] ?: return ScheduleTypeTarget.NONE
        val currentTime = LocalTime.of(now[Calendar.HOUR_OF_DAY], now[Calendar.MINUTE])

        fun startOf(day: DaySchedule) = if (settings.isCustomizeIndividualDays) LocalTime.of(day.startHour, day.startMinute)
            else LocalTime.of(settings.globalStartHour, settings.globalStartMinute)
        fun endOf(day: DaySchedule) = if (settings.isCustomizeIndividualDays) LocalTime.of(day.endHour, day.endMinute)
            else LocalTime.of(settings.globalEndHour, settings.globalEndMinute)

        // Today's window; one that runs over midnight only covers this evening here.
        val inToday = daySchedule.isEnabled && run {
            val start = startOf(daySchedule)
            val end = endOf(daySchedule)
            if (!start.isAfter(end)) !currentTime.isBefore(start) && !currentTime.isAfter(end)
            else !currentTime.isBefore(start)
        }
        // After midnight, yesterday's window may still run (Monday 22:00-02:00 covers Tuesday 01:00).
        val inYesterdaysNight = settings.dailySchedules[dayOfWeek.minus(1)]?.takeIf { it.isEnabled }?.let { yesterday ->
            startOf(yesterday).isAfter(endOf(yesterday)) && !currentTime.isAfter(endOf(yesterday))
        } ?: false
        return if (inToday || inYesterdaysNight) settings.insideTarget else settings.outsideTarget
    }

    /**
     * The next time the schedule turns tracking on or off (its target changes from or to "Do not track"), within the
     * coming week, or null when it never changes. A schedule's end minute still counts as inside, so the change comes
     * one minute later.
     */
    fun nextTrackingWindowChange(settings: ScheduleSettings, now: Calendar): Calendar? {
        fun allows(at: Calendar) = activeScheduleTarget(true, settings, at) != ScheduleTypeTarget.NONE
        val allowedNow = allows(now)
        val candidates = mutableListOf<Calendar>()
        for (offset in 0..7) {
            val day = (now.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, offset)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val times = buildList {
                add(0 to 0)
                add(settings.globalStartHour to settings.globalStartMinute)
                add(settings.globalEndHour to settings.globalEndMinute + 1)
                settings.dailySchedules.values.forEach {
                    add(it.startHour to it.startMinute)
                    add(it.endHour to it.endMinute + 1)
                }
            }
            times.forEach { (h, m) ->
                candidates += (day.clone() as Calendar).apply {
                    add(Calendar.HOUR_OF_DAY, h)
                    add(Calendar.MINUTE, m)
                }
            }
        }
        return candidates.filter { it.after(now) }.sortedBy { it.timeInMillis }.firstOrNull { allows(it) != allowedNow }
    }

    /**
     * Material's DatePicker works in UTC midnights. [utcMidnightOf] turns a local time into the value it shows as
     * that local day, and [onPickedDate] puts the picked day into [local], keeping its time of day.
     */
    fun utcMidnightOf(local: Calendar): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local[Calendar.YEAR], local[Calendar.MONTH], local[Calendar.DAY_OF_MONTH])
    }.timeInMillis

    /** The first millisecond of the picked day in local time (a date filter's start). */
    fun localStartOfDay(pickedUtcMillis: Long): Long = onPickedDate(
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        },
        pickedUtcMillis
    ).timeInMillis

    /** The last millisecond of the picked day in local time (a date filter's end). */
    fun localEndOfDay(pickedUtcMillis: Long): Long = onPickedDate(
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
        },
        pickedUtcMillis
    ).timeInMillis

    fun utcMidnightOf(localMillis: Long): Long = utcMidnightOf(Calendar.getInstance().apply { timeInMillis = localMillis })

    fun onPickedDate(local: Calendar, pickedUtcMillis: Long): Calendar {
        val picked = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickedUtcMillis }
        return (local.clone() as Calendar).apply {
            set(picked[Calendar.YEAR], picked[Calendar.MONTH], picked[Calendar.DAY_OF_MONTH])
        }
    }

    /**
     * A trip's end at [hour]:[minute] (and [second]): on the start's day, or the next day when that time of day is before
     * the start's (a trip over midnight). Times are compared to the minute, as the sheet shows them.
     */
    fun endAt(start: Calendar, hour: Int, minute: Int, second: Int = 0): Calendar = (start.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, 0)
        if (hour * 60 + minute < start[Calendar.HOUR_OF_DAY] * 60 + start[Calendar.MINUTE]) add(Calendar.DAY_OF_MONTH, 1)
    }
}
