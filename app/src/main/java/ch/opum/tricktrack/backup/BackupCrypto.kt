package ch.opum.tricktrack.backup

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password protection of backup files: AES-256-GCM with a key derived from the password (PBKDF2-HMAC-SHA256).
 *
 * File layout: "TTBKENC1" (8 bytes), PBKDF2 iterations (int), salt (16 bytes), IV (12 bytes), then the ciphertext
 * with the GCM tag. The header is authenticated as well, so a changed iteration count or salt fails like a wrong
 * password. A forgotten password can't be recovered: there is no other key.
 */
object BackupCrypto {
    private val MAGIC = "TTBKENC1".toByteArray(Charsets.US_ASCII)
    /** OWASP 2023 recommendation for PBKDF2-HMAC-SHA256; about half a second on a mid-range phone. */
    const val ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private val HEADER_BYTES = MAGIC.size + Int.SIZE_BYTES + SALT_BYTES + IV_BYTES

    /** Thrown when the password is wrong or the file was changed or damaged (GCM can't tell the two apart). */
    class WrongPasswordException : Exception("Wrong password or damaged backup")

    /** Whether [data] is a password-protected backup (starts with the header). */
    fun isEncrypted(data: ByteArray): Boolean =
        data.size >= MAGIC.size && MAGIC.indices.all { data[it] == MAGIC[it] }

    fun encrypt(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_BYTES).put(MAGIC).putInt(iterations).put(salt).put(iv).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /** @throws WrongPasswordException for a wrong password or a damaged file. */
    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (!isEncrypted(data) || data.size < HEADER_BYTES + TAG_BITS / 8) throw WrongPasswordException()
        val buffer = ByteBuffer.wrap(data, MAGIC.size, HEADER_BYTES - MAGIC.size)
        val iterations = buffer.int
        // A damaged header could ask for billions of rounds; nothing this app writes is outside this range.
        if (iterations !in 10_000..10_000_000) throw WrongPasswordException()
        val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
        val iv = ByteArray(IV_BYTES).also { buffer.get(it) }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(data, 0, HEADER_BYTES)
            cipher.doFinal(data, HEADER_BYTES, data.size - HEADER_BYTES)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        } catch (_: GeneralSecurityException) {
            throw WrongPasswordException()
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
