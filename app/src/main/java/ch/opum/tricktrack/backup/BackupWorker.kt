package ch.opum.tricktrack.backup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ch.opum.tricktrack.NotificationIds
import ch.opum.tricktrack.R
import ch.opum.tricktrack.TripApplication
import ch.opum.tricktrack.data.dataStore
import ch.opum.tricktrack.logging.AppLogger
import com.google.gson.Gson
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private object PreferencesKeys {
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val BACKUP_FREQUENCY = stringPreferencesKey("backup_frequency")
        val BACKUP_DAY_OF_WEEK = intPreferencesKey("backup_day_of_week")
        val BACKUP_DAY_OF_MONTH = intPreferencesKey("backup_day_of_month")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val LAST_AUTO_BACKUP_TIMESTAMP = longPreferencesKey("last_auto_backup_timestamp")
    }

    override suspend fun doWork(): Result {
        val application = applicationContext as TripApplication
        val userPreferences = application.dataStore.data.first()

        val isAutoBackupEnabled = userPreferences[PreferencesKeys.AUTO_BACKUP_ENABLED] ?: false
        if (!isAutoBackupEnabled) {
            return Result.success()
        }

        val backupFolderUriString = userPreferences[PreferencesKeys.BACKUP_FOLDER_URI]
        if (backupFolderUriString.isNullOrBlank()) {
            AppLogger.log("BackupWorker", "Auto backup is enabled, but no backup folder URI is defined. Doing nothing.")
            return Result.success()
        }

        val backupFrequency = userPreferences[PreferencesKeys.BACKUP_FREQUENCY] ?: "DAILY"
        val today = Calendar.getInstance()

        val lastBackupTime = userPreferences[PreferencesKeys.LAST_AUTO_BACKUP_TIMESTAMP] ?: 0L
        // Same defaults as the settings screen (UserPreferencesRepository): Monday, the 1st.
        val shouldBackup = BackupFiles.isDue(
            frequency = backupFrequency,
            dayOfWeek = userPreferences[PreferencesKeys.BACKUP_DAY_OF_WEEK] ?: Calendar.MONDAY,
            dayOfMonth = userPreferences[PreferencesKeys.BACKUP_DAY_OF_MONTH] ?: 1,
            lastBackupMs = lastBackupTime,
            now = today,
        )

        if (!shouldBackup) {
            return Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val eighteenHoursMs = 18 * 60 * 60 * 1000L

        if (nowMs - lastBackupTime < eighteenHoursMs) {
            AppLogger.log("BackupWorker", "Backup already executed within last 18 hours. Skipping.")
            return Result.success()
        }

        val tripRepository = application.repository
        val userPreferencesRepository = application.userPreferencesRepository

        try {
            // Same format as the manual backup (trips, places, drivers, companies, vehicles), so restoring an
            // automatic backup brings everything back.
            val backupJson = Gson().toJson(
                tripRepository.getAllDataForBackup().copy(settings = userPreferencesRepository.settingsForBackup())
            )

            // With a backup password the file is encrypted. If the password is set but can't be read (data moved
            // from another phone), no plain backup is written in its place: the user asked for protected files.
            val protect = BackupPasswordStore.isSet(application)
            val password = if (protect) BackupPasswordStore.load(application) else null
            if (protect && password == null) {
                AppLogger.log("BackupWorker", "Backup password is set but can't be read. No backup written.")
                showBackupNotification(false)
                return Result.failure()
            }
            val content = password?.let { BackupCrypto.encrypt(backupJson.toByteArray(), it) } ?: backupJson.toByteArray()
            password?.fill(' ')

            val backupDir = DocumentFile.fromTreeUri(application, backupFolderUriString.toUri())
            if (backupDir != null && backupDir.canWrite()) {
                val timeStamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date())
                val ext = if (protect) BackupFiles.EXT_ENCRYPTED else BackupFiles.EXT_PLAIN
                val mime = if (protect) BackupFiles.MIME_ENCRYPTED else BackupFiles.MIME_PLAIN
                val fileName = "${BackupFiles.PREFIX}$timeStamp$ext"
                val backupFile = backupDir.createFile(mime, fileName)

                if (backupFile != null) {
                    val written = application.contentResolver.openOutputStream(backupFile.uri)?.use {
                        it.write(content)
                        true
                    } ?: false
                    if (!written) {
                        AppLogger.log("BackupWorker", "Could not open the new backup file for writing.")
                        backupFile.delete()
                        showBackupNotification(false)
                        return Result.failure()
                    }

                    // Housekeeping: keep the newest automatic backups. Other files in the folder are left alone.
                    val files = backupDir.listFiles().filter { it.isFile }
                    val names = BackupFiles.toDelete(files.map { it.name to it.lastModified() }).toSet()
                    files.filter { it.name in names }.forEach { it.delete() }
                    userPreferencesRepository.setLastAutoBackupTimestamp(nowMs)
                    showBackupNotification(true)
                    return Result.success()
                } else {
                    AppLogger.log("BackupWorker", "Failed to create backup file in selected directory.")
                    showBackupNotification(false)
                    return Result.failure()
                }
            } else {
                AppLogger.log("BackupWorker", "Selected backup directory is not writable or no longer accessible.")
                showBackupNotification(false)
                return Result.failure()
            }
        } catch (e: Exception) {
            AppLogger.log("BackupWorker", "Error executing auto backup: ${e.message}")
            showBackupNotification(false)
            return Result.failure()
        }
    }

    private fun showBackupNotification(success: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Cannot post notifications without permission
                return
            }

            val notificationManager = NotificationManagerCompat.from(applicationContext)

            val title = applicationContext.getString(R.string.backup_notification_title)
            val contentText = applicationContext.getString(
                if (success) R.string.backup_notification_text else R.string.backup_notification_failed
            )

            val builder = NotificationCompat.Builder(applicationContext, "backup_channel")
                .setSmallIcon(R.drawable.ic_backup)
                .setContentTitle(title)
                .setContentText(contentText)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                // A backup that worked is only noted; a failed one alerts, so it gets fixed.
                .setSilent(success)

            notificationManager.notify(NotificationIds.BACKUP, builder.build())
        } catch (_: SecurityException) {
            // Handle potential SecurityException
        }
    }
}
