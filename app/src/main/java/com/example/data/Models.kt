package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object AppConstants {
    const val ADMIN_EMAIL = "yashumundadiya@gmail.com"
    const val CURRENT_APP_VERSION = "1.0.0"
    const val MAX_UPLOAD_FILE_BYTES = 500L * 1024L * 1024L // 500 MB via Firebase Cloud Storage resumable upload
    const val MAX_QUERY_ATTACHMENT_BYTES = 25L * 1024L * 1024L // 25 MB limit for student query attachments
    const val QUERY_COOLDOWN_MS = 30_000L // Client-side anti-spam cooldown (30s)
    const val MAX_QUERIES_PER_DAY = 5 // Client-side anti-spam daily cap per student
    const val MAX_FIRESTORE_FALLBACK_BYTES = 10L * 1024L * 1024L // 10 MB free Firestore chunk fallback (fits 30 x 350 KB rule)
    const val MAX_IN_APP_IMAGE_DECODE_BYTES = 25L * 1024L * 1024L // Guard BitmapFactory against OOM on huge images
    const val RESUMABLE_CHUNK_BYTES = 4 * 1024 * 1024 // 4 MB (multiple of 256 KB required by resumable upload API)
    const val CHUNK_RAW_BYTES = 350 * 1024 // ~466 KB base64 string (safely < 600 KB rule & 1 MB doc limit)
    const val FIREBASE_PROJECT_ID = "gen-lang-client-0186472030"
    const val FIREBASE_STORAGE_BUCKET = "gen-lang-client-0186472030.firebasestorage.app"
    const val FIREBASE_STORAGE_CONSOLE_URL = "https://console.firebase.google.com/project/gen-lang-client-0186472030/storage"
    const val FIREBASE_STORAGE_DEPLOY_CMD = "firebase deploy --only storage --project gen-lang-client-0186472030"

    val SEMESTERS = listOf(1, 2, 3, 4, 5, 6)

    val DEFAULT_CATEGORIES = listOf(
        "Previous Year Question Papers",
        "Sample Question Papers",
        "Subject Syllabus",
        "Study Materials",
        "Practical Files",
        "Assignments"
    )

    val NOTIFICATION_CATEGORIES = listOf(
        "General Announcements",
        "Study Material Updates",
        "Examination Updates",
        "Syllabus Updates",
        "Important Notices",
        "Maintenance Updates",
        "Application Updates",
        "Student Query Replies"
    )

    val QUERY_CATEGORIES = listOf(
        "Academic Question",
        "Missing PDF",
        "Incorrect Document",
        "Syllabus Update Request",
        "Technical Issue",
        "Download Help",
        "General Inquiry"
    )

    val ALLOWED_FILE_TYPES = setOf("PDF", "JPG", "JPEG", "PNG", "WEBP", "ZIP", "DOC", "DOCX", "PPT", "PPTX")

    val ACADEMIC_YEARS = listOf("2026-27", "2025-26", "2024-25", "2023-24", "2022-23", "2021-22", "2020-21")
}

