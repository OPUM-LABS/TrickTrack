package ch.opum.tricktrack.backup

/** Names and housekeeping of the automatic backup files. */
object BackupFiles {
    const val PREFIX = "tricktrack-backup_"
    const val KEEP = 5

    /** A file the automatic backup wrote (the folder may hold the user's other files). */
    fun isAutoBackup(name: String?): Boolean =
        name != null && name.startsWith(PREFIX) && name.endsWith(".json")

    /**
     * The automatic backups to delete so that the newest [KEEP] stay. [files]: name and last-modified time of every
     * file in the folder; files that aren't automatic backups are never returned.
     */
    fun toDelete(files: List<Pair<String?, Long>>): List<String> =
        files.filter { isAutoBackup(it.first) }
            .sortedByDescending { it.second }
            .drop(KEEP)
            .mapNotNull { it.first }
}
