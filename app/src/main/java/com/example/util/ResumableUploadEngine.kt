package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.AppConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface ResumableUploadResult {
    data class Completed(
        val storagePath: String,
        val bytesUploaded: Long,
        val downloadUrl: String
    ) : ResumableUploadResult

    data class Paused(
        val storagePath: String,
        val bytesUploaded: Long
    ) : ResumableUploadResult

    data class Cancelled(
        val storagePath: String,
        val bytesUploaded: Long
    ) : ResumableUploadResult

    data class Failed(
        val storagePath: String,
        val bytesUploaded: Long,
        val message: String,
        val isStorageUnavailable: Boolean = false
    ) : ResumableUploadResult
}

data class UploadProgressSnapshot(
    val uploadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Double,
    val etaSeconds: Long
)

object ResumableUploadEngine {
    private const val PREFS_NAME = "dgc_resumable_uploads"
    private const val MAX_CHUNK_RETRIES = 3

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // --- Pure, Unit-Testable Helpers ---

    fun validateUploadMetadata(
        fileName: String,
        fileType: String,
        sizeBytes: Long,
        maxBytes: Long = AppConstants.MAX_UPLOAD_FILE_BYTES
    ): Result<Unit> {
        val cleanName = fileName.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("File name is required."))
        }
        if (cleanName.contains("..")) {
            return Result.failure(IllegalArgumentException("Invalid characters in file name."))
        }
        val normalizedType = fileType.trim().uppercase(Locale.ROOT)
        if (normalizedType !in AppConstants.ALLOWED_FILE_TYPES) {
            return Result.failure(
                IllegalArgumentException(
                    "Unsupported format ($normalizedType). Allowed: ${AppConstants.ALLOWED_FILE_TYPES.joinToString(", ")}."
                )
            )
        }
        if (sizeBytes <= 0L) {
            return Result.failure(IllegalArgumentException("Selected file is empty."))
        }
        if (sizeBytes > maxBytes) {
            val limitLabel = "${maxBytes / (1024L * 1024L)} MB"
            return Result.failure(
                IllegalArgumentException(
                    "File exceeds the $limitLabel upload limit (${formatMegabytes(sizeBytes)})."
                )
            )
        }
        return Result.success(Unit)
    }

    fun computeRangeHeader(start: Long, chunkLength: Int, totalSize: Long): String {
        val safeStart = start.coerceAtLeast(0L)
        val end = (safeStart + chunkLength - 1L).coerceAtMost((totalSize - 1L).coerceAtLeast(0L))
        return "bytes $safeStart-$end/$totalSize"
    }

    fun parseRangeEndOffset(rangeHeader: String?): Long {
        if (rangeHeader.isNullOrBlank()) return 0L
        // Expected format: "bytes=0-4194303" or "0-4194303"
        val rangePart = rangeHeader.substringAfter('=').trim()
        val endStr = rangePart.substringAfter('-', "").trim()
        val end = endStr.toLongOrNull() ?: return 0L
        return if (end >= 0L) end + 1L else 0L
    }

    fun calculateProgressPercent(uploaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((uploaded.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    fun estimateEtaSeconds(remainingBytes: Long, bytesPerSec: Double): Long {
        if (remainingBytes <= 0L) return 0L
        if (bytesPerSec <= 1.0) return -1L
        return kotlin.math.ceil(remainingBytes / bytesPerSec).toLong().coerceAtLeast(0L)
    }

    fun formatMegabytes(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024.0)
        }
    }

    fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0) return "Calculating..."
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return if (mbPerSec >= 1.0) {
            String.format(Locale.US, "%.2f MB/s", mbPerSec)
        } else {
            String.format(Locale.US, "%.0f KB/s", (bytesPerSec / 1024.0).coerceAtLeast(1.0))
        }
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds < 0L) return "Estimating..."
        if (etaSeconds == 0L) return "Done"
        val hrs = etaSeconds / 3600L
        val mins = (etaSeconds % 3600L) / 60L
        val secs = etaSeconds % 60L
        return when {
            hrs > 0L -> String.format(Locale.US, "%dh %02dm left", hrs, mins)
            mins > 0L -> String.format(Locale.US, "%dm %02ds left", mins, secs)
            else -> "${secs}s left"
        }
    }

    fun buildStorageObjectPath(
        semester: Int,
        category: String,
        fileName: String,
        uniqueId: String
    ): String {
        val safeCat = category.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "general" }
            .take(40)
        val safeName = FileTools.sanitizeFileName(fileName).replace(' ', '_')
        val safeId = uniqueId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)
        return "materials/sem_${semester.coerceIn(1, 6)}/$safeCat/${safeId}_$safeName"
    }

    fun buildEncodedObjectName(storagePath: String): String =
        URLEncoder.encode(storagePath, "UTF-8").replace("+", "%20")

    fun buildDownloadUrl(
        bucket: String = AppConstants.FIREBASE_STORAGE_BUCKET,
        storagePath: String
    ): String {
        val encoded = buildEncodedObjectName(storagePath)
        return "https://firebasestorage.googleapis.com/v0/b/$bucket/o/$encoded?alt=media"
    }

    // --- Session Persistence ---

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun saveSession(context: Context, taskId: String, sessionUrl: String, storagePath: String) {
        prefs(context).edit()
            .putString("url_$taskId", sessionUrl)
            .putString("path_$taskId", storagePath)
            .apply()
    }

    private fun loadSession(context: Context, taskId: String): Pair<String, String>? {
        val p = prefs(context)
        val url = p.getString("url_$taskId", null) ?: return null
        val path = p.getString("path_$taskId", null) ?: return null
        return url to path
    }

    fun clearSession(context: Context, taskId: String) {
        prefs(context).edit()
            .remove("url_$taskId")
            .remove("path_$taskId")
            .apply()
    }

    // --- Firebase Storage REST Resumable API ---

    private fun startResumableSession(
        bucket: String,
        storagePath: String,
        mimeType: String,
        totalSize: Long,
        idToken: String
    ): Result<String> {
        val encodedName = buildEncodedObjectName(storagePath)
        val url = "https://firebasestorage.googleapis.com/v0/b/$bucket/o?uploadType=resumable&name=$encodedName"
        val metadataJson = """{"name":"${escapeJson(storagePath)}","contentType":"${escapeJson(mimeType)}"}"""
        val req = Request.Builder()
            .url(url)
            .post(metadataJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .header("Authorization", "Bearer $idToken")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", totalSize.toString())
            .build()

        return client.newCall(req).execute().use { resp ->
            val sessionUrl = resp.header("X-Goog-Upload-URL") ?: resp.header("Location")
            when {
                resp.isSuccessful && !sessionUrl.isNullOrBlank() -> Result.success(sessionUrl)
                resp.code == 404 -> Result.failure(
                    StorageUnavailableException(
                        "Firebase Storage requires the Blaze plan (billing account) and is not enabled yet. Use a free option below — no upgrade needed."
                    )
                )
                resp.code == 403 -> Result.failure(
                    StorageUnavailableException(
                        "Cloud Storage denied access (HTTP 403). Deploy storage.rules if on Blaze, or use a free option below."
                    )
                )
                resp.code == 401 -> Result.failure(
                    IOException("Authentication expired (HTTP 401). Please retry or sign in again.")
                )
                else -> Result.failure(
                    IOException("Could not start resumable upload (HTTP ${resp.code}).")
                )
            }
        }
    }

    /**
     * Returns byte offset already received by Cloud Storage, or -1L if the upload is already finalized.
     */
    private fun queryUploadedOffset(sessionUrl: String, totalSize: Long, idToken: String): Long {
        val req = Request.Builder()
            .url(sessionUrl)
            .put(ByteArray(0).toRequestBody(null, 0, 0))
            .header("Authorization", "Bearer $idToken")
            .header("Content-Range", "bytes */$totalSize")
            .header("X-Goog-Upload-Command", "query")
            .build()
        return client.newCall(req).execute().use { resp ->
            when {
                resp.code in 200..201 -> -1L
                resp.code == 308 -> parseRangeEndOffset(resp.header("Range"))
                resp.code == 404 || resp.code == 410 -> throw SessionExpiredException("Upload session expired.")
                else -> 0L
            }
        }
    }

    suspend fun uploadFromUriResumable(
        context: Context,
        taskId: String,
        uri: Uri,
        fileName: String,
        fileType: String,
        mimeType: String,
        totalSize: Long,
        semester: Int,
        category: String,
        idTokenProvider: suspend () -> String,
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        onProgress: (UploadProgressSnapshot) -> Unit,
        customStoragePath: String? = null,
        maxBytes: Long = AppConstants.MAX_UPLOAD_FILE_BYTES
    ): ResumableUploadResult = withContext(Dispatchers.IO) {
        validateUploadMetadata(fileName, fileType, totalSize, maxBytes).getOrElse { err ->
            return@withContext ResumableUploadResult.Failed(
                storagePath = "",
                bytesUploaded = 0L,
                message = err.message ?: "Invalid file."
            )
        }

        val bucket = AppConstants.FIREBASE_STORAGE_BUCKET
        var uploadedBytes = 0L
        var sessionUrl: String
        var storagePath: String

        try {
            var token = idTokenProvider()
            val saved = loadSession(context, taskId)
            if (saved != null) {
                sessionUrl = saved.first
                storagePath = saved.second
                val remoteOffset = try {
                    queryUploadedOffset(sessionUrl, totalSize, token)
                } catch (_: SessionExpiredException) {
                    clearSession(context, taskId)
                    storagePath = customStoragePath?.takeIf { it.isNotBlank() }
                        ?: buildStorageObjectPath(semester, category, fileName, taskId)
                    val restarted = startResumableSession(bucket, storagePath, mimeType, totalSize, token)
                        .getOrElse { e ->
                            return@withContext ResumableUploadResult.Failed(
                                storagePath = storagePath,
                                bytesUploaded = 0L,
                                message = e.message ?: "Failed to restart upload session.",
                                isStorageUnavailable = e is StorageUnavailableException
                            )
                        }
                    saveSession(context, taskId, restarted, storagePath)
                    sessionUrl = restarted
                    0L
                }
                if (remoteOffset == -1L) {
                    clearSession(context, taskId)
                    return@withContext ResumableUploadResult.Completed(
                        storagePath = storagePath,
                        bytesUploaded = totalSize,
                        downloadUrl = buildDownloadUrl(bucket, storagePath)
                    )
                }
                uploadedBytes = remoteOffset.coerceIn(0L, totalSize)
            } else {
                storagePath = customStoragePath?.takeIf { it.isNotBlank() }
                    ?: buildStorageObjectPath(semester, category, fileName, taskId)
                val started = startResumableSession(bucket, storagePath, mimeType, totalSize, token)
                    .getOrElse { e ->
                        return@withContext ResumableUploadResult.Failed(
                            storagePath = storagePath,
                            bytesUploaded = 0L,
                            message = e.message ?: "Failed to start resumable upload.",
                            isStorageUnavailable = e is StorageUnavailableException
                        )
                    }
                sessionUrl = started
                saveSession(context, taskId, sessionUrl, storagePath)
            }

            onProgress(
                UploadProgressSnapshot(
                    uploadedBytes = uploadedBytes,
                    totalBytes = totalSize,
                    speedBytesPerSec = 0.0,
                    etaSeconds = -1L
                )
            )

            val chunkBuffer = ByteArray(AppConstants.RESUMABLE_CHUNK_BYTES)
            val startTimeNs = System.nanoTime()
            val startBytes = uploadedBytes

            context.contentResolver.openInputStream(uri)?.use { stream ->
                skipFully(stream, uploadedBytes)

                while (uploadedBytes < totalSize) {
                    if (isCancelled()) {
                        clearSession(context, taskId)
                        return@withContext ResumableUploadResult.Cancelled(storagePath, uploadedBytes)
                    }
                    if (isPaused()) {
                        return@withContext ResumableUploadResult.Paused(storagePath, uploadedBytes)
                    }

                    val targetRead = minOf(chunkBuffer.size.toLong(), totalSize - uploadedBytes).toInt()
                    val readBytes = readChunkFully(stream, chunkBuffer, targetRead)
                    if (readBytes <= 0) {
                        break
                    }

                    val rangeHeader = computeRangeHeader(uploadedBytes, readBytes, totalSize)
                    val isFinalChunk = (uploadedBytes + readBytes) >= totalSize
                    var chunkSuccess = false
                    var lastError: String? = null

                    for (attempt in 1..MAX_CHUNK_RETRIES) {
                        if (isCancelled()) {
                            clearSession(context, taskId)
                            return@withContext ResumableUploadResult.Cancelled(storagePath, uploadedBytes)
                        }
                        if (isPaused()) {
                            return@withContext ResumableUploadResult.Paused(storagePath, uploadedBytes)
                        }

                        try {
                            token = idTokenProvider()
                            val body = chunkBuffer.toRequestBody(
                                mimeType.toMediaType(),
                                offset = 0,
                                byteCount = readBytes
                            )
                            val req = Request.Builder()
                                .url(sessionUrl)
                                .put(body)
                                .header("Authorization", "Bearer $token")
                                .header("Content-Range", rangeHeader)
                                .build()

                            client.newCall(req).execute().use { resp ->
                                when {
                                    resp.code in 200..201 -> {
                                        uploadedBytes = totalSize
                                        chunkSuccess = true
                                    }
                                    resp.code == 308 -> {
                                        val serverOffset = parseRangeEndOffset(resp.header("Range"))
                                        uploadedBytes = if (serverOffset > uploadedBytes) {
                                            serverOffset
                                        } else {
                                            uploadedBytes + readBytes
                                        }
                                        chunkSuccess = true
                                    }
                                    resp.code in 500..599 || resp.code == 429 -> {
                                        lastError = "Server busy (HTTP ${resp.code}). Retrying..."
                                    }
                                    resp.code == 401 -> {
                                        lastError = "Session token expired (HTTP 401)."
                                    }
                                    resp.code == 403 -> {
                                        return@withContext ResumableUploadResult.Failed(
                                            storagePath = storagePath,
                                            bytesUploaded = uploadedBytes,
                                            message = "Permission denied by storage.rules (HTTP 403).",
                                            isStorageUnavailable = true
                                        )
                                    }
                                    resp.code == 404 || resp.code == 410 -> {
                                        clearSession(context, taskId)
                                        return@withContext ResumableUploadResult.Failed(
                                            storagePath = storagePath,
                                            bytesUploaded = 0L,
                                            message = "Upload session expired. Tap Retry to start a fresh session."
                                        )
                                    }
                                    else -> {
                                        lastError = "Upload failed (HTTP ${resp.code})."
                                    }
                                }
                            }
                            if (chunkSuccess) break
                        } catch (io: IOException) {
                            lastError = io.message ?: "Network interrupted."
                        }

                        if (attempt < MAX_CHUNK_RETRIES) {
                            delay(800L * attempt)
                        }
                    }

                    if (!chunkSuccess) {
                        return@withContext ResumableUploadResult.Failed(
                            storagePath = storagePath,
                            bytesUploaded = uploadedBytes,
                            message = lastError ?: "Network error during upload. Tap Resume/Retry to continue."
                        )
                    }

                    val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                    val transferred = (uploadedBytes - startBytes).coerceAtLeast(0L)
                    val speed = transferred / elapsedSec
                    val eta = estimateEtaSeconds((totalSize - uploadedBytes).coerceAtLeast(0L), speed)
                    onProgress(
                        UploadProgressSnapshot(
                            uploadedBytes = uploadedBytes,
                            totalBytes = totalSize,
                            speedBytesPerSec = speed,
                            etaSeconds = eta
                        )
                    )

                    if (isFinalChunk && uploadedBytes >= totalSize) break
                }
            } ?: return@withContext ResumableUploadResult.Failed(
                storagePath = storagePath,
                bytesUploaded = uploadedBytes,
                message = "Could not open selected file from device."
            )

            clearSession(context, taskId)
            ResumableUploadResult.Completed(
                storagePath = storagePath,
                bytesUploaded = totalSize,
                downloadUrl = buildDownloadUrl(bucket, storagePath)
            )
        } catch (e: Exception) {
            ResumableUploadResult.Failed(
                storagePath = "",
                bytesUploaded = uploadedBytes,
                message = e.message ?: "Unexpected upload error."
            )
        }
    }

    suspend fun deleteStorageObject(
        storagePath: String,
        idToken: String,
        bucket: String = AppConstants.FIREBASE_STORAGE_BUCKET
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (storagePath.isBlank()) return@withContext Result.success(Unit)
        try {
            val encoded = buildEncodedObjectName(storagePath)
            val req = Request.Builder()
                .url("https://firebasestorage.googleapis.com/v0/b/$bucket/o/$encoded")
                .delete()
                .header("Authorization", "Bearer $idToken")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 404) Result.success(Unit)
                else Result.failure(IOException("Failed to remove storage file (HTTP ${resp.code})."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readChunkFully(stream: InputStream, buffer: ByteArray, targetBytes: Int): Int {
        var total = 0
        while (total < targetBytes) {
            val read = stream.read(buffer, total, targetBytes - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discard = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"")

    private class StorageUnavailableException(message: String) : IOException(message)
    private class SessionExpiredException(message: String) : IOException(message)
}
