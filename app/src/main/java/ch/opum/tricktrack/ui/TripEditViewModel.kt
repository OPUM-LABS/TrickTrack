package ch.opum.tricktrack.ui

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.GeocoderHelper
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.data.place.SavedPlace
import ch.opum.tricktrack.data.repository.DistanceRepository
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.domain.PendingAddressResolver
import ch.opum.tricktrack.domain.TripActions
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.util.DecimalInput
import ch.opum.tricktrack.util.DistanceFormatter
import ch.opum.tricktrack.util.PolylineUtils
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** The trip editor (new manual trip or changes to a saved one), including the distance calculation. */
class TripEditViewModel(
    application: Application,
    private val repository: TripRepository,
    private val prefs: UserPreferencesRepository,
    private val favouritesRepository: FavouritesRepository,
    private val geocoderHelper: GeocoderHelper,
    private val actions: TripActions,
    private val addressResolver: PendingAddressResolver,
) : AndroidViewModel(application) {

    private val distanceRepository = DistanceRepository(application)

    var isCalculating by mutableStateOf(false)
    var distanceInput by mutableStateOf("")

    val defaultIsBusiness: StateFlow<Boolean> = prefs.defaultIsBusiness.whileShown(viewModelScope, true)
    val distanceUnit: StateFlow<DistanceUnit> = prefs.distanceUnit.whileShown(viewModelScope, DistanceUnit.KM)
    val isOdometerModeEnabled: StateFlow<Boolean> = prefs.isOdometerModeEnabled.whileShown(viewModelScope, false)
    val expenseTrackingEnabled: StateFlow<Boolean> = prefs.expenseTrackingEnabled.whileShown(viewModelScope, false)
    val expenseRatePerKm: StateFlow<Float> = prefs.expenseRatePerKm.whileShown(viewModelScope, 0.0f)
    val expenseCurrency: StateFlow<String> =
        prefs.expenseCurrency.whileShown(viewModelScope, Currency.getInstance(Locale.getDefault()).symbol)

    // Read synchronously by the odometer chain, so they are kept up to date all the time.
    val allVehicles: StateFlow<List<VehicleEntity>> =
        favouritesRepository.getAllVehicles().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val allConfirmedTrips: StateFlow<List<Trip>> =
        repository.confirmedTrips.map { list -> list.map { it.trip } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The vehicle chosen as default in Favourites; a new trip starts with it. */
    val defaultVehicle: StateFlow<VehicleEntity?> = prefs.defaultVehicleId
        .map { id -> if (id != -1) favouritesRepository.getVehicleById(id) else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun isPendingAddress(address: String?): Boolean = addressResolver.isPendingAddress(address)

    suspend fun getAddressFromLocation(lat: Double?, lng: Double?): String = geocoderHelper.getAddressFromLocation(lat, lng)

    fun getPreviousConfirmedTrip(trip: Trip?, vehicleId: Int?, tripDate: Date): Trip? =
        TripRules.previousConfirmedTrip(allConfirmedTrips.value, trip, vehicleId, tripDate)

    fun getStartOdometerForTrip(trip: Trip?, vehicleId: Int?, tripDate: Date): Double? =
        TripRules.startOdometerForTrip(allConfirmedTrips.value, allVehicles.value, trip, vehicleId, tripDate)

    fun getChainStartOdometer(trip: Trip?, vehicleId: Int?, tripDate: Date): Double? =
        TripRules.chainStartOdometer(allConfirmedTrips.value, allVehicles.value, trip, vehicleId, tripDate)

    fun saveOrUpdateTrip(trip: Trip) {
        viewModelScope.launch { actions.saveOrUpdate(trip) }
    }

    /** [shown]: the trip the sheet was opened with (see [TripActions.update]). */
    fun updateTrip(trip: Trip, shown: Trip) {
        viewModelScope.launch { actions.update(trip, shown) }
    }

    fun calculateDistance(
        startAddress: String,
        endAddress: String,
        startCoordsBias: Pair<Double, Double>? = null,
        endCoordsBias: Pair<Double, Double>? = null,
        onSuccess: ((distanceKm: Double, startLat: Double, startLon: Double, endLat: Double, endLon: Double, routePolyline: String?) -> Unit)? = null,
        onError: ((reason: CalculationError) -> Unit)? = null
    ) {
        if (startAddress.isBlank() || endAddress.isBlank()) return
        if (!geocoderHelper.isNetworkAvailable()) {
            onError?.invoke(CalculationError.NO_INTERNET)
            return
        }
        isCalculating = true
        viewModelScope.launch {
            try {
                val savedPlaces = repository.getSavedPlacesList()
                val startCoords = resolveCoordinates(startAddress, savedPlaces) ?: startCoordsBias?.takeIf { it.isSet() }
                // The end is looked up near the start first, then anywhere.
                val endCoords = resolveCoordinates(endAddress, savedPlaces, startCoords?.first, startCoords?.second)
                    ?: resolveCoordinates(endAddress, savedPlaces)
                    ?: endCoordsBias?.takeIf { it.isSet() }
                if (startCoords == null || endCoords == null) {
                    onError?.invoke(CalculationError.ADDRESS_NOT_FOUND)
                    return@launch
                }

                val distance = distanceRepository.getDrivingDistance(startCoords.first, startCoords.second, endCoords.first, endCoords.second)
                if (distance == null) {
                    onError?.invoke(CalculationError.ROUTING_FAILED)
                    return@launch
                }
                val roadPoints = distanceRepository.getOsrmRouteGeometry(startCoords.first, startCoords.second, endCoords.first, endCoords.second)
                val encodedPolyline = roadPoints?.takeIf { it.isNotEmpty() }?.let { PolylineUtils.encode(it) }

                distanceInput = DecimalInput.format(DistanceFormatter.convert(distance, prefs.distanceUnit.first()))
                onSuccess?.invoke(distance, startCoords.first, startCoords.second, endCoords.first, endCoords.second, encodedPolyline)
            } catch (e: Exception) {
                Log.e("TripEditViewModel", "Error calculating distance", e)
                onError?.invoke(CalculationError.ROUTING_FAILED)
            } finally {
                isCalculating = false
            }
        }
    }

    private fun Pair<Double, Double>.isSet() = abs(first) > 0.001 || abs(second) > 0.001

    /** A favourite with this name or address wins over the geocoder. */
    private suspend fun resolveCoordinates(
        address: String,
        savedPlaces: List<SavedPlace>,
        biasLat: Double? = null,
        biasLon: Double? = null
    ): Pair<Double, Double>? {
        val trimmed = address.trim()
        val matchedPlace = savedPlaces.firstOrNull {
            it.name.equals(trimmed, ignoreCase = true) ||
                it.address.equals(trimmed, ignoreCase = true) ||
                "${it.name}, ${it.address}".equals(trimmed, ignoreCase = true)
        }
        if (matchedPlace != null && (abs(matchedPlace.latitude) > 0.001 || abs(matchedPlace.longitude) > 0.001)) {
            return matchedPlace.latitude to matchedPlace.longitude
        }
        return geocoderHelper.getCoordinatesFromAddress(trimmed, biasLat, biasLon)
    }
}
