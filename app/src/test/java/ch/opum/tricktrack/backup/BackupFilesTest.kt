package ch.opum.tricktrack.backup

import ch.opum.tricktrack.data.BackupContainer
import ch.opum.tricktrack.data.place.SavedPlace
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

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
    fun housekeepingCountsProtectedAndPlainBackupsTogether() {
        // After switching the password on, the folder holds both kinds; the newest five stay.
        val plain = (1..4).map { "tricktrack-backup_0$it.json" to it * 1000L }
        val protected = (5..7).map { "tricktrack-backup_0$it.ttbackup" to it * 1000L }
        assertEquals(
            listOf("tricktrack-backup_02.json", "tricktrack-backup_01.json"),
            BackupFiles.toDelete(plain + protected + ("other.ttbackup" to 0L))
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

    @Test
    fun placeTripTypeSurvivesBackupAndOldPlacesHaveNone() {
        val place = SavedPlace(id = 1, name = "Office", address = "Street 1", latitude = 47.0, longitude = 8.0, tripType = "Business")
        val restored = Gson().fromJson(Gson().toJson(BackupContainer(places = listOf(place))), BackupContainer::class.java)
        assertEquals(listOf(place), restored.places)
        // A place from a backup before 3.0.0 has no tripType: it doesn't decide the trip type.
        val old = """{"places":[{"id":2,"name":"Home","address":"Street 2","latitude":47.1,"longitude":8.1}]}"""
        assertNull(Gson().fromJson(old, BackupContainer::class.java).places?.single()?.tripType)
    }

    // 2026-12-16 is a Wednesday.
    private fun day(d: Int, h: Int = 10): Calendar = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, d, h, 0)
    }

    @Test
    fun dailyIsDueOncePerDay() {
        assertTrue(BackupFiles.isDue("DAILY", 2, 1, day(15).timeInMillis, day(16)))
        assertFalse(BackupFiles.isDue("DAILY", 2, 1, day(16, 1).timeInMillis, day(16)))
    }

    @Test
    fun weeklyMissedOnItsDayRunsLater() {
        // Monday backup day; the phone was off on Monday 14th: Wednesday still makes it.
        assertTrue(BackupFiles.isDue("WEEKLY", Calendar.MONDAY, 1, day(7).timeInMillis, day(16)))
        assertFalse(BackupFiles.isDue("WEEKLY", Calendar.MONDAY, 1, day(14).timeInMillis, day(16)))
    }

    @Test
    fun monthlyUsesTheLastDueDay() {
        // Day 20: on 16 December the last due day was 20 November.
        val nov25 = Calendar.getInstance().apply { clear(); set(2026, Calendar.NOVEMBER, 25) }
        assertFalse(BackupFiles.isDue("MONTHLY", 2, 20, nov25.timeInMillis, day(16)))
        assertTrue(BackupFiles.isDue("MONTHLY", 2, 10, nov25.timeInMillis, day(16)))
    }
}
