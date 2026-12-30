package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppConstants
import com.example.data.AppNotification
import com.example.data.LoginLog
import com.example.data.NotificationType
import com.example.data.StudyCategory
import com.example.data.StudyFolder
import com.example.data.StudyMaterial
import com.example.ui.components.AppFooter
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.PillTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AntiqueGold
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.LinearProgressIndicator
import com.example.data.UploadHistoryEntry
import com.example.data.UploadStatus
import com.example.data.UploadTaskProgress
import com.example.util.FileTools
import com.example.util.ResumableUploadEngine
import com.example.util.SelectedFileMeta
import com.example.viewmodel.AdminStats
import kotlinx.coroutines.launch

@Composable
fun AdminOverviewTab(
    stats: AdminStats,
    materials: List<StudyMaterial>,
    loginLogs: List<LoginLog>,
    notifications: List<AppNotification>,
    onGoToContent: () -> Unit,
    onGoToUsers: () -> Unit,
    onGoToUpdates: () -> Unit,
    onSendAnnouncement: (String, String, Int, NotificationType, () -> Unit) -> Unit,
    onDeleteNotification: (String) -> Unit
) {
    var showAnnouncementDialog by remember { mutableStateOf(false) }
    val topDownloaded = remember(materials) {
        materials.sortedByDescending { it.downloadCount }.take(5)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SectionHeader(
                    title = "Analytics Overview",
                    subtitle = "Live statistics synced from Cloud Firestore"
                )
            }

            // KPI Grid
            item {
                val statPairs = listOf(
                    listOf("Registered Users" to "${stats.totalUsers}", "Active Users" to "${stats.activeUsers}"),
                    listOf("Uploaded PDFs" to "${stats.totalPdfs}", "Uploaded Images" to "${stats.totalImages}"),
                    listOf("Total Folders" to "${stats.totalFolders}", "Semesters" to "${stats.totalSemesters}"),
                    listOf("Total Downloads" to "${stats.totalDownloads}", "Blocked / Susp." to "${stats.blockedUsers + stats.suspendedUsers}")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    statPairs.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { (label, value) ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.height(2.dp))
                                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onGoToContent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Upload", maxLines = 1) }
                    OutlinedButton(
                        onClick = onGoToUsers,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Users", maxLines = 1) }
                    OutlinedButton(
                        onClick = { showAnnouncementDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Alert", maxLines = 1)
                    }
                }
            }

            // Most Downloaded Files
            item {
                SectionHeader(title = "Most Downloaded Files")
            }
            if (topDownloaded.isEmpty()) {
                item {
                    EmptyLibraryCard("No Uploads Yet", "Use the Content tab to upload PDFs, images, or syllabi.")
                }
            } else {
                items(topDownloaded, key = { it.id }) { mat ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mat.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Sem ${mat.semester} • ${mat.subject}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(label = "${mat.downloadCount} downloads", tone = PillTone.GOLD)
                        }
                    }
                }
            }

            // Recent Logins
            item { SectionHeader(title = "Recent Logins") }
            if (loginLogs.isEmpty()) {
                item {
                    Text("No login activity recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(loginLogs.take(4), key = { it.id }) { log ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.userName, style = MaterialTheme.typography.titleSmall)
                                Text("${log.userEmail} • ${FileTools.formatTimestamp(log.loginAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(
                                label = log.loginStatus,
                                tone = if (log.loginStatus == "SUCCESS") PillTone.SUCCESS else PillTone.DANGER
                            )
                        }
                    }
                }
            }

            // Published Notifications Management
            if (notifications.isNotEmpty()) {
                item { SectionHeader(title = "Broadcast History") }
                items(notifications.take(5), key = { it.id }) { notif ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(notif.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(notif.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                            IconButton(onClick = { onDeleteNotification(notif.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete notification", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item { AppFooter() }
        }
    }

    if (showAnnouncementDialog) {
        var title by remember { mutableStateOf("") }
        var msg by remember { mutableStateOf("") }
        var sem by remember { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { showAnnouncementDialog = false },
            title = { Text("Send Announcement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Message") }, minLines = 3)
                    Text("Semester (0 = All):", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(0, 1, 2, 3, 4, 5, 6)) { s ->
                            FilterChip(selected = sem == s, onClick = { sem = s }, label = { Text(if (s == 0) "All" else "S$s") })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank() && msg.isNotBlank()) {
                            onSendAnnouncement(title, msg, sem, NotificationType.ANNOUNCEMENT) {
                                showAnnouncementDialog = false
                            }
                        }
                    }
                ) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { showAnnouncementDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun AdminContentTab(
    materials: List<StudyMaterial>,
    folders: List<StudyFolder>,
    categories: List<StudyCategory>,
    uploadTasks: List<UploadTaskProgress>,
    uploadHistory: List<UploadHistoryEntry>,
    onEnqueueUploads: (List<SelectedFileMeta>, String, String, Int, String, String, String, String, Boolean, Boolean, () -> Unit) -> Unit,
    onEnqueueReplace: (String, SelectedFileMeta, Int, String, String, () -> Unit) -> Unit,
    onPauseUpload: (String) -> Unit,
    onResumeUpload: (String) -> Unit,
    onFallbackUpload: (String) -> Unit,
    onCancelUpload: (String) -> Unit,
    onDismissUpload: (String) -> Unit,
    onDeleteUploadHistory: (String) -> Unit,
    onAddExternal: (String, String, String, String, String, String, Int, String, String, String, String, String, Boolean, Boolean, () -> Unit) -> Unit,
    onUpdateMaterial: (String, String, String, String, Int, String, String, String, String, Boolean, () -> Unit) -> Unit,
    onTogglePublished: (StudyMaterial) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    onCreateFolder: (String, Int, String, String, String, () -> Unit) -> Unit,
    onRenameFolder: (String, String, String, () -> Unit) -> Unit,
    onDeleteFolderCascade: (String) -> Unit,
    onCreateCategory: (String, String, () -> Unit) -> Unit,
    onDeleteCategory: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val supportedMimeTypes = remember {
        arrayOf(
            "application/pdf",
            "image/*",
            "application/zip",
            "application/x-zip-compressed",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )
    }

    val categoryNames = remember(categories) {
        val list = categories.map { it.name }
        if (list.isEmpty()) AppConstants.DEFAULT_CATEGORIES else list
    }

    var showUploadDialog by remember { mutableStateOf(false) }
    var showExternalDialog by remember { mutableStateOf(false) }
    var fallbackPrefillTask by remember { mutableStateOf<UploadTaskProgress?>(null) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    var editingMaterial by remember { mutableStateOf<StudyMaterial?>(null) }
    var replacingMaterial by remember { mutableStateOf<StudyMaterial?>(null) }
    var renamingFolder by remember { mutableStateOf<StudyFolder?>(null) }
    var confirmDeleteMaterial by remember { mutableStateOf<StudyMaterial?>(null) }
    var confirmDeleteFolder by remember { mutableStateOf<StudyFolder?>(null) }

    var pendingFiles by remember { mutableStateOf<List<SelectedFileMeta>>(emptyList()) }
    var filePickerError by remember { mutableStateOf<String?>(null) }

    val multiFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            filePickerError = null
            val loaded = mutableListOf<SelectedFileMeta>()
            val errors = mutableListOf<String>()
            uris.forEach { uri ->
                FileTools.inspectDocumentMeta(context, uri)
                    .onSuccess { loaded.add(it) }
                    .onFailure { err -> errors.add(err.message ?: "Unsupported file.") }
            }
            if (errors.isNotEmpty()) {
                filePickerError = errors.joinToString("\n")
            }
            if (loaded.isNotEmpty()) {
                pendingFiles = loaded
                showUploadDialog = true
            }
        }
    }

    val replaceFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = replacingMaterial ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            filePickerError = null
            FileTools.inspectDocumentMeta(context, uri)
                .onSuccess { meta ->
                    onEnqueueReplace(
                        target.id,
                        meta,
                        target.semester.toInt(),
                        target.subject,
                        target.category
                    ) { replacingMaterial = null }
                }
                .onFailure { filePickerError = it.message }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = "Content Management",
                    subtitle = "Resumable cloud uploads up to 500 MB (PDF, Images, ZIP, DOC, PPT)"
                )
            }

            if (filePickerError != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                filePickerError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { filePickerError = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Dismiss error", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Action Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { multiFileLauncher.launch(supportedMimeTypes) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("admin_upload_files_button")
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload Files", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showExternalDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("admin_add_link_button")
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("HTTPS Link", maxLines = 1)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showFolderDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Folder", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showCategoryDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Category", maxLines = 1)
                        }
                    }
                }
            }

            // Active Resumable Upload Queue
            if (uploadTasks.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Upload Queue (${uploadTasks.size})",
                        subtitle = "Direct resumable transfers to Firebase Cloud Storage"
                    )
                }
                items(uploadTasks, key = { it.id }) { task ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        task.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${task.fileType} • Sem ${task.semester} • ${task.subject}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(
                                    label = task.status.name,
                                    tone = when (task.status) {
                                        UploadStatus.COMPLETED -> PillTone.SUCCESS
                                        UploadStatus.FAILED, UploadStatus.CANCELLED -> PillTone.DANGER
                                        UploadStatus.PAUSED -> PillTone.WARNING
                                        else -> PillTone.GOLD
                                    }
                                )
                            }

                            LinearProgressIndicator(
                                progress = { task.progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (task.status == UploadStatus.FAILED) MaterialTheme.colorScheme.error else AntiqueGold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${task.progressPercent}% • ${ResumableUploadEngine.formatMegabytes(task.uploadedBytes)} / ${ResumableUploadEngine.formatMegabytes(task.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Rem: ${ResumableUploadEngine.formatMegabytes(task.remainingBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (task.status == UploadStatus.UPLOADING) {
                                Text(
                                    text = "${ResumableUploadEngine.formatSpeed(task.speedBytesPerSec)} • ${ResumableUploadEngine.formatEta(task.etaSeconds)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            if (!task.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = task.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            if (task.isStorageUnavailable) {
                                val canUseFreeDbFallback = task.totalBytes <= AppConstants.MAX_FIRESTORE_FALLBACK_BYTES
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, AntiqueGold.copy(alpha = 0.7f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Firebase Storage Needs Blaze Plan — Free Options Ready",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (canUseFreeDbFallback) {
                                                "Your Firebase project is on the free Spark plan, so Cloud Storage asks for a billing card (Blaze). No upgrade needed:\n• Upload Free (≤10 MB): Saves directly to your free database.\n• Drive / Dropbox Link: Free up to 15 GB — auto-converted for in-app PDF viewing."
                                            } else {
                                                "This file is ${ResumableUploadEngine.formatMegabytes(task.totalBytes)} (over the 10 MB free database cap) and Cloud Storage requires Blaze billing. No upgrade needed:\n• Upload it to Google Drive ('Anyone with the link') or Dropbox and tap 'Drive / HTTPS Link' below — students view & download it natively inside DGC BCA."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (canUseFreeDbFallback) {
                                                item {
                                                    Button(
                                                        onClick = { onFallbackUpload(task.id) },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("fallback_firestore_upload")
                                                    ) {
                                                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Upload Free (≤10 MB)", maxLines = 1)
                                                    }
                                                }
                                            }
                                            item {
                                                if (canUseFreeDbFallback) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            fallbackPrefillTask = task
                                                            showExternalDialog = true
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("fallback_https_link")
                                                    ) {
                                                        Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Drive / HTTPS Link", maxLines = 1)
                                                    }
                                                } else {
                                                    Button(
                                                        onClick = {
                                                            fallbackPrefillTask = task
                                                            showExternalDialog = true
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("fallback_https_link")
                                                    ) {
                                                        Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Drive / HTTPS Link", maxLines = 1)
                                                    }
                                                }
                                            }
                                            item {
                                                OutlinedButton(
                                                    onClick = {
                                                        FileTools.openSafeWebUrl(context, AppConstants.FIREBASE_STORAGE_CONSOLE_URL)
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("open_firebase_storage_console")
                                                ) {
                                                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Open Console", maxLines = 1)
                                                }
                                            }
                                            item {
                                                OutlinedButton(
                                                    onClick = {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(
                                                            ClipData.newPlainText(
                                                                "Deploy storage.rules",
                                                                AppConstants.FIREBASE_STORAGE_DEPLOY_CMD
                                                            )
                                                        )
                                                        Toast.makeText(context, "Copied deploy command!", Toast.LENGTH_SHORT).show()
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("copy_storage_deploy_cmd")
                                                ) {
                                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Copy Command", maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when (task.status) {
                                    UploadStatus.UPLOADING, UploadStatus.QUEUED -> {
                                        IconButton(
                                            onClick = { onPauseUpload(task.id) },
                                            modifier = Modifier.testTag("pause_upload_${task.id}")
                                        ) {
                                            Icon(Icons.Outlined.Pause, contentDescription = "Pause upload")
                                        }
                                        IconButton(
                                            onClick = { onCancelUpload(task.id) },
                                            modifier = Modifier.testTag("cancel_upload_${task.id}")
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Cancel upload", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                    UploadStatus.PAUSED -> {
                                        IconButton(
                                            onClick = { onResumeUpload(task.id) },
                                            modifier = Modifier.testTag("resume_upload_${task.id}")
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume upload")
                                        }
                                        IconButton(
                                            onClick = { onCancelUpload(task.id) },
                                            modifier = Modifier.testTag("cancel_upload_${task.id}")
                                        ) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Cancel upload", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                    UploadStatus.FAILED -> {
                                        IconButton(
                                            onClick = { onResumeUpload(task.id) },
                                            modifier = Modifier.testTag("retry_upload_${task.id}")
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Retry upload")
                                        }
                                        IconButton(onClick = { onDismissUpload(task.id) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Dismiss upload")
                                        }
                                    }
                                    UploadStatus.COMPLETED, UploadStatus.CANCELLED -> {
                                        TextButton(onClick = { onDismissUpload(task.id) }) {
                                            Text("Clear")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Categories
            if (categories.isNotEmpty()) {
                item { Text("Categories (${categories.size})", style = MaterialTheme.typography.titleMedium) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories, key = { it.id }) { cat ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                                ) {
                                    Text(cat.name, style = MaterialTheme.typography.labelMedium)
                                    IconButton(onClick = { onDeleteCategory(cat.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Remove category ${cat.name}", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Folders
            item { SectionHeader(title = "Folders (${folders.size})") }
            if (folders.isEmpty()) {
                item {
                    Text("No folders created yet. Add semester or subject folders to organize files.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(folders, key = { it.id }) { folder ->
                    val count = materials.count { it.folderId == folder.id }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder.name, style = MaterialTheme.typography.titleSmall)
                                Text("Sem ${folder.semester} • ${folder.category} • $count files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { renamingFolder = folder }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Rename folder ${folder.name}", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { confirmDeleteFolder = folder }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete folder ${folder.name}", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Materials
            item { SectionHeader(title = "Uploaded Files (${materials.size})") }
            if (materials.isEmpty()) {
                item {
                    EmptyLibraryCard("No Study Files Yet", "Tap Upload Files for direct resumable uploads up to 500 MB (PDF, Image, ZIP, DOC, DOCX, PPT, PPTX) or add an HTTPS Link.")
                }
            } else {
                items(materials, key = { it.id }) { mat ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mat.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "Sem ${mat.semester} • ${mat.subject} • ${mat.category}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(
                                            label = if (mat.published) "PUBLISHED" else "HIDDEN",
                                            tone = if (mat.published) PillTone.SUCCESS else PillTone.WARNING
                                        )
                                        StatusPill(label = mat.fileType, tone = PillTone.NAVY)
                                        Text(FileTools.formatFileSize(mat.fileSizeBytes), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                IconButton(onClick = { onTogglePublished(mat) }) {
                                    Icon(
                                        if (mat.published) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (mat.published) "Unpublish" else "Publish",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { editingMaterial = mat }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit metadata", modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = {
                                    replacingMaterial = mat
                                    replaceFileLauncher.launch(supportedMimeTypes)
                                }) {
                                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Replace file", modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { confirmDeleteMaterial = mat }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Persistent Upload History
            if (uploadHistory.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Upload History (${uploadHistory.size})",
                        subtitle = "Recent large file transfer logs"
                    )
                }
                items(uploadHistory.take(15), key = { it.id }) { entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(entry.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${entry.fileType} • ${ResumableUploadEngine.formatMegabytes(entry.fileSizeBytes)} • Sem ${entry.semester} • ${FileTools.formatTimestamp(entry.createdAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.errorMessage.isNotBlank()) {
                                    Text(entry.errorMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                                }
                            }
                            StatusPill(
                                label = entry.status,
                                tone = when (entry.status) {
                                    "COMPLETED" -> PillTone.SUCCESS
                                    "FAILED", "CANCELLED" -> PillTone.DANGER
                                    else -> PillTone.WARNING
                                }
                            )
                            IconButton(onClick = { onDeleteUploadHistory(entry.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete history item", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            item { AppFooter() }
        }
    }

    // Upload Files Metadata Dialog
    if (showUploadDialog && pendingFiles.isNotEmpty()) {
        val totalSelectedBytes = pendingFiles.sumOf { it.sizeBytes }
        UploadMetadataDialog(
            titleLabel = "Upload ${pendingFiles.size} File${if (pendingFiles.size == 1) "" else "s"} (${ResumableUploadEngine.formatMegabytes(totalSelectedBytes)})",
            initialTitle = if (pendingFiles.size == 1) pendingFiles.first().titleSuggestion else "",
            categories = categoryNames,
            folders = folders,
            showExternalUrl = false,
            onDismiss = { showUploadDialog = false; pendingFiles = emptyList() },
            onSubmit = { title, desc, sem, subject, cat, year, folderId, _, published, notify, _ ->
                onEnqueueUploads(pendingFiles, title, desc, sem, subject, cat, year, folderId, published, notify) {
                    showUploadDialog = false
                    pendingFiles = emptyList()
                }
            }
        )
    }

    // Add External HTTPS / Google Drive / Dropbox Link Dialog
    if (showExternalDialog) {
        val prefill = fallbackPrefillTask
        UploadMetadataDialog(
            titleLabel = "Add Drive / HTTPS Document Link",
            initialTitle = prefill?.title.orEmpty(),
            initialSubject = prefill?.subject.orEmpty(),
            initialDescription = prefill?.description.orEmpty(),
            initialSemester = prefill?.semester ?: 1,
            initialCategory = prefill?.category?.takeIf { it.isNotBlank() },
            initialYear = prefill?.academicYear?.takeIf { it.isNotBlank() },
            initialFolderId = prefill?.folderId.orEmpty(),
            categories = categoryNames,
            folders = folders,
            showExternalUrl = true,
            onDismiss = {
                showExternalDialog = false
                fallbackPrefillTask = null
            },
            onSubmit = { title, desc, sem, subject, cat, year, folderId, dateLabel, published, notify, extUrl ->
                val directUrl = FileTools.normalizeDirectDownloadUrl(extUrl)
                val extFromUrl = extUrl.substringBefore('?').substringAfterLast('.', "").uppercase()
                val type = when {
                    extFromUrl in AppConstants.ALLOWED_FILE_TYPES -> extFromUrl
                    prefill != null && prefill.fileType in AppConstants.ALLOWED_FILE_TYPES -> prefill.fileType
                    else -> "PDF"
                }
                val fileName = "${title.replace(' ', '_')}.${type.lowercase()}"
                onAddExternal(
                    title, fileName, type, FileTools.mimeTypeFor(type), directUrl,
                    desc, sem, subject, cat, year, folderId, dateLabel, published, notify
                ) {
                    showExternalDialog = false
                    fallbackPrefillTask?.let { onDismissUpload(it.id) }
                    fallbackPrefillTask = null
                }
            }
        )
    }

    // Edit Material Metadata Dialog
    editingMaterial?.let { mat ->
        EditMaterialDialog(
            material = mat,
            categories = categoryNames,
            folders = folders,
            onDismiss = { editingMaterial = null },
            onSave = { title, fileName, desc, sem, subject, cat, year, folderId, pub ->
                onUpdateMaterial(mat.id, title, fileName, desc, sem, subject, cat, year, folderId, pub) {
                    editingMaterial = null
                }
            }
        )
    }

    // Create Folder Dialog
    if (showFolderDialog) {
        var name by remember { mutableStateOf("") }
        var subject by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var sem by remember { mutableIntStateOf(1) }
        var cat by remember { mutableStateOf(categoryNames.first()) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder Name") }, singleLine = true)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject (Optional)") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                    Text("Semester", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AppConstants.SEMESTERS) { s ->
                            FilterChip(selected = sem == s, onClick = { sem = s }, label = { Text("S$s") })
                        }
                    }
                    Text("Category", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categoryNames) { c ->
                            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onCreateFolder(name, sem, cat, subject, desc) { showFolderDialog = false }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") } }
        )
    }

    // Rename Folder Dialog
    renamingFolder?.let { folder ->
        var name by remember { mutableStateOf(folder.name) }
        var desc by remember { mutableStateOf(folder.description) }
        AlertDialog(
            onDismissRequest = { renamingFolder = null },
            title = { Text("Rename Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(onClick = { onRenameFolder(folder.id, name, desc) { renamingFolder = null } }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renamingFolder = null }) { Text("Cancel") } }
        )
    }

    // Add Category Dialog
    if (showCategoryDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("Create Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) onCreateCategory(name, desc) { showCategoryDialog = false }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showCategoryDialog = false }) { Text("Cancel") } }
        )
    }

    // Confirm Delete Material
    confirmDeleteMaterial?.let { mat ->
        AlertDialog(
            onDismissRequest = { confirmDeleteMaterial = null },
            title = { Text("Delete Permanently?") },
            text = { Text("Delete \"${mat.title}\" permanently? It will disappear immediately from all student devices.") },
            confirmButton = {
                Button(
                    onClick = { onDeleteMaterial(mat.id); confirmDeleteMaterial = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteMaterial = null }) { Text("Cancel") } }
        )
    }

    // Confirm Cascade Delete Folder
    confirmDeleteFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { confirmDeleteFolder = null },
            title = { Text("Delete Folder & Files?") },
            text = { Text("Deleting \"${folder.name}\" will permanently remove all study files inside it from student access.") },
            confirmButton = {
                Button(
                    onClick = { onDeleteFolderCascade(folder.id); confirmDeleteFolder = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete All") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteFolder = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun UploadMetadataDialog(
    titleLabel: String,
    initialTitle: String,
    initialSubject: String = "",
    initialDescription: String = "",
    initialSemester: Int = 1,
    initialCategory: String? = null,
    initialYear: String? = null,
    initialFolderId: String = "",
    categories: List<String>,
    folders: List<StudyFolder>,
    showExternalUrl: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        title: String,
        desc: String,
        semester: Int,
        subject: String,
        category: String,
        year: String,
        folderId: String,
        dateLabel: String,
        published: Boolean,
        notify: Boolean,
        externalUrl: String
    ) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var subject by remember { mutableStateOf(initialSubject) }
    var desc by remember { mutableStateOf(initialDescription) }
    var year by remember { mutableStateOf(initialYear ?: AppConstants.ACADEMIC_YEARS.first()) }
    var dateLabel by remember { mutableStateOf(FileTools.todayDateLabel()) }
    var extUrl by remember { mutableStateOf("") }
    var sem by remember { mutableIntStateOf(initialSemester.coerceIn(1, 6)) }
    var cat by remember { mutableStateOf(initialCategory ?: categories.firstOrNull() ?: AppConstants.DEFAULT_CATEGORIES.first()) }
    var folderId by remember { mutableStateOf(initialFolderId) }
    var published by remember { mutableStateOf(true) }
    var notify by remember { mutableStateOf(true) }

    val matchingFolders = folders.filter { it.semester.toInt() == sem }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titleLabel) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showExternalUrl) {
                    OutlinedTextField(
                        value = extUrl,
                        onValueChange = { extUrl = it },
                        label = { Text("Google Drive / Dropbox / HTTPS URL") },
                        singleLine = true
                    )
                    Text(
                        text = "Tip: Paste any Google Drive ('Anyone with the link') or Dropbox share link — it converts automatically for native in-app PDF viewing & downloads.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title / Paper Name") }, singleLine = true)
                OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject Name *") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description (Optional)") })
                OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Academic Year") }, singleLine = true)
                OutlinedTextField(value = dateLabel, onValueChange = { dateLabel = it }, label = { Text("Upload Date Label") }, singleLine = true)

                Text("Semester", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppConstants.SEMESTERS) { s ->
                        FilterChip(selected = sem == s, onClick = { sem = s; folderId = "" }, label = { Text("S$s") })
                    }
                }
                Text("Category", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { c ->
                        FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                    }
                }
                if (matchingFolders.isNotEmpty()) {
                    Text("Folder (Optional)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = folderId.isEmpty(), onClick = { folderId = "" }, label = { Text("None") })
                        }
                        items(matchingFolders) { f ->
                            FilterChip(selected = folderId == f.id, onClick = { folderId = f.id }, label = { Text(f.name) })
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Publish immediately", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = published, onCheckedChange = { published = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notify all students", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = notify, onCheckedChange = { notify = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedUrl = FileTools.normalizeDirectDownloadUrl(extUrl)
                    val urlOk = !showExternalUrl || (normalizedUrl.isNotBlank() && FileTools.isSafeHttpsUrl(normalizedUrl))
                    if (subject.isNotBlank() && urlOk && (!showExternalUrl || title.isNotBlank())) {
                        onSubmit(title, desc, sem, subject, cat, year, folderId, dateLabel, published, notify, extUrl)
                    }
                }
            ) { Text("Save & Sync") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditMaterialDialog(
    material: StudyMaterial,
    categories: List<String>,
    folders: List<StudyFolder>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int, String, String, String, String, Boolean) -> Unit
) {
    var title by remember { mutableStateOf(material.title) }
    var fileName by remember { mutableStateOf(material.fileName) }
    var subject by remember { mutableStateOf(material.subject) }
    var desc by remember { mutableStateOf(material.description) }
    var year by remember { mutableStateOf(material.academicYear) }
    var sem by remember { mutableIntStateOf(material.semester.toInt()) }
    var cat by remember { mutableStateOf(material.category) }
    var folderId by remember { mutableStateOf(material.folderId) }
    var published by remember { mutableStateOf(material.published) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit / Move Document") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("File Name") }, singleLine = true)
                OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Academic Year") }, singleLine = true)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppConstants.SEMESTERS) { s ->
                        FilterChip(selected = sem == s, onClick = { sem = s }, label = { Text("S$s") })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { c ->
                        FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                    }
                }
                val matching = folders.filter { it.semester.toInt() == sem }
                if (matching.isNotEmpty()) {
                    Text("Move to Folder", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(selected = folderId.isEmpty(), onClick = { folderId = "" }, label = { Text("None") }) }
                        items(matching) { f -> FilterChip(selected = folderId == f.id, onClick = { folderId = f.id }, label = { Text(f.name) }) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Published", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = published, onCheckedChange = { published = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank() && subject.isNotBlank()) {
                    onSave(title, fileName, desc, sem, subject, cat, year, folderId, published)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
