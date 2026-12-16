package ch.opum.tricktrack.domain

import android.content.Context
import ch.opum.tricktrack.TripNotificationManager
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.repository.DistanceRepository
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.ui.TripType
import kotlinx.coroutines.flow.first

/**
 * Everything that changes saved trips: saving, approving, deleting, merging and bulk edits. Keeps the vehicle's
 * odometer and the review notifications in step. Shared by the screens' ViewModels.
 */
class TripActions(
    private val context: Context,
    private val repository: TripRepository,
    private val favouritesRepository: FavouritesRepository
) {

    /** Inserts a new trip (id 0) or updates an existing one, and moves the following odometer readings along. */
    suspend fun saveOrUpdate(trip: Trip) {
        cascadeAndSync(trip.vehicleId) {
            if (trip.id == 0L) repository.insertTripAndCascade(trip).second else repository.updateTripAndCascade(trip)
        }
        if (trip.isConfirmed) TripNotificationManager.cancelTripNotification(context, trip.id)
    }

    /**
     * Saves a trip edited in the sheet. [shown] is the trip the sheet was opened with, as the list showed it: an
     * address left unchanged keeps the stored one, so a favourite's display name isn't written into the trip.
     */
    suspend fun update(trip: Trip, shown: Trip? = null) {
        val stored = repository.getTripById(trip.id)
        val toSave = if (shown != null && stored != null) TripRules.keepStoredAddresses(trip, shown, stored) else trip
        cascadeAndSync(toSave.vehicleId) { repository.updateTripAndCascade(toSave) }
        // Moved to another vehicle (the sheet already put it into the new vehicle's chain): the old vehicle's
        // reading goes back if this was its newest trip.
        if (stored != null && stored.vehicleId != toSave.vehicleId && stored.startOdometer != null && stored.endOdometer != null) {
            resetVehiclesLeftBehind(listOf(stored))
        }
        if (toSave.isConfirmed) TripNotificationManager.cancelTripNotification(context, toSave.id)
    }

    /** The trips as stored: screens pass copies with favourite names and maybe older addresses. */
    private suspend fun stored(trips: List<Trip>): List<Trip> = trips.map { repository.getTripById(it.id) ?: it }

    suspend fun approve(shownTrip: Trip, finalType: TripType, endOdometer: Double?, description: String?) {
        // The stored trip (real addresses, current state), with the vehicle chosen on the Review card.
        val trip = repository.getTripById(shownTrip.id)?.copy(vehicleId = shownTrip.vehicleId) ?: shownTrip
        val startOdometer = if (endOdometer != null) chainStart(trip) else null
        val approved = TripRules.approve(trip, finalType, description, endOdometer, startOdometer)
        cascadeAndSync(trip.vehicleId) { repository.updateTripAndCascade(approved) }
        TripNotificationManager.cancelTripNotification(context, trip.id)
    }

    /**
     * Approves every trip in Review except [skipIds] (trips the user has just discarded), oldest first so the
     * odometer chain is built in order.
     */
    suspend fun approveAll(skipIds: Set<Long>, defaultIsBusiness: Boolean, isOdometerMode: Boolean) {
        for (trip in TripRules.tripsToApprove(repository.unconfirmedTrips.first(), skipIds)) {
            val startOdometer = if (isOdometerMode) chainStart(trip) else null
            val approved = TripRules.approveWithDefaults(trip, defaultIsBusiness, isOdometerMode, startOdometer)
            cascadeAndSync(trip.vehicleId) { repository.updateTripAndCascade(approved) }
            TripNotificationManager.cancelTripNotification(context, trip.id)
        }
    }

    /**
     * "Accept" in a trip's notification: approves it like "Accept all" does (default type, odometer chain). Returns
     * false, and changes nothing, when an older trip of the same vehicle still waits in Review (odometer mode).
     */
    /** [type]: "Business" or "Personal" chosen in the notification; null keeps the trip's own type. */
    suspend fun approveFromNotification(tripId: Long, type: String?, defaultIsBusiness: Boolean, isOdometerMode: Boolean): Boolean {
        val stored = repository.getTripById(tripId)
        val trip = if (stored != null && type != null) stored.copy(type = type) else stored
        if (trip == null || trip.isConfirmed) {
            // Already handled in the app: only the notification is left.
            TripNotificationManager.cancelTripNotification(context, tripId)
            return true
        }
        val waiting = repository.unconfirmedTrips.first().map { it.trip }
        if (isOdometerMode && TripRules.hasOlderPendingTrip(waiting, trip, trip.vehicleId)) return false
        val startOdometer = if (isOdometerMode) chainStart(trip) else null
        val approved = TripRules.approveWithDefaults(trip, defaultIsBusiness, isOdometerMode, startOdometer)
        cascadeAndSync(trip.vehicleId) { repository.updateTripAndCascade(approved) }
        TripNotificationManager.cancelTripNotification(context, trip.id)
        return true
    }

    suspend fun delete(trip: Trip) {
        repository.deleteTrip(trip)
        TripNotificationManager.cancelTripNotification(context, trip.id)
    }

    suspend fun delete(trips: List<TripWithVehicle>) {
        if (trips.isEmpty()) return
        repository.deleteTrips(trips)
        trips.forEach { TripNotificationManager.cancelTripNotification(context, it.trip.id) }
    }

    suspend fun deleteByIds(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        repository.deleteTripsByIds(ids.toList())
        ids.forEach { TripNotificationManager.cancelTripNotification(context, it) }
    }

    suspend fun bulkEdit(
        shownTrips: List<Trip>,
        targetType: String?, updateType: Boolean,
        targetVehicleId: Int?, updateVehicle: Boolean,
        targetDescription: String?, updateDescription: Boolean
    ) {
        if (shownTrips.isEmpty()) return
        val trips = stored(shownTrips)
        repository.updateTrips(
            TripRules.bulkEdit(trips, targetType, updateType, targetVehicleId, updateVehicle, targetDescription, updateDescription)
        )
        if (updateVehicle) rechainMovedTrips(trips, targetVehicleId)
    }

    /**
     * Trips with odometer readings that moved to another vehicle: their readings belonged to the old one. Each keeps
     * its odometer distance but is put into the new vehicle's chain, oldest first; both vehicles' readings follow.
     */
    private suspend fun rechainMovedTrips(originals: List<Trip>, newVehicleId: Int?) {
        val moved = originals
            .filter { it.vehicleId != newVehicleId && it.startOdometer != null && it.endOdometer != null }
            .sortedWith(compareBy<Trip> { it.date.time }.thenBy { it.id })
        if (moved.isEmpty()) return
        for (original in moved) {
            val allConfirmed = repository.confirmedTrips.first().map { it.trip }
            val vehicles = favouritesRepository.getAllVehicles().first()
            val current = repository.getTripById(original.id) ?: continue
            val rechained = TripRules.rechainToVehicle(original, newVehicleId, allConfirmed, vehicles) ?: continue
            // Keep what the bulk edit changed (type, description); take only the new chain position.
            val updated = current.copy(
                startOdometer = rechained.startOdometer,
                endOdometer = rechained.endOdometer,
                distance = rechained.distance
            )
            cascadeAndSync(newVehicleId) { repository.updateTripAndCascade(updated) }
        }
        resetVehiclesLeftBehind(moved)
    }

    /** [moved]: trips with readings, as they were before they moved to another vehicle. */
    private suspend fun resetVehiclesLeftBehind(moved: List<Trip>) {
        // An old vehicle whose newest trip moved away now reads at its own newest trip's end, or, with no trips
        // left, where the oldest moved trip started.
        for (oldVehicleId in moved.mapNotNull { it.vehicleId }.toSet()) {
            val vehicle = favouritesRepository.getVehicleById(oldVehicleId) ?: continue
            val movedFromIt = moved.filter { it.vehicleId == oldVehicleId }
            if (movedFromIt.none { kotlin.math.abs((it.endOdometer ?: -1.0) - vehicle.currentOdometer) < TripRules.CHAIN_TOLERANCE_KM }) continue
            val reading = repository.latestEndOdometer(oldVehicleId) ?: movedFromIt.first().startOdometer ?: continue
            favouritesRepository.updateVehicle(vehicle.copy(currentOdometer = reading))
        }
    }

    /** Where [trip] starts in its vehicle's odometer chain ([TripRules.chainStartOdometer]). */
    private suspend fun chainStart(trip: Trip): Double? {
        val allConfirmed = repository.confirmedTrips.first().map { it.trip }
        val vehicles = favouritesRepository.getAllVehicles().first()
        return TripRules.chainStartOdometer(allConfirmed, vehicles, trip, trip.vehicleId, trip.date)
    }

    suspend fun merge(shownTrips: List<Trip>, finalType: String, finalDescription: String?, isOdometerMode: Boolean) {
        if (shownTrips.size < 2) return
        val selected = stored(shownTrips)
        val merged = TripRules.buildMergedTrip(selected, finalType, finalDescription, isOdometerMode)
        val oldIds = selected.map { it.id }
        cascadeAndSync(merged.vehicleId) { repository.mergeTripsAndCascade(merged, oldIds).second }
        oldIds.forEach { TripNotificationManager.cancelTripNotification(context, it) }
    }

    /** Stores a route the map loaded for a trip that had none. */
    suspend fun savePolylineIfMissing(tripId: Long, routePolyline: String) {
        val trip = repository.getTripById(tripId) ?: return
        if (trip.routePolyline.isNullOrBlank()) repository.updateTrip(trip.copy(routePolyline = routePolyline))
    }

    /** Stores coordinates and route the map resolved for a trip. */
    suspend fun saveResolvedRoute(tripId: Long, startLat: Double, startLon: Double, endLat: Double, endLon: Double, polyline: String?) {
        val trip = repository.getTripById(tripId) ?: return
        val updated = trip.copy(startLat = startLat, startLon = startLon, endLat = endLat, endLon = endLon, routePolyline = polyline)
        if (updated != trip) repository.updateTrip(updated)
    }

    /** Forgets a trip's coordinates and route, so the map looks them up again. */
    suspend fun resetRoute(tripId: Long) {
        DistanceRepository.clearCache()
        val trip = repository.getTripById(tripId) ?: return
        repository.updateTrip(trip.copy(startLat = null, startLon = null, endLat = null, endLon = null, routePolyline = null))
    }

    /**
     * Runs [change] (a save that moves the following readings along and returns the vehicle's newest end reading),
     * then sets the vehicle's reading to that end ([TripRules.vehicleOdometerAfterChange]).
     */
    private suspend fun cascadeAndSync(vehicleId: Int?, change: suspend () -> Double?) {
        val chainEndBefore = vehicleId?.let { repository.latestEndOdometer(it) }
        val finalEndOdo = change()
        if (vehicleId == null || finalEndOdo == null) return
        val vehicle = favouritesRepository.getVehicleById(vehicleId) ?: return
        val reading = TripRules.vehicleOdometerAfterChange(vehicle.currentOdometer, chainEndBefore, finalEndOdo)
        if (reading != vehicle.currentOdometer) favouritesRepository.updateVehicle(vehicle.copy(currentOdometer = reading))
    }
}
