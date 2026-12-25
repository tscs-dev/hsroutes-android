package me.zincbox.tscs.core.log

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPOutputStream

/**
 * Owns the on-disk session layout: one plain `.log` for the current session
 * and gzipped `.log.gz` archives for previous sessions.
 */
internal class LogSessionStore(
    val directory: File,
    val retainedSessions: Int = DEFAULT_RETAINED_SESSIONS,
) {
    data class SessionFile(
        val file: File,
        val sessionId: Long,
        val compressed: Boolean,
        val sizeBytes: Long,
    )

    private data class ParsedSessionName(val sessionId: Long, val compressed: Boolean)

    init {
        require(retainedSessions >= 1) { "retainedSessions must be at least 1" }
    }

    fun currentSessionFile(sessionId: Long): File = File(directory, "$PREFIX$sessionId$LOG_SUFFIX")

    /** Returns a session ID guaranteed to sort after every existing session. */
    fun createSessionId(): Long {
        val latest = listSessions().maxOfOrNull { it.sessionId } ?: 0L
        return maxOf(System.currentTimeMillis(), latest + 1)
    }

    /**
     * Returns all known sessions, newest first. A raw `.log` wins over a
     * coexisting archive because an interrupted move may have left a partial `.gz`.
     */
    fun listSessions(): List<SessionFile> {
        val files = directory.listFiles() ?: return emptyList()
        val sessions = HashMap<Long, SessionFile>()
        for (file in files) {
            if (!file.isFile) continue
            val parsed = parseSessionName(file.name) ?: continue
            val candidate = SessionFile(file, parsed.sessionId, parsed.compressed, file.length())
            val existing = sessions[parsed.sessionId]
            if (existing == null || (existing.compressed && !candidate.compressed)) {
                sessions[parsed.sessionId] = candidate
            }
        }
        return sessions.values.sortedByDescending { it.sessionId }
    }

    fun totalBytes(): Long = listSessions().sumOf { it.sizeBytes }

    /** Deletes archived sessions and temp artifacts, preserving [activeSessionId]. */
    @Synchronized
    fun clear(activeSessionId: Long) {
        directory.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val parsed = parseSessionName(file.name)
            when {
                parsed != null && parsed.sessionId == activeSessionId -> Unit
                parsed != null || file.name.endsWith(TMP_SUFFIX) -> file.delete()
            }
        }
    }

    /**
     * Best-effort housekeeping run once per process start: gzip previous sessions,
     * drop sessions beyond [retainedSessions] (including the active one) and
     * remove interrupted compression artifacts.
     */
    @Synchronized
    fun rotateAndPrune(activeSessionId: Long) {
        try {
            directory.mkdirs()
            cleanupTempFiles()

            val archived = listSessions().filter { it.sessionId != activeSessionId }
            val keepIds = archived
                .take((retainedSessions - 1).coerceAtLeast(0))
                .map { it.sessionId }
                .toSet()

            directory.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                val parsed = parseSessionName(file.name) ?: return@forEach
                if (parsed.sessionId == activeSessionId) return@forEach
                if (parsed.sessionId !in keepIds) {
                    file.delete()
                }
            }

            for (id in keepIds) {
                val raw = currentSessionFile(id)
                if (raw.exists() && compress(raw, id)) {
                    raw.delete()
                }
            }
            cleanupTempFiles()
        } catch (_: Exception) {
            // Housekeeping is best-effort; leftover raw sessions are retried next start.
        }
    }

    private fun archiveFile(sessionId: Long): File = File(directory, "$PREFIX$sessionId$GZ_SUFFIX")

    private fun cleanupTempFiles() {
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(PREFIX) && file.name.endsWith(TMP_SUFFIX)) {
                file.delete()
            }
        }
    }

    private fun compress(source: File, sessionId: Long): Boolean {
        val target = archiveFile(sessionId)
        val tmp = File(directory, target.name + TMP_SUFFIX)
        return try {
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(tmp), BUFFER_SIZE)).use { gzip ->
                BufferedInputStream(FileInputStream(source), BUFFER_SIZE).use { input ->
                    input.copyTo(gzip, BUFFER_SIZE)
                }
            }
            if (moveAtomically(tmp, target)) {
                true
            } else {
                tmp.delete()
                false
            }
        } catch (_: Exception) {
            tmp.delete()
            false
        }
    }

    private fun moveAtomically(source: File, target: File): Boolean {
        return try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
            true
        } catch (_: Exception) {
            try {
                Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun parseSessionName(name: String): ParsedSessionName? {
        if (!name.startsWith(PREFIX)) return null
        val compressed = name.endsWith(GZ_SUFFIX)
        val suffix = when {
            compressed -> GZ_SUFFIX
            name.endsWith(LOG_SUFFIX) -> LOG_SUFFIX
            else -> return null
        }
        val idText = name.substring(PREFIX.length, name.length - suffix.length)
        val id = idText.toLongOrNull() ?: return null
        return ParsedSessionName(id, compressed)
    }

    companion object {
        const val DEFAULT_RETAINED_SESSIONS = 8

        private const val PREFIX = "session-"
        private const val LOG_SUFFIX = ".log"
        private const val GZ_SUFFIX = ".log.gz"
        private const val TMP_SUFFIX = ".tmp"
        private const val BUFFER_SIZE = 64 * 1024
    }
}
