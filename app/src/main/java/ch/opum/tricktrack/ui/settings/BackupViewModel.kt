package ch.opum.tricktrack.ui.settings

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.R
import ch.opum.tricktrack.backup.BackupCrypto
import ch.opum.tricktrack.backup.BackupPasswordStore
import ch.opum.tricktrack.backup.BackupScheduler
import ch.opum.tricktrack.data.BackupContainer
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripRepository
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.domain.TrackingController
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupViewModel(
    application: Application,
    private val tripRepository: TripRepository,
    private val userPreferencesRepository: UserPreferencesRepository
) : AndroidViewModel(application) {

    val autoBackupEnabled: Flow<Boolean> = userPreferencesRepository.autoBackupEnabled
    val backupFrequency: Flow<String> = userPreferencesRepository.backupFrequency
    val backupDayOfWeek: Flow<Int> = userPreferencesRepository.backupDayOfWeek
    val backupDayOfMonth: Flow<Int> = userPreferencesRepository.backupDayOfMonth
    val backupFolderUri: Flow<String?> = userPreferencesRepository.backupFolderUri
    val backupTimeHour: Flow<Int> = userPreferencesRepository.backupTimeHour
    val backupTimeMinute: Flow<Int> = userPreferencesRepository.backupTimeMinute

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAutoBackupEnabled(enabled)
            if (enabled) {
                val hour = userPreferencesRepository.backupTimeHour.first()
                val minute = userPreferencesRepository.backupTimeMinute.first()
                BackupScheduler.scheduleBackupWorker(getApplication(), hour, minute)
            } else {
                BackupScheduler.cancelBackupWorker(getApplication())
            }
        }
    }

    fun setBackupFrequency(frequency: String) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupFrequency(frequency)
            val hour = userPreferencesRepository.backupTimeHour.first()
            val minute = userPreferencesRepository.backupTimeMinute.first()
            BackupScheduler.scheduleBackupWorker(getApplication(), hour, minute)
        }
    }

    fun setBackupDayOfWeek(day: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupDayOfWeek(day)
            val hour = userPreferencesRepository.backupTimeHour.first()
            val minute = userPreferencesRepository.backupTimeMinute.first()
            BackupScheduler.scheduleBackupWorker(getApplication(), hour, minute)
        }
    }

    fun setBackupDayOfMonth(day: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupDayOfMonth(day)
            val hour = userPreferencesRepository.backupTimeHour.first()
            val minute = userPreferencesRepository.backupTimeMinute.first()
            BackupScheduler.scheduleBackupWorker(getApplication(), hour, minute)
        }
    }

    fun setBackupFolderUri(uri: Uri) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupFolderUri(uri.toString())
        }
    }

    fun setBackupTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupTime(hour, minute)
            BackupScheduler.scheduleBackupWorker(getApplication(), hour, minute)
        }
    }

    // --- Backup password

    private val _backupPasswordSet = MutableStateFlow(BackupPasswordStore.isSet(application))
    /** Whether backups are protected with a password (manual and automatic). */
    val backupPasswordSet: StateFlow<Boolean> = _backupPasswordSet

    fun setBackupPassword(password: CharArray) {
        viewModelScope.launch(Dispatchers.IO) {
            BackupPasswordStore.save(getApplication(), password)
            password.fill(' ')
            _backupPasswordSet.value = true
        }
    }

    fun clearBackupPassword() {
        BackupPasswordStore.clear(getApplication())
        _backupPasswordSet.value = false
    }

    /** A protected backup to restore that needs the password. [wrongPassword]: the last one didn't fit. */
    data class PasswordPrompt(val uri: Uri, val wrongPassword: Boolean)

    private val _passwordPrompt = MutableStateFlow<PasswordPrompt?>(null)
    val passwordPrompt: StateFlow<PasswordPrompt?> = _passwordPrompt

    fun cancelPasswordPrompt() {
        _passwordPrompt.value = null
    }

    /** Whether a protected backup is being written or opened (key derivation takes a moment). */
    private val _isWorking = MutableStateFlow(false)
    val isWorking: StateFlow<Boolean> = _isWorking

    fun createBackup(uri: Uri) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                val container = tripRepository.getAllDataForBackup()
                    .copy(settings = userPreferencesRepository.settingsForBackup())
                val gson = Gson()
                val json = gson.toJson(container)
                val content = withContext(Dispatchers.Default) {
                    val password = BackupPasswordStore.load(getApplication())
                    if (BackupPasswordStore.isSet(getApplication()) && password == null) {
                        // Never write a plain file when the user asked for protected ones.
                        throw IllegalStateException("Backup password can't be read")
                    }
                    password?.let { BackupCrypto.encrypt(json.toByteArray(), it).also { _ -> it.fill(' ') } }
                        ?: json.toByteArray()
                }

                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                        it.write(content)
                    }
                }
                Toast.makeText(getApplication(), R.string.backup_successful, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(getApplication(), R.string.backup_failed, Toast.LENGTH_SHORT).show()
            } finally {
                _isWorking.value = false
            }
        }
    }

    /**
     * Restores a backup. A protected one is opened with [password] (typed by the user), else with the stored backup
     * password; if neither fits, the user is asked ([passwordPrompt]).
     */
    fun restoreBackup(uri: Uri, password: CharArray? = null) {
        _passwordPrompt.value = null
        viewModelScope.launch {
            _isWorking.value = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } ?: throw Exception("Could not read backup file")
                val json = if (BackupCrypto.isEncrypted(bytes)) {
                    val key = password ?: withContext(Dispatchers.IO) { BackupPasswordStore.load(getApplication()) }
                    if (key == null) {
                        _passwordPrompt.value = PasswordPrompt(uri, wrongPassword = false)
                        return@launch
                    }
                    try {
                        withContext(Dispatchers.Default) { String(BackupCrypto.decrypt(bytes, key), Charsets.UTF_8) }
                    } catch (_: BackupCrypto.WrongPasswordException) {
                        // A typed password was wrong; a stored one may just be from before a password change.
                        _passwordPrompt.value = PasswordPrompt(uri, wrongPassword = password != null)
                        return@launch
                    } finally {
                        key.fill(' ')
                    }
                } else {
                    String(bytes, Charsets.UTF_8)
                }

                val gson = Gson()
                var restoredContainer: BackupContainer? = null

                try {
                    val container = gson.fromJson(json, BackupContainer::class.java)
                    if (container != null && (container.trips != null || container.places != null || container.drivers != null || container.companies != null || container.vehicles != null)) {
                        restoredContainer = container
                    }
                } catch (_: JsonSyntaxException) {
                }

                if (restoredContainer == null) {
                    try {
                        val oldListType = object : TypeToken<List<Trip>>() {}.type
                        val oldTrips: List<Trip>? = gson.fromJson(json, oldListType)
                        if (!oldTrips.isNullOrEmpty()) {
                            restoredContainer = BackupContainer(trips = oldTrips)
                        }
                    } catch (_: JsonSyntaxException) {
                    }
                }

                if (restoredContainer != null) {
                    tripRepository.restoreFullBackup(restoredContainer)
                    restoredContainer.settings?.let {
                        userPreferencesRepository.restoreSettings(it)
                        // Tracking settings may have changed.
                        TrackingController(getApplication()).refreshMonitoring()
                    }
                    Toast.makeText(getApplication(), R.string.import_successful, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(getApplication(), R.string.import_failed, Toast.LENGTH_SHORT).show()
                }

            } catch (_: Exception) {
                Toast.makeText(getApplication(), R.string.import_failed, Toast.LENGTH_SHORT).show()
            } finally {
                _isWorking.value = false
            }
        }
    }
}
