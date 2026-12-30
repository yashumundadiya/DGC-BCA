package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountStatus
import com.example.data.AppConfig
import com.example.data.AppConstants
import com.example.data.AppNotification
import com.example.data.AttachmentInfo
import com.example.data.BlockingAudit
import com.example.data.DgcRepository
import com.example.data.LoginLog
import com.example.data.MaterialFileType
import com.example.data.NotificationType
import com.example.data.QueryMessage
import com.example.data.QueryStatus
import com.example.data.StorageMode
import com.example.data.StudentQuery
import com.example.data.StudyCategory
import com.example.data.StudyFolder
import com.example.data.StudyMaterial
import com.example.data.UpdateHistoryEntry
import com.example.data.UploadHistoryEntry
import com.example.data.UploadStatus
import com.example.data.UploadTaskProgress
import com.example.data.UserProfile
import com.example.data.toFriendlyFirestoreMessage
import com.example.util.FileTools
import com.example.util.ImportedFileData
import com.example.util.ResumableUploadEngine
import com.example.util.ResumableUploadResult
import com.example.util.SelectedFileMeta
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AdminStats(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val blockedUsers: Int = 0,
    val suspendedUsers: Int = 0,
    val totalPdfs: Int = 0,
    val totalImages: Int = 0,
    val totalFolders: Int = 0,
    val totalSemesters: Int = 6,
    val totalDownloads: Long = 0L
)

data class CommunicationStats(
    val totalNotifications: Int = 0,
    val publishedNotifications: Int = 0,
    val scheduledNotifications: Int = 0,
    val importantNotifications: Int = 0,
    val totalNotificationReads: Long = 0L,
    val totalQueries: Int = 0,
    val newQueries: Int = 0,
    val pendingQueries: Int = 0,
    val resolvedQueries: Int = 0,
    val unreadAdminQueries: Int = 0,
    val totalRepliesSent: Long = 0L
)