enum class AccountStatus {
    ACTIVE, BLOCKED, SUSPENDED;
    companion object {
        fun safeValueOf(raw: String?): AccountStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

enum class UserRole {
    STUDENT, ADMIN;
    companion object {
        fun safeValueOf(raw: String?): UserRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STUDENT
    }
}

enum class MaterialFileType {
    PDF, JPG, JPEG, PNG, WEBP, ZIP, DOC, DOCX, PPT, PPTX;
    val isImage: Boolean get() = this == JPG || this == JPEG || this == PNG || this == WEBP
    val isPdf: Boolean get() = this == PDF
    val isOfficeDoc: Boolean get() = this == DOC || this == DOCX || this == PPT || this == PPTX
    companion object {
        fun safeValueOf(raw: String?): MaterialFileType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PDF
    }
}

enum class StorageMode {
    FIREBASE_STORAGE, FIRESTORE_CHUNKS, EXTERNAL_URL;
    companion object {
        fun safeValueOf(raw: String?): StorageMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EXTERNAL_URL
    }
}

enum class UploadStatus {
    QUEUED, UPLOADING, PAUSED, COMPLETED, FAILED, CANCELLED
}

enum class NotificationType(val categoryLabel: String) {
    CONTENT("Study Material Updates"),
    SYLLABUS("Syllabus Updates"),
    UPDATE("Application Updates"),
    ANNOUNCEMENT("General Announcements"),
    EXAM("Examination Updates"),
    IMPORTANT("Important Notices"),
    MAINTENANCE("Maintenance Updates"),
    QUERY_REPLY("Student Query Replies");

    companion object {
        fun safeValueOf(raw: String?): NotificationType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ANNOUNCEMENT

        fun fromCategoryLabel(label: String): NotificationType =
            entries.firstOrNull { it.categoryLabel.equals(label.trim(), ignoreCase = true) } ?: ANNOUNCEMENT
    }
}

enum class QueryStatus(val displayLabel: String) {
    NEW("NEW"),
    IN_PROGRESS("IN PROGRESS"),
    REPLIED("REPLIED"),
    RESOLVED("RESOLVED");

    companion object {
        fun safeValueOf(raw: String?): QueryStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEW
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val role: String = "STUDENT",
    val accountStatus: String = "ACTIVE",
    val statusReason: String = "",
    val downloadCount: Long = 0L,
    val appVersion: String = AppConstants.CURRENT_APP_VERSION,
    val deviceModel: String = "",
    @ServerTimestamp val lastLoginAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyMaterial(
    @DocumentId val id: String = "",
    val title: String = "",
    val fileName: String = "",
    val description: String = "",
    val fileType: String = "PDF",
    val mimeType: String = "application/pdf",
    val semester: Long = 1L,
    val subject: String = "",
    val category: String = "",
    val academicYear: String = "",
    val folderId: String = "",
    val fileSizeBytes: Long = 0L,
    val storageMode: String = "FIREBASE_STORAGE",
    val storagePath: String = "",
    val chunkCount: Long = 0L,
    val externalUrl: String = "",
    val published: Boolean = true,
    val downloadCount: Long = 0L,
    val uploadedBy: String = "",
    val uploadDateLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyFolder(
    @DocumentId val id: String = "",
    val name: String = "",
    val semester: Long = 1L,
    val category: String = "",
    val subject: String = "",
    val description: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyCategory(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val title: String = "",
    val message: String = "",
    val semester: Long = 0L,
    val category: String = "General Announcements",
    val materialId: String = "",
    val type: String = "CONTENT",
    val targetType: String = "ALL", // ALL, SEMESTERS, USER
    val targetSemesters: List<Long> = emptyList(),
    val targetUserId: String = "",
    val targetUserEmail: String = "",
    val queryId: String = "",
    val isImportant: Boolean = false,
    val published: Boolean = true,
    val scheduledAt: Timestamp? = null,
    val publishedBy: String = "Yashu",
    val attachmentName: String = "",
    val attachmentUrl: String = "",
    val attachmentStoragePath: String = "",
    val attachmentFileType: String = "",
    val attachmentMimeType: String = "",
    val attachmentSizeBytes: Long = 0L,
    val readCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val hasAttachment: Boolean
        get() = attachmentName.isNotBlank() && (attachmentUrl.isNotBlank() || attachmentStoragePath.isNotBlank())
}

data class AttachmentInfo(
    val name: String = "",
    val url: String = "",
    val storagePath: String = "",
    val fileType: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class StudentQuery(
    @DocumentId val id: String = "",
    val queryCode: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val semester: Long = 1L,
    val category: String = "Academic Question",
    val subject: String = "",
    val message: String = "",
    val status: String = "NEW",
    val attachmentName: String = "",
    val attachmentUrl: String = "",
    val attachmentStoragePath: String = "",
    val attachmentFileType: String = "",
    val attachmentMimeType: String = "",
    val attachmentSizeBytes: Long = 0L,
    val replyCount: Long = 0L,
    val lastReplyText: String = "",
    val lastReplyBy: String = "",
    val lastReplyAt: Timestamp? = null,
    val hasUnreadStudentReply: Boolean = false,
    val hasUnreadAdminMessage: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val hasAttachment: Boolean
        get() = attachmentName.isNotBlank() && (attachmentUrl.isNotBlank() || attachmentStoragePath.isNotBlank())
}

@Keep
@IgnoreExtraProperties
data class QueryMessage(
    @DocumentId val id: String = "",
    val queryId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderEmail: String = "",
    val senderRole: String = "STUDENT",
    val body: String = "",
    val attachmentName: String = "",
    val attachmentUrl: String = "",
    val attachmentStoragePath: String = "",
    val attachmentFileType: String = "",
    val attachmentMimeType: String = "",
    val attachmentSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val hasAttachment: Boolean
        get() = attachmentName.isNotBlank() && (attachmentUrl.isNotBlank() || attachmentStoragePath.isNotBlank())
}

@Keep
@IgnoreExtraProperties
data class LoginLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val loginStatus: String = "SUCCESS",
    val deviceInfo: String = "",
    val appVersion: String = AppConstants.CURRENT_APP_VERSION,
    @ServerTimestamp val loginAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockingAudit(
    @DocumentId val id: String = "",
    val targetUserId: String = "",
    val targetEmail: String = "",
    val targetName: String = "",
    val action: String = "BLOCK",
    val reason: String = "",
    val previousStatus: String = "ACTIVE",
    val newStatus: String = "BLOCKED",
    val adminEmail: String = AppConstants.ADMIN_EMAIL,
    @ServerTimestamp val performedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppConfig(
    @DocumentId val id: String = "global",
    val latestVersion: String = AppConstants.CURRENT_APP_VERSION,
    val minSupportedVersion: String = AppConstants.CURRENT_APP_VERSION,
    val releaseDateLabel: String = "",
    val updateTitle: String = "NEW UPDATE AVAILABLE",
    val updateDescription: String = "We've improved your experience and added new features.",
    val releaseNotes: String = "",
    val mandatoryUpdate: Boolean = false,
    val updateUrl: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "We're currently improving your learning experience. DGC BCA will be back shortly. Thank you for your patience.",
    val maintenanceEta: String = "",
    val adMobEnabled: Boolean = false,
    val adSenseEnabled: Boolean = false,
    val updatedBy: String = AppConstants.ADMIN_EMAIL,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UploadHistoryEntry(
    @DocumentId val id: String = "",
    val fileName: String = "",
    val title: String = "",
    val fileType: String = "PDF",
    val fileSizeBytes: Long = 0L,
    val bytesUploaded: Long = 0L,
    val semester: Long = 1L,
    val subject: String = "",
    val category: String = "",
    val status: String = "COMPLETED",
    val storageMode: String = "FIREBASE_STORAGE",
    val errorMessage: String = "",
    val uploadedBy: String = AppConstants.ADMIN_EMAIL,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class UploadTaskProgress(
    val id: String,
    val fileName: String,
    val title: String,
    val fileType: String,
    val mimeType: String,
    val semester: Int,
    val subject: String,
    val category: String,
    val academicYear: String,
    val folderId: String,
    val description: String,
    val published: Boolean,
    val uriString: String,
    val uploadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Long = -1L,
    val status: UploadStatus = UploadStatus.QUEUED,
    val errorMessage: String? = null,
    val isStorageUnavailable: Boolean = false,
    val storagePath: String = "",
    val isReplacementForId: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (uploadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)

    val remainingBytes: Long
        get() = (totalBytes - uploadedBytes).coerceAtLeast(0L)
}

data class DownloadTaskProgress(
    val materialId: String,
    val fileName: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val status: String = "DOWNLOADING",
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

@Keep
@IgnoreExtraProperties
data class UpdateHistoryEntry(
    @DocumentId val id: String = "",
    val versionNumber: String = AppConstants.CURRENT_APP_VERSION,
    val minSupportedVersion: String = AppConstants.CURRENT_APP_VERSION,
    val releaseDateLabel: String = "",
    val description: String = "",
    val releaseNotes: String = "",
    val mandatory: Boolean = false,
    val updateUrl: String = "",
    val publishedBy: String = AppConstants.ADMIN_EMAIL,
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

/**
 * Compares semantic version strings (e.g., "1.0.0" vs "1.1.0").
 * Returns negative if v1 < v2, zero if equal, positive if v1 > v2.
 */
fun compareVersions(v1: String, v2: String): Int {
    val p1 = v1.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val p2 = v2.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(p1.size, p2.size)
    for (i in 0 until maxLen) {
        val a = p1.getOrElse(i) { 0 }
        val b = p2.getOrElse(i) { 0 }
        if (a != b) return a.compareTo(b)
    }
    return 0
}
