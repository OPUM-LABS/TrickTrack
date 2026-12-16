package ch.opum.tricktrack.backup

import ch.opum.tricktrack.data.BackupContainer
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupFilesTest {

    @Test
    fun housekeepingKeepsTheNewestFiveAndNeverTouchesOtherFiles() {
        val backups = (1..7).map { "tricktrack-backup_2026-12-0${it}_03-00.json" to it * 1000L }
        val others = listOf("tax-return.pdf" to 1L, "notes.json" to 2L, null to 3L)
        assertEquals(
            listOf("tricktrack-backup_2026-12-02_03-00.json", "tricktrack-backup_2026-12-01_03-00.json"),
            BackupFiles.toDelete(backups + others)
        )
    }

    @Test
    fun fiveOrFewerBackupsAreAllKept() {
        val backups = (1..5).map { "tricktrack-backup_$it.json" to it.toLong() }
        assertEquals(emptyList<String>(), BackupFiles.toDelete(backups + ("photo.jpg" to 0L)))
    }

    @Test
    fun anOldAutomaticBackupHasNoVehiclesSoRestoreKeepsThem() {
        // Format of the automatic backups up to 2.7.2: metadata, trips, settings, places.
        val old = """{"metadata":{"appName":"TrickTrack","timestamp":1,"version":1},"trips":[],"settings":{},"places":[]}"""
        val container = Gson().fromJson(old, BackupContainer::class.java)
        assertNotNull(container.trips)
        assertNotNull(container.places)
        assertNull(container.vehicles)
        assertNull(container.drivers)
        assertNull(container.companies)
    }
}
