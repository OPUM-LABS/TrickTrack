package ch.opum.tricktrack.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import ch.opum.tricktrack.logging.AppLogger
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The backup password, kept so automatic backups can be encrypted at night without the user. It is stored encrypted
 * with a key in the Android Keystore, which never leaves the device: the stored value is useless on another phone or
 * in a cloud backup (backup_secret.xml is also excluded from Google's backup). Not part of the settings that go into
 * a TrickTrack backup.
 */
object BackupPasswordStore {
    private const val PREFS = "backup_secret"
    private const val KEY_VALUE = "password"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "tricktrack_backup_password"
    private const val IV_BYTES = 12

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSet(context: Context): Boolean = prefs(context).contains(KEY_VALUE)

    fun save(context: Context, password: CharArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(String(password).toByteArray(Charsets.UTF_8))
        prefs(context).edit { putString(KEY_VALUE, Base64.encodeToString(encrypted, Base64.NO_WRAP)) }
    }

    /** The stored password, or null if none is set or it can't be read (e.g. data moved from another phone). */
    fun load(context: Context): CharArray? {
        val stored = prefs(context).getString(KEY_VALUE, null) ?: return null
        return try {
            val data = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_BYTES))
            String(cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES), Charsets.UTF_8).toCharArray()
        } catch (e: Exception) {
            AppLogger.log("BackupPasswordStore", "Stored backup password can't be read: ${e.javaClass.simpleName}")
            null
        }
    }

    fun clear(context: Context) {
        prefs(context).edit { remove(KEY_VALUE) }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
