package com.example

import com.example.data.AppConstants
import com.example.util.FileTools
import com.example.util.ResumableUploadEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeFileUploadTest {

    private val mb = 1024L * 1024L

    @Test
    fun validateUploadMetadata_accepts5_25_100_250_500MB() {
        val sizes = listOf(5L * mb, 25L * mb, 100L * mb, 250L * mb, 500L * mb)
        for (size in sizes) {
            val result = ResumableUploadEngine.validateUploadMetadata("notes_${size}.pdf", "PDF", size)
            assertTrue("Expected $size bytes to be valid, got ${result.exceptionOrNull()}", result.isSuccess)
        }
    }

    @Test
    fun validateUploadMetadata_rejectsOver500MBAndEmptyAndTraversal() {
        val over500 = ResumableUploadEngine.validateUploadMetadata("huge.pdf", "PDF", 500L * mb + 1L)
        assertFalse(over500.isSuccess)

        val empty = ResumableUploadEngine.validateUploadMetadata("empty.pdf", "PDF", 0L)
        assertFalse(empty.isSuccess)

        val traversal = ResumableUploadEngine.validateUploadMetadata("../secret.pdf", "PDF", 10L * mb)
        assertFalse(traversal.isSuccess)

        val badExt = ResumableUploadEngine.validateUploadMetadata("script.apk", "APK", 10L * mb)
        assertFalse(badExt.isSuccess)
    }

    @Test
    fun validateUploadMetadata_acceptsAllRequiredDocumentFormats() {
        val formats = listOf("PDF", "JPG", "JPEG", "PNG", "WEBP", "ZIP", "DOC", "DOCX", "PPT", "PPTX")
        for (fmt in formats) {
            assertTrue("Format $fmt should be allowed", fmt in AppConstants.ALLOWED_FILE_TYPES)
            val res = ResumableUploadEngine.validateUploadMetadata("sample.${fmt.lowercase()}", fmt, 12L * mb)
            assertTrue("Metadata validation failed for $fmt", res.isSuccess)
        }
        assertEquals("application/msword", FileTools.mimeTypeFor("DOC"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            FileTools.mimeTypeFor("DOCX")
        )
        assertEquals("application/vnd.ms-powerpoint", FileTools.mimeTypeFor("PPT"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            FileTools.mimeTypeFor("PPTX")
        )
    }

    @Test
    fun resumableChunkRangeMath_andResumeOffsetParsing() {
        val total = 10L * mb // 10,485,760 bytes
        val chunk = 4 * 1024 * 1024 // 4,194,304 bytes

        val firstRange = ResumableUploadEngine.computeRangeHeader(0L, chunk, total)
        assertEquals("bytes 0-4194303/10485760", firstRange)
        assertEquals(4_194_304L, ResumableUploadEngine.parseRangeEndOffset("bytes=0-4194303"))

        val secondRange = ResumableUploadEngine.computeRangeHeader(4_194_304L, chunk, total)
        assertEquals("bytes 4194304-8388607/10485760", secondRange)
        assertEquals(8_388_608L, ResumableUploadEngine.parseRangeEndOffset("bytes=0-8388607"))

        val finalChunkSize = (total - 8_388_608L).toInt()
        val finalRange = ResumableUploadEngine.computeRangeHeader(8_388_608L, finalChunkSize, total)
        assertEquals("bytes 8388608-10485759/10485760", finalRange)

        assertEquals(0L, ResumableUploadEngine.parseRangeEndOffset(null))
        assertEquals(0L, ResumableUploadEngine.parseRangeEndOffset(""))
    }

    @Test
    fun progressSpeedAndEtaFormatting() {
        assertEquals(50, ResumableUploadEngine.calculateProgressPercent(250L * mb, 500L * mb))
        assertEquals(100, ResumableUploadEngine.calculateProgressPercent(500L * mb, 500L * mb))
        assertEquals(0, ResumableUploadEngine.calculateProgressPercent(0L, 0L))

        assertEquals(20L, ResumableUploadEngine.estimateEtaSeconds(100L * mb, 5.0 * mb))
        assertEquals(0L, ResumableUploadEngine.estimateEtaSeconds(0L, 5.0 * mb))
        assertEquals(-1L, ResumableUploadEngine.estimateEtaSeconds(50L * mb, 0.0))

        assertEquals("2.50 MB/s", ResumableUploadEngine.formatSpeed(2.5 * mb))
        assertEquals("512 KB/s", ResumableUploadEngine.formatSpeed(512.0 * 1024.0))
        assertEquals("1m 15s left", ResumableUploadEngine.formatEta(75L))
        assertEquals("1h 05m left", ResumableUploadEngine.formatEta(3900L))
        assertEquals("Done", ResumableUploadEngine.formatEta(0L))
    }

    @Test
    fun storagePathAndDownloadUrlEncoding() {
        val path = ResumableUploadEngine.buildStorageObjectPath(
            semester = 3,
            category = "Previous Year Question Papers",
            fileName = "DBMS 2025 Paper.pdf",
            uniqueId = "upl_abc123"
        )
        assertTrue(path.startsWith("materials/sem_3/previous_year_question_papers/upl_abc123_"))
        assertTrue(path.endsWith("DBMS_2025_Paper.pdf"))

        val url = ResumableUploadEngine.buildDownloadUrl(
            bucket = AppConstants.FIREBASE_STORAGE_BUCKET,
            storagePath = path
        )
        assertTrue(url.startsWith("https://firebasestorage.googleapis.com/v0/b/${AppConstants.FIREBASE_STORAGE_BUCKET}/o/"))
        assertTrue(url.endsWith("?alt=media"))
        assertFalse(url.contains(" "))
    }

    @Test
    fun normalizeDirectDownloadUrl_convertsGoogleDriveAndDropboxLinks() {
        val driveView = "https://drive.google.com/file/d/1AbC_dEf-12345/view?usp=sharing"
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbC_dEf-12345&export=download&confirm=t",
            FileTools.normalizeDirectDownloadUrl(driveView)
        )

        val driveOpen = "https://drive.google.com/open?id=9ZyX_wVu876"
        assertEquals(
            "https://drive.usercontent.google.com/download?id=9ZyX_wVu876&export=download&confirm=t",
            FileTools.normalizeDirectDownloadUrl(driveOpen)
        )

        val dropboxDl0 = "https://www.dropbox.com/s/abcd1234/notes.pdf?dl=0"
        assertEquals(
            "https://www.dropbox.com/s/abcd1234/notes.pdf?dl=1",
            FileTools.normalizeDirectDownloadUrl(dropboxDl0)
        )

        val dropboxNoParam = "https://www.dropbox.com/scl/fi/xyz/paper.pdf?rlkey=foo"
        assertEquals(
            "https://www.dropbox.com/scl/fi/xyz/paper.pdf?rlkey=foo&dl=1",
            FileTools.normalizeDirectDownloadUrl(dropboxNoParam)
        )

        val directHttps = "https://example.com/bca/sem2_paper.pdf"
        assertEquals(directHttps, FileTools.normalizeDirectDownloadUrl(directHttps))
    }

    @Test
    fun fallbackChunkLimit_fitsInsideFirestoreRule() {
        val maxBytes = AppConstants.MAX_FIRESTORE_FALLBACK_BYTES
        val chunkRaw = AppConstants.CHUNK_RAW_BYTES.toLong()
        val chunkCount = (maxBytes + chunkRaw - 1L) / chunkRaw
        assertEquals(10L * mb, maxBytes)
        assertTrue("Expected chunkCount ($chunkCount) <= 30", chunkCount <= 30L)
    }

    @Test
    fun normalizeDirectDownloadUrl_convertsGoogleDocsAndSlidesToPdf() {
        val docUrl = "https://docs.google.com/document/d/1DocId_ABC/edit?usp=sharing"
        assertEquals(
            "https://docs.google.com/document/d/1DocId_ABC/export?format=pdf",
            FileTools.normalizeDirectDownloadUrl(docUrl)
        )
        val slideUrl = "https://docs.google.com/presentation/d/1SlideId_XYZ/edit"
        assertEquals(
            "https://docs.google.com/presentation/d/1SlideId_XYZ/export/pdf",
            FileTools.normalizeDirectDownloadUrl(slideUrl)
        )
    }

    @Test
    fun extractGoogleDriveConfirmUrl_parsesVirusScanWarningForm() {
        val html = """
            <html><body>
            <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
              <input type="hidden" name="id" value="1AbC_123">
              <input type="hidden" name="export" value="download">
              <input type="hidden" name="confirm" value="t">
              <input type="hidden" name="uuid" value="9999-aaaa-bbbb">
            </form>
            </body></html>
        """.trimIndent()
        val extracted = FileTools.extractGoogleDriveConfirmUrl(html)
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbC_123&export=download&confirm=t&uuid=9999-aaaa-bbbb",
            extracted
        )
    }

    @Test
    fun isValidPdfHeader_acceptsRealPdfAndRejectsHtml() {
        assertTrue(FileTools.isValidPdfHeader("%PDF-1.7\n".toByteArray()))
        assertTrue(FileTools.isValidPdfHeader(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "%PDF-1.4".toByteArray()))
        assertFalse(FileTools.isValidPdfHeader("<!DOCTYPE html><html>".toByteArray()))
        assertFalse(FileTools.isValidPdfHeader("<html><body>Sign in</body></html>".toByteArray()))
        assertFalse(FileTools.isValidPdfHeader(byteArrayOf()))
    }
}
