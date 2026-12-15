package ch.opum.tricktrack.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.LocationService
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.domain.TrackingController
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the whole app window needs: theme, onboarding, the Review badge, help hints and the running trip. */
class AppViewModel(
    application: Application,
    repository: TripRepository,
    private val prefs: UserPreferencesRepository,
    private val tracking: TrackingController,
) : AndroidViewModel(application) {

    val themeMode: StateFlow<String> = prefs.themeMode.whileShown(viewModelScope, "SYSTEM")
    val mapTheme: StateFlow<String> = prefs.mapTheme.whileShown(viewModelScope, "AUTO")
    val accentColorHex: StateFlow<Long> = prefs.accentColorHex.whileShown(viewModelScope, 0xFF6750A4L)
    val isDynamicColorEnabled: StateFlow<Boolean> =
        prefs.isDynamicColorEnabled.whileShown(viewModelScope, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val specialTheme: StateFlow<String> = prefs.specialTheme.whileShown(viewModelScope, "NONE")
    val isWinterModeEnabled: StateFlow<Boolean> = prefs.isWinterModeEnabled.whileShown(viewModelScope, false)

    val hasCompletedOnboarding: StateFlow<Boolean> = prefs.hasCompletedOnboarding.whileShown(viewModelScope, true)

    /** Number of trips waiting in Review (the badge on the Review tab). */
    val reviewCount: StateFlow<Int> = repository.unconfirmedTrips.map { it.size }.whileShown(viewModelScope, 0)

    val showSettingsHelp: StateFlow<Boolean> = prefs.showSettingsHelp.whileShown(viewModelScope, true)
    val showInlineHelpHint: StateFlow<Boolean> =
        combine(prefs.showSettingsHelp, prefs.hasInteractedWithHelp) { show, interacted -> show && !interacted }
            .whileShown(viewModelScope, false)

    val isTracking: StateFlow<Boolean> = LocationService.isTracking
    val liveDistance: StateFlow<Double> = LocationService.distance

    init {
        viewModelScope.launch { tracking.startMonitoringIfEnabled(prefs) }
    }

    fun setHasCompletedOnboarding(completed: Boolean) {
        viewModelScope.launch { prefs.setHasCompletedOnboarding(completed) }
    }

    fun toggleShowSettingsHelp() {
        viewModelScope.launch {
            prefs.setShowSettingsHelp(!prefs.showSettingsHelp.first())
            prefs.setHasInteractedWithHelp(true)
        }
    }

    fun startTrip(trigger: TripTrigger) = tracking.startTrip(trigger)

    fun stopTrip() = tracking.stopTrip()
}
