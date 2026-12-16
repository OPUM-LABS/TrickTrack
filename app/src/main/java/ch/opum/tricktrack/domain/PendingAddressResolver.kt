package ch.opum.tricktrack.domain

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import ch.opum.tricktrack.GeocoderHelper
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.logging.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Trips recorded without internet keep a placeholder ("address pending") instead of an address. This looks the
 * addresses up once the phone is online again. It lives as long as the app, not as long as a screen, so it also runs
 * while no screen is open.
 */
class PendingAddressResolver(
    private val context: Context,
    private val repository: TripRepository,
    private val geocoderHelper: GeocoderHelper,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope
) {
    private val isResolving = AtomicBoolean(false)

    /** The placeholder in every app language, so a trip recorded in another language is found too. */
    private val pendingMarkers: Set<String> by lazy { buildPendingMarkers() }

    /** Registers for "back online" and resolves what is pending now. Call once, from the Application. */
    fun start() {
        try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            connectivityManager?.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    resolvePending()
                }
            })
        } catch (e: Exception) {
            AppLogger.log("PendingAddressResolver", "Error registering network callback: ${e.javaClass.simpleName}")
        }
        resolvePending()
    }

    fun isPendingAddress(address: String?): Boolean =
        !address.isNullOrBlank() && pendingMarkers.any { address.contains(it, ignoreCase = true) }

    fun resolvePending() {
        if (!geocoderHelper.isNetworkAvailable()) return
        scope.launch(Dispatchers.IO) {
            if (!isResolving.compareAndSet(false, true)) return@launch
            try {
                resolveNow()
            } catch (e: Exception) {
                AppLogger.log("PendingAddressResolver", "Error resolving pending offline addresses: ${e.javaClass.simpleName}")
            } finally {
                isResolving.set(false)
            }
        }
    }

    private suspend fun resolveNow() {
        val allTrips = repository.confirmedTrips.first().map { it.trip } + repository.unconfirmedTrips.first().map { it.trip }
        val pendingTrips = allTrips.filter {
            (isPendingAddress(it.startLoc) && it.startLat != null && it.startLon != null) ||
                (isPendingAddress(it.endLoc) && it.endLat != null && it.endLon != null)
        }
        if (pendingTrips.isEmpty()) return

        val isSmartLocationEnabled = userPreferencesRepository.isSmartLocationEnabled.first()
        val smartLocationRadius = userPreferencesRepository.smartLocationRadius.first()
        val savedPlaces = repository.getSavedPlacesList()

        suspend fun resolve(current: String, lat: Double?, lon: Double?): String {
            if (lat == null || lon == null || !isPendingAddress(current)) return current
            val resolved = geocoderHelper.getAddressFromLocation(lat, lon)
            if (resolved.isBlank() || isPendingAddress(resolved)) return current
            return geocoderHelper.getSmartAddress(resolved, lat, lon, savedPlaces, isSmartLocationEnabled, smartLocationRadius)
        }

        var anyUpdated = false
        for (trip in pendingTrips) {
            val newStart = resolve(trip.startLoc, trip.startLat, trip.startLon)
            val newEnd = resolve(trip.endLoc, trip.endLat, trip.endLon)
            if (newStart != trip.startLoc || newEnd != trip.endLoc) {
                repository.replaceAddresses(trip.id, trip.startLoc, newStart, trip.endLoc, newEnd)
                anyUpdated = true
            }
        }
        if (anyUpdated) AppLogger.log("PendingAddressResolver", "Resolved pending offline addresses after reconnecting.")
    }

    @SuppressLint("AppBundleLocaleChanges")
    private fun buildPendingMarkers(): Set<String> {
        val markers = mutableSetOf("Unknown Start", "Unknown End")
        fun add(text: String) {
            markers.add(text)
            text.substringBefore(" (").trim().takeIf { it.isNotEmpty() }?.let { markers.add(it) }
        }
        try {
            add(context.getString(R.string.address_pending_offline))
        } catch (_: Exception) {
        }
        for (lang in listOf("en", "de", "fr", "it")) {
            try {
                val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) }
                add(context.createConfigurationContext(config).getString(R.string.address_pending_offline))
            } catch (_: Exception) {
            }
        }
        return markers
    }
}
