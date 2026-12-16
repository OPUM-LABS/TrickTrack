package ch.opum.tricktrack.ui.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.GeocoderHelper
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.domain.PendingAddressResolver
import ch.opum.tricktrack.domain.SmartAddresses
import ch.opum.tricktrack.domain.TripActions
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.ui.TripGroup
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.ui.whileShown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Currency
import java.util.Locale

/** The Review screen: recorded trips waiting to be approved or discarded. */
class ReviewViewModel(
    application: Application,
    private val repository: TripRepository,
    private val prefs: UserPreferencesRepository,
    favouritesRepository: FavouritesRepository,
    private val geocoderHelper: GeocoderHelper,
    private val actions: TripActions,
    private val addressResolver: PendingAddressResolver,
) : AndroidViewModel(application) {

    val distanceUnit: StateFlow<DistanceUnit> = prefs.distanceUnit.whileShown(viewModelScope, DistanceUnit.KM)
    val isOdometerModeEnabled: StateFlow<Boolean> = prefs.isOdometerModeEnabled.whileShown(viewModelScope, false)
    val expenseTrackingEnabled: StateFlow<Boolean> = prefs.expenseTrackingEnabled.whileShown(viewModelScope, false)
    val expenseRatePerKm: StateFlow<Float> = prefs.expenseRatePerKm.whileShown(viewModelScope, 0.0f)
    val expenseCurrency: StateFlow<String> =
        prefs.expenseCurrency.whileShown(viewModelScope, Currency.getInstance(Locale.getDefault()).symbol)
    val allVehicles: StateFlow<List<VehicleEntity>> = favouritesRepository.getAllVehicles().whileShown(viewModelScope, emptyList())

    /** Trips the user discarded; they are deleted when the undo message goes away ([commitPendingDiscards]). */
    private val _pendingDiscardedTrips = MutableStateFlow<List<TripWithVehicle>>(emptyList())
    val pendingDiscardedTrips: StateFlow<List<TripWithVehicle>> = _pendingDiscardedTrips.asStateFlow()

    val groupedReviewTrips: StateFlow<List<TripGroup>> = combine(
        repository.unconfirmedTrips,
        _pendingDiscardedTrips,
        prefs.isSmartLocationEnabled,
        prefs.smartLocationRadius,
        prefs.isOdometerModeEnabled
    ) { trips, pending, smartEnabled, smartRadius, isOdoMode ->
        val pendingIds = pending.map { it.trip.id }.toSet()
        val visible = trips.filter { it.trip.id !in pendingIds }
        val withSmart = SmartAddresses.apply(visible, geocoderHelper, repository.getSavedPlacesList(), smartEnabled, smartRadius)
        TripRules.groupByDay(withSmart, isOdoMode, newestFirstWithinDay = true)
    }.whileShown(viewModelScope, emptyList())

    /** Confirmed trips, for the odometer chain. */
    val confirmedTrips: StateFlow<List<Trip>> =
        repository.confirmedTrips.map { list -> list.map { it.trip } }.whileShown(viewModelScope, emptyList())

    /** Review trips still waiting (discards staged for undo don't count). */
    val waitingTrips: StateFlow<List<Trip>> = combine(repository.unconfirmedTrips, _pendingDiscardedTrips) { trips, pending ->
        val pendingIds = pending.map { it.trip.id }.toSet()
        trips.map { it.trip }.filter { it.id !in pendingIds }
    }.whileShown(viewModelScope, emptyList())

    fun isPendingAddress(address: String?): Boolean = addressResolver.isPendingAddress(address)

    fun resolvePendingOfflineAddresses() = addressResolver.resolvePending()

    fun stageDiscardTrip(trip: TripWithVehicle) {
        _pendingDiscardedTrips.update { it + trip }
    }

    fun undoDiscardTrips() {
        _pendingDiscardedTrips.value = emptyList()
    }

    fun commitPendingDiscards() {
        val toDelete = _pendingDiscardedTrips.value
        if (toDelete.isEmpty()) return
        _pendingDiscardedTrips.value = emptyList()
        viewModelScope.launch { actions.delete(toDelete) }
    }

    fun approveTrip(trip: Trip, finalType: TripType, endOdometer: Double? = null, description: String? = null) {
        viewModelScope.launch { actions.approve(trip, finalType, endOdometer, description) }
    }

    /**
     * Deletes the trips discarded a moment ago, then approves all others. Both happen in one coroutine, in this
     * order, so a discarded trip can't be approved by mistake.
     */
    fun approveAllReviewTrips() {
        val discarded = _pendingDiscardedTrips.value
        _pendingDiscardedTrips.value = emptyList()
        viewModelScope.launch {
            actions.delete(discarded)
            actions.approveAll(
                skipIds = discarded.map { it.trip.id }.toSet(),
                defaultIsBusiness = prefs.defaultIsBusiness.first(),
                isOdometerMode = prefs.isOdometerModeEnabled.first()
            )
        }
    }

    fun updateTripPolyline(tripId: Long, routePolyline: String) {
        viewModelScope.launch { actions.savePolylineIfMissing(tripId, routePolyline) }
    }

    fun updateTripResolvedData(tripId: Long, startLat: Double, startLon: Double, endLat: Double, endLon: Double, polyline: String?) {
        viewModelScope.launch { actions.saveResolvedRoute(tripId, startLat, startLon, endLat, endLon, polyline) }
    }

    fun refreshTripMap(tripId: Long) {
        viewModelScope.launch { actions.resetRoute(tripId) }
    }
}
