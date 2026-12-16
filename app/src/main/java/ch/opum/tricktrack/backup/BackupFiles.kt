package ch.opum.tricktrack.backup

import java.util.Calendar

/** Names and housekeeping of the automatic backup files. */
object BackupFiles {
    const val PREFIX = "tricktrack-backup_"
    const val KEEP = 5
    /** A plain backup (JSON) and a password-protected one (BackupCrypto). */
    const val EXT_PLAIN = ".json"
    const val EXT_ENCRYPTED = ".ttbackup"
    const val MIME_PLAIN = "application/json"
    const val MIME_ENCRYPTED = "application/octet-stream"

    /** A file the automatic backup wrote (the folder may hold the user's other files), protected or not. */
    fun isAutoBackup(name: String?): Boolean =
        name != null && name.startsWith(PREFIX) && (name.endsWith(EXT_PLAIN) || name.endsWith(EXT_ENCRYPTED))

    /**
     * The automatic backups to delete so that the newest [KEEP] stay. [files]: name and last-modified time of every
     * file in the folder; files that aren't automatic backups are never returned.
     */
    fun toDelete(files: List<Pair<String?, Long>>): List<String> =
        files.filter { isAutoBackup(it.first) }
            .sortedByDescending { it.second }
            .drop(KEEP)
            .mapNotNull { it.first }

    /**
     * Whether an automatic backup is due at [now]: the last one ([lastBackupMs]) is older than the most recent
     * scheduled day (today for daily, the last [dayOfWeek] or [dayOfMonth] on or before today). A backup missed on
     * its day (phone off, battery low) is made on the next run instead of waiting a week or a month.
     */
    fun isDue(frequency: String, dayOfWeek: Int, dayOfMonth: Int, lastBackupMs: Long, now: Calendar): Boolean {
        val due = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        when (frequency) {
            "DAILY" -> Unit
            "WEEKLY" -> while (due[Calendar.DAY_OF_WEEK] != dayOfWeek) due.add(Calendar.DAY_OF_MONTH, -1)
            "MONTHLY" -> {
                if (due[Calendar.DAY_OF_MONTH] < dayOfMonth) due.add(Calendar.MONTH, -1)
                due.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceIn(1, due.getActualMaximum(Calendar.DAY_OF_MONTH)))
            }
            else -> return false
        }
        return lastBackupMs < due.timeInMillis
    }
}
