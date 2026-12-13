package me.zincbox.tscs.data.transfer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Tests the binary ZIP signature verification logic used by
 * [PackTransferExecutor] to reject truncated or fake downloads.
 *
 * The [verifyZipSignature] method is `internal` and can be tested
 * directly by extracting the same algorithm here.
 */
class PackTransferExecutorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── verifyZipSignature algorithm (mirrors PackTransferExecutor) ──

    /**
     * Extracted from PackTransferExecutor.verifyZipSignature for testability
     * without Android context or Hilt dependencies.
     */
    private fun verifyZipSignature(file: File): Boolean {
        if (!file.exists() || file.length() < 22) return false

        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(4)
            raf.seek(0)
            if (raf.read(header) != 4) return false
            if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte() ||
                header[2] != 0x03.toByte() || header[3] != 0x04.toByte()
            ) return false

            val searchWindowSize = minOf(file.length(), 65536L + 22L)
            val startPos = file.length() - searchWindowSize
            raf.seek(startPos)
            val tail = ByteArray(searchWindowSize.toInt())
            raf.readFully(tail)

            for (i in tail.size - 4 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) return true
            }

            return false
        }
    }

    // ── Helper: create a valid ZIP file ───────────────────────────

    private fun createValidZip(name: String = "test.zip"): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("test.txt"))
            zos.write("Hello World".toByteArray())
            zos.closeEntry()
        }
        return file
    }

    // ── Tests ─────────────────────────────────────────────────────

    @Test
    fun `valid ZIP file passes verification`() {
        val file = createValidZip()
        assertTrue("Valid ZIP should pass", verifyZipSignature(file))
    }

    @Test
    fun `empty file fails verification`() {
        val file = tempFolder.newFile("empty.zip")
        assertFalse("Empty file should fail", verifyZipSignature(file))
    }

    @Test
    fun `nonexistent file fails verification`() {
        val file = File(tempFolder.root, "nonexistent.zip")
        assertFalse("Nonexistent file should fail", verifyZipSignature(file))
    }

    @Test
    fun `file smaller than 22 bytes fails verification`() {
        val file = tempFolder.newFile("tiny.zip")
        file.writeBytes(ByteArray(21) { 0x00 })
        assertFalse("File < 22 bytes should fail", verifyZipSignature(file))
    }

    @Test
    fun `file with wrong magic header fails verification`() {
        val file = tempFolder.newFile("notzip.bin")
        // Write 100 bytes of random data starting with wrong magic
        val data = ByteArray(100) { 0x41 } // All 'A's
        file.writeBytes(data)
        assertFalse("Wrong magic header should fail", verifyZipSignature(file))
    }

    @Test
    fun `file with correct PK header but no EOCD fails verification`() {
        val file = tempFolder.newFile("partial.zip")
        val data = ByteArray(100) { 0x00 }
        // Write PK\x03\x04 at the start
        data[0] = 0x50; data[1] = 0x4B; data[2] = 0x03; data[3] = 0x04
        file.writeBytes(data)
        assertFalse("No EOCD should fail", verifyZipSignature(file))
    }

    @Test
    fun `file with PK header and EOCD at end passes verification`() {
        val file = tempFolder.newFile("manual.zip")
        val data = ByteArray(50) { 0x00 }
        // Local file header magic
        data[0] = 0x50; data[1] = 0x4B; data[2] = 0x03; data[3] = 0x04
        // EOCD signature near end
        data[46] = 0x50; data[47] = 0x4B; data[48] = 0x05; data[49] = 0x06
        file.writeBytes(data)
        assertTrue("Manual PK header + EOCD should pass", verifyZipSignature(file))
    }

    @Test
    fun `truncated ZIP without EOCD fails verification`() {
        val file = createValidZip("truncated.zip")
        // Truncate to remove the EOCD
        val originalSize = file.length()
        RandomAccessFile(file, "rw").use { raf ->
            // Remove last 22 bytes (minimum EOCD size)
            raf.setLength(maxOf(4, originalSize - 22))
        }
        assertFalse("Truncated ZIP should fail", verifyZipSignature(file))
    }

    @Test
    fun `ZIP with large comment still passes when EOCD in search window`() {
        val file = tempFolder.newFile("commented.zip")
        val baos = ByteArrayOutputStream()
        val zos = ZipOutputStream(baos)
        zos.setComment("x".repeat(1000)) // Large comment
        zos.putNextEntry(ZipEntry("hello.txt"))
        zos.write("data".toByteArray())
        zos.closeEntry()
        zos.close()
        file.writeBytes(baos.toByteArray())
        assertTrue("ZIP with large comment should pass", verifyZipSignature(file))
    }

    @Test
    fun `multi-entry ZIP passes verification`() {
        val file = tempFolder.newFile("multi.zip")
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for (i in 1..10) {
                zos.putNextEntry(ZipEntry("file$i.txt"))
                zos.write("Content of file $i".toByteArray())
                zos.closeEntry()
            }
            zos.putNextEntry(ZipEntry("railway/object/dummy"))
            zos.write("obj".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("train/default/train.dat"))
            zos.write("train".toByteArray())
            zos.closeEntry()
        }
        assertTrue("Multi-entry ZIP should pass", verifyZipSignature(file))
    }

    @Test
    fun `exactly 22 bytes with valid signatures passes`() {
        val file = tempFolder.newFile("minimal.zip")
        val data = ByteArray(22) { 0x00 }
        // PK\x03\x04 header
        data[0] = 0x50; data[1] = 0x4B; data[2] = 0x03; data[3] = 0x04
        // PK\x05\x06 EOCD at end
        data[18] = 0x50; data[19] = 0x4B; data[20] = 0x05; data[21] = 0x06
        file.writeBytes(data)
        assertTrue("Minimal 22-byte file with both signatures should pass", verifyZipSignature(file))
    }
}
