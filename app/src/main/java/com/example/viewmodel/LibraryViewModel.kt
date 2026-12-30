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
import com.example.data.DgcRepository
import com.example.data.DownloadTaskProgress
import com.example.data.MaterialFileType
import com.example.data.QueryMessage
import com.example.data.StudentQuery
import com.example.data.StudyCategory
import com.example.data.StudyFolder
import com.example.data.StudyMaterial
import com.example.data.UserProfile
import com.example.data.compareVersions
import com.example.data.toFriendlyFirestoreMessage
import com.example.util.FileTools
import com.example.util.ResumableUploadEngine
import com.example.util.ResumableUploadResult
import com.example.util.SelectedFileMeta
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class ViewerState(
    val material: StudyMaterial,
    val isLoading: Boolean = true,
    val tempFile: File? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null
)

data class SearchFilterState(
    val query: String = "",
    val semester: Int? = null,
    val category: String? = null,
    val subject: String? = null,
    val fileType: String? = null,
    val academicYear: String? = null,
    val recentOnly: Boolean = false
)

class LibraryViewModel(
    private val repository: DgcRepository,
    private val currentUserId: String,
    private val firebaseUser: FirebaseUser
) : ViewModel() {

    val isAdmin: Boolean = repository.isCurrentUserAdmin()

    private val _syncComplete = MutableStateFlow(false)
    val syncComplete: StateFlow<Boolean> = _syncComplete.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _isBusyDownloading = MutableStateFlow(false)
    val isBusyDownloading: StateFlow<Boolean> = _isBusyDownloading.asStateFlow()

    private val _downloadProgressText = MutableStateFlow("")
    val downloadProgressText: StateFlow<String> = _downloadProgressText.asStateFlow()

    private val _activeDownload = MutableStateFlow<DownloadTaskProgress?>(null)
    val activeDownload: StateFlow<DownloadTaskProgress?> = _activeDownload.asStateFlow()

    private val downloadCancelled = AtomicBoolean(false)

    private val _viewerState = MutableStateFlow<ViewerState?>(null)
    val viewerState: StateFlow<ViewerState?> = _viewerState.asStateFlow()

    private val _selectedMaterialIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedMaterialIds: StateFlow<Set<String>> = _selectedMaterialIds.asStateFlow()

    private val _searchFilter = MutableStateFlow(SearchFilterState())
    val searchFilter: StateFlow<SearchFilterState> = _searchFilter.asStateFlow()

    private val _libraryError = MutableStateFlow<String?>(null)
    val libraryError: StateFlow<String?> = _libraryError.asStateFlow()

    private var seenNotifIdsInitialized = false
    private val knownNotifIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val result = repository.syncUserOnSignIn(firebaseUser)
            result.onFailure { err ->
                _snackbarMessage.tryEmit(err.toFriendlyFirestoreMessage("Could not sync account."))
            }
            _syncComplete.value = true
        }
    }

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { e -> handleStreamError("userProfile", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val appConfig: StateFlow<AppConfig> = repository.observeAppConfig()
        .catch { e -> handleStreamError("appConfig", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), AppConfig())

    val categories: StateFlow<List<StudyCategory>> = repository.observeCategories()
        .catch { e -> handleStreamError("categories", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val folders: StateFlow<List<StudyFolder>> = repository.observeFolders()
        .catch { e -> handleStreamError("folders", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val publishedMaterials: StateFlow<List<StudyMaterial>> = repository.observePublishedMaterials()
        .catch { e ->
            handleStreamError("materials", e)
            _libraryError.value = e.toFriendlyFirestoreMessage("Unable to load study materials.")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    private val broadcastNotifications: StateFlow<List<AppNotification>> = repository.observeNotifications()
        .catch { e -> handleStreamError("notifications", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    private val personalNotifications: StateFlow<List<AppNotification>> = repository.observePersonalNotifications(currentUserId)
        .catch { e -> handleStreamError("personalNotifications", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val notifications: StateFlow<List<AppNotification>> = combine(broadcastNotifications, personalNotifications) { broadcasts, personal ->
        val nowMs = System.currentTimeMillis()
        val visibleBroadcasts = broadcasts.filter { n ->
            n.published && (n.scheduledAt == null || n.scheduledAt.toDate().time <= nowMs)
        }
        val visiblePersonal = personal.filter { n ->
            n.published && (n.scheduledAt == null || n.scheduledAt.toDate().time <= nowMs)
        }
        (visiblePersonal + visibleBroadcasts)
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val studentQueries: StateFlow<List<StudentQuery>> = repository.observeStudentQueriesForUser(currentUserId)
        .catch { e -> handleStreamError("studentQueries", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    private val _activeQueryMessages = MutableStateFlow<List<QueryMessage>>(emptyList())
    val activeQueryMessages: StateFlow<List<QueryMessage>> = _activeQueryMessages.asStateFlow()

    private val _isSubmittingCommunication = MutableStateFlow(false)
    val isSubmittingCommunication: StateFlow<Boolean> = _isSubmittingCommunication.asStateFlow()

    private var activeQueryJob: Job? = null
    private var lastQuerySubmittedMs: Long = 0L

    val readNotificationIds: StateFlow<Set<String>> = repository.observeReadNotificationIds(currentUserId)
        .catch { e -> handleStreamError("readNotifications", e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptySet())

    val effectiveCategories: StateFlow<List<String>> = categories
        .combine(publishedMaterials) { cats, mats ->
            val fromDb = cats.map { it.name }
            val fromMats = mats.map { it.category }.filter { it.isNotBlank() }
            (if (fromDb.isEmpty()) AppConstants.DEFAULT_CATEGORIES else fromDb)
                .plus(fromMats)
                .distinct()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), AppConstants.DEFAULT_CATEGORIES)

    val unreadNotificationCount: StateFlow<Int> = combine(notifications, readNotificationIds, studentQueries) { list, read, queries ->
        val unreadNotifs = list.count { it.id !in read }
        val unreadQueryReplies = queries.count { it.hasUnreadStudentReply }
        // Avoid double-counting when QUERY_REPLY personal notification is already counted
        maxOf(unreadNotifs, unreadQueryReplies)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), 0)

    val unreadQueryRepliesCount: StateFlow<Int> = studentQueries
        .combine(readNotificationIds) { queries, _ -> queries.count { it.hasUnreadStudentReply } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), 0)

    val filteredMaterials: StateFlow<List<StudyMaterial>> = combine(publishedMaterials, _searchFilter) { mats, filter ->
        val q = filter.query.trim().lowercase()
        mats.filter { m ->
            val matchesQuery = q.isEmpty() ||
                m.title.lowercase().contains(q) ||
                m.subject.lowercase().contains(q) ||
                m.fileName.lowercase().contains(q) ||
                m.category.lowercase().contains(q) ||
                m.academicYear.lowercase().contains(q) ||
                m.description.lowercase().contains(q) ||
                "semester ${m.semester}".contains(q) ||
                "sem ${m.semester}".contains(q) ||
                m.semester.toString() == q

            val matchesSem = filter.semester == null || m.semester.toInt() == filter.semester
            val matchesCat = filter.category == null || m.category.equals(filter.category, ignoreCase = true)
            val matchesSub = filter.subject == null || m.subject.equals(filter.subject, ignoreCase = true)
            val matchesType = filter.fileType == null || m.fileType.equals(filter.fileType, ignoreCase = true)
            val matchesYear = filter.academicYear == null || m.academicYear.equals(filter.academicYear, ignoreCase = true)
            matchesQuery && matchesSem && matchesCat && matchesSub && matchesType && matchesYear
        }.let { result ->
            if (filter.recentOnly) {
                result.sortedByDescending { it.createdAt?.seconds ?: 0L }
            } else {
                result
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val isAccountBlockedOrSuspended: StateFlow<AccountStatus?> = userProfile
        .combine(appConfig) { profile, _ ->
            if (isAdmin) null
            else when (val s = AccountStatus.safeValueOf(profile?.accountStatus)) {
                AccountStatus.BLOCKED, AccountStatus.SUSPENDED -> s
                AccountStatus.ACTIVE -> null
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val isMandatoryUpdateRequired: StateFlow<Boolean> = appConfig
        .combine(userProfile) { cfg, _ ->
            if (isAdmin) false
            else {
                val belowMin = compareVersions(AppConstants.CURRENT_APP_VERSION, cfg.minSupportedVersion) < 0
                val mandatoryBelowLatest = cfg.mandatoryUpdate &&
                    compareVersions(AppConstants.CURRENT_APP_VERSION, cfg.latestVersion) < 0
                belowMin || mandatoryBelowLatest
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), false)

    val isOptionalUpdateAvailable: StateFlow<Boolean> = appConfig
        .combine(isMandatoryUpdateRequired) { cfg, mandatory ->
            !mandatory && compareVersions(AppConstants.CURRENT_APP_VERSION, cfg.latestVersion) < 0
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), false)

    fun notifyNewItemsLocally(context: Context, list: List<AppNotification>, enabled: Boolean) {
        if (!seenNotifIdsInitialized) {
            knownNotifIds.addAll(list.map { it.id })
            seenNotifIdsInitialized = true
            return
        }
        val newItems = list.filter { it.id !in knownNotifIds }
        knownNotifIds.addAll(list.map { it.id })
        if (enabled) {
            newItems.take(2).forEach { notif ->
                FileTools.showLocalNotification(
                    context = context,
                    id = notif.id.hashCode(),
                    title = notif.title,
                    message = notif.message
                )
            }
        }
    }

    fun updateSearchFilter(transform: (SearchFilterState) -> SearchFilterState) {
        _searchFilter.value = transform(_searchFilter.value)
    }

    fun resetSearchFilters() {
        _searchFilter.value = SearchFilterState()
    }

    fun toggleSelectMaterial(materialId: String) {
        val current = _selectedMaterialIds.value
        _selectedMaterialIds.value = if (materialId in current) current - materialId else current + materialId
    }

    fun clearSelection() {
        _selectedMaterialIds.value = emptySet()
    }

    fun selectAllInList(ids: List<String>) {
        _selectedMaterialIds.value = ids.toSet()
    }

    fun cancelActiveDownload() {
        downloadCancelled.set(true)
        _activeDownload.value = _activeDownload.value?.copy(status = "CANCELLED")
    }

    fun openViewer(context: Context, material: StudyMaterial) {
        val fileType = MaterialFileType.safeValueOf(material.fileType)
        // Office docs and ZIP archives open externally or via download card without buffering into RAM
        if (fileType.isOfficeDoc || fileType == MaterialFileType.ZIP) {
            _viewerState.value = ViewerState(
                material = material,
                isLoading = false,
                tempFile = null,
                totalBytes = material.fileSizeBytes
            )
            return
        }
        // Guard huge images from OOM decoding inside BitmapFactory
        if (fileType.isImage && material.fileSizeBytes > AppConstants.MAX_IN_APP_IMAGE_DECODE_BYTES) {
            _viewerState.value = ViewerState(
                material = material,
                isLoading = false,
                tempFile = null,
                totalBytes = material.fileSizeBytes
            )
            return
        }

        _viewerState.value = ViewerState(
            material = material,
            isLoading = true,
            totalBytes = material.fileSizeBytes
        )
        viewModelScope.launch {
            val res = repository.fetchMaterialToTempFile(
                context = context,
                material = material,
                onProgress = { downloaded, total, _ ->
                    _viewerState.value = _viewerState.value?.let {
                        if (it.material.id == material.id) {
                            it.copy(downloadedBytes = downloaded, totalBytes = total)
                        } else it
                    }
                }
            )
            res.onSuccess { file ->
                _viewerState.value = ViewerState(
                    material = material,
                    isLoading = false,
                    tempFile = file,
                    downloadedBytes = file.length(),
                    totalBytes = maxOf(material.fileSizeBytes, file.length())
                )
            }.onFailure { err ->
                _viewerState.value = ViewerState(
                    material = material,
                    isLoading = false,
                    error = err.toFriendlyFirestoreMessage("Unable to open this file.")
                )
            }
        }
    }

    fun closeViewer() {
        _viewerState.value = null
    }

    fun downloadMaterial(context: Context, material: StudyMaterial, cachedFile: File? = null) {
        if (_isBusyDownloading.value) return
        downloadCancelled.set(false)
        viewModelScope.launch {
            _isBusyDownloading.value = true
            _downloadProgressText.value = "Preparing ${material.fileName}..."
            _activeDownload.value = DownloadTaskProgress(
                materialId = material.id,
                fileName = material.fileName,
                totalBytes = material.fileSizeBytes
            )
            try {
                val file = if (cachedFile != null && cachedFile.exists()) {
                    cachedFile
                } else {
                    repository.fetchMaterialToTempFile(
                        context = context,
                        material = material,
                        isCancelled = { downloadCancelled.get() },
                        onProgress = { downloaded, total, speed ->
                            val pct = ResumableUploadEngine.calculateProgressPercent(downloaded, total)
                            val sizeLabel = if (total > 0L) {
                                "${ResumableUploadEngine.formatMegabytes(downloaded)} / ${ResumableUploadEngine.formatMegabytes(total)} ($pct%)"
                            } else {
                                ResumableUploadEngine.formatMegabytes(downloaded)
                            }
                            _downloadProgressText.value = "Downloading ${material.fileName} — $sizeLabel"
                            _activeDownload.value = DownloadTaskProgress(
                                materialId = material.id,
                                fileName = material.fileName,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                speedBytesPerSec = speed
                            )
                        }
                    ).getOrElse { err ->
                        val msg = if (downloadCancelled.get()) "Download cancelled."
                        else err.toFriendlyFirestoreMessage("Download failed.")
                        _snackbarMessage.tryEmit(msg)
                        return@launch
                    }
                }
                _downloadProgressText.value = "Saving ${material.fileName} to Downloads..."
                val saveRes = FileTools.saveTempFileToDownloads(context, file, material.fileName, material.mimeType)
                saveRes.onSuccess { msg ->
                    repository.recordDownload(material.id)
                    _snackbarMessage.tryEmit(msg)
                }.onFailure { err ->
                    _snackbarMessage.tryEmit(err.message ?: "Could not save file.")
                }
            } finally {
                _isBusyDownloading.value = false
                _downloadProgressText.value = ""
                _activeDownload.value = null
            }
        }
    }

    fun downloadAsZip(context: Context, zipName: String, materials: List<StudyMaterial>) {
        if (_isBusyDownloading.value) return
        if (materials.isEmpty()) {
            _snackbarMessage.tryEmit("No files selected to download.")
            return
        }
        downloadCancelled.set(false)
        viewModelScope.launch {
            _isBusyDownloading.value = true
            try {
                val entries = mutableListOf<Pair<String, File>>()
                val downloadedIds = mutableListOf<String>()
                materials.forEachIndexed { idx, mat ->
                    if (downloadCancelled.get()) {
                        _snackbarMessage.tryEmit("ZIP download cancelled.")
                        return@launch
                    }
                    _downloadProgressText.value = "Fetching ${idx + 1}/${materials.size}: ${mat.fileName}"
                    _activeDownload.value = DownloadTaskProgress(
                        materialId = mat.id,
                        fileName = "${idx + 1}/${materials.size} ${mat.fileName}",
                        totalBytes = mat.fileSizeBytes
                    )
                    val res = repository.fetchMaterialToTempFile(
                        context = context,
                        material = mat,
                        isCancelled = { downloadCancelled.get() },
                        onProgress = { downloaded, total, speed ->
                            _activeDownload.value = DownloadTaskProgress(
                                materialId = mat.id,
                                fileName = "${idx + 1}/${materials.size} ${mat.fileName}",
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                speedBytesPerSec = speed
                            )
                        }
                    )
                    res.onSuccess { file ->
                        entries.add(mat.fileName to file)
                        downloadedIds.add(mat.id)
                    }
                }
                if (entries.isEmpty()) {
                    _snackbarMessage.tryEmit("Could not retrieve files for ZIP archive.")
                    return@launch
                }
                _downloadProgressText.value = "Creating $zipName..."
                val saveRes = FileTools.saveZipFilesToDownloads(context, zipName, entries)
                saveRes.onSuccess { msg ->
                    downloadedIds.forEach { repository.recordDownload(it) }
                    clearSelection()
                    _snackbarMessage.tryEmit("$msg (${entries.size} files)")
                }.onFailure { err ->
                    _snackbarMessage.tryEmit(err.message ?: "ZIP creation failed.")
                }
            } finally {
                _isBusyDownloading.value = false
                _downloadProgressText.value = ""
                _activeDownload.value = null
            }
        }
    }

    fun openMaterialExternally(context: Context, material: StudyMaterial, cachedFile: File? = null) {
        downloadCancelled.set(false)
        viewModelScope.launch {
            _isBusyDownloading.value = true
            _downloadProgressText.value = "Preparing ${material.fileName}..."
            try {
                val file = if (cachedFile != null && cachedFile.exists()) {
                    cachedFile
                } else {
                    repository.fetchMaterialToTempFile(
                        context = context,
                        material = material,
                        isCancelled = { downloadCancelled.get() },
                        onProgress = { downloaded, total, speed ->
                            val pct = ResumableUploadEngine.calculateProgressPercent(downloaded, total)
                            _downloadProgressText.value = if (total > 0L) "Loading $pct%..." else "Loading..."
                            _activeDownload.value = DownloadTaskProgress(
                                materialId = material.id,
                                fileName = material.fileName,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                speedBytesPerSec = speed
                            )
                        }
                    ).getOrElse { err ->
                        _snackbarMessage.tryEmit(err.toFriendlyFirestoreMessage("Unable to open file."))
                        return@launch
                    }
                }
                val openRes = FileTools.openExternally(context, file, material.mimeType)
                openRes.onFailure {
                    _snackbarMessage.tryEmit("No viewer app found for ${material.fileType} files.")
                }
            } finally {
                _isBusyDownloading.value = false
                _downloadProgressText.value = ""
                _activeDownload.value = null
            }
        }
    }

    fun markNotificationRead(notifId: String) {
        val notif = notifications.value.firstOrNull { it.id == notifId }
        val wasUnread = notifId !in readNotificationIds.value
        val isBroadcast = notif != null && notif.targetType != "USER"
        viewModelScope.launch {
            repository.markNotificationRead(currentUserId, notifId)
            if (wasUnread && isBroadcast) {
                repository.incrementBroadcastReadCount(notifId)
            }
        }
    }

    fun markAllNotificationsRead() {
        val unreadList = notifications.value.filter { it.id !in readNotificationIds.value }
        if (unreadList.isEmpty()) return
        viewModelScope.launch {
            repository.markAllNotificationsRead(currentUserId, unreadList.map { it.id }).onSuccess {
                unreadList.filter { it.targetType != "USER" }.forEach {
                    repository.incrementBroadcastReadCount(it.id)
                }
                _snackbarMessage.tryEmit("All notifications marked as read.")
            }
        }
    }

    fun openQueryThread(queryId: String) {
        activeQueryJob?.cancel()
        _activeQueryMessages.value = emptyList()
        if (queryId.isBlank()) return
        activeQueryJob = viewModelScope.launch {
            repository.markQueryReadByStudent(queryId)
            repository.observeQueryMessages(queryId)
                .catch { e -> handleStreamError("queryMessages", e) }
                .collect { _activeQueryMessages.value = it }
        }
    }

    fun closeQueryThread() {
        activeQueryJob?.cancel()
        activeQueryJob = null
        _activeQueryMessages.value = emptyList()
    }

    fun submitQuery(
        context: Context,
        semester: Int,
        category: String,
        subject: String,
        message: String,
        attachmentMeta: SelectedFileMeta?,
        onDone: () -> Unit
    ) {
        if (_isSubmittingCommunication.value) return
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastQuerySubmittedMs < AppConstants.QUERY_COOLDOWN_MS) {
            val waitSec = ((AppConstants.QUERY_COOLDOWN_MS - (nowMs - lastQuerySubmittedMs)) / 1000L).coerceAtLeast(1L)
            _snackbarMessage.tryEmit("Please wait ${waitSec}s before submitting another query.")
            return
        }
        val todayCount = studentQueries.value.count { q ->
            val createdMs = q.createdAt?.toDate()?.time ?: 0L
            nowMs - createdMs < 24L * 60L * 60L * 1000L
        }
        if (todayCount >= AppConstants.MAX_QUERIES_PER_DAY) {
            _snackbarMessage.tryEmit("Daily limit reached (${AppConstants.MAX_QUERIES_PER_DAY} queries per 24 hours).")
            return
        }

        viewModelScope.launch {
            _isSubmittingCommunication.value = true
            try {
                val queryId = "qry_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val uploadedAtt = if (attachmentMeta != null) {
                    val safeName = FileTools.sanitizeFileName(attachmentMeta.fileName).replace(' ', '_')
                    val path = "queries/$currentUserId/$queryId/$safeName"
                    val uploadRes = ResumableUploadEngine.uploadFromUriResumable(
                        context = context.applicationContext,
                        taskId = "qatt_$queryId",
                        uri = Uri.parse(attachmentMeta.uriString),
                        fileName = attachmentMeta.fileName,
                        fileType = attachmentMeta.fileType,
                        mimeType = attachmentMeta.mimeType,
                        totalSize = attachmentMeta.sizeBytes,
                        semester = semester,
                        category = category,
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
                            _snackbarMessage.tryEmit("Attachment upload failed: ${uploadRes.message}")
                            return@launch
                        }
                        else -> return@launch
                    }
                } else null

                val studentName = userProfile.value?.displayName?.takeIf { it.isNotBlank() }
                    ?: firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: "Student"
                val studentEmail = userProfile.value?.email?.takeIf { it.isNotBlank() }
                    ?: firebaseUser.email.orEmpty()

                repository.submitStudentQuery(
                    queryId = queryId,
                    studentName = studentName,
                    studentEmail = studentEmail,
                    semester = semester,
                    category = category,
                    subject = subject,
                    message = message,
                    attachment = uploadedAtt
                ).onSuccess { code ->
                    lastQuerySubmittedMs = System.currentTimeMillis()
                    _snackbarMessage.tryEmit("Query $code submitted successfully.")
                    onDone()
                }.onFailure { err ->
                    _snackbarMessage.tryEmit(err.toFriendlyFirestoreMessage("Could not submit query."))
                }
            } finally {
                _isSubmittingCommunication.value = false
            }
        }
    }

    fun replyToQuery(
        context: Context,
        query: StudentQuery,
        body: String,
        attachmentMeta: SelectedFileMeta?,
        onDone: () -> Unit
    ) {
        if (_isSubmittingCommunication.value) return
        viewModelScope.launch {
            _isSubmittingCommunication.value = true
            try {
                val uploadedAtt = if (attachmentMeta != null) {
                    val safeName = FileTools.sanitizeFileName(attachmentMeta.fileName).replace(' ', '_')
                    val msgKey = UUID.randomUUID().toString().replace("-", "").take(10)
                    val path = "queries/${query.studentUid}/${query.id}/${msgKey}_$safeName"
                    val uploadRes = ResumableUploadEngine.uploadFromUriResumable(
                        context = context.applicationContext,
                        taskId = "qmsg_${query.id}_$msgKey",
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
                            _snackbarMessage.tryEmit("Attachment upload failed: ${uploadRes.message}")
                            return@launch
                        }
                        else -> return@launch
                    }
                } else null

                val studentName = userProfile.value?.displayName?.takeIf { it.isNotBlank() }
                    ?: firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: "Student"
                val studentEmail = userProfile.value?.email?.takeIf { it.isNotBlank() }
                    ?: firebaseUser.email.orEmpty()

                repository.sendQueryMessage(
                    query = query,
                    senderName = studentName,
                    senderEmail = studentEmail,
                    senderRole = "STUDENT",
                    body = body,
                    attachment = uploadedAtt
                ).onSuccess {
                    onDone()
                }.onFailure { err ->
                    _snackbarMessage.tryEmit(err.toFriendlyFirestoreMessage("Could not send reply."))
                }
            } finally {
                _isSubmittingCommunication.value = false
            }
        }
    }

    fun openAttachment(context: Context, attachment: AttachmentInfo) {
        val fakeMaterial = StudyMaterial(
            id = "att_${attachment.name.hashCode()}",
            title = attachment.name,
            fileName = attachment.name,
            fileType = attachment.fileType.ifBlank { FileTools.inferFileType(attachment.name, attachment.mimeType) ?: "PDF" },
            mimeType = attachment.mimeType.ifBlank { FileTools.mimeTypeFor(attachment.fileType.ifBlank { "PDF" }) },
            fileSizeBytes = attachment.sizeBytes,
            storageMode = if (attachment.storagePath.isNotBlank()) com.example.data.StorageMode.FIREBASE_STORAGE.name else com.example.data.StorageMode.EXTERNAL_URL.name,
            storagePath = attachment.storagePath,
            externalUrl = attachment.url
        )
        openViewer(context, fakeMaterial)
    }

    private fun handleStreamError(tag: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Stream error on $tag", firestoreError ?: error)
    }

    private companion object {
        const val TAG = "LibraryVM"
        const val STOP_TIMEOUT = 5000L
    }
}
