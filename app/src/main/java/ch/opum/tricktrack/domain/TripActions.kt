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
        val finalEndOdo = if (trip.id == 0L) repository.insertTripAndCascade(trip).second
        else repository.updateTripAndCascade(trip)
        afterSave(trip, finalEndOdo)
    }

    suspend fun update(trip: Trip) {
        afterSave(trip, repository.updateTripAndCascade(trip))
    }

    suspend fun approve(trip: Trip, finalType: TripType, endOdometer: Double?, description: String?) {
        val vehicleOdometer = if (endOdometer != null) trip.vehicleId?.let { favouritesRepository.getVehicleById(it) }?.currentOdometer else null
        val approved = TripRules.approve(trip, finalType, description, endOdometer, vehicleOdometer)
        syncVehicleOdometer(trip.vehicleId, repository.updateTripAndCascade(approved))
        TripNotificationManager.cancelTripNotification(context, trip.id)
    }

    /**
     * Approves every trip in Review except [skipIds] (trips the user has just discarded), oldest first so the
     * odometer chain is built in order.
     */
    suspend fun approveAll(skipIds: Set<Long>, defaultIsBusiness: Boolean, isOdometerMode: Boolean) {
        for (trip in TripRules.tripsToApprove(repository.unconfirmedTrips.first(), skipIds)) {
            val vehicleOdometer = if (isOdometerMode) trip.vehicleId?.let { favouritesRepository.getVehicleById(it) }?.currentOdometer else null
            val approved = TripRules.approveWithDefaults(trip, defaultIsBusiness, isOdometerMode, vehicleOdometer)
            syncVehicleOdometer(trip.vehicleId, repository.updateTripAndCascade(approved))
            TripNotificationManager.cancelTripNotification(context, trip.id)
        }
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
        trips: List<Trip>,
        targetType: String?, updateType: Boolean,
        targetVehicleId: Int?, updateVehicle: Boolean,
        targetDescription: String?, updateDescription: Boolean
    ) {
        if (trips.isEmpty()) return
        repository.updateTrips(
            TripRules.bulkEdit(trips, targetType, updateType, targetVehicleId, updateVehicle, targetDescription, updateDescription)
        )
    }

    suspend fun merge(selected: List<Trip>, finalType: String, finalDescription: String?, isOdometerMode: Boolean) {
        if (selected.size < 2) return
        val merged = TripRules.buildMergedTrip(selected, finalType, finalDescription, isOdometerMode)
        val oldIds = selected.map { it.id }
        val (_, finalEndOdo) = repository.mergeTripsAndCascade(merged, oldIds)
        syncVehicleOdometer(merged.vehicleId, finalEndOdo)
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

    private suspend fun afterSave(trip: Trip, finalEndOdo: Double?) {
        syncVehicleOdometer(trip.vehicleId, finalEndOdo)
        if (trip.isConfirmed) TripNotificationManager.cancelTripNotification(context, trip.id)
    }

    private suspend fun syncVehicleOdometer(vehicleId: Int?, finalEndOdo: Double?) {
        if (vehicleId == null || finalEndOdo == null) return
        val vehicle = favouritesRepository.getVehicleById(vehicleId) ?: return
        favouritesRepository.updateVehicle(vehicle.copy(currentOdometer = finalEndOdo))
    }
}
