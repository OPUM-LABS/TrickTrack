package ch.opum.tricktrack.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ch.opum.tricktrack.TripApplication
import ch.opum.tricktrack.ui.place.FavouritesViewModel
import ch.opum.tricktrack.ui.review.ReviewViewModel
import ch.opum.tricktrack.ui.settings.BackupViewModel
import ch.opum.tricktrack.ui.settings.SettingsViewModel
import ch.opum.tricktrack.ui.troubleshooting.TroubleshootingViewModel

/** Creates every ViewModel of the app from the shared objects in [TripApplication]. */
class ViewModelFactory(private val application: Application) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val app = application as TripApplication
        val viewModel: ViewModel = when (modelClass) {
            AppViewModel::class.java -> AppViewModel(app, app.repository, app.userPreferencesRepository, app.trackingController)
            ReviewViewModel::class.java -> ReviewViewModel(
                app, app.repository, app.userPreferencesRepository, app.favouritesRepository, app.geocoderHelper,
                app.tripActions, app.pendingAddressResolver
            )
            TripListViewModel::class.java -> TripListViewModel(
                app, app.repository, app.userPreferencesRepository, app.favouritesRepository, app.geocoderHelper, app.tripActions
            )
            TripEditViewModel::class.java -> TripEditViewModel(
                app, app.repository, app.userPreferencesRepository, app.favouritesRepository, app.geocoderHelper,
                app.tripActions, app.pendingAddressResolver
            )
            ExportViewModel::class.java -> ExportViewModel(app, app.userPreferencesRepository, app.favouritesRepository, app.tripExporter)
            SettingsViewModel::class.java -> SettingsViewModel(app, app.userPreferencesRepository, app.trackingController, app.favouritesRepository)
            BackupViewModel::class.java -> BackupViewModel(app, app.repository, app.userPreferencesRepository)
            FavouritesViewModel::class.java -> FavouritesViewModel(
                app, app.database.savedPlaceDao(), app.database.driverDao(), app.database.companyDao(),
                app.database.vehicleDao(), app.geocoderHelper, app.userPreferencesRepository
            )
            TroubleshootingViewModel::class.java -> TroubleshootingViewModel(app)
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        @Suppress("UNCHECKED_CAST")
        return viewModel as T
    }
}
