package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.log.AppLog
import java.io.File
import java.util.Locale

/**
 * Encodes / decodes the zero-width-character BCS filename convention.
 *
 * Algorithm (ported verbatim from legacy PackLocalManager):
 * - Each ASCII character is converted to its octal code-point string,
 *   re-interpreted as a decimal integer, formatted with "%02d", then each
 *   decimal digit 0-7 is mapped to a zero-width Unicode character.
 * - Characters with code < 64 produce exactly 2 code-units (round-trips
 *   through [decodeInvisibleString]); characters >= 64 produce 3 code-units
 *   and are used only in prefix constants (never decoded).
 */
object FilenameCodec {

    private val log = AppLog.logger<FilenameCodec>()

    const val BCS_DELIMITER: Char = '\u202C'

    val BCS_MAGIC_CHAR: CharArray = charArrayOf(
        '\u200B', // 0
        '\u200C', // 1
        '\u2060', // 2
        '\uFEFF', // 3
        '\u202A', // 4
        '\u202B', // 5
        '\u200D', // 6
        '\u202D', // 7
    )

    /** Semantic prefixes without the optional leading dot used for hiding files. */
    val BCS_PREFIX: String = encodeInvisibleString("bcs")
    val BCS_CHANGETRAIN_PREFIX: String = encodeInvisibleString("bct")

    // ── Encode / Decode ────────────────────────────────────────────────

    /**
     * Encodes [src] into zero-width characters using the legacy BCS algorithm.
     * Each character produces 2 code-units (ASCII < 64) or 3 code-units (>= 64).
     */
    fun encodeInvisibleString(src: String): String {
        val sb = StringBuilder()
        for (c in src) {
            var str = String.format(Locale.ROOT, "%02d", Integer.parseInt(c.code.toString(8)))
            for (i in BCS_MAGIC_CHAR.indices) {
                str = str.replace((0x30 + i).toChar(), BCS_MAGIC_CHAR[i])
            }
            sb.append(str)
        }
        return sb.toString()
    }

    /**
     * Decodes zero-width characters back to ASCII, taking 2 code-units per character.
     * Only valid for characters whose encoded form is exactly 2 code-units
     * (digits 0-9, dot, space, and other ASCII < 64).
     */
    fun decodeInvisibleString(src: String): String {
        val chars = CharArray(src.length / 2)
        var i = 0
        while (i < src.length) {
            var str = src.substring(i, i + 2)
            for (j in BCS_MAGIC_CHAR.indices) {
                str = str.replace(BCS_MAGIC_CHAR[j], (0x30 + j).toChar())
            }
            chars[i / 2] = Integer.parseInt(str, 8).toChar()
            i += 2
        }
        return String(chars)
    }

    // ── Filename generation ────────────────────────────────────────────

    /**
     * Generates a standard BCS download-pack filename:
     * `.{enc("bcs")}\u202C{enc(version)}\u202C{packId}\u202C.zip`
     */
    fun encodeBcsPack(packId: String, version: String, hidden: Boolean): String {
        require(isValidPackId(packId)) { "Invalid packId for filename" }
        require(isValidVersionForFile(version)) { "Invalid version for filename" }
        return (if (hidden) "." else "") + BCS_PREFIX + BCS_DELIMITER +
            encodeInvisibleString(version) + BCS_DELIMITER +
            packId + BCS_DELIMITER + ".zip"
    }

    /** Non-blank single path segment without separators, NUL, or dot segments. */
    fun isSafePathSegment(value: String): Boolean =
        value.isNotBlank() &&
            value != "." &&
            value != ".." &&
            '/' !in value &&
            '\\' !in value &&
            '\u0000' !in value

    fun isValidPackId(packId: String): Boolean = isSafePathSegment(packId)

    fun isValidVersionForFile(version: String): Boolean =
        isSafePathSegment(version) && runCatching { Version(version) }.isSuccess

    /**
     * Generates a train-switch pack filename:
     * `.{enc("bct")}\u202C{routeId}\u202C  ({train1}, {train2})\u202C.zip`
     *
     * Note: [routeId] is stored as plain text (not zero-width encoded).
     * Two leading spaces precede the opening parenthesis.
     */
    fun encodeBctPack(routeId: String, trains: Collection<String>, hidden: Boolean): String =
        (if (hidden) "." else "") + BCS_CHANGETRAIN_PREFIX + BCS_DELIMITER +
            routeId + BCS_DELIMITER +
            "  (" + trains.joinToString(", ") + ")" +
            BCS_DELIMITER + ".zip"

    // ── Filename parsing ───────────────────────────────────────────────

