package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.ui.FilterState
import ch.opum.tricktrack.ui.MergeValidationResult
import ch.opum.tricktrack.ui.TripGroup
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.util.PolylineUtils
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Calendar
import java.util.Date

/**
 * The rules for trips that don't need Android: filtering, grouping by day, the odometer chain, merging, approving and
 * the tracking schedule. Kept free of Android classes so unit tests can call them directly.
 */
object TripRules {

    const val TYPE_BUSINESS = "Business"
    const val TYPE_PERSONAL = "Personal"

    fun matches(trip: Trip, filter: FilterState): Boolean {
        val matchesType = filter.type == TripType.ALL ||
            (filter.type == TripType.BUSINESS && trip.type == TYPE_BUSINESS) ||
            (filter.type == TripType.PERSONAL && trip.type == TYPE_PERSONAL)
        val matchesKeyword = filter.keyword.isEmpty() ||
            trip.startLoc.contains(filter.keyword, ignoreCase = true) ||
            trip.endLoc.contains(filter.keyword, ignoreCase = true) ||
            trip.description?.contains(filter.keyword, ignoreCase = true) == true
        val matchesStartDate = filter.startDate == null || trip.date.time >= filter.startDate
        val matchesEndDate = filter.endDate == null || trip.date.time <= filter.endDate
        val matchesVehicle = filter.vehicleIds.isEmpty() || (trip.vehicleId != null && trip.vehicleId in filter.vehicleIds)
        return matchesType && matchesKeyword && matchesStartDate && matchesEndDate && matchesVehicle
    }

    /** The trips that match [filter], without those waiting to be deleted or discarded ([hiddenIds]). */
    fun filter(trips: List<TripWithVehicle>, filter: FilterState, hiddenIds: Set<Long> = emptySet()): List<TripWithVehicle> =
        trips.filter { it.trip.id !in hiddenIds && matches(it.trip, filter) }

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

    /**
     * The odometer reading a trip starts at: its own recorded start, else the end of the previous trip of the same
     * vehicle (chain of trust), else the vehicle's current reading.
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
        previousConfirmedTrip(allConfirmed, trip, vehicleId, tripDate)?.endOdometer?.let { return it }
        return vehicles.find { it.id == vehicleId }?.currentOdometer ?: 0.0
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
     * A trip approved in Review. With an [endOdometer] and the vehicle's current reading, the distance comes from
     * the odometer.
     */
    fun approve(trip: Trip, finalType: TripType, description: String?, endOdometer: Double?, vehicleOdometer: Double?): Trip {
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
        if (endOdometer == null || vehicleOdometer == null) return approved
        return approved.copy(
            distance = (endOdometer - vehicleOdometer).coerceAtLeast(0.0),
            startOdometer = vehicleOdometer,
            endOdometer = endOdometer
        )
    }

    /**
     * A trip approved with "Accept all": a missing type becomes the default type; in odometer mode the trip starts
     * at the vehicle's current reading ([vehicleOdometer]) and adds its recorded distance.
     */
    fun approveWithDefaults(trip: Trip, defaultIsBusiness: Boolean, isOdometerMode: Boolean, vehicleOdometer: Double?): Trip {
        val approved = trip.copy(
            type = trip.type.ifBlank { if (defaultIsBusiness) TYPE_BUSINESS else TYPE_PERSONAL },
            isConfirmed = true,
            gpsDistance = trip.gpsDistance ?: trip.distance
        )
        if (!isOdometerMode || vehicleOdometer == null) return approved
        val distance = trip.gpsDistance ?: trip.distance
        return approved.copy(distance = distance, startOdometer = vehicleOdometer, endOdometer = vehicleOdometer + distance)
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
        if (!daySchedule.isEnabled) return settings.outsideTarget

        val currentTime = LocalTime.of(now[Calendar.HOUR_OF_DAY], now[Calendar.MINUTE])
        val startTime = if (settings.isCustomizeIndividualDays) LocalTime.of(daySchedule.startHour, daySchedule.startMinute)
        else LocalTime.of(settings.globalStartHour, settings.globalStartMinute)
        val endTime = if (settings.isCustomizeIndividualDays) LocalTime.of(daySchedule.endHour, daySchedule.endMinute)
        else LocalTime.of(settings.globalEndHour, settings.globalEndMinute)

        val isWithinTime = if (!startTime.isAfter(endTime)) {
            !currentTime.isBefore(startTime) && !currentTime.isAfter(endTime)
        } else {
            !currentTime.isBefore(startTime) || !currentTime.isAfter(endTime)
        }
        return if (isWithinTime) settings.insideTarget else settings.outsideTarget
    }
}
