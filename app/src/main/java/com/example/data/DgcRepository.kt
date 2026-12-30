package com.example.data

import android.content.Context
import com.example.R
import com.example.util.FileTools
import com.example.util.ResumableUploadEngine
import com.google.firebase.Firebase
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class DgcRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun requireAdminUser(): FirebaseUser {
        val user = auth.currentUser
            ?: throw IllegalStateException("Authentication required.")
        check(user.email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified) {
            "Administrator privileges required."
        }
        return user
    }

    suspend fun getFreshIdToken(forceRefresh: Boolean = false): String {
        val user = auth.currentUser ?: throw IllegalStateException("Authentication required.")
        return user.getIdToken(forceRefresh).await().token
            ?: throw IllegalStateException("Could not obtain Firebase auth token.")
    }

    // --- USER PROFILE & LOGIN ---

    suspend fun syncUserOnSignIn(user: FirebaseUser): Result<UserProfile> {
        val docPath = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            val isAdmin = user.email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
            val deviceInfo = FileTools.getDeviceInfo()
            val safeName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')
                ?: "Student").take(120)
            val safeEmail = (user.email ?: "").take(160)
            val safePhoto = (user.photoUrl?.toString() ?: "").take(600)

            val profile = if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to user.uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "photoUrl" to safePhoto,
                    "role" to if (isAdmin) "ADMIN" else "STUDENT",
                    "accountStatus" to "ACTIVE",
                    "statusReason" to "",
                    "downloadCount" to 0L,
                    "appVersion" to AppConstants.CURRENT_APP_VERSION,
                    "deviceModel" to deviceInfo,
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                UserProfile(
                    id = user.uid,
                    userId = user.uid,
                    displayName = safeName,
                    email = safeEmail,
                    photoUrl = safePhoto,
                    role = if (isAdmin) "ADMIN" else "STUDENT",
                    accountStatus = "ACTIVE",
                    downloadCount = 0L,
                    appVersion = AppConstants.CURRENT_APP_VERSION,
                    deviceModel = deviceInfo
                )
            } else {
                val existingProfile = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(id = user.uid, userId = user.uid, email = safeEmail, displayName = safeName)

                val status = AccountStatus.safeValueOf(existingProfile.accountStatus)
                if (status == AccountStatus.ACTIVE || isAdmin) {
                    val updates = mutableMapOf<String, Any>(
                        "displayName" to safeName,
                        "photoUrl" to safePhoto,
                        "appVersion" to AppConstants.CURRENT_APP_VERSION,
                        "deviceModel" to deviceInfo,
                        "lastLoginAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (isAdmin && existingProfile.role != "ADMIN") {
                        updates["role"] = "ADMIN"
                    }
                    docRef.update(updates).await()
                }
                existingProfile
            }

            // Record login activity log
            val statusEnum = AccountStatus.safeValueOf(profile.accountStatus)
            val loginStatus = when {
                isAdmin -> "SUCCESS"
                statusEnum == AccountStatus.BLOCKED -> "BLOCKED_ATTEMPT"
                statusEnum == AccountStatus.SUSPENDED -> "SUSPENDED_ATTEMPT"
                else -> "SUCCESS"
            }
            recordLoginLog(
                userId = user.uid,
                userName = safeName,
                userEmail = safeEmail,
                loginStatus = loginStatus,
                deviceInfo = deviceInfo
            )

            // Bootstrap defaults automatically when verified admin signs in first time
            if (isAdmin) {
                ensureInitialAdminDefaults()
            }

            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun recordLoginLog(
        userId: String,
        userName: String,
        userEmail: String,
        loginStatus: String,
        deviceInfo: String
    ) {
        try {
            val docRef = db.collection("loginLogs").document()
            val payload = mapOf(
                "userId" to userId,
                "userName" to userName.take(120),
                "userEmail" to userEmail.take(160),
                "loginStatus" to loginStatus,
                "deviceInfo" to deviceInfo.take(160),
                "appVersion" to AppConstants.CURRENT_APP_VERSION,
                "loginAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "loginLogs")
        }
    }

    private suspend fun ensureInitialAdminDefaults() {
        try {
            val catSnap = db.collection("categories").get().await()
            if (catSnap.isEmpty) {
                AppConstants.DEFAULT_CATEGORIES.forEachIndexed { index, name ->
                    val ref = db.collection("categories").document("default_cat_${index + 1}")
                    ref.set(
                        mapOf(
                            "name" to name,
                            "description" to "Official DGC BCA $name collection",
                            "sortOrder" to index.toLong(),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            val cfgRef = db.collection("appConfig").document("global")
            val cfgSnap = cfgRef.get().await()
            if (!cfgSnap.exists()) {
                cfgRef.set(
                    mapOf(
                        "latestVersion" to AppConstants.CURRENT_APP_VERSION,
                        "minSupportedVersion" to AppConstants.CURRENT_APP_VERSION,
                        "releaseDateLabel" to FileTools.todayDateLabel(),
                        "updateTitle" to "NEW UPDATE AVAILABLE",
                        "updateDescription" to "We've improved your experience and added new features.",
                        "releaseNotes" to "Initial release of DGC BCA Digital Library.",
                        "mandatoryUpdate" to false,
                        "updateUrl" to "",
                        "maintenanceMode" to false,
                        "maintenanceMessage" to "We're currently improving your learning experience. DGC BCA will be back shortly. Thank you for your patience.",
                        "maintenanceEta" to "",
                        "adMobEnabled" to false,
                        "adSenseEnabled" to false,
                        "updatedBy" to AppConstants.ADMIN_EMAIL,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "categories/appConfig")
        }
    }

    // --- REALTIME OBSERVERS ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snap ->
                snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeAppConfig(): Flow<AppConfig> =
        db.collection("appConfig").document("global")
            .snapshots()
            .map { snap ->
                snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: AppConfig()
            }

    fun observeCategories(): Flow<List<StudyCategory>> =
        db.collection("categories")
            .snapshots()
            .map { snap ->
                snap.toObjects(StudyCategory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sortOrder }
            }

    fun observeFolders(): Flow<List<StudyFolder>> =
        db.collection("folders")
            .snapshots()
            .map { snap ->
                snap.toObjects(StudyFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareBy({ it.semester }, { it.category }, { it.name.lowercase() }))
            }

    fun observePublishedMaterials(): Flow<List<StudyMaterial>> =
        db.collection("materials")
            .whereEqualTo("published", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(StudyMaterial::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllMaterialsAdmin(): Flow<List<StudyMaterial>> =
        db.collection("materials")
            .snapshots()
            .map { snap ->
                snap.toObjects(StudyMaterial::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeNotifications(): Flow<List<AppNotification>> =
        db.collection("notifications")
            .snapshots()
            .map { snap ->
                snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observePersonalNotifications(userId: String): Flow<List<AppNotification>> =
        db.collection("users").document(userId).collection("personalNotifications")
            .snapshots()
            .map { snap ->
                snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeReadNotificationIds(userId: String): Flow<Set<String>> =
        db.collection("users").document(userId).collection("readNotifications")
            .snapshots()
            .map { snap -> snap.documents.map { it.id }.toSet() }

    fun observeStudentQueriesForUser(userId: String): Flow<List<StudentQuery>> =
        db.collection("studentQueries")
            .whereEqualTo("studentUid", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(StudentQuery::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllQueriesAdmin(): Flow<List<StudentQuery>> =
        db.collection("studentQueries")
            .snapshots()
            .map { snap ->
                snap.toObjects(StudentQuery::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeQueryMessages(queryId: String): Flow<List<QueryMessage>> =
        db.collection("studentQueries").document(queryId).collection("messages")
            .snapshots()
            .map { snap ->
                snap.toObjects(QueryMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllUsersAdmin(): Flow<List<UserProfile>> =
        db.collection("users")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastLoginAt ?: it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeLoginLogsAdmin(): Flow<List<LoginLog>> =
        db.collection("loginLogs")
            .snapshots()
            .map { snap ->
                snap.toObjects(LoginLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.loginAt ?: Timestamp(0, 0) }
            }

    fun observeBlockingHistoryAdmin(): Flow<List<BlockingAudit>> =
        db.collection("blockingHistory")
            .snapshots()
            .map { snap ->
                snap.toObjects(BlockingAudit::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.performedAt ?: Timestamp(0, 0) }
            }

    fun observeUpdateHistoryAdmin(): Flow<List<UpdateHistoryEntry>> =
        db.collection("updateHistory")
            .snapshots()
            .map { snap ->
                snap.toObjects(UpdateHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeUploadHistoryAdmin(): Flow<List<UploadHistoryEntry>> =
        db.collection("uploadHistory")
            .snapshots()
            .map { snap ->
                snap.toObjects(UploadHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    // --- STUDENT ACTIONS ---

    suspend fun markNotificationRead(userId: String, notifId: String): Result<Unit> {
        val path = "users/$userId/readNotifications/$notifId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Account mismatch." }
            db.collection("users").document(uid)
                .collection("readNotifications").document(notifId)
                .set(
                    mapOf(
                        "notifId" to notifId,
                        "readAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(userId: String, notifIds: List<String>): Result<Unit> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Account mismatch." }
            val batch = db.batch()
            notifIds.forEach { notifId ->
                val ref = db.collection("users").document(uid)
                    .collection("readNotifications").document(notifId)
                batch.set(
                    ref,
                    mapOf(
                        "notifId" to notifId,
                        "readAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId/readNotifications")
            Result.failure(e)
        }
    }

    suspend fun incrementBroadcastReadCount(notifId: String) {
        try {
            db.collection("notifications").document(notifId)
                .update("readCount", FieldValue.increment(1)).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-fatal analytics metric (e.g. if notification was already deleted or is personal)
        }
    }

    suspend fun fetchAttachmentToTempFile(
        context: Context,
        attachment: AttachmentInfo,
        isCancelled: () -> Boolean = { false },
        onProgress: (downloaded: Long, total: Long, speedBytesPerSec: Double) -> Unit = { _, _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val url = attachment.url.takeIf { it.startsWith("https://") }
                ?: if (attachment.storagePath.isNotBlank()) {
                    ResumableUploadEngine.buildDownloadUrl(storagePath = attachment.storagePath)
                } else ""
            if (url.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Attachment link is unavailable."))
            }
            val token = if (attachment.storagePath.isNotBlank()) {
                auth.currentUser?.getIdToken(false)?.await()?.token
            } else null
            val destFile = FileTools.getTempDocFile(context, "att_${attachment.name.hashCode()}_${attachment.name}")
            FileTools.streamHttpToFile(
                url = url,
                destFile = destFile,
                authToken = token,
                expectedSizeBytes = attachment.sizeBytes,
                isCancelled = isCancelled,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- STUDENT QUERIES (TWO-WAY COMMUNICATION) ---

    suspend fun submitStudentQuery(
        queryId: String,
        studentName: String,
        studentEmail: String,
        semester: Int,
        category: String,
        subject: String,
        message: String,
        attachment: AttachmentInfo? = null
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val cleanSubject = subject.trim().take(160)
            val cleanMessage = message.trim().take(2000)
            require(cleanSubject.isNotBlank()) { "Please enter a query subject." }
            require(cleanMessage.length >= 5) { "Please describe your query in at least 5 characters." }

            val code = "QRY-" + queryId.takeLast(6).uppercase()
            val payload = mutableMapOf<String, Any>(
                "queryCode" to code,
                "studentUid" to uid,
                "studentName" to studentName.trim().ifBlank { "Student" }.take(120),
                "studentEmail" to studentEmail.trim().take(160),
                "semester" to semester.coerceIn(0, 6).toLong(),
                "category" to category.trim().ifBlank { "General Inquiry" }.take(80),
                "subject" to cleanSubject,
                "message" to cleanMessage,
                "status" to QueryStatus.NEW.name,
                "replyCount" to 0L,
                "lastReplyText" to "",
                "lastReplyBy" to "",
                "hasUnreadStudentReply" to false,
                "hasUnreadAdminMessage" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (attachment != null && attachment.name.isNotBlank()) {
                payload["attachmentName"] = attachment.name.take(160)
                payload["attachmentUrl"] = attachment.url.take(1000)
                payload["attachmentStoragePath"] = attachment.storagePath.take(500)
                payload["attachmentFileType"] = attachment.fileType.uppercase().take(16)
                payload["attachmentMimeType"] = attachment.mimeType.take(160)
                payload["attachmentSizeBytes"] = attachment.sizeBytes.coerceIn(0L, AppConstants.MAX_QUERY_ATTACHMENT_BYTES)
            }
            db.collection("studentQueries").document(queryId).set(payload).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "studentQueries/$queryId")
            Result.failure(e)
        }
    }

    suspend fun sendQueryMessage(
        query: StudentQuery,
        senderName: String,
        senderEmail: String,
        senderRole: String,
        body: String,
        attachment: AttachmentInfo? = null
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val isRoleAdmin = senderRole == "ADMIN"
            if (isRoleAdmin) requireAdminUser()
            val cleanBody = body.trim().take(2000)
            require(cleanBody.isNotBlank()) { "Please write a message." }

            val msgRef = db.collection("studentQueries").document(query.id)
                .collection("messages").document()
            val msgPayload = mutableMapOf<String, Any>(
                "queryId" to query.id,
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { if (isRoleAdmin) "Yashu" else "Student" }.take(120),
                "senderEmail" to senderEmail.trim().take(160),
                "senderRole" to if (isRoleAdmin) "ADMIN" else "STUDENT",
                "body" to cleanBody,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (attachment != null && attachment.name.isNotBlank()) {
                msgPayload["attachmentName"] = attachment.name.take(160)
                msgPayload["attachmentUrl"] = attachment.url.take(1000)
                msgPayload["attachmentStoragePath"] = attachment.storagePath.take(500)
                msgPayload["attachmentFileType"] = attachment.fileType.uppercase().take(16)
                msgPayload["attachmentMimeType"] = attachment.mimeType.take(160)
                msgPayload["attachmentSizeBytes"] = attachment.sizeBytes.coerceIn(0L, AppConstants.MAX_QUERY_ATTACHMENT_BYTES)
            }
            msgRef.set(msgPayload).await()

            val nextStatus = if (isRoleAdmin) {
                QueryStatus.REPLIED.name
            } else {
                if (query.status == QueryStatus.RESOLVED.name) QueryStatus.IN_PROGRESS.name else query.status
            }
            val queryUpdate = mapOf(
                "replyCount" to FieldValue.increment(1),
                "lastReplyText" to cleanBody.take(300),
                "lastReplyBy" to (if (isRoleAdmin) "Yashu (Admin)" else senderName.take(120)),
                "lastReplyAt" to FieldValue.serverTimestamp(),
                "hasUnreadStudentReply" to isRoleAdmin,
                "hasUnreadAdminMessage" to !isRoleAdmin,
                "status" to nextStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("studentQueries").document(query.id).update(queryUpdate).await()

            // When Admin replies, notify that student privately in their personalNotifications
            if (isRoleAdmin && query.studentUid.isNotBlank()) {
                val personalNotifRef = db.collection("users").document(query.studentUid)
                    .collection("personalNotifications").document()
                val notifPayload = mutableMapOf<String, Any>(
                    "title" to "Reply to Query ${query.queryCode}: ${query.subject.take(90)}",
                    "message" to cleanBody.take(1900),
                    "semester" to query.semester.coerceIn(0L, 6L),
                    "category" to NotificationType.QUERY_REPLY.categoryLabel,
                    "materialId" to "",
                    "type" to NotificationType.QUERY_REPLY.name,
                    "targetType" to "USER",
                    "targetUserId" to query.studentUid,
                    "targetUserEmail" to query.studentEmail,
                    "queryId" to query.id,
                    "isImportant" to false,
                    "published" to true,
                    "publishedBy" to "Yashu",
                    "readCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (attachment != null && attachment.name.isNotBlank()) {
                    notifPayload["attachmentName"] = attachment.name.take(160)
                    notifPayload["attachmentUrl"] = attachment.url.take(1000)
                    notifPayload["attachmentStoragePath"] = attachment.storagePath.take(500)
                    notifPayload["attachmentFileType"] = attachment.fileType.uppercase().take(16)
                    notifPayload["attachmentMimeType"] = attachment.mimeType.take(160)
                    notifPayload["attachmentSizeBytes"] = attachment.sizeBytes.coerceIn(0L, AppConstants.MAX_QUERY_ATTACHMENT_BYTES)
                }
                personalNotifRef.set(notifPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "studentQueries/${query.id}/messages")
            Result.failure(e)
        }
    }

    suspend fun updateQueryStatus(queryId: String, status: QueryStatus): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("studentQueries").document(queryId).update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "studentQueries/$queryId")
            Result.failure(e)
        }
    }

    suspend fun markQueryReadByStudent(queryId: String) {
        try {
            db.collection("studentQueries").document(queryId).update(
                mapOf(
                    "hasUnreadStudentReply" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    suspend fun markQueryReadByAdmin(queryId: String) {
        try {
            requireAdminUser()
            db.collection("studentQueries").document(queryId).update(
                mapOf(
                    "hasUnreadAdminMessage" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    suspend fun deleteQueryCascade(queryId: String): Result<Unit> {
        return try {
            requireAdminUser()
            val ref = db.collection("studentQueries").document(queryId)
            val snap = ref.get().await()
            val queryAttPath = snap.getString("attachmentStoragePath").orEmpty()
            val msgs = ref.collection("messages").get().await()
            val token = try { getFreshIdToken() } catch (_: Exception) { "" }
            if (token.isNotBlank() && queryAttPath.isNotBlank()) {
                ResumableUploadEngine.deleteStorageObject(queryAttPath, token)
            }
            for (doc in msgs.documents) {
                val msgAttPath = doc.getString("attachmentStoragePath").orEmpty()
                if (token.isNotBlank() && msgAttPath.isNotBlank()) {
                    ResumableUploadEngine.deleteStorageObject(msgAttPath, token)
                }
                doc.reference.delete().await()
            }
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "studentQueries/$queryId")
            Result.failure(e)
        }
    }

    suspend fun fetchMaterialToTempFile(
        context: Context,
        material: StudyMaterial,
        isCancelled: () -> Boolean = { false },
        onProgress: (downloaded: Long, total: Long, speedBytesPerSec: Double) -> Unit = { _, _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val destFile = FileTools.getTempDocFile(context, "mat_${material.id}_${material.fileName}")
            when {
                material.storageMode == StorageMode.FIREBASE_STORAGE.name && material.storagePath.isNotBlank() -> {
                    val token = auth.currentUser?.getIdToken(false)?.await()?.token
                    val url = material.externalUrl.takeIf { it.startsWith("https://") }
                        ?: ResumableUploadEngine.buildDownloadUrl(storagePath = material.storagePath)
                    FileTools.streamHttpToFile(
                        url = url,
                        destFile = destFile,
                        authToken = token,
                        expectedSizeBytes = material.fileSizeBytes,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                }
                material.storageMode == StorageMode.FIRESTORE_CHUNKS.name && material.chunkCount > 0L -> {
                    val totalChunks = material.chunkCount.toInt()
                    var written = 0L
                    BufferedOutputStream(FileOutputStream(destFile), 64 * 1024).use { out ->
                        for (i in 0 until totalChunks) {
                            if (isCancelled()) {
                                destFile.delete()
                                return@withContext Result.failure(IllegalStateException("Download cancelled."))
                            }
                            val snap = db.collection("materials").document(material.id)
                                .collection("chunks").document(i.toString())
                                .get().await()
                            val b64 = snap.getString("dataBase64")
                                ?: return@withContext Result.failure(IllegalStateException("File chunk $i is missing."))
                            val decoded = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                            out.write(decoded)
                            written += decoded.size
                            onProgress(written, material.fileSizeBytes.coerceAtLeast(written), 0.0)
                        }
                        out.flush()
                    }
                    Result.success(destFile)
                }
                material.externalUrl.isNotBlank() -> {
                    FileTools.streamHttpToFile(
                        url = material.externalUrl.trim(),
                        destFile = destFile,
                        expectedSizeBytes = material.fileSizeBytes,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                }
                else -> Result.failure(IllegalStateException("No file content is attached to this document."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "materials/${material.id}")
            Result.failure(e)
        }
    }

    suspend fun fetchMaterialBytes(material: StudyMaterial): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                if (material.storageMode == StorageMode.FIRESTORE_CHUNKS.name && material.chunkCount > 0L) {
                    val chunks = mutableListOf<String>()
                    for (i in 0 until material.chunkCount.toInt()) {
                        val snap = db.collection("materials").document(material.id)
                            .collection("chunks").document(i.toString())
                            .get().await()
                        val b64 = snap.getString("dataBase64")
                            ?: return@withContext Result.failure(IllegalStateException("File chunk $i is missing."))
                        chunks.add(b64)
                    }
                    Result.success(FileTools.decodeChunksToBytes(chunks))
                } else if (material.externalUrl.isNotBlank() || material.storagePath.isNotBlank()) {
                    val rawUrl = material.externalUrl.takeIf { it.startsWith("https://") }
                        ?: ResumableUploadEngine.buildDownloadUrl(storagePath = material.storagePath)
                    val url = FileTools.normalizeDirectDownloadUrl(rawUrl)
                    if (!FileTools.isSafeHttpsUrl(url)) {
                        return@withContext Result.failure(IllegalArgumentException("Only secure HTTPS links are allowed."))
                    }
                    val reqBuilder = Request.Builder().url(url)
                    if (material.storageMode == StorageMode.FIREBASE_STORAGE.name) {
                        auth.currentUser?.getIdToken(false)?.await()?.token?.let {
                            reqBuilder.header("Authorization", "Bearer $it")
                        }
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(IllegalStateException("Server returned HTTP ${resp.code}"))
                        }
                        val bodyBytes = resp.body?.bytes()
                            ?: return@withContext Result.failure(IllegalStateException("Empty download response."))
                        Result.success(bodyBytes)
                    }
                } else {
                    Result.failure(IllegalStateException("No file content is attached to this document."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, "materials/${material.id}/chunks")
                Result.failure(e)
            }
        }

    suspend fun recordDownload(materialId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            // Increment material download count
            db.collection("materials").document(materialId)
                .update("downloadCount", FieldValue.increment(1)).await()
            // Increment user download count
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "downloadCount" to FieldValue.increment(1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "materials/$materialId")
            Result.failure(e)
        }
    }

    // --- ADMIN: CONTENT MANAGEMENT ---

    suspend fun createCategory(name: String, description: String): Result<Unit> {
        return try {
            requireAdminUser()
            val cleanName = name.trim()
            require(cleanName.length in 1..100) { "Category name must be 1–100 characters." }
            val existing = db.collection("categories").get().await()
            val nextOrder = existing.size().toLong()
            db.collection("categories").document().set(
                mapOf(
                    "name" to cleanName,
                    "description" to description.trim().take(300),
                    "sortOrder" to nextOrder,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "categories")
            Result.failure(e)
        }
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("categories").document(categoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "categories/$categoryId")
            Result.failure(e)
        }
    }

    suspend fun createFolder(
        name: String,
        semester: Int,
        category: String,
        subject: String,
        description: String
    ): Result<String> {
        return try {
            requireAdminUser()
            require(name.trim().length in 1..120) { "Folder name is required." }
            require(semester in 1..6) { "Semester must be between 1 and 6." }
            val ref = db.collection("folders").document()
            ref.set(
                mapOf(
                    "name" to name.trim().take(120),
                    "semester" to semester.toLong(),
                    "category" to category.trim().take(100),
                    "subject" to subject.trim().take(120),
                    "description" to description.trim().take(500),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "folders")
            Result.failure(e)
        }
    }

    suspend fun renameFolder(folderId: String, newName: String, newDescription: String): Result<Unit> {
        return try {
            requireAdminUser()
            require(newName.trim().length in 1..120) { "Folder name is required." }
            db.collection("folders").document(folderId).update(
                mapOf(
                    "name" to newName.trim().take(120),
                    "description" to newDescription.trim().take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "folders/$folderId")
            Result.failure(e)
        }
    }

    suspend fun deleteFolderCascade(folderId: String): Result<Unit> {
        return try {
            requireAdminUser()
            val materialsSnap = db.collection("materials")
                .whereEqualTo("folderId", folderId)
                .get().await()
            for (doc in materialsSnap.documents) {
                deleteMaterialWithChunksInternal(doc.id)
            }
            db.collection("folders").document(folderId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "folders/$folderId")
            Result.failure(e)
        }
    }

    suspend fun uploadMaterial(
        title: String,
        fileName: String,
        description: String,
        fileType: String,
        mimeType: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        published: Boolean,
        uploadDateLabel: String,
        bytes: ByteArray?,
        externalUrl: String,
        notifyStudents: Boolean
    ): Result<String> {
        return try {
            val admin = requireAdminUser()
            val cleanTitle = title.trim().take(160)
            val cleanFileName = FileTools.sanitizeFileName(fileName)
            require(cleanTitle.isNotBlank()) { "Title is required." }
            require(subject.trim().isNotBlank()) { "Subject name is required." }
            require(semester in 1..6) { "Semester must be 1–6." }
            require(fileType.uppercase() in AppConstants.ALLOWED_FILE_TYPES) { "Unsupported file type." }

            val usingChunks = bytes != null && bytes.isNotEmpty()
            val normalizedExternalUrl = if (usingChunks) "" else FileTools.normalizeDirectDownloadUrl(externalUrl)
            if (!usingChunks) {
                require(normalizedExternalUrl.isNotBlank() && FileTools.isSafeHttpsUrl(normalizedExternalUrl)) {
                    "Provide a file from device or a valid https:// URL."
                }
            }

            val ref = db.collection("materials").document()
            val chunks = if (usingChunks) FileTools.splitBytesToBase64Chunks(bytes!!) else emptyList()
            require(chunks.size <= 30) { "File exceeds maximum supported chunk count." }

            // Write metadata first
            val payload = mapOf(
                "title" to cleanTitle,
                "fileName" to cleanFileName,
                "description" to description.trim().take(1000),
                "fileType" to fileType.uppercase(),
                "mimeType" to mimeType.take(120),
                "semester" to semester.toLong(),
                "subject" to subject.trim().take(120),
                "category" to category.trim().take(100),
                "academicYear" to academicYear.trim().take(32),
                "folderId" to folderId.trim().take(128),
                "fileSizeBytes" to (bytes?.size?.toLong() ?: 0L),
                "storageMode" to if (usingChunks) StorageMode.FIRESTORE_CHUNKS.name else StorageMode.EXTERNAL_URL.name,
                "chunkCount" to chunks.size.toLong(),
                "externalUrl" to normalizedExternalUrl.take(1000),
                "published" to published,
                "downloadCount" to 0L,
                "uploadedBy" to admin.uid,
                "uploadDateLabel" to uploadDateLabel.ifBlank { FileTools.todayDateLabel() }.take(40),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()

            // Write binary chunks if uploaded directly
            chunks.forEachIndexed { idx, b64 ->
                ref.collection("chunks").document(idx.toString())
                    .set(
                        mapOf(
                            "index" to idx.toLong(),
                            "dataBase64" to b64,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }

            // Broadcast notification automatically when published
            if (published && notifyStudents) {
                val nType = if (category.contains("Syllabus", ignoreCase = true)) {
                    NotificationType.SYLLABUS
                } else {
                    NotificationType.CONTENT
                }
                val msg = buildString {
                    append("$cleanTitle has been uploaded.\n")
                    append("Semester: $semester\n")
                    append("Category: $category\n")
                    append("Open DGC BCA to view or download it.")
                }
                broadcastNotification(
                    title = "NEW CONTENT AVAILABLE!",
                    message = msg,
                    semester = semester,
                    category = category,
                    materialId = ref.id,
                    type = nType
                )
            }

            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "materials")
            Result.failure(e)
        }
    }

    suspend fun updateMaterial(
        materialId: String,
        title: String,
        fileName: String,
        description: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        published: Boolean
    ): Result<Unit> {
        return try {
            requireAdminUser()
            require(title.trim().length in 1..160) { "Title is required." }
            db.collection("materials").document(materialId).update(
                mapOf(
                    "title" to title.trim().take(160),
                    "fileName" to FileTools.sanitizeFileName(fileName),
                    "description" to description.trim().take(1000),
                    "semester" to semester.toLong(),
                    "subject" to subject.trim().take(120),
                    "category" to category.trim().take(100),
                    "academicYear" to academicYear.trim().take(32),
                    "folderId" to folderId.trim().take(128),
                    "published" to published,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "materials/$materialId")
            Result.failure(e)
        }
    }

    suspend fun createMaterialMetadataForStorage(
        title: String,
        fileName: String,
        description: String,
        fileType: String,
        mimeType: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        fileSizeBytes: Long,
        storagePath: String,
        downloadUrl: String,
        published: Boolean,
        notifyStudents: Boolean
    ): Result<String> {
        return try {
            val admin = requireAdminUser()
            val cleanTitle = title.trim().take(160)
            val cleanFileName = FileTools.sanitizeFileName(fileName)
            require(cleanTitle.isNotBlank()) { "Title is required." }
            require(subject.trim().isNotBlank()) { "Subject name is required." }
            require(semester in 1..6) { "Semester must be 1–6." }
            require(fileType.uppercase() in AppConstants.ALLOWED_FILE_TYPES) { "Unsupported file type." }
            require(fileSizeBytes in 1L..AppConstants.MAX_UPLOAD_FILE_BYTES) { "File size must be between 1 B and 500 MB." }

            val ref = db.collection("materials").document()
            val payload = mapOf(
                "title" to cleanTitle,
                "fileName" to cleanFileName,
                "description" to description.trim().take(1000),
                "fileType" to fileType.uppercase(),
                "mimeType" to mimeType.take(160),
                "semester" to semester.toLong(),
                "subject" to subject.trim().take(120),
                "category" to category.trim().take(100),
                "academicYear" to academicYear.trim().take(32),
                "folderId" to folderId.trim().take(128),
                "fileSizeBytes" to fileSizeBytes,
                "storageMode" to StorageMode.FIREBASE_STORAGE.name,
                "storagePath" to storagePath.take(500),
                "chunkCount" to 0L,
                "externalUrl" to downloadUrl.take(1000),
                "published" to published,
                "downloadCount" to 0L,
                "uploadedBy" to admin.uid,
                "uploadDateLabel" to FileTools.todayDateLabel(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()

            if (published && notifyStudents) {
                val nType = if (category.contains("Syllabus", ignoreCase = true)) {
                    NotificationType.SYLLABUS
                } else {
                    NotificationType.CONTENT
                }
                val msg = buildString {
                    append("$cleanTitle has been uploaded.\n")
                    append("Semester: $semester\n")
                    append("Category: $category\n")
                    append("Open DGC BCA to view or download it.")
                }
                broadcastNotification(
                    title = "NEW CONTENT AVAILABLE!",
                    message = msg,
                    semester = semester,
                    category = category,
                    materialId = ref.id,
                    type = nType
                )
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "materials")
            Result.failure(e)
        }
    }

    suspend fun updateMaterialStorageFile(
        materialId: String,
        fileName: String,
        fileType: String,
        mimeType: String,
        fileSizeBytes: Long,
        storagePath: String,
        downloadUrl: String
    ): Result<Unit> {
        return try {
            requireAdminUser()
            val ref = db.collection("materials").document(materialId)
            val snap = ref.get().await()
            val oldPath = snap.getString("storagePath").orEmpty()
            val oldChunks = ref.collection("chunks").get().await()
            oldChunks.documents.forEach { it.reference.delete().await() }

            ref.update(
                mapOf(
                    "fileName" to FileTools.sanitizeFileName(fileName),
                    "fileType" to fileType.uppercase(),
                    "mimeType" to mimeType.take(160),
                    "fileSizeBytes" to fileSizeBytes,
                    "storageMode" to StorageMode.FIREBASE_STORAGE.name,
                    "storagePath" to storagePath.take(500),
                    "chunkCount" to 0L,
                    "externalUrl" to downloadUrl.take(1000),
                    "uploadDateLabel" to FileTools.todayDateLabel(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (oldPath.isNotBlank() && oldPath != storagePath) {
                val token = getFreshIdToken()
                ResumableUploadEngine.deleteStorageObject(oldPath, token)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "materials/$materialId")
            Result.failure(e)
        }
    }

    suspend fun upsertUploadHistory(
        uploadId: String,
        fileName: String,
        title: String,
        fileType: String,
        fileSizeBytes: Long,
        bytesUploaded: Long,
        semester: Int,
        subject: String,
        category: String,
        status: String,
        storageMode: String = StorageMode.FIREBASE_STORAGE.name,
        errorMessage: String = ""
    ) {
        try {
            val admin = requireAdminUser()
            val safeStatus = if (status in setOf("COMPLETED", "FAILED", "CANCELLED", "PAUSED")) status else "FAILED"
            db.collection("uploadHistory").document(uploadId.take(128)).set(
                mapOf(
                    "fileName" to FileTools.sanitizeFileName(fileName).take(160),
                    "title" to title.trim().ifBlank { fileName }.take(160),
                    "fileType" to fileType.uppercase().take(10),
                    "fileSizeBytes" to fileSizeBytes.coerceIn(0L, AppConstants.MAX_UPLOAD_FILE_BYTES),
                    "bytesUploaded" to bytesUploaded.coerceIn(0L, AppConstants.MAX_UPLOAD_FILE_BYTES),
                    "semester" to semester.coerceIn(1, 6).toLong(),
                    "subject" to subject.trim().ifBlank { "General" }.take(120),
                    "category" to category.trim().ifBlank { "Study Materials" }.take(100),
                    "status" to safeStatus,
                    "storageMode" to storageMode,
                    "errorMessage" to errorMessage.take(500),
                    "uploadedBy" to (admin.email ?: AppConstants.ADMIN_EMAIL),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "uploadHistory/$uploadId")
        }
    }

    suspend fun deleteUploadHistory(uploadId: String): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("uploadHistory").document(uploadId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "uploadHistory/$uploadId")
            Result.failure(e)
        }
    }

    suspend fun replaceMaterialFile(
        materialId: String,
        fileName: String,
        fileType: String,
        mimeType: String,
        bytes: ByteArray?,
        externalUrl: String
    ): Result<Unit> {
        return try {
            requireAdminUser()
            val ref = db.collection("materials").document(materialId)
            val snap = ref.get().await()
            val oldPath = snap.getString("storagePath").orEmpty()
            val oldChunks = ref.collection("chunks").get().await()
            oldChunks.documents.forEach { it.reference.delete().await() }

            val usingChunks = bytes != null && bytes.isNotEmpty()
            val normalizedExternalUrl = if (usingChunks) "" else FileTools.normalizeDirectDownloadUrl(externalUrl)
            val newChunks = if (usingChunks) FileTools.splitBytesToBase64Chunks(bytes!!) else emptyList()
            require(newChunks.size <= 30) { "File too large for free database fallback (max 10 MB)." }
            if (!usingChunks) {
                require(normalizedExternalUrl.isNotBlank() && FileTools.isSafeHttpsUrl(normalizedExternalUrl)) {
                    "Valid https:// URL required."
                }
            }
            newChunks.forEachIndexed { idx, b64 ->
                ref.collection("chunks").document(idx.toString())
                    .set(
                        mapOf(
                            "index" to idx.toLong(),
                            "dataBase64" to b64,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            ref.update(
                mapOf(
                    "fileName" to FileTools.sanitizeFileName(fileName),
                    "fileType" to fileType.uppercase(),
                    "mimeType" to mimeType.take(160),
                    "fileSizeBytes" to (bytes?.size?.toLong() ?: 0L),
                    "storageMode" to if (usingChunks) StorageMode.FIRESTORE_CHUNKS.name else StorageMode.EXTERNAL_URL.name,
                    "storagePath" to "",
                    "chunkCount" to newChunks.size.toLong(),
                    "externalUrl" to normalizedExternalUrl.take(1000),
                    "uploadDateLabel" to FileTools.todayDateLabel(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (oldPath.isNotBlank()) {
                val token = getFreshIdToken()
                ResumableUploadEngine.deleteStorageObject(oldPath, token)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "materials/$materialId")
            Result.failure(e)
        }
    }

    suspend fun setMaterialPublished(materialId: String, published: Boolean): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("materials").document(materialId).update(
                mapOf(
                    "published" to published,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "materials/$materialId")
            Result.failure(e)
        }
    }

    private suspend fun deleteMaterialWithChunksInternal(materialId: String) {
        val ref = db.collection("materials").document(materialId)
        val snap = ref.get().await()
        val storagePath = snap.getString("storagePath").orEmpty()
        if (storagePath.isNotBlank()) {
            try {
                val token = getFreshIdToken()
                ResumableUploadEngine.deleteStorageObject(storagePath, token)
            } catch (_: Exception) {
                // Continue deleting Firestore metadata even if Storage object is already gone
            }
        }
        val chunks = ref.collection("chunks").get().await()
        chunks.documents.forEach { it.reference.delete().await() }
        ref.delete().await()
    }

    suspend fun deleteMaterial(materialId: String): Result<Unit> {
        return try {
            requireAdminUser()
            deleteMaterialWithChunksInternal(materialId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "materials/$materialId")
            Result.failure(e)
        }
    }

    // --- ADMIN: NOTIFICATIONS ---

    suspend fun broadcastNotification(
        title: String,
        message: String,
        semester: Int,
        category: String,
        materialId: String,
        type: NotificationType
    ): Result<Unit> {
        return createOrUpdateNotification(
            notifId = null,
            title = title,
            message = message,
            category = category.ifBlank { type.categoryLabel },
            type = type,
            targetType = if (semester in 1..6) "SEMESTERS" else "ALL",
            targetSemesters = if (semester in 1..6) listOf(semester) else emptyList(),
            targetUserId = "",
            targetUserEmail = "",
            materialId = materialId,
            isImportant = type == NotificationType.IMPORTANT,
            published = true,
            scheduledAt = null,
            attachment = null
        ).map { }
    }

    suspend fun createOrUpdateNotification(
        notifId: String?,
        title: String,
        message: String,
        category: String,
        type: NotificationType,
        targetType: String, // ALL, SEMESTERS, USER
        targetSemesters: List<Int>,
        targetUserId: String,
        targetUserEmail: String,
        materialId: String,
        isImportant: Boolean,
        published: Boolean,
        scheduledAt: Timestamp?,
        attachment: AttachmentInfo?,
        existingReadCount: Long = 0L
    ): Result<String> {
        return try {
            requireAdminUser()
            val cleanTitle = title.trim().take(160)
            val cleanMessage = message.trim().take(2000)
            require(cleanTitle.isNotBlank()) { "Notification title is required." }
            require(cleanMessage.isNotBlank()) { "Notification message is required." }

            val normalizedTarget = if (targetType in setOf("ALL", "SEMESTERS", "USER")) targetType else "ALL"
            val semList = if (normalizedTarget == "SEMESTERS") {
                targetSemesters.filter { it in 1..6 }.distinct().map { it.toLong() }
            } else emptyList()
            val primarySem = if (semList.size == 1) semList.first() else 0L

            if (normalizedTarget == "USER") {
                require(targetUserId.isNotBlank()) { "Please select a student recipient." }
            }

            val payload = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "message" to cleanMessage,
                "semester" to primarySem,
                "category" to category.trim().ifBlank { type.categoryLabel }.take(100),
                "materialId" to materialId.trim().take(128),
                "type" to type.name,
                "targetType" to normalizedTarget,
                "targetSemesters" to semList,
                "targetUserId" to if (normalizedTarget == "USER") targetUserId.take(128) else "",
                "targetUserEmail" to if (normalizedTarget == "USER") targetUserEmail.take(160) else "",
                "isImportant" to isImportant,
                "published" to published,
                "publishedBy" to "Yashu",
                "readCount" to existingReadCount.coerceAtLeast(0L)
            )
            if (scheduledAt != null) {
                payload["scheduledAt"] = scheduledAt
            }
            if (attachment != null && attachment.name.isNotBlank()) {
                payload["attachmentName"] = attachment.name.take(160)
                payload["attachmentUrl"] = attachment.url.take(1000)
                payload["attachmentStoragePath"] = attachment.storagePath.take(500)
                payload["attachmentFileType"] = attachment.fileType.uppercase().take(16)
                payload["attachmentMimeType"] = attachment.mimeType.take(160)
                payload["attachmentSizeBytes"] = attachment.sizeBytes.coerceIn(0L, AppConstants.MAX_UPLOAD_FILE_BYTES)
            } else {
                payload["attachmentName"] = ""
                payload["attachmentUrl"] = ""
                payload["attachmentStoragePath"] = ""
                payload["attachmentFileType"] = ""
                payload["attachmentMimeType"] = ""
                payload["attachmentSizeBytes"] = 0L
            }

            val ref = if (normalizedTarget == "USER") {
                val base = db.collection("users").document(targetUserId).collection("personalNotifications")
                if (notifId.isNullOrBlank()) base.document() else base.document(notifId)
            } else {
                val base = db.collection("notifications")
                if (notifId.isNullOrBlank()) base.document() else base.document(notifId)
            }

            if (notifId.isNullOrBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                ref.set(payload).await()
            } else {
                // Keep original createdAt immutable per firestore.rules
                ref.update(payload).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "notifications")
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(notifId: String, targetUserId: String = ""): Result<Unit> {
        return try {
            requireAdminUser()
            val ref = if (targetUserId.isNotBlank()) {
                db.collection("users").document(targetUserId).collection("personalNotifications").document(notifId)
            } else {
                db.collection("notifications").document(notifId)
            }
            val snap = ref.get().await()
            val attPath = snap.getString("attachmentStoragePath").orEmpty()
            if (attPath.isNotBlank()) {
                try {
                    val token = getFreshIdToken()
                    ResumableUploadEngine.deleteStorageObject(attPath, token)
                } catch (_: Exception) { }
            }
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "notifications/$notifId")
            Result.failure(e)
        }
    }

    // --- ADMIN: USER BLOCKING & AUDIT ---

    suspend fun updateUserAccountStatus(
        targetUser: UserProfile,
        newStatus: AccountStatus,
        reason: String
    ): Result<Unit> {
        return try {
            val admin = requireAdminUser()
            require(targetUser.email.lowercase() != AppConstants.ADMIN_EMAIL.lowercase()) {
                "The primary administrator account cannot be restricted."
            }
            val prevStatus = AccountStatus.safeValueOf(targetUser.accountStatus)
            val action = when (newStatus) {
                AccountStatus.BLOCKED -> "BLOCK"
                AccountStatus.SUSPENDED -> "SUSPEND"
                AccountStatus.ACTIVE -> "UNBLOCK"
            }

            val batch = db.batch()
            val userRef = db.collection("users").document(targetUser.id)
            batch.update(
                userRef,
                mapOf(
                    "accountStatus" to newStatus.name,
                    "statusReason" to reason.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val auditRef = db.collection("blockingHistory").document()
            batch.set(
                auditRef,
                mapOf(
                    "targetUserId" to targetUser.id,
                    "targetEmail" to targetUser.email.take(160),
                    "targetName" to targetUser.displayName.ifBlank { targetUser.email }.take(120),
                    "action" to action,
                    "reason" to reason.trim().take(400),
                    "previousStatus" to prevStatus.name,
                    "newStatus" to newStatus.name,
                    "adminEmail" to (admin.email ?: AppConstants.ADMIN_EMAIL),
                    "performedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${targetUser.id}")
            Result.failure(e)
        }
    }

    // --- ADMIN: APP UPDATES & MAINTENANCE ---

    suspend fun publishAppUpdate(
        latestVersion: String,
        minSupportedVersion: String,
        description: String,
        releaseNotes: String,
        mandatory: Boolean,
        updateUrl: String,
        notifyAllStudents: Boolean
    ): Result<Unit> {
        return try {
            requireAdminUser()
            val cleanLatest = latestVersion.trim().take(32)
            val cleanMin = minSupportedVersion.trim().take(32)
            val cleanUrl = updateUrl.trim().take(600)
            require(cleanLatest.isNotBlank() && cleanMin.isNotBlank()) { "Version numbers are required." }
            require(FileTools.isSafeHttpsUrl(cleanUrl)) { "Update URL must start with https://" }

            val dateLabel = FileTools.todayDateLabel()
            val cfgRef = db.collection("appConfig").document("global")
            val existingCfg = cfgRef.get().await()
            val cleanDesc = description.trim().ifBlank { "We've improved your experience and added new features." }.take(1000)
            if (existingCfg.exists()) {
                cfgRef.update(
                    mapOf(
                        "latestVersion" to cleanLatest,
                        "minSupportedVersion" to cleanMin,
                        "releaseDateLabel" to dateLabel,
                        "updateTitle" to "NEW UPDATE AVAILABLE",
                        "updateDescription" to cleanDesc,
                        "releaseNotes" to releaseNotes.trim().take(2000),
                        "mandatoryUpdate" to mandatory,
                        "updateUrl" to cleanUrl,
                        "updatedBy" to AppConstants.ADMIN_EMAIL,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                cfgRef.set(
                    mapOf(
                        "latestVersion" to cleanLatest,
                        "minSupportedVersion" to cleanMin,
                        "releaseDateLabel" to dateLabel,
                        "updateTitle" to "NEW UPDATE AVAILABLE",
                        "updateDescription" to cleanDesc,
                        "releaseNotes" to releaseNotes.trim().take(2000),
                        "mandatoryUpdate" to mandatory,
                        "updateUrl" to cleanUrl,
                        "maintenanceMode" to false,
                        "maintenanceMessage" to "We're currently improving your learning experience. DGC BCA will be back shortly. Thank you for your patience.",
                        "maintenanceEta" to "",
                        "adMobEnabled" to false,
                        "adSenseEnabled" to false,
                        "updatedBy" to AppConstants.ADMIN_EMAIL,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            db.collection("updateHistory").document().set(
                mapOf(
                    "versionNumber" to cleanLatest,
                    "minSupportedVersion" to cleanMin,
                    "releaseDateLabel" to dateLabel,
                    "description" to description.trim().take(1000),
                    "releaseNotes" to releaseNotes.trim().take(2000),
                    "mandatory" to mandatory,
                    "updateUrl" to cleanUrl,
                    "publishedBy" to AppConstants.ADMIN_EMAIL,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (notifyAllStudents) {
                broadcastNotification(
                    title = if (mandatory) "MANDATORY UPDATE: v$cleanLatest" else "NEW UPDATE: v$cleanLatest",
                    message = description.trim().ifBlank { "A new version of DGC BCA is now available." },
                    semester = 0,
                    category = "App Update",
                    materialId = "",
                    type = NotificationType.UPDATE
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appConfig/global")
            Result.failure(e)
        }
    }

    suspend fun rollbackToRelease(entry: UpdateHistoryEntry): Result<Unit> {
        return publishAppUpdate(
            latestVersion = entry.versionNumber,
            minSupportedVersion = entry.minSupportedVersion,
            description = "Rolled back to v${entry.versionNumber}: ${entry.description}",
            releaseNotes = entry.releaseNotes,
            mandatory = entry.mandatory,
            updateUrl = entry.updateUrl,
            notifyAllStudents = false
        )
    }

    suspend fun updateMaintenanceMode(
        enabled: Boolean,
        message: String,
        eta: String
    ): Result<Unit> {
        return try {
            requireAdminUser()
            val cfgRef = db.collection("appConfig").document("global")
            val snap = cfgRef.get().await()
            val safeMsg = message.trim().ifBlank {
                "We're currently improving your learning experience. DGC BCA will be back shortly. Thank you for your patience."
            }.take(800)
            if (snap.exists()) {
                cfgRef.update(
                    mapOf(
                        "maintenanceMode" to enabled,
                        "maintenanceMessage" to safeMsg,
                        "maintenanceEta" to eta.trim().take(120),
                        "updatedBy" to AppConstants.ADMIN_EMAIL,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                cfgRef.set(
                    mapOf(
                        "latestVersion" to AppConstants.CURRENT_APP_VERSION,
                        "minSupportedVersion" to AppConstants.CURRENT_APP_VERSION,
                        "releaseDateLabel" to FileTools.todayDateLabel(),
                        "updateTitle" to "NEW UPDATE AVAILABLE",
                        "updateDescription" to "We've improved your experience and added new features.",
                        "releaseNotes" to "",
                        "mandatoryUpdate" to false,
                        "updateUrl" to "",
                        "maintenanceMode" to enabled,
                        "maintenanceMessage" to safeMsg,
                        "maintenanceEta" to eta.trim().take(120),
                        "adMobEnabled" to false,
                        "adSenseEnabled" to false,
                        "updatedBy" to AppConstants.ADMIN_EMAIL,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (enabled) {
                broadcastNotification(
                    title = "SCHEDULED MAINTENANCE NOTICE",
                    message = if (eta.isNotBlank()) "$safeMsg\nEstimated return: ${eta.trim()}" else safeMsg,
                    semester = 0,
                    category = NotificationType.MAINTENANCE.categoryLabel,
                    materialId = "",
                    type = NotificationType.MAINTENANCE
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "appConfig/global")
            Result.failure(e)
        }
    }

    suspend fun setAdMobEnabled(enabled: Boolean): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("appConfig").document("global").update(
                mapOf(
                    "adMobEnabled" to enabled,
                    "updatedBy" to AppConstants.ADMIN_EMAIL,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "appConfig/global")
            Result.failure(e)
        }
    }

    suspend fun setAdSenseEnabled(enabled: Boolean): Result<Unit> {
        return try {
            requireAdminUser()
            db.collection("appConfig").document("global").update(
                mapOf(
                    "adSenseEnabled" to enabled,
                    "updatedBy" to AppConstants.ADMIN_EMAIL,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "appConfig/global")
            Result.failure(e)
        }
    }
}
