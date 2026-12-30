package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.AppConstants
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SelectedFileMeta(
    val uriString: String,
    val fileName: String,
    val titleSuggestion: String,
    val fileType: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class ImportedFileData(
    val fileName: String,
    val titleSuggestion: String,
    val fileType: String,
    val mimeType: String,
    val bytes: ByteArray
)

object FileTools {
    private const val CHANNEL_ID = "dgc_bca_updates"
    private const val STREAM_BUFFER_BYTES = 64 * 1024

    private val streamHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun sanitizeFileName(raw: String): String {
        val stripped = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "_")
            .replace(Regex("[^a-zA-Z0-9._\\-() ]"), "_")
            .trim()
        return stripped.ifBlank { "document" }.take(140)
    }

    fun inferFileType(fileName: String, mimeType: String?): String? {
        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext in AppConstants.ALLOWED_FILE_TYPES) return ext
        return when (mimeType?.lowercase(Locale.ROOT)) {
            "application/pdf" -> "PDF"
            "image/jpeg", "image/jpg" -> "JPG"
            "image/png" -> "PNG"
            "image/webp" -> "WEBP"
            "application/zip", "application/x-zip-compressed" -> "ZIP"
            "application/msword" -> "DOC"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "DOCX"
            "application/vnd.ms-powerpoint" -> "PPT"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "PPTX"
            else -> null
        }
    }

    fun mimeTypeFor(fileType: String): String = when (fileType.uppercase(Locale.ROOT)) {
        "PDF" -> "application/pdf"
        "JPG", "JPEG" -> "image/jpeg"
        "PNG" -> "image/png"
        "WEBP" -> "image/webp"
        "ZIP" -> "application/zip"
        "DOC" -> "application/msword"
        "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "PPT" -> "application/vnd.ms-powerpoint"
        "PPTX" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> "application/octet-stream"
    }

    fun isSafeHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return true
        return try {
            val uri = Uri.parse(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private val driveFilePathRegex = Regex("""https?://drive\.google\.com/file/d/([a-zA-Z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val driveQueryIdRegex = Regex("""https?://drive\.google\.com/(?:open|uc|file)\?[^#]*\bid=([a-zA-Z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val docsDocRegex = Regex("""https?://docs\.google\.com/document/d/([a-zA-Z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val docsSlidesRegex = Regex("""https?://docs\.google\.com/presentation/d/([a-zA-Z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val docsSheetsRegex = Regex("""https?://docs\.google\.com/spreadsheets/d/([a-zA-Z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val dropboxHostRegex = Regex("""^https?://(?:www\.)?dropbox\.com/""", RegexOption.IGNORE_CASE)
    private val formActionRegex = Regex("""<form[^>]*id=["']download-form["'][^>]*action=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val formActionAltRegex = Regex("""<form[^>]*action=["'](https://drive\.usercontent\.google\.com/download[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val hiddenInputRegex = Regex("""<input[^>]*type=["']hidden["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val attrNameRegex = Regex("""\bname=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val attrValueRegex = Regex("""\bvalue=["']([^"']*)["']""", RegexOption.IGNORE_CASE)

    /**
     * Converts Google Drive, Google Docs/Slides/Sheets, and Dropbox share links into direct HTTPS
     * download URLs so OkHttp can stream the actual binary file into the in-app viewer and downloader.
     */
    fun normalizeDirectDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""

        val driveId = driveFilePathRegex.find(trimmed)?.groupValues?.getOrNull(1)
            ?: driveQueryIdRegex.find(trimmed)?.groupValues?.getOrNull(1)
        if (!driveId.isNullOrBlank()) {
            return "https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t"
        }

        docsDocRegex.find(trimmed)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { id ->
            return "https://docs.google.com/document/d/$id/export?format=pdf"
        }
        docsSlidesRegex.find(trimmed)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { id ->
            return "https://docs.google.com/presentation/d/$id/export/pdf"
        }
        docsSheetsRegex.find(trimmed)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { id ->
            return "https://docs.google.com/spreadsheets/d/$id/export?format=pdf"
        }

        if (dropboxHostRegex.containsMatchIn(trimmed)) {
            val upgraded = if (trimmed.startsWith("http://", ignoreCase = true)) {
                "https://" + trimmed.substring(7)
            } else {
                trimmed
            }
            return when {
                upgraded.contains(Regex("""([?&])dl=0(?=&|#|$)""")) ->
                    upgraded.replace(Regex("""([?&])dl=0(?=&|#|$)"""), "$1dl=1")
                upgraded.contains(Regex("""([?&])dl=1(?=&|#|$)""")) -> upgraded
                upgraded.contains('?') -> "$upgraded&dl=1"
                else -> "$upgraded?dl=1"
            }
        }

        return trimmed
    }

    /**
     * Parses Google Drive's large-file virus-scan HTML warning form (which requires a dynamic `uuid`
     * query parameter) into the real direct-download URL.
     */
    fun extractGoogleDriveConfirmUrl(html: String): String? {
        val action = formActionRegex.find(html)?.groupValues?.getOrNull(1)
            ?: formActionAltRegex.find(html)?.groupValues?.getOrNull(1)
            ?: return null
        val params = LinkedHashMap<String, String>()
        hiddenInputRegex.findAll(html).forEach { match ->
            val tag = match.value
            val name = attrNameRegex.find(tag)?.groupValues?.getOrNull(1) ?: return@forEach
            val value = attrValueRegex.find(tag)?.groupValues?.getOrNull(1) ?: ""
            if (name.isNotBlank()) params[name] = value
        }
        if (params["id"].isNullOrBlank()) return null
        params.putIfAbsent("export", "download")
        params.putIfAbsent("confirm", "t")
        val query = params.entries.joinToString("&") { (k, v) ->
            "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        return if (action.contains('?')) "$action&$query" else "$action?$query"
    }

    /**
     * Verifies a byte prefix begins with a valid `%PDF-` signature (allowing optional UTF-8 BOM
     * or leading whitespace).
     */
    fun isValidPdfHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < 5) return false
        var idx = 0
        // Skip UTF-8 BOM if present
        if (headerBytes.size >= 3 &&
            headerBytes[0] == 0xEF.toByte() &&
            headerBytes[1] == 0xBB.toByte() &&
            headerBytes[2] == 0xBF.toByte()
        ) {
            idx = 3
        }
        while (idx < headerBytes.size && headerBytes[idx].toInt().toChar().isWhitespace()) {
            idx++
        }
        if (headerBytes.size - idx < 5) return false
        return headerBytes[idx] == '%'.code.toByte() &&
            headerBytes[idx + 1] == 'P'.code.toByte() &&
            headerBytes[idx + 2] == 'D'.code.toByte() &&
            headerBytes[idx + 3] == 'F'.code.toByte() &&
            headerBytes[idx + 4] == '-'.code.toByte()
    }

    private fun looksLikeHtmlHeader(headerBytes: ByteArray): Boolean {
        val text = String(headerBytes, 0, minOf(headerBytes.size, 256), Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\n', '\r', '\t')
            .lowercase(Locale.ROOT)
        return text.startsWith("<!doctype html") ||
            text.startsWith("<html") ||
            text.startsWith("<head") ||
            text.startsWith("<script")
    }

    private fun fileStartsWithValidPdf(file: File): Boolean {
        if (!file.exists() || file.length() < 5L) return false
        return try {
            val buf = ByteArray(64)
            val n = FileInputStream(file).use { it.read(buf) }
            n >= 5 && isValidPdfHeader(buf.copyOf(n))
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads only file metadata (name, size, MIME, type) without loading file contents into RAM.
     * Supports files up to 500 MB.
     */
    suspend fun inspectDocumentMeta(
        context: Context,
        uri: Uri,
        maxBytes: Long = AppConstants.MAX_UPLOAD_FILE_BYTES
    ): Result<SelectedFileMeta> =
        withContext(Dispatchers.IO) {
            try {
                val cr = context.contentResolver
                val mime = cr.getType(uri)
                var rawName = "document"
                var reportedSize = -1L

                cr.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            rawName = cursor.getString(nameIdx) ?: rawName
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }

                // Fallback size lookup via AssetFileDescriptor when cursor omits size
                if (reportedSize <= 0L) {
                    reportedSize = try {
                        cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    } catch (_: Exception) {
                        -1L
                    }
                }

                // Final streaming byte-count fallback without retaining bytes in memory
                if (reportedSize <= 0L) {
                    reportedSize = cr.openInputStream(uri)?.use { stream ->
                        val buf = ByteArray(STREAM_BUFFER_BYTES)
                        var total = 0L
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                val limitMb = maxBytes / (1024L * 1024L)
                                return@withContext Result.failure(
                                    IllegalArgumentException("File exceeds the $limitMb MB upload limit.")
                                )
                            }
                        }
                        total
                    } ?: -1L
                }

                val cleanName = sanitizeFileName(rawName)
                val fileType = inferFileType(cleanName, mime)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Unsupported format. Allowed: PDF, JPG, JPEG, PNG, WEBP, ZIP, DOC, DOCX, PPT, PPTX.")
                    )

                ResumableUploadEngine.validateUploadMetadata(cleanName, fileType, reportedSize, maxBytes)
                    .getOrElse { return@withContext Result.failure(it) }

                val title = cleanName.substringBeforeLast('.')
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                    .take(120)
                    .ifBlank { cleanName }

                Result.success(
                    SelectedFileMeta(
                        uriString = uri.toString(),
                        fileName = cleanName,
                        titleSuggestion = title,
                        fileType = fileType,
                        mimeType = mimeTypeFor(fileType),
                        sizeBytes = reportedSize
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Reads small-to-medium files (<= 10 MB) for the free Firestore Base64 chunk fallback when Cloud Storage isn't available.
     */
    suspend fun readSmallBytesForFallback(context: Context, uri: Uri): Result<ImportedFileData> =
        withContext(Dispatchers.IO) {
            try {
                val meta = inspectDocumentMeta(context, uri).getOrElse { return@withContext Result.failure(it) }
                if (meta.sizeBytes > AppConstants.MAX_FIRESTORE_FALLBACK_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Files over 10 MB exceed the free database fallback limit. Use a free Google Drive / Dropbox link instead.")
                    )
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val out = ByteArrayOutputStream(meta.sizeBytes.toInt().coerceAtLeast(1024))
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > AppConstants.MAX_FIRESTORE_FALLBACK_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("Free database fallback limit exceeded (10 MB). Use a Google Drive / Dropbox link instead.")
                            )
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: return@withContext Result.failure(IllegalStateException("Could not open selected file."))

                Result.success(
                    ImportedFileData(
                        fileName = meta.fileName,
                        titleSuggestion = meta.titleSuggestion,
                        fileType = meta.fileType,
                        mimeType = meta.mimeType,
                        bytes = bytes
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun splitBytesToBase64Chunks(bytes: ByteArray): List<String> {
        val chunks = mutableListOf<String>()
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + AppConstants.CHUNK_RAW_BYTES, bytes.size)
            val slice = bytes.copyOfRange(offset, end)
            chunks.add(Base64.encodeToString(slice, Base64.NO_WRAP))
            offset = end
        }
        return chunks
    }

    fun decodeChunksToBytes(base64Chunks: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        for (chunk in base64Chunks) {
            val decoded = Base64.decode(chunk, Base64.DEFAULT)
            out.write(decoded)
        }
        return out.toByteArray()
    }

    /**
     * Streams an HTTPS / Firebase Storage file directly to a disk destination using HTTP Range resume
     * and constant 64 KB buffer memory (safe for 500 MB files).
     */
    suspend fun streamHttpToFile(
        url: String,
        destFile: File,
        authToken: String? = null,
        expectedSizeBytes: Long = 0L,
        isCancelled: () -> Boolean = { false },
        onProgress: (downloaded: Long, total: Long, speedBytesPerSec: Double) -> Unit = { _, _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val initialUrl = normalizeDirectDownloadUrl(url)
        if (!isSafeHttpsUrl(initialUrl)) {
            return@withContext Result.failure(IllegalArgumentException("Only secure HTTPS links are allowed."))
        }
        val expectsPdf = destFile.name.endsWith(".pdf", ignoreCase = true)
        destFile.parentFile?.mkdirs()
        val partFile = File(destFile.parentFile, "${destFile.name}.part")

        try {
            // Heal any stale/corrupt .part file (e.g. HTML error page saved from an earlier attempt)
            if (partFile.exists()) {
                val invalidSize = expectedSizeBytes > 0L && partFile.length() > expectedSizeBytes
                val invalidPdf = expectsPdf && !fileStartsWithValidPdf(partFile)
                val unknownSizeHost = expectedSizeBytes <= 0L
                if (invalidSize || invalidPdf || unknownSizeHost) {
                    partFile.delete()
                }
            }

            var currentUrl = initialUrl
            var followedDriveConfirm = false

            while (true) {
                var existingBytes = if (partFile.exists() && !followedDriveConfirm) partFile.length() else 0L
                val reqBuilder = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) DGC-BCA/1.0")
                if (!authToken.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $authToken")
                }
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                val startNs = System.nanoTime()
                val sessionStartBytes = existingBytes
                var retryUrl: String? = null

                streamHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    if (!resp.isSuccessful && resp.code != 206) {
                        if (resp.code == 416 && (!expectsPdf || fileStartsWithValidPdf(partFile))) {
                            if (destFile.exists()) destFile.delete()
                            partFile.renameTo(destFile)
                            return@withContext Result.success(destFile)
                        }
                        partFile.delete()
                        return@withContext Result.failure(IOException("Download failed (HTTP ${resp.code})."))
                    }

                    val contentType = resp.header("Content-Type").orEmpty()
                    val isHtmlContentType = contentType.contains("text/html", ignoreCase = true) ||
                        contentType.contains("application/xhtml", ignoreCase = true)

                    if (isHtmlContentType && !resumedHeaderHint(resp.code, existingBytes)) {
                        val htmlPreview = resp.body?.string()?.take(200_000).orEmpty()
                        val confirmUrl = if (!followedDriveConfirm) extractGoogleDriveConfirmUrl(htmlPreview) else null
                        if (!confirmUrl.isNullOrBlank() && isSafeHttpsUrl(confirmUrl)) {
                            followedDriveConfirm = true
                            partFile.delete()
                            retryUrl = confirmUrl
                            return@use
                        }
                        partFile.delete()
                        destFile.delete()
                        val isDriveOrAccounts = finalUrl.contains("google.com", ignoreCase = true) ||
                            currentUrl.contains("drive.usercontent.google.com", ignoreCase = true)
                        val message = when {
                            finalUrl.contains("accounts.google.com", ignoreCase = true) ||
                                htmlPreview.contains("You need access", ignoreCase = true) ||
                                htmlPreview.contains("Sign in", ignoreCase = true) ->
                                "This Google Drive file is restricted. In Google Drive, set General access to 'Anyone with the link' (Viewer) and try again."
                            isDriveOrAccounts ->
                                "Google Drive returned a webpage instead of the file. Make sure sharing is set to 'Anyone with the link' and that you copied the file link (not a folder link)."
                            else ->
                                "This link returned a webpage (HTML) instead of a downloadable file. Please paste a direct file link."
                        }
                        return@withContext Result.failure(IOException(message))
                    }

                    val body = resp.body ?: run {
                        partFile.delete()
                        return@withContext Result.failure(IOException("Empty download response."))
                    }
                    val resumed = resp.code == 206 && existingBytes > 0L
                    val totalBytes = when {
                        resumed && expectedSizeBytes > 0L -> expectedSizeBytes
                        resumed -> existingBytes + body.contentLength().coerceAtLeast(0L)
                        body.contentLength() > 0L -> body.contentLength()
                        else -> expectedSizeBytes
                    }
                    if (!resumed) {
                        existingBytes = 0L
                    }

                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, resumed), STREAM_BUFFER_BYTES).use { out ->
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            var current = existingBytes
                            var checkedFirstChunk = resumed
                            var lastReportNs = 0L
                            while (true) {
                                if (isCancelled()) {
                                    return@withContext Result.failure(IllegalStateException("Download cancelled."))
                                }
                                val read = input.read(buffer)
                                if (read <= 0) break
                                if (!checkedFirstChunk) {
                                    checkedFirstChunk = true
                                    val prefix = buffer.copyOf(minOf(read, 512))
                                    if (looksLikeHtmlHeader(prefix)) {
                                        val restHtml = String(prefix, Charsets.UTF_8)
                                        val extra = if (!followedDriveConfirm) {
                                            val extraBuf = ByteArray(minOf(65536, 200_000))
                                            val n = input.read(extraBuf)
                                            if (n > 0) String(extraBuf, 0, n, Charsets.UTF_8) else ""
                                        } else ""
                                        val confirmUrl = if (!followedDriveConfirm) {
                                            extractGoogleDriveConfirmUrl(restHtml + extra)
                                        } else null
                                        out.close()
                                        partFile.delete()
                                        if (!confirmUrl.isNullOrBlank() && isSafeHttpsUrl(confirmUrl)) {
                                            followedDriveConfirm = true
                                            retryUrl = confirmUrl
                                            break
                                        }
                                        destFile.delete()
                                        return@withContext Result.failure(
                                            IOException("The link returned a webpage instead of a PDF. Make sure Google Drive sharing is set to 'Anyone with the link'.")
                                        )
                                    }
                                    if (expectsPdf && !isValidPdfHeader(prefix)) {
                                        out.close()
                                        partFile.delete()
                                        destFile.delete()
                                        return@withContext Result.failure(
                                            IOException("The downloaded file is not a valid PDF (missing PDF header). Verify the link points directly to a PDF file.")
                                        )
                                    }
                                }
                                out.write(buffer, 0, read)
                                current += read
                                val now = System.nanoTime()
                                if (now - lastReportNs > 150_000_000L || (totalBytes > 0L && current >= totalBytes)) {
                                    val elapsedSec = ((now - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                                    val speed = (current - sessionStartBytes).coerceAtLeast(0L) / elapsedSec
                                    onProgress(current, totalBytes, speed)
                                    lastReportNs = now
                                }
                            }
                            if (retryUrl == null) out.flush()
                        }
                    }
                }

                val nextUrl = retryUrl
                if (nextUrl != null) {
                    currentUrl = nextUrl
                    continue
                }
                break
            }

            if (expectsPdf && !fileStartsWithValidPdf(partFile)) {
                partFile.delete()
                destFile.delete()
                return@withContext Result.failure(
                    IOException("Downloaded file is not a valid PDF or is incomplete. Check that the Google Drive file is shared as 'Anyone with the link'.")
                )
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            Result.success(destFile)
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    private fun resumedHeaderHint(code: Int, existingBytes: Long): Boolean =
        code == 206 && existingBytes > 0L

    suspend fun saveTempFileToDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val safeName = sanitizeFileName(fileName)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DGC BCA")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create download entry."))
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, STREAM_BUFFER_BYTES)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("Saved to Downloads/DGC BCA/$safeName")
            } else {
                val dir = File(context.filesDir, "downloads").apply { mkdirs() }
                val target = File(dir, safeName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(target).use { out ->
                        input.copyTo(out, STREAM_BUFFER_BYTES)
                    }
                }
                Result.success("Saved inside app storage: $safeName")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveFileToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        val temp = writeTempDocFile(context, "dl_${System.nanoTime()}_$fileName", bytes)
        try {
            saveTempFileToDownloads(context, temp, fileName, mimeType)
        } finally {
            temp.delete()
        }
    }

    /**
     * Streams file entries from disk straight into a MediaStore Downloads ZIP without loading the archive into RAM.
     */
    suspend fun saveZipFilesToDownloads(
        context: Context,
        zipName: String,
        entries: List<Pair<String, File>>
    ): Result<String> = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No downloadable files found in selection."))
        }
        val safeZip = sanitizeFileName(if (zipName.endsWith(".zip", true)) zipName else "$zipName.zip")
        try {
            val usedNames = mutableSetOf<String>()
            val tempZip = File(context.cacheDir, "docs/zip_${System.nanoTime()}_$safeZip").apply {
                parentFile?.mkdirs()
            }
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip), STREAM_BUFFER_BYTES)).use { zos ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    for ((rawEntryName, file) in entries) {
                        if (!file.exists()) continue
                        val base = sanitizeFileName(rawEntryName)
                        var unique = base
                        var suffix = 1
                        while (!usedNames.add(unique)) {
                            val stem = base.substringBeforeLast('.', base)
                            val ext = base.substringAfterLast('.', "")
                            unique = if (ext.isNotEmpty() && base.contains('.')) "${stem}_${suffix}.$ext" else "${stem}_$suffix"
                            suffix++
                        }
                        zos.putNextEntry(ZipEntry(unique))
                        FileInputStream(file).use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zos.write(buffer, 0, read)
                            }
                        }
                        zos.closeEntry()
                    }
                }
                saveTempFileToDownloads(context, tempZip, safeZip, "application/zip")
            } finally {
                tempZip.delete()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun writeTempDocFile(
        context: Context,
        fileName: String,
        bytes: ByteArray
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "docs").apply { mkdirs() }
        val file = File(dir, sanitizeFileName(fileName))
        file.writeBytes(bytes)
        file
    }

    fun getTempDocFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, "docs").apply { mkdirs() }
        return File(dir, sanitizeFileName(fileName))
    }

    fun openExternally(context: Context, file: File, mimeType: String): Result<Unit> {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open document with"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openSafeWebUrl(context: Context, url: String): Boolean {
        if (!isSafeHttpsUrl(url) || url.isBlank()) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun composeEmailSummary(context: Context, subject: String, body: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:${AppConstants.ADMIN_EMAIL}")
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun showLocalNotification(context: Context, id: Int, title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureNotificationChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked at runtime
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "External"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.getDefault(), "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.getDefault(), "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatTimestamp(timestamp: Timestamp?, pattern: String = "dd MMM yyyy, hh:mm a"): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
    }

    fun todayDateLabel(): String =
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())

    fun getDeviceInfo(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val androidVer = Build.VERSION.RELEASE
        return "$manufacturer $model (Android $androidVer)".take(150)
    }
}
