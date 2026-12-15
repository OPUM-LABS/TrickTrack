package ch.opum.tricktrack

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.room.withTransaction
import ch.opum.tricktrack.data.AppDatabase
import ch.opum.tricktrack.data.BluetoothRepository
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.domain.PendingAddressResolver
import ch.opum.tricktrack.domain.TrackingController
import ch.opum.tricktrack.domain.TripActions
import ch.opum.tricktrack.domain.TripExporter
import ch.opum.tricktrack.logging.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

class TripApplication : Application() {
    // No need to cancel this scope as it'll live for the duration of the app
    val applicationScope = CoroutineScope(SupervisorJob())

    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy {
        TripRepository(
            database.tripDao(),
            database.savedPlaceDao(),
            database.driverDao(),
            database.companyDao(),
            database.vehicleDao(),
            runInTransaction = { block -> database.withTransaction { block() } }
        )
    }
    val userPreferencesRepository by lazy { UserPreferencesRepository(applicationContext) } // Instantiate UserPreferencesRepository
    val geocoderHelper by lazy { GeocoderHelper(applicationContext) } // Instantiate GeocoderHelper
    val bluetoothRepository by lazy { BluetoothRepository(applicationContext) }
    val favouritesRepository by lazy { FavouritesRepository(database.driverDao(), database.companyDao(), database.vehicleDao()) }
    val tripActions by lazy { TripActions(applicationContext, repository, favouritesRepository) }
    val trackingController by lazy { TrackingController(applicationContext) }
    val tripExporter by lazy { TripExporter(applicationContext) }
    val pendingAddressResolver by lazy {
        PendingAddressResolver(applicationContext, repository, geocoderHelper, userPreferencesRepository, applicationScope)
    }

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this)
        createNotificationChannel()
        ch.opum.tricktrack.data.ActiveTripRecoveryHelper.recoverInterruptedTripIfNeeded(
            context = applicationContext,
            repository = repository,
            geocoderHelper = geocoderHelper,
            userPreferencesRepository = userPreferencesRepository,
            scope = applicationScope
        )
        // Fills in addresses of trips recorded offline, now and whenever the phone is back online.
        pendingAddressResolver.start()
    }

    private fun createNotificationChannel() {
        val name = getString(R.string.backup_notification_channel_name)
        val descriptionText = getString(R.string.backup_notification_channel_description)
        val importance = NotificationManager.IMPORTANCE_DEFAULT
        val channel = NotificationChannel("backup_channel", name, importance).apply {
            description = descriptionText
        }
        val notificationManager: NotificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}