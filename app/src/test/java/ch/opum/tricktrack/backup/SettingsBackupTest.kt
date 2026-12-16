package ch.opum.tricktrack.backup

import ch.opum.tricktrack.data.BackupContainer
import ch.opum.tricktrack.data.BackupSetting
import ch.opum.tricktrack.data.SettingsBackup
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {

    private val phone = mapOf(
        "distance_unit" to "MILES",
        "expense_rate_per_km" to 0.435f,
        "stillness_timer_s" to 60,
        "export_columns" to setOf("TIME", "DATE"),
        "is_auto_tracking_enabled" to true,
        "backup_folder_uri" to "content://tree/x",
        "has_completed_onboarding" to true,
    )

    @Test
    fun backupKeepsTypesAndLeavesOutPhoneSpecificSettings() {
        val backup = SettingsBackup.toBackup(phone)
        val keys = backup.map { it.key }
        assertTrue("backup_folder_uri" !in keys)
        assertTrue("has_completed_onboarding" !in keys)
        assertEquals(BackupSetting("expense_rate_per_km", "float", value = "0.435"), backup.first { it.key == "expense_rate_per_km" })
        assertEquals(listOf("DATE", "TIME"), backup.first { it.key == "export_columns" }.values)
        assertEquals("int", backup.first { it.key == "stillness_timer_s" }.type)
    }

    @Test
    fun aBackupSurvivesJsonAndOnlyMatchingTypesAreRestored() {
        val json = Gson().toJson(BackupContainer(settings = SettingsBackup.toBackup(phone)))
        val read = Gson().fromJson(json, BackupContainer::class.java).settings.orEmpty()
        val tampered = read + BackupSetting("stillness_timer_s", "string", value = "x") + BackupSetting("backup_folder_uri", "string", value = "y")
        val restorable = SettingsBackup.restorable(tampered, current = mapOf("stillness_timer_s" to 30))
        assertTrue(restorable.none { it.key == "backup_folder_uri" })
        assertEquals(listOf("int"), restorable.filter { it.key == "stillness_timer_s" }.map { it.type })
    }

    @Test
    fun anOldAutomaticBackupWithASettingsMapStillReads() {
        val old = """{"metadata":{"appName":"TrickTrack","timestamp":1,"version":1},"trips":[],"settings":{"distance_unit":"KM"},"places":[]}"""
        val container = Gson().fromJson(old, BackupContainer::class.java)
        assertNull(container.settings)
        assertTrue(container.trips != null)
    }
}