    /**
     * Parses a local .zip file into one of three categories.
     * File metadata (size, lastModified) is read from the [File] object.
     */
    fun parse(file: File, platform: GamePlatform): ParsedLocalFile {
        val originalName = file.name
        // The dot is a deployment visibility prefix, not part of the encoded payload.
        // Accept both spellings so scanning and pre-install cleanup never miss an alias.
        val name = originalName.removePrefix(".")
        val nameNoExt = stripExtension(name)
        val nameLower = name.lowercase()
        val size = file.length()
        val lastMod = file.lastModified()

        if (nameLower.startsWith(BCS_PREFIX)) {
            val parts = nameNoExt.split(BCS_DELIMITER)
            if (parts.size <= 3) {
                log.warn(
                    "Invalid BCS filename (expected more than 3 segments, got {}): {}",
                    parts.size, originalName,
                )
            } else {
                val packId = parts[2]
                val versionStr = try {
                    decodeInvisibleString(parts[1])
                } catch (e: Exception) {
                    log.warn("Invalid BCS filename (version decode failed): {}", originalName, e)
                    null
                }
                if (versionStr != null) {
                    val version = try {
                        Version(versionStr)
                    } catch (_: Exception) {
                        log.warn("Invalid BCS filename (bad version '{}'): {}", versionStr, originalName)
                        null
                    }
                    if (version != null) {
                        return ParsedLocalFile.ManagedBcs(
                            file = file, platform = platform,
                            packId = packId, version = version,
                            sizeBytes = size, lastModifiedMillis = lastMod
                        )
                    }
                }
            }
        }

        if (nameLower.startsWith(BCS_CHANGETRAIN_PREFIX)) {
            val parts = nameNoExt.split(BCS_DELIMITER)
            if (parts.size <= 3) {
                log.warn(
                    "Invalid BCT filename (expected more than 3 segments, got {}): {}",
                    parts.size, originalName,
                )
            } else {
                val parentPackId = parts[1]
                val trainSummary = parts[2]
                    .trim().removePrefix("(").removeSuffix(")")
                return ParsedLocalFile.SwitchedRoute(
                    file = file, platform = platform,
                    parentPackId = parentPackId, trainSummary = trainSummary,
                    sizeBytes = size, lastModifiedMillis = lastMod
                )
            }
        }

        return ParsedLocalFile.UnmanagedExternal(
            file = file, platform = platform,
            displayName = originalName, sizeBytes = size, lastModifiedMillis = lastMod
        )
    }

    /**
     * Strips the visible characters and BCS meta-characters from an encoded
     * filename, leaving only the human-readable portion (e.g. the packId segment).
     */
    fun trimEncryptedName(src: String): String {
        if (src.isEmpty()) return src
        val noLeadingDot = if (src[0] == '.') src.substring(1) else src
        return stripBcsInvisibleChars(noLeadingDot)
    }

    /**
     * Derives the pack ID for an unmanaged plain `.zip` file, matching legacy BCSC:
     * the file name with its final extension removed, with all BCS invisible
     * Unicode characters (zero-width magic chars and delimiter) stripped.
     * Falls back to the stripped full file name when the extension-stripped part is empty.
     */
    fun unmanagedPackId(fileName: String): String {
        val base = stripBcsInvisibleChars(stripExtension(fileName))
        if (base.isNotEmpty()) return base
        return stripBcsInvisibleChars(fileName).ifEmpty { fileName }
    }

    /**
     * Imported ZIPs are user-visible, unmanaged files. If a supplied display name carries
     * the zero-width BCS/BCT envelope (hidden or not), strip that envelope and the leading
     * hide-dot so the imported file gets a normal, readable name.
     */
    fun sanitizeImportedFileName(fileName: String): String {
        val logicalName = fileName.removePrefix(".")
        if (logicalName.startsWith(BCS_PREFIX) ||
            logicalName.startsWith(BCS_CHANGETRAIN_PREFIX)
        ) {
            val stem = trimEncryptedName(unmanagedPackId(fileName))
                .trim()
                .trimStart('.')
            return (stem.ifEmpty { "import" }) + ".zip"
        }
        // Reject provider-supplied names that have no visible basename, e.g. "", ".", "..",
        // a trailing slash or whitespace. ".zip" would otherwise become a hidden import.
        val visibleStem = stripExtension(fileName).trim().trim('.')
        return if (visibleStem.isEmpty()) "import.zip" else fileName
    }

    private fun stripBcsInvisibleChars(src: String): String =
        src.filterNot { it in BCS_MAGIC_CHAR || it == BCS_DELIMITER }

    private fun stripExtension(name: String): String {
        val pos = name.lastIndexOf('.')
        return if (pos == -1) name else name.substring(0, pos)
    }
}

/** Result of parsing a local .zip filename. */
sealed class ParsedLocalFile {
    data class ManagedBcs(
        val file: File,
        val platform: GamePlatform,
        val packId: String,
        val version: Version,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    ) : ParsedLocalFile()

    data class SwitchedRoute(
        val file: File,
        val platform: GamePlatform,
        val parentPackId: String,
        val trainSummary: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    ) : ParsedLocalFile()

    data class UnmanagedExternal(
        val file: File,
        val platform: GamePlatform,
        val displayName: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    ) : ParsedLocalFile()
}
