package ch.opum.tricktrack.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The OSRM and Photon server URLs. They live in the app's DataStore; older versions kept them in the
 * SharedPreferences file [LEGACY_FILE], which DataStore moves over once (see [Context.dataStore]).
 */
class AppPreferences(private val context: Context) {

    companion object {
        const val DEFAULT_OSRM_URL = "https://router.project-osrm.org/route/v1/driving"
        const val DEFAULT_PHOTON_URL = "https://photon.komoot.io/api"

        /** The SharedPreferences file and keys of versions before 2.8. */
        const val LEGACY_FILE = "tricktrack_prefs"
        val LEGACY_KEYS = setOf("osrm_url", "photon_url")

        private val OSRM_URL = stringPreferencesKey("osrm_url")
        private val PHOTON_URL = stringPreferencesKey("photon_url")
    }

    val osrmUrl: Flow<String> = context.dataStore.data.map { it[OSRM_URL] ?: DEFAULT_OSRM_URL }
    val photonUrl: Flow<String> = context.dataStore.data.map { it[PHOTON_URL] ?: DEFAULT_PHOTON_URL }

    suspend fun getOsrmUrl(): String = osrmUrl.first()

    suspend fun getPhotonUrl(): String = photonUrl.first()

    suspend fun setServerUrls(osrmUrl: String, photonUrl: String) {
        context.dataStore.edit {
            it[OSRM_URL] = osrmUrl
            it[PHOTON_URL] = photonUrl
        }
    }
}
