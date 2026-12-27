package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.log.AppLog
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipException
import java.util.zip.ZipFile

private val log = AppLog.logger("ZipFileOpener")

private fun optionalCharset(name: String): Charset? =
    if (Charset.isSupported(name)) Charset.forName(name) else null

private val legacyZipNameCharsets = listOfNotNull(
    optionalCharset("GB18030"),
    optionalCharset("Big5"),
    optionalCharset("Shift_JIS"),
    StandardCharsets.ISO_8859_1,
)
private val zipNameCharsets = listOf(StandardCharsets.UTF_8) + legacyZipNameCharsets

/**
 * Opens a ZIP file whose entries may carry non-UTF-8 names.
 *
 * Entries without the UTF-8 general-purpose flag are normally decoded with
 * UTF-8 by the callers. Older tools (e.g. Windows archive generators) may
 * instead write GBK, Big5 or Shift_JIS names, which makes
 * `ZipFile(file, UTF_8)` reject the whole archive. Retry with legacy encodings
 * in order; structural entry names in Hmmsim packs are ASCII, so opening the
 * archive does not depend on decoding auxiliary entries such as ReadMe files.
 * Note that the first legacy decoder that accepts the bytes wins; a permissive
 * encoding such as GB18030 can decode another encoding's bytes as mojibake.
 *
 * Entry decoding is forced before returning, so charset failures surface here
 * instead of partway through enumeration by the caller.
 */
internal fun openZipFile(file: File): ZipFile {
    var failure: Exception? = null
    for ((index, charset) in zipNameCharsets.withIndex()) {
        val zip = try {
            ZipFile(file, charset)
        } catch (e: ZipException) {
            failure = e
            continue
        } catch (e: IllegalArgumentException) {
            failure = e
            continue
        }

        try {
            zip.entries().toList()
        } catch (e: ZipException) {
            zip.close()
            failure = e
            continue
        } catch (e: IllegalArgumentException) {
            zip.close()
            failure = e
            continue
        }

        if (index > 0) {
            log.info("Opened {} with fallback entry-name charset {}", file.name, charset.name())
        }
        return zip
    }
    throw failure ?: ZipException("Cannot decode ZIP entry names: ${file.name}")
}
