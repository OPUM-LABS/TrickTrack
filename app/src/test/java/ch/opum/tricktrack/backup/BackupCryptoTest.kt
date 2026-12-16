package ch.opum.tricktrack.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    // Fewer rounds keep the tests fast; the format stores the count, so decrypting reads it from the file.
    private val rounds = 10_000
    private val json = """{"trips":[{"startLoc":"Zürich","endLoc":"Winterthur"}]}""".toByteArray()
    private val password = "correct horse".toCharArray()

    @Test
    fun roundTrip_givesBackTheSameBytes() {
        val encrypted = BackupCrypto.encrypt(json, password, rounds)
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertArrayEquals(json, BackupCrypto.decrypt(encrypted, password))
    }

    @Test
    fun theFileDoesNotContainThePlainText() {
        val encrypted = String(BackupCrypto.encrypt(json, password, rounds), Charsets.ISO_8859_1)
        assertFalse(encrypted.contains("Winterthur"))
    }

    @Test
    fun samePasswordTwice_givesDifferentFiles() {
        assertNotEquals(
            BackupCrypto.encrypt(json, password, rounds).toList(),
            BackupCrypto.encrypt(json, password, rounds).toList()
        )
    }

    @Test
    fun wrongPassword_isRefused() {
        val encrypted = BackupCrypto.encrypt(json, password, rounds)
        assertThrows(BackupCrypto.WrongPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong".toCharArray())
        }
    }

    @Test
    fun changedOrCutFile_isRefused() {
        val encrypted = BackupCrypto.encrypt(json, password, rounds)
        val flipped = encrypted.copyOf().also { it[it.size - 5] = (it[it.size - 5].toInt() xor 1).toByte() }
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(flipped, password) }
        assertThrows(BackupCrypto.WrongPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted.copyOf(30), password)
        }
        // The salt is part of the authenticated header.
        val salt = encrypted.copyOf().also { it[14] = (it[14].toInt() xor 1).toByte() }
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(salt, password) }
    }

    @Test
    fun plainJsonBackup_isNotEncrypted() {
        assertFalse(BackupCrypto.isEncrypted(json))
        assertFalse(BackupCrypto.isEncrypted(ByteArray(0)))
    }
}
