package ch.opum.tricktrack.ui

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
import ch.opum.tricktrack.domain.SmartAddresses
import ch.opum.tricktrack.domain.TripActions
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.util.DistanceFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Currency
import java.util.Locale

/** The Trips screen: approved trips with filter, totals, selection, delete, bulk edit and merge. */
class TripListViewModel(
    application: Application,
    private val repository: TripRepository,
    prefs: UserPreferencesRepository,
    favouritesRepository: FavouritesRepository,
    private val geocoderHelper: GeocoderHelper,
    private val actions: TripActions,
) : AndroidViewModel(application) {

    val distanceUnit: StateFlow<DistanceUnit> = prefs.distanceUnit.whileShown(viewModelScope, DistanceUnit.KM)
    val isOdometerModeEnabled: StateFlow<Boolean> = prefs.isOdometerModeEnabled.whileShown(viewModelScope, false)
    val expenseTrackingEnabled: StateFlow<Boolean> = prefs.expenseTrackingEnabled.whileShown(viewModelScope, false)
    val expenseRatePerKm: StateFlow<Float> = prefs.expenseRatePerKm.whileShown(viewModelScope, 0.0f)
    val expenseCurrency: StateFlow<String> =
        prefs.expenseCurrency.whileShown(viewModelScope, Currency.getInstance(Locale.getDefault()).symbol)
    val allVehicles: StateFlow<List<VehicleEntity>> = favouritesRepository.getAllVehicles().whileShown(viewModelScope, emptyList())

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()
    val isFilterActive: StateFlow<Boolean> = _filterState.map { it.isActive }.whileShown(viewModelScope, false)

    /** Trips the user deleted; they are removed for good when the undo message goes away ([commitPendingDeletions]). */
    private val _pendingDeletedTrips = MutableStateFlow<List<TripWithVehicle>>(emptyList())
    val pendingDeletedTrips: StateFlow<List<TripWithVehicle>> = _pendingDeletedTrips.asStateFlow()

    private val _selectedTripIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedTripIds: StateFlow<Set<Long>> = _selectedTripIds.asStateFlow()

    /** Every approved trip, unfiltered. Kept up to date all the time: merging and the odometer chain need it. */
    val allConfirmedTrips: StateFlow<List<TripWithVehicle>> =
        repository.confirmedTrips.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allConfirmedTripsCount: StateFlow<Int> = allConfirmedTrips.map { it.size }.whileShown(viewModelScope, 0)

    /** The approved trips the filter lets through, without those waiting to be deleted. */
    val confirmedTrips: StateFlow<List<TripWithVehicle>> = combine(
        repository.confirmedTrips, _filterState, _pendingDeletedTrips, prefs.isSmartLocationEnabled, prefs.smartLocationRadius
    ) { trips, filter, pending, smartEnabled, smartRadius ->
        // A keyword also finds the favourite names the list shows instead of addresses.
        val shown = if (filter.keyword.isNotEmpty() && smartEnabled) {
            SmartAddresses.apply(trips, geocoderHelper, repository.getSavedPlacesList(), true, smartRadius)
                .associate { it.trip.id to it.trip }
        } else {
            emptyMap()
        }
        TripRules.filter(trips, filter, pending.map { it.trip.id }.toSet(), shown)
    }.whileShown(viewModelScope, emptyList())

    val groupedTrips: StateFlow<List<TripGroup>> = combine(
        confirmedTrips, prefs.isSmartLocationEnabled, prefs.smartLocationRadius, prefs.isOdometerModeEnabled
    ) { trips, smartEnabled, smartRadius, isOdoMode ->
        val withSmart = SmartAddresses.apply(trips, geocoderHelper, repository.getSavedPlacesList(), smartEnabled, smartRadius)
        TripRules.groupByDay(withSmart, isOdoMode, newestFirstWithinDay = false)
    }.whileShown(viewModelScope, emptyList())

    val tripCount: StateFlow<Int> = confirmedTrips.map { it.size }.whileShown(viewModelScope, 0)

    val totalDistanceFormatted: StateFlow<String> = combine(confirmedTrips, prefs.distanceUnit, prefs.isOdometerModeEnabled) { trips, unit, isOdoMode ->
        DistanceFormatter.formatShort(TripRules.totalDistance(trips, isOdoMode), unit)
    }.whileShown(viewModelScope, "")

    val totalExpense: StateFlow<Float> = combine(
        confirmedTrips, prefs.expenseRatePerKm, prefs.expenseTrackingEnabled, prefs.isOdometerModeEnabled
    ) { trips, rate, enabled, isOdoMode ->
        if (enabled) TripRules.totalDistance(trips, isOdoMode).toFloat() * rate else 0.0f
    }.whileShown(viewModelScope, 0.0f)

    fun updateFilter(newFilterState: FilterState) {
        _filterState.value = newFilterState
    }

    fun toggleTripSelection(tripId: Long) {
        _selectedTripIds.update { if (tripId in it) it - tripId else it + tripId }
    }

    fun startTripSelection(tripId: Long) {
        _selectedTripIds.value = setOf(tripId)
    }

    fun clearTripSelection() {
        _selectedTripIds.value = emptySet()
    }

    /** The selected trips, oldest first. */
    fun selectedTrips(): List<Trip> {
        val ids = _selectedTripIds.value
        return allConfirmedTrips.value.map { it.trip }.filter { it.id in ids }.sortedBy { it.date.time }
    }

    /** Trips waiting to be deleted (undo still shown) don't count: they no longer sit between the selected ones. */
    fun validateMerge(selected: List<Trip>): MergeValidationResult {
        val pendingIds = _pendingDeletedTrips.value.map { it.trip.id }.toSet()
        return TripRules.validateMerge(selected, allConfirmedTrips.value.map { it.trip }.filter { it.id !in pendingIds })
    }

    /** Hides the trip and offers undo; [trip] must be in the list. Trips not in it are deleted at once. */
    fun deleteTrip(trip: Trip) {
        val inList = allConfirmedTrips.value.find { it.trip.id == trip.id }
        if (inList != null) _pendingDeletedTrips.update { it + inList }
        else viewModelScope.launch { actions.delete(trip) }
    }

    fun undoDeleteTrips() {
        _pendingDeletedTrips.value = emptyList()
    }

    fun commitPendingDeletions() {
        val toDelete = _pendingDeletedTrips.value
        if (toDelete.isEmpty()) return
        _pendingDeletedTrips.value = emptyList()
        viewModelScope.launch { actions.delete(toDelete) }
    }

    /** Deletes every trip the filter shows. */
    fun deleteFilteredTrips() {
        val toDelete = confirmedTrips.value
        viewModelScope.launch { actions.delete(toDelete) }
    }

    fun deleteSelectedTrips() {
        val ids = _selectedTripIds.value
        clearTripSelection()
        viewModelScope.launch { actions.deleteByIds(ids) }
    }

    fun bulkUpdateSelectedTrips(
        targetType: String?, updateType: Boolean,
        targetVehicleId: Int?, updateVehicle: Boolean,
        targetDescription: String?, updateDescription: Boolean
    ) {
        val trips = selectedTrips()
        clearTripSelection()
        viewModelScope.launch {
            actions.bulkEdit(trips, targetType, updateType, targetVehicleId, updateVehicle, targetDescription, updateDescription)
        }
    }

    fun mergeSelectedTrips(selected: List<Trip>, finalType: String, finalDescription: String?, isOdometerMode: Boolean) {
        clearTripSelection()
        viewModelScope.launch { actions.merge(selected, finalType, finalDescription, isOdometerMode) }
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