class AdminViewModel(
    private val repository: DgcRepository
) : ViewModel() {

    private val isAdmin = repository.isCurrentUserAdmin()

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val message: SharedFlow<String> = _message.asSharedFlow()

    private val _isWorking = MutableStateFlow(false)
    val isWorking: StateFlow<Boolean> = _isWorking.asStateFlow()

    private val _workingStatus = MutableStateFlow("")
    val workingStatus: StateFlow<String> = _workingStatus.asStateFlow()

    private val _uploadTasks = MutableStateFlow<List<UploadTaskProgress>>(emptyList())
    val uploadTasks: StateFlow<List<UploadTaskProgress>> = _uploadTasks.asStateFlow()

    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    val allMaterials: StateFlow<List<StudyMaterial>> =
        if (isAdmin) repository.observeAllMaterialsAdmin()
            .catch { handleStreamError("allMaterials", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val allFolders: StateFlow<List<StudyFolder>> =
        if (isAdmin) repository.observeFolders()
            .catch { handleStreamError("allFolders", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val allCategories: StateFlow<List<StudyCategory>> =
        if (isAdmin) repository.observeCategories()
            .catch { handleStreamError("allCategories", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val allUsers: StateFlow<List<UserProfile>> =
        if (isAdmin) repository.observeAllUsersAdmin()
            .catch { handleStreamError("allUsers", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val loginLogs: StateFlow<List<LoginLog>> =
        if (isAdmin) repository.observeLoginLogsAdmin()
            .catch { handleStreamError("loginLogs", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val blockingHistory: StateFlow<List<BlockingAudit>> =
        if (isAdmin) repository.observeBlockingHistoryAdmin()
            .catch { handleStreamError("blockingHistory", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val updateHistory: StateFlow<List<UpdateHistoryEntry>> =
        if (isAdmin) repository.observeUpdateHistoryAdmin()
            .catch { handleStreamError("updateHistory", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val uploadHistory: StateFlow<List<UploadHistoryEntry>> =
        if (isAdmin) repository.observeUploadHistoryAdmin()
            .catch { handleStreamError("uploadHistory", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val appConfig: StateFlow<AppConfig> =
        if (isAdmin) repository.observeAppConfig()
            .catch { handleStreamError("appConfig", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppConfig())
        else MutableStateFlow(AppConfig())

    val notifications: StateFlow<List<AppNotification>> =
        if (isAdmin) repository.observeNotifications()
            .catch { handleStreamError("notifications", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    val allQueries: StateFlow<List<StudentQuery>> =
        if (isAdmin) repository.observeAllQueriesAdmin()
            .catch { handleStreamError("allQueries", it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        else MutableStateFlow(emptyList())

    private val _activeQueryMessages = MutableStateFlow<List<QueryMessage>>(emptyList())
    val activeQueryMessages: StateFlow<List<QueryMessage>> = _activeQueryMessages.asStateFlow()

    private var activeQueryJob: Job? = null

    fun computeCommunicationStats(
        notifications: List<AppNotification>,
        queries: List<StudentQuery>
    ): CommunicationStats {
        val nowMs = System.currentTimeMillis()
        val scheduled = notifications.count {
            it.scheduledAt != null && it.scheduledAt.toDate().time > nowMs
        }
        val published = notifications.count {
            it.published && (it.scheduledAt == null || it.scheduledAt.toDate().time <= nowMs)
        }
        val important = notifications.count { it.isImportant }
        val totalReads = notifications.sumOf { it.readCount }
        val newQ = queries.count { QueryStatus.safeValueOf(it.status) == QueryStatus.NEW }
        val pendingQ = queries.count {
            val s = QueryStatus.safeValueOf(it.status)
            s == QueryStatus.IN_PROGRESS || s == QueryStatus.REPLIED
        }
        val resolvedQ = queries.count { QueryStatus.safeValueOf(it.status) == QueryStatus.RESOLVED }
        val unreadAdmin = queries.count { it.hasUnreadAdminMessage }
        val totalReplies = queries.sumOf { it.replyCount }
        return CommunicationStats(
            totalNotifications = notifications.size,
            publishedNotifications = published,
            scheduledNotifications = scheduled,
            importantNotifications = important,
            totalNotificationReads = totalReads,
            totalQueries = queries.size,
            newQueries = newQ,
            pendingQueries = pendingQ,
            resolvedQueries = resolvedQ,
            unreadAdminQueries = unreadAdmin,
            totalRepliesSent = totalReplies
        )
    }

    fun computeStats(
        users: List<UserProfile>,
        materials: List<StudyMaterial>,
        folders: List<StudyFolder>
    ): AdminStats {
        val active = users.count { AccountStatus.safeValueOf(it.accountStatus) == AccountStatus.ACTIVE }
        val blocked = users.count { AccountStatus.safeValueOf(it.accountStatus) == AccountStatus.BLOCKED }
        val suspended = users.count { AccountStatus.safeValueOf(it.accountStatus) == AccountStatus.SUSPENDED }
        val pdfs = materials.count { MaterialFileType.safeValueOf(it.fileType).isPdf }
        val images = materials.count { MaterialFileType.safeValueOf(it.fileType).isImage }
        val totalDownloads = materials.sumOf { it.downloadCount }
        return AdminStats(
            totalUsers = users.size,
            activeUsers = active,
            blockedUsers = blocked,
            suspendedUsers = suspended,
            totalPdfs = pdfs,
            totalImages = images,
            totalFolders = folders.size,
            totalSemesters = 6,
            totalDownloads = totalDownloads
        )
    }

    fun enqueueResumableUploads(
        context: Context,
        files: List<SelectedFileMeta>,
        customTitle: String,
        description: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        published: Boolean,
        notifyStudents: Boolean,
        onQueued: () -> Unit
    ) {
        if (!isAdmin || files.isEmpty()) return
        val newTasks = files.mapIndexed { idx, meta ->
            val taskId = "upl_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val title = if (files.size == 1 && customTitle.isNotBlank()) customTitle.trim() else meta.titleSuggestion
            UploadTaskProgress(
                id = taskId,
                fileName = meta.fileName,
                title = title,
                fileType = meta.fileType,
                mimeType = meta.mimeType,
                semester = semester,
                subject = subject.trim(),
                category = category.trim(),
                academicYear = academicYear.trim(),
                folderId = folderId.trim(),
                description = description.trim(),
                published = published,
                uriString = meta.uriString,
                totalBytes = meta.sizeBytes,
                status = UploadStatus.QUEUED
            ).also {
                pauseFlags[taskId] = AtomicBoolean(false)
                cancelFlags[taskId] = AtomicBoolean(false)
            }
        }
        _uploadTasks.value = newTasks + _uploadTasks.value
        onQueued()
        newTasks.forEachIndexed { idx, task ->
            launchResumableTask(
                context = context.applicationContext,
                taskId = task.id,
                notifyStudents = notifyStudents && idx == 0
            )
        }
    }

    fun enqueueReplacementResumable(
        context: Context,
        materialId: String,
        meta: SelectedFileMeta,
        semester: Int,
        subject: String,
        category: String,
        onQueued: () -> Unit
    ) {
        if (!isAdmin) return
        val taskId = "rep_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val task = UploadTaskProgress(
            id = taskId,
            fileName = meta.fileName,
            title = meta.titleSuggestion,
            fileType = meta.fileType,
            mimeType = meta.mimeType,
            semester = semester,
            subject = subject,
            category = category,
            academicYear = "",
            folderId = "",
            description = "",
            published = true,
            uriString = meta.uriString,
            totalBytes = meta.sizeBytes,
            status = UploadStatus.QUEUED,
            isReplacementForId = materialId
        )
        pauseFlags[taskId] = AtomicBoolean(false)
        cancelFlags[taskId] = AtomicBoolean(false)
        _uploadTasks.value = listOf(task) + _uploadTasks.value
        onQueued()
        launchResumableTask(context.applicationContext, taskId, notifyStudents = false)
    }

    fun pauseUpload(taskId: String) {
        pauseFlags[taskId]?.set(true)
        updateTask(taskId) { it.copy(status = UploadStatus.PAUSED, speedBytesPerSec = 0.0) }
    }

    fun resumeUpload(context: Context, taskId: String) {
        val current = _uploadTasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == UploadStatus.UPLOADING) return
        pauseFlags[taskId] = AtomicBoolean(false)
        cancelFlags[taskId] = AtomicBoolean(false)
        updateTask(taskId) { it.copy(status = UploadStatus.QUEUED, errorMessage = null, isStorageUnavailable = false) }
        launchResumableTask(context.applicationContext, taskId, notifyStudents = true)
    }

    /**
     * Free Spark-plan fallback: uploads files <= 10 MB directly into Firestore base64 chunks
     * (30 x 350 KB, fitting inside deployed firestore.rules) without requiring Blaze billing.
     */
    fun uploadFallbackFromTask(context: Context, taskId: String) {
        if (!isAdmin) return
        val existingJob = activeJobs[taskId]
        if (existingJob?.isActive == true) return
        val appContext = context.applicationContext
        val job = viewModelScope.launch {
            val task = _uploadTasks.value.firstOrNull { it.id == taskId } ?: return@launch
            if (task.totalBytes > AppConstants.MAX_FIRESTORE_FALLBACK_BYTES) {
                val msg = "File is over 10 MB. Upload it to Google Drive ('Anyone with the link') and paste the link via 'Drive / HTTPS Link'."
                updateTask(taskId) { it.copy(status = UploadStatus.FAILED, errorMessage = msg) }
                _message.tryEmit(msg)
                return@launch
            }
            updateTask(taskId) {
                it.copy(
                    status = UploadStatus.UPLOADING,
                    errorMessage = null,
                    isStorageUnavailable = false,
                    speedBytesPerSec = 0.0,
                    etaSeconds = -1L
                )
            }
            try {
                val imported = FileTools.readSmallBytesForFallback(appContext, Uri.parse(task.uriString))
                    .getOrElse { err ->
                        val msg = err.message ?: "Could not read file for free upload."
                        updateTask(taskId) { it.copy(status = UploadStatus.FAILED, errorMessage = msg) }
                        _message.tryEmit(msg)
                        return@launch
                    }

                val saveRes = if (task.isReplacementForId != null) {
                    repository.replaceMaterialFile(
                        materialId = task.isReplacementForId,
                        fileName = imported.fileName,
                        fileType = imported.fileType,
                        mimeType = imported.mimeType,
                        bytes = imported.bytes,
                        externalUrl = ""
                    ).map { task.isReplacementForId }
                } else {
                    repository.uploadMaterial(
                        title = task.title,
                        fileName = imported.fileName,
                        description = task.description,
                        fileType = imported.fileType,
                        mimeType = imported.mimeType,
                        semester = task.semester,
                        subject = task.subject,
                        category = task.category,
                        academicYear = task.academicYear,
                        folderId = task.folderId,
                        published = task.published,
                        uploadDateLabel = FileTools.todayDateLabel(),
                        bytes = imported.bytes,
                        externalUrl = "",
                        notifyStudents = true
                    )
                }

                saveRes.onSuccess {
                    updateTask(taskId) {
                        it.copy(
                            uploadedBytes = task.totalBytes,
                            speedBytesPerSec = 0.0,
                            etaSeconds = 0L,
                            status = UploadStatus.COMPLETED,
                            isStorageUnavailable = false,
                            errorMessage = null
                        )
                    }
                    repository.upsertUploadHistory(
                        uploadId = task.id,
                        fileName = imported.fileName,
                        title = task.title,
                        fileType = imported.fileType,
                        fileSizeBytes = imported.bytes.size.toLong(),
                        bytesUploaded = imported.bytes.size.toLong(),
                        semester = task.semester,
                        subject = task.subject,
                        category = task.category,
                        status = "COMPLETED",
                        storageMode = StorageMode.FIRESTORE_CHUNKS.name
                    )
                    _message.tryEmit("Uploaded ${imported.fileName} free via database (${ResumableUploadEngine.formatMegabytes(imported.bytes.size.toLong())}).")
                }.onFailure { err ->
                    val msg = err.toFriendlyFirestoreMessage("Free database upload failed.")
                    updateTask(taskId) { it.copy(status = UploadStatus.FAILED, errorMessage = msg) }
                    repository.upsertUploadHistory(
                        uploadId = task.id,
                        fileName = imported.fileName,
                        title = task.title,
                        fileType = imported.fileType,
                        fileSizeBytes = task.totalBytes,
                        bytesUploaded = 0L,
                        semester = task.semester,
                        subject = task.subject,
                        category = task.category,
                        status = "FAILED",
                        errorMessage = msg
                    )
                    _message.tryEmit(msg)
                }
            } finally {
                activeJobs.remove(taskId)
            }
        }
        activeJobs[taskId] = job
    }

    fun cancelUpload(context: Context, taskId: String) {
        cancelFlags[taskId]?.set(true)
        activeJobs[taskId]?.cancel()
        ResumableUploadEngine.clearSession(context.applicationContext, taskId)
        val task = _uploadTasks.value.firstOrNull { it.id == taskId }
        updateTask(taskId) {
            it.copy(status = UploadStatus.CANCELLED, speedBytesPerSec = 0.0, etaSeconds = -1L)
        }
        if (task != null) {
            viewModelScope.launch {
                repository.upsertUploadHistory(
                    uploadId = task.id,
                    fileName = task.fileName,
                    title = task.title,
                    fileType = task.fileType,
                    fileSizeBytes = task.totalBytes,
                    bytesUploaded = task.uploadedBytes,
                    semester = task.semester,
                    subject = task.subject,
                    category = task.category,
                    status = "CANCELLED",
                    errorMessage = "Cancelled by administrator."
                )
            }
        }
    }

    fun dismissUploadTask(taskId: String) {
        _uploadTasks.value = _uploadTasks.value.filterNot { it.id == taskId }
        pauseFlags.remove(taskId)
        cancelFlags.remove(taskId)
        activeJobs.remove(taskId)
    }

    fun deleteUploadHistoryEntry(uploadId: String) {
        viewModelScope.launch {
            repository.deleteUploadHistory(uploadId)
        }
    }

    private fun launchResumableTask(context: Context, taskId: String, notifyStudents: Boolean) {
        val existingJob = activeJobs[taskId]
        if (existingJob?.isActive == true) return
        val job = viewModelScope.launch {
            val task = _uploadTasks.value.firstOrNull { it.id == taskId } ?: return@launch
            val pauseFlag = pauseFlags.getOrPut(taskId) { AtomicBoolean(false) }
            val cancelFlag = cancelFlags.getOrPut(taskId) { AtomicBoolean(false) }

            updateTask(taskId) { it.copy(status = UploadStatus.UPLOADING, errorMessage = null, isStorageUnavailable = false) }

            val result = ResumableUploadEngine.uploadFromUriResumable(
                context = context,
                taskId = task.id,
                uri = Uri.parse(task.uriString),
                fileName = task.fileName,
                fileType = task.fileType,
                mimeType = task.mimeType,
                totalSize = task.totalBytes,
                semester = task.semester,
                category = task.category,
                idTokenProvider = { repository.getFreshIdToken() },
                isPaused = { pauseFlag.get() },
                isCancelled = { cancelFlag.get() },
                onProgress = { snap ->
                    updateTask(taskId) {
                        it.copy(
                            uploadedBytes = snap.uploadedBytes,
                            totalBytes = snap.totalBytes,
                            speedBytesPerSec = snap.speedBytesPerSec,
                            etaSeconds = snap.etaSeconds,
                            status = if (pauseFlag.get()) UploadStatus.PAUSED else UploadStatus.UPLOADING
                        )
                    }
                }
            )

            when (result) {
                is ResumableUploadResult.Completed -> {
                    val saveMetaRes = if (task.isReplacementForId != null) {
                        repository.updateMaterialStorageFile(
                            materialId = task.isReplacementForId,
                            fileName = task.fileName,
                            fileType = task.fileType,
                            mimeType = task.mimeType,
                            fileSizeBytes = task.totalBytes,
                            storagePath = result.storagePath,
                            downloadUrl = result.downloadUrl
                        ).map { task.isReplacementForId }
                    } else {
                        repository.createMaterialMetadataForStorage(
                            title = task.title,
                            fileName = task.fileName,
                            description = task.description,
                            fileType = task.fileType,
                            mimeType = task.mimeType,
                            semester = task.semester,
                            subject = task.subject,
                            category = task.category,
                            academicYear = task.academicYear,
                            folderId = task.folderId,
                            fileSizeBytes = task.totalBytes,
                            storagePath = result.storagePath,
                            downloadUrl = result.downloadUrl,
                            published = task.published,
                            notifyStudents = notifyStudents
                        )
                    }
                    saveMetaRes.onSuccess {
                        updateTask(taskId) {
                            it.copy(
                                uploadedBytes = task.totalBytes,
                                speedBytesPerSec = 0.0,
                                etaSeconds = 0L,
                                status = UploadStatus.COMPLETED,
                                storagePath = result.storagePath
                            )
                        }
                        repository.upsertUploadHistory(
                            uploadId = task.id,
                            fileName = task.fileName,
                            title = task.title,
                            fileType = task.fileType,
                            fileSizeBytes = task.totalBytes,
                            bytesUploaded = task.totalBytes,
                            semester = task.semester,
                            subject = task.subject,
                            category = task.category,
                            status = "COMPLETED",
                            storageMode = StorageMode.FIREBASE_STORAGE.name
                        )
                        _message.tryEmit("Uploaded ${task.fileName} (${ResumableUploadEngine.formatMegabytes(task.totalBytes)}).")
                    }.onFailure { err ->
                        val msg = err.toFriendlyFirestoreMessage("File uploaded but saving metadata failed.")
                        updateTask(taskId) { it.copy(status = UploadStatus.FAILED, errorMessage = msg) }
                        repository.upsertUploadHistory(
                            uploadId = task.id,
                            fileName = task.fileName,
                            title = task.title,
                            fileType = task.fileType,
                            fileSizeBytes = task.totalBytes,
                            bytesUploaded = task.totalBytes,
                            semester = task.semester,
                            subject = task.subject,
                            category = task.category,
                            status = "FAILED",
                            errorMessage = msg
                        )
                        _message.tryEmit(msg)
                    }
                }
                is ResumableUploadResult.Paused -> {
                    updateTask(taskId) {
                        it.copy(
                            uploadedBytes = result.bytesUploaded,
                            speedBytesPerSec = 0.0,
                            etaSeconds = -1L,
                            status = UploadStatus.PAUSED
                        )
                    }
                    repository.upsertUploadHistory(
                        uploadId = task.id,
                        fileName = task.fileName,
                        title = task.title,
                        fileType = task.fileType,
                        fileSizeBytes = task.totalBytes,
                        bytesUploaded = result.bytesUploaded,
                        semester = task.semester,
                        subject = task.subject,
                        category = task.category,
                        status = "PAUSED"
                    )
                }
                is ResumableUploadResult.Cancelled -> {
                    updateTask(taskId) {
                        it.copy(
                            uploadedBytes = result.bytesUploaded,
                            speedBytesPerSec = 0.0,
                            etaSeconds = -1L,
                            status = UploadStatus.CANCELLED
                        )
                    }
                }
                is ResumableUploadResult.Failed -> {
                    updateTask(taskId) {
                        it.copy(
                            uploadedBytes = result.bytesUploaded,
                            speedBytesPerSec = 0.0,
                            etaSeconds = -1L,
                            status = UploadStatus.FAILED,
                            errorMessage = result.message,
                            isStorageUnavailable = result.isStorageUnavailable
                        )
                    }
                    repository.upsertUploadHistory(
                        uploadId = task.id,
                        fileName = task.fileName,
                        title = task.title,
                        fileType = task.fileType,
                        fileSizeBytes = task.totalBytes,
                        bytesUploaded = result.bytesUploaded,
                        semester = task.semester,
                        subject = task.subject,
                        category = task.category,
                        status = "FAILED",
                        errorMessage = result.message
                    )
                    _message.tryEmit("Upload failed for ${task.fileName}: ${result.message}")
                }
            }
            activeJobs.remove(taskId)
        }
        activeJobs[taskId] = job
    }

    private fun updateTask(taskId: String, transform: (UploadTaskProgress) -> UploadTaskProgress) {
        _uploadTasks.value = _uploadTasks.value.map { if (it.id == taskId) transform(it) else it }
    }

    fun uploadFiles(
        files: List<ImportedFileData>,
        customTitle: String,
        description: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        uploadDateLabel: String,
        published: Boolean,
        notifyStudents: Boolean,
        onDone: () -> Unit
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _isWorking.value = true
            var successCount = 0
            try {
                files.forEachIndexed { idx, file ->
                    _workingStatus.value = "Uploading ${idx + 1}/${files.size}: ${file.fileName}"
                    val title = if (files.size == 1 && customTitle.isNotBlank()) customTitle else file.titleSuggestion
                    val res = repository.uploadMaterial(
                        title = title,
                        fileName = file.fileName,
                        description = description,
                        fileType = file.fileType,
                        mimeType = file.mimeType,
                        semester = semester,
                        subject = subject,
                        category = category,
                        academicYear = academicYear,
                        folderId = folderId,
                        published = published,
                        uploadDateLabel = uploadDateLabel,
                        bytes = file.bytes,
                        externalUrl = "",
                        notifyStudents = notifyStudents && idx == 0
                    )
                    res.onSuccess { successCount++ }
                        .onFailure { _message.tryEmit(it.toFriendlyFirestoreMessage("Upload failed for ${file.fileName}")) }
                }
                if (successCount > 0) {
                    _message.tryEmit("Uploaded $successCount file${if (successCount == 1) "" else "s"} successfully.")
                    onDone()
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun addExternalMaterial(
        title: String,
        fileName: String,
        fileType: String,
        mimeType: String,
        externalUrl: String,
        description: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        uploadDateLabel: String,
        published: Boolean,
        notifyStudents: Boolean,
        onDone: () -> Unit
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _isWorking.value = true
            _workingStatus.value = "Publishing document link..."
            try {
                repository.uploadMaterial(
                    title = title,
                    fileName = fileName,
                    description = description,
                    fileType = fileType,
                    mimeType = mimeType,
                    semester = semester,
                    subject = subject,
                    category = category,
                    academicYear = academicYear,
                    folderId = folderId,
                    published = published,
                    uploadDateLabel = uploadDateLabel,
                    bytes = null,
                    externalUrl = externalUrl,
                    notifyStudents = notifyStudents
                ).onSuccess {
                    _message.tryEmit("Document published and synced to students.")
                    onDone()
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Could not publish document."))
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun updateMaterial(
        materialId: String,
        title: String,
        fileName: String,
        description: String,
        semester: Int,
        subject: String,
        category: String,
        academicYear: String,
        folderId: String,
        published: Boolean,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.updateMaterial(
                    materialId, title, fileName, description, semester, subject, category, academicYear, folderId, published
                ).onSuccess {
                    _message.tryEmit("Document updated.")
                    onDone()
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Update failed."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun replaceMaterialFile(
        materialId: String,
        file: ImportedFileData,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            _isWorking.value = true
            _workingStatus.value = "Replacing with ${file.fileName}..."
            try {
                repository.replaceMaterialFile(
                    materialId = materialId,
                    fileName = file.fileName,
                    fileType = file.fileType,
                    mimeType = file.mimeType,
                    bytes = file.bytes,
                    externalUrl = ""
                ).onSuccess {
                    _message.tryEmit("File replaced. Students will now receive the latest version.")
                    onDone()
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Replacement failed."))
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun togglePublished(material: StudyMaterial) {
        viewModelScope.launch {
            repository.setMaterialPublished(material.id, !material.published).onSuccess {
                _message.tryEmit(if (!material.published) "Published to students." else "Unpublished (hidden from students).")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not update status."))
            }
        }
    }

    fun deleteMaterial(materialId: String) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.deleteMaterial(materialId).onSuccess {
                    _message.tryEmit("File permanently deleted and removed from student listings.")
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Delete failed."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun createFolder(name: String, semester: Int, category: String, subject: String, description: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.createFolder(name, semester, category, subject, description).onSuccess {
                    _message.tryEmit("Folder created.")
                    onDone()
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Could not create folder."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun renameFolder(folderId: String, name: String, description: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.renameFolder(folderId, name, description).onSuccess {
                _message.tryEmit("Folder renamed.")
                onDone()
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Rename failed."))
            }
        }
    }

    fun deleteFolderCascade(folderId: String) {
        viewModelScope.launch {
            _isWorking.value = true
            _workingStatus.value = "Deleting folder & contents..."
            try {
                repository.deleteFolderCascade(folderId).onSuccess {
                    _message.tryEmit("Folder and all its associated files deleted.")
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Could not delete folder."))
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun createCategory(name: String, description: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.createCategory(name, description).onSuccess {
                _message.tryEmit("Category \"$name\" added.")
                onDone()
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not add category."))
            }
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId).onSuccess {
                _message.tryEmit("Category removed.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not remove category."))
            }
        }
    }

    fun changeUserStatus(user: UserProfile, status: AccountStatus, reason: String) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.updateUserAccountStatus(user, status, reason).onSuccess {
                    val label = when (status) {
                        AccountStatus.BLOCKED -> "blocked"
                        AccountStatus.SUSPENDED -> "suspended"
                        AccountStatus.ACTIVE -> "unblocked"
                    }
                    _message.tryEmit("${user.displayName.ifBlank { user.email }} has been $label.")
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Status update failed."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun sendAnnouncement(title: String, message: String, semester: Int, type: NotificationType, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.broadcastNotification(title, message, semester, type.categoryLabel, "", type).onSuccess {
                _message.tryEmit("Notification sent to all students.")
                onDone()
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not send notification."))
            }
        }
    }

    fun saveManagedNotification(
        context: Context,
        existing: AppNotification?,
        title: String,
        message: String,
        category: String,
        type: NotificationType,
        targetType: String,
        targetSemesters: List<Int>,
        targetUserId: String,
        targetUserEmail: String,
        isImportant: Boolean,
        published: Boolean,
        scheduledAt: Timestamp?,
        newAttachment: SelectedFileMeta?,
        keepExistingAttachment: Boolean,
        onDone: () -> Unit
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _isWorking.value = true
            _workingStatus.value = if (newAttachment != null) "Uploading notification attachment..." else "Saving notification..."
            try {
                val notifIdKey = existing?.id?.takeIf { it.isNotBlank() }
                    ?: "ntf_${UUID.randomUUID().toString().replace("-", "").take(14)}"
                val attInfo: AttachmentInfo? = when {
                    newAttachment != null -> {
                        val safeName = FileTools.sanitizeFileName(newAttachment.fileName).replace(' ', '_')
                        val path = "notifications/$notifIdKey/$safeName"
                        val uploadRes = ResumableUploadEngine.uploadFromUriResumable(
                            context = context.applicationContext,
                            taskId = "natt_$notifIdKey",
                            uri = Uri.parse(newAttachment.uriString),
                            fileName = newAttachment.fileName,
                            fileType = newAttachment.fileType,
                            mimeType = newAttachment.mimeType,
                            totalSize = newAttachment.sizeBytes,
                            semester = targetSemesters.firstOrNull() ?: 1,
                            category = category,
                            idTokenProvider = { repository.getFreshIdToken() },
                            isPaused = { false },
                            isCancelled = { false },
                            onProgress = { },
                            customStoragePath = path,
                            maxBytes = AppConstants.MAX_UPLOAD_FILE_BYTES
                        )
                        when (uploadRes) {
                            is ResumableUploadResult.Completed -> AttachmentInfo(
                                name = newAttachment.fileName,
                                url = uploadRes.downloadUrl,
                                storagePath = uploadRes.storagePath,
                                fileType = newAttachment.fileType,
                                mimeType = newAttachment.mimeType,
                                sizeBytes = newAttachment.sizeBytes
                            )
                            is ResumableUploadResult.Failed -> {
                                _message.tryEmit("Attachment upload failed: ${uploadRes.message}")
                                return@launch
                            }
                            else -> return@launch
                        }
                    }
                    keepExistingAttachment && existing != null && existing.hasAttachment -> AttachmentInfo(
                        name = existing.attachmentName,
                        url = existing.attachmentUrl,
                        storagePath = existing.attachmentStoragePath,
                        fileType = existing.attachmentFileType,
                        mimeType = existing.attachmentMimeType,
                        sizeBytes = existing.attachmentSizeBytes
                    )
                    else -> null
                }

                repository.createOrUpdateNotification(
                    notifId = existing?.id?.takeIf { it.isNotBlank() },
                    title = title,
                    message = message,
                    category = category,
                    type = type,
                    targetType = targetType,
                    targetSemesters = targetSemesters,
                    targetUserId = targetUserId,
                    targetUserEmail = targetUserEmail,
                    materialId = existing?.materialId.orEmpty(),
                    isImportant = isImportant,
                    published = published,
                    scheduledAt = scheduledAt,
                    attachment = attInfo,
                    existingReadCount = existing?.readCount ?: 0L
                ).onSuccess {
                    val label = when {
                        !published -> "Notification saved as draft."
                        scheduledAt != null && scheduledAt.toDate().time > System.currentTimeMillis() -> "Notification scheduled."
                        targetType == "USER" -> "Private notification sent to student."
                        else -> "Notification published to students."
                    }
                    _message.tryEmit(label)
                    onDone()
                }.onFailure { err ->
                    _message.tryEmit(err.toFriendlyFirestoreMessage("Could not save notification."))
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun publishNotificationNow(notif: AppNotification) {
        viewModelScope.launch {
            repository.createOrUpdateNotification(
                notifId = notif.id,
                title = notif.title,
                message = notif.message,
                category = notif.category,
                type = NotificationType.safeValueOf(notif.type),
                targetType = notif.targetType,
                targetSemesters = notif.targetSemesters.map { it.toInt() },
                targetUserId = notif.targetUserId,
                targetUserEmail = notif.targetUserEmail,
                materialId = notif.materialId,
                isImportant = notif.isImportant,
                published = true,
                scheduledAt = null,
                attachment = if (notif.hasAttachment) AttachmentInfo(
                    name = notif.attachmentName,
                    url = notif.attachmentUrl,
                    storagePath = notif.attachmentStoragePath,
                    fileType = notif.attachmentFileType,
                    mimeType = notif.attachmentMimeType,
                    sizeBytes = notif.attachmentSizeBytes
                ) else null,
                existingReadCount = notif.readCount
            ).onSuccess {
                _message.tryEmit("Notification published immediately.")
            }.onFailure { err ->
                _message.tryEmit(err.toFriendlyFirestoreMessage("Could not publish notification."))
            }
        }
    }

    fun deleteNotification(notifId: String, targetUserId: String = "") {
        viewModelScope.launch {
            repository.deleteNotification(notifId, targetUserId).onSuccess {
                _message.tryEmit("Notification deleted.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not delete notification."))
            }
        }
    }

    // --- ADMIN: STUDENT QUERIES ---

    fun openQueryThread(queryId: String) {
        activeQueryJob?.cancel()
        _activeQueryMessages.value = emptyList()
        if (queryId.isBlank()) return
        activeQueryJob = viewModelScope.launch {
            repository.markQueryReadByAdmin(queryId)
            repository.observeQueryMessages(queryId)
                .catch { e -> handleStreamError("adminQueryMessages", e) }
                .collect { _activeQueryMessages.value = it }
        }
    }

    fun closeQueryThread() {
        activeQueryJob?.cancel()
        activeQueryJob = null
        _activeQueryMessages.value = emptyList()
    }

    fun replyToStudentQuery(
        context: Context,
        query: StudentQuery,
        body: String,
        attachmentMeta: SelectedFileMeta?,
        onDone: () -> Unit
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _isWorking.value = true
            _workingStatus.value = if (attachmentMeta != null) "Uploading reply attachment..." else "Sending reply..."
            try {
                val uploadedAtt = if (attachmentMeta != null) {
                    val safeName = FileTools.sanitizeFileName(attachmentMeta.fileName).replace(' ', '_')
                    val key = UUID.randomUUID().toString().replace("-", "").take(10)
                    val path = "queries/${query.studentUid}/${query.id}/admin_${key}_$safeName"
                    val uploadRes = ResumableUploadEngine.uploadFromUriResumable(
                        context = context.applicationContext,
                        taskId = "aqmsg_${query.id}_$key",
                        uri = Uri.parse(attachmentMeta.uriString),
                        fileName = attachmentMeta.fileName,
                        fileType = attachmentMeta.fileType,
                        mimeType = attachmentMeta.mimeType,
                        totalSize = attachmentMeta.sizeBytes,
                        semester = query.semester.toInt(),
                        category = query.category,
                        idTokenProvider = { repository.getFreshIdToken() },
                        isPaused = { false },
                        isCancelled = { false },
                        onProgress = { },
                        customStoragePath = path,
                        maxBytes = AppConstants.MAX_QUERY_ATTACHMENT_BYTES
                    )
                    when (uploadRes) {
                        is ResumableUploadResult.Completed -> AttachmentInfo(
                            name = attachmentMeta.fileName,
                            url = uploadRes.downloadUrl,
                            storagePath = uploadRes.storagePath,
                            fileType = attachmentMeta.fileType,
                            mimeType = attachmentMeta.mimeType,
                            sizeBytes = attachmentMeta.sizeBytes
                        )
                        is ResumableUploadResult.Failed -> {
                            _message.tryEmit("Attachment upload failed: ${uploadRes.message}")
                            return@launch
                        }
                        else -> return@launch
                    }
                } else null

                repository.sendQueryMessage(
                    query = query,
                    senderName = "Yashu (DGC BCA)",
                    senderEmail = AppConstants.ADMIN_EMAIL,
                    senderRole = "ADMIN",
                    body = body,
                    attachment = uploadedAtt
                ).onSuccess {
                    _message.tryEmit("Reply sent and student notified.")
                    onDone()
                }.onFailure { err ->
                    _message.tryEmit(err.toFriendlyFirestoreMessage("Could not send reply."))
                }
            } finally {
                _isWorking.value = false
                _workingStatus.value = ""
            }
        }
    }

    fun updateQueryStatus(queryId: String, status: QueryStatus) {
        viewModelScope.launch {
            repository.updateQueryStatus(queryId, status).onSuccess {
                _message.tryEmit("Query marked ${status.displayLabel}.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not update status."))
            }
        }
    }

    fun deleteQuery(queryId: String) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.deleteQueryCascade(queryId).onSuccess {
                    _message.tryEmit("Query deleted.")
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Could not delete query."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun publishUpdate(
        latestVersion: String,
        minSupportedVersion: String,
        description: String,
        releaseNotes: String,
        mandatory: Boolean,
        updateUrl: String,
        notifyAll: Boolean,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            _isWorking.value = true
            try {
                repository.publishAppUpdate(
                    latestVersion, minSupportedVersion, description, releaseNotes, mandatory, updateUrl, notifyAll
                ).onSuccess {
                    _message.tryEmit("Published version $latestVersion.")
                    onDone()
                }.onFailure {
                    _message.tryEmit(it.toFriendlyFirestoreMessage("Failed to publish update."))
                }
            } finally {
                _isWorking.value = false
            }
        }
    }

    fun rollbackRelease(entry: UpdateHistoryEntry) {
        viewModelScope.launch {
            repository.rollbackToRelease(entry).onSuccess {
                _message.tryEmit("Rolled back configuration to v${entry.versionNumber}.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Rollback failed."))
            }
        }
    }

    fun updateMaintenance(enabled: Boolean, message: String, eta: String) {
        viewModelScope.launch {
            repository.updateMaintenanceMode(enabled, message, eta).onSuccess {
                _message.tryEmit(if (enabled) "Maintenance Mode enabled." else "Maintenance Mode disabled. Access restored.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not update maintenance mode."))
            }
        }
    }

    fun setAdMobEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAdMobEnabled(enabled).onSuccess {
                _message.tryEmit("Android AdMob config updated.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not update AdMob config."))
            }
        }
    }

    fun setAdSenseEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAdSenseEnabled(enabled).onSuccess {
                _message.tryEmit("Website AdSense config updated.")
            }.onFailure {
                _message.tryEmit(it.toFriendlyFirestoreMessage("Could not update AdSense config."))
            }
        }
    }

    private fun handleStreamError(tag: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w("AdminVM", "Stream error on $tag", firestoreError ?: error)
    }
}
