package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AccountStatus
import com.example.data.AppConstants
import com.example.data.AppNotification
import com.example.data.AttachmentInfo
import com.example.data.NotificationType
import com.example.data.QueryMessage
import com.example.data.QueryStatus
import com.example.data.StudentQuery
import com.example.data.UserProfile
import com.example.ui.components.AppFooter
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.PillTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AntiqueGold
import com.example.util.FileTools
import com.example.util.SelectedFileMeta
import com.example.viewmodel.CommunicationStats
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminNotificationsTab(
    notifications: List<AppNotification>,
    commStats: CommunicationStats,
    users: List<UserProfile>,
    onSaveNotification: (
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
    ) -> Unit,
    onPublishNow: (AppNotification) -> Unit,
    onDeleteNotification: (String, String) -> Unit
) {
    var filterMode by remember { mutableStateOf("All") }
    var editorTarget by remember { mutableStateOf<AppNotification?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val nowMs = System.currentTimeMillis()
    val filtered = remember(notifications, filterMode) {
        when (filterMode) {
            "Published" -> notifications.filter { it.published && (it.scheduledAt == null || it.scheduledAt.toDate().time <= nowMs) }
            "Scheduled" -> notifications.filter { it.scheduledAt != null && it.scheduledAt.toDate().time > nowMs }
            "Drafts" -> notifications.filter { !it.published }
            "Important" -> notifications.filter { it.isImportant }
            else -> notifications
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
                    title = "Notification Management",
                    subtitle = "Broadcast, schedule, target semesters or individual students, and track reads"
                )
            }

            // KPI Summary
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactStatCard("Published", "${commStats.publishedNotifications}", Modifier.weight(1f))
                    CompactStatCard("Reads", "${commStats.totalNotificationReads}", Modifier.weight(1f))
                    CompactStatCard("Scheduled", "${commStats.scheduledNotifications}", Modifier.weight(1f))
                    CompactStatCard("Important", "${commStats.importantNotifications}", Modifier.weight(1f))
                }
            }

            item {
                Button(
                    onClick = {
                        editorTarget = null
                        showEditor = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_create_notif_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create Notification / Announcement")
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All", "Published", "Scheduled", "Drafts", "Important")) { f ->
                        FilterChip(
                            selected = filterMode == f,
                            onClick = { filterMode = f },
                            label = { Text(f) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        title = "No Notifications Found",
                        subtitle = "Tap \"Create Notification / Announcement\" above to publish an update to DGC BCA students."
                    )
                }
            } else {
                items(filtered, key = { it.id }) { notif ->
                    val isScheduledFuture = notif.scheduledAt != null && notif.scheduledAt.toDate().time > nowMs
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (notif.isImportant) 1.5.dp else 1.dp,
                                color = if (notif.isImportant) AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(14.dp)
                            ),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (notif.isImportant) {
                                        Icon(Icons.Outlined.PriorityHigh, contentDescription = "Important", tint = AntiqueGold, modifier = Modifier.size(16.dp))
                                    }
                                    StatusPill(
                                        label = notif.category.ifBlank { NotificationType.safeValueOf(notif.type).categoryLabel },
                                        tone = if (notif.isImportant) PillTone.DANGER else PillTone.NAVY
                                    )
                                    val targetLabel = when {
                                        notif.targetType == "USER" -> "1 Student"
                                        notif.targetType == "SEMESTERS" && notif.targetSemesters.isNotEmpty() ->
                                            "Sem ${notif.targetSemesters.joinToString(",")}"
                                        notif.semester in 1L..6L -> "Sem ${notif.semester}"
                                        else -> "All Students"
                                    }
                                    StatusPill(label = targetLabel, tone = PillTone.NAVY)
                                }
                                when {
                                    !notif.published -> StatusPill(label = "DRAFT", tone = PillTone.WARNING)
                                    isScheduledFuture -> StatusPill(label = "SCHEDULED", tone = PillTone.GOLD)
                                    else -> StatusPill(label = "LIVE", tone = PillTone.SUCCESS)
                                }
                            }

                            Text(notif.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                notif.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (notif.hasAttachment) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(14.dp), tint = AntiqueGold)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "${notif.attachmentName} (${FileTools.formatFileSize(notif.attachmentSizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            if (isScheduledFuture) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = AntiqueGold)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Scheduled: ${FileTools.formatTimestamp(notif.scheduledAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AntiqueGold
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "${notif.readCount} read${if (notif.readCount == 1L) "" else "s"} • ${FileTools.formatTimestamp(notif.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    if (!notif.published || isScheduledFuture) {
                                        TextButton(onClick = { onPublishNow(notif) }) {
                                            Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Send Now")
                                        }
                                    }
                                    IconButton(onClick = {
                                        editorTarget = notif
                                        showEditor = true
                                    }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit notification")
                                    }
                                    IconButton(onClick = { onDeleteNotification(notif.id, notif.targetUserId) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete notification", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { AppFooter() }
        }
    }

    if (showEditor) {
        CreateEditNotificationDialog(
            existing = editorTarget,
            users = users,
            onDismiss = { showEditor = false },
            onSave = { title, message, category, type, targetType, targetSemesters, targetUid, targetEmail, isImportant, published, scheduledAt, newAtt, keepExistingAtt ->
                onSaveNotification(
                    editorTarget, title, message, category, type, targetType, targetSemesters,
                    targetUid, targetEmail, isImportant, published, scheduledAt, newAtt, keepExistingAtt
                ) {
                    showEditor = false
                }
            }
        )
    }
}

@Composable
private fun CreateEditNotificationDialog(
    existing: AppNotification?,
    users: List<UserProfile>,
    onDismiss: () -> Unit,
    onSave: (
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
        keepExistingAttachment: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var message by remember { mutableStateOf(existing?.message.orEmpty()) }
    var category by remember {
        mutableStateOf(
            existing?.category?.takeIf { it.isNotBlank() }
                ?: AppConstants.NOTIFICATION_CATEGORIES.first()
        )
    }
    var isImportant by remember { mutableStateOf(existing?.isImportant ?: false) }
    var targetType by remember { mutableStateOf(existing?.targetType?.ifBlank { "ALL" } ?: "ALL") }
    var selectedSemesters by remember {
        mutableStateOf(
            existing?.targetSemesters?.map { it.toInt() }?.toSet()
                ?: if (existing != null && existing.semester in 1L..6L) setOf(existing.semester.toInt()) else setOf(1)
        )
    }
    var selectedUserUid by remember { mutableStateOf(existing?.targetUserId.orEmpty()) }
    var selectedUserEmail by remember { mutableStateOf(existing?.targetUserEmail.orEmpty()) }
    var userSearch by remember { mutableStateOf("") }

    var scheduleOption by remember { mutableIntStateOf(0) } // 0 = Now, 1 = +1h, 2 = +24h, 3 = Custom, 4 = Draft
    var customScheduleInput by remember { mutableStateOf("") }

    var newAttachment by remember { mutableStateOf<SelectedFileMeta?>(null) }
    var keepExistingAttachment by remember { mutableStateOf(existing?.hasAttachment == true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = FileTools.inspectDocumentMeta(context, uri)
                res.onSuccess {
                    newAttachment = it
                    keepExistingAttachment = false
                    errorMsg = null
                }.onFailure {
                    errorMsg = it.message ?: "Unsupported file format."
                }
            }
        }
    }

    val matchingUsers = remember(users, userSearch) {
        val q = userSearch.trim().lowercase()
        users.filter {
            q.isEmpty() || it.email.lowercase().contains(q) || it.displayName.lowercase().contains(q)
        }.take(6)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(16.dp)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (existing == null) "Create Notification" else "Edit Notification",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; errorMsg = null },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_notif_title_input")
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it; errorMsg = null },
                        label = { Text("Message") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_notif_message_input")
                    )

                    Text("Category", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AppConstants.NOTIFICATION_CATEGORIES) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Mark as Important Notice", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isImportant, onCheckedChange = { isImportant = it })
                    }

                    Text("Target Audience", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf("ALL" to "All Students", "SEMESTERS" to "Selected Semesters", "USER" to "Individual Student")
                        ) { (key, label) ->
                            FilterChip(
                                selected = targetType == key,
                                onClick = { targetType = key },
                                enabled = existing == null || existing.targetType == key,
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    if (targetType == "SEMESTERS") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AppConstants.SEMESTERS) { sem ->
                                val picked = sem in selectedSemesters
                                FilterChip(
                                    selected = picked,
                                    onClick = {
                                        selectedSemesters = if (picked) {
                                            (selectedSemesters - sem).ifEmpty { setOf(sem) }
                                        } else selectedSemesters + sem
                                    },
                                    label = { Text("Sem $sem") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    } else if (targetType == "USER") {
                        OutlinedTextField(
                            value = userSearch,
                            onValueChange = { userSearch = it },
                            label = { Text("Search student by email or name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (selectedUserEmail.isNotBlank()) {
                            StatusPill(label = "Selected: $selectedUserEmail", tone = PillTone.GOLD)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            matchingUsers.forEach { u ->
                                OutlinedButton(
                                    onClick = {
                                        selectedUserUid = u.id
                                        selectedUserEmail = u.email
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text("${u.displayName} (${u.email})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Text("Delivery Schedule", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                0 to "Send Now",
                                1 to "+1 Hour",
                                2 to "+1 Day",
                                3 to "Custom Date",
                                4 to "Save Draft"
                            )
                        ) { (id, label) ->
                            FilterChip(
                                selected = scheduleOption == id,
                                onClick = { scheduleOption = id },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    if (scheduleOption == 3) {
                        OutlinedTextField(
                            value = customScheduleInput,
                            onValueChange = { customScheduleInput = it },
                            label = { Text("Schedule (YYYY-MM-DD HH:mm)") },
                            placeholder = { Text("2026-12-31 10:00") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Attachment
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (newAttachment == null && !keepExistingAttachment) "Attach PDF / Image / Doc" else "Replace Attachment")
                        }
                        if (newAttachment != null || keepExistingAttachment) {
                            IconButton(onClick = { newAttachment = null; keepExistingAttachment = false }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove attachment")
                            }
                        }
                    }
                    when {
                        newAttachment != null -> Text(
                            "New attachment: ${newAttachment!!.fileName} (${FileTools.formatFileSize(newAttachment!!.sizeBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        keepExistingAttachment && existing != null -> Text(
                            "Existing: ${existing.attachmentName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    errorMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.isBlank() || message.isBlank()) {
                                errorMsg = "Title and message are required."
                                return@Button
                            }
                            if (targetType == "USER" && selectedUserUid.isBlank()) {
                                errorMsg = "Please select a student recipient."
                                return@Button
                            }
                            val nowMs = System.currentTimeMillis()
                            val scheduledTs: Timestamp? = when (scheduleOption) {
                                1 -> Timestamp(Date(nowMs + 3600_000L))
                                2 -> Timestamp(Date(nowMs + 86_400_000L))
                                3 -> {
                                    val parsed = try {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(customScheduleInput.trim())
                                    } catch (_: Exception) { null }
                                    if (parsed == null) {
                                        errorMsg = "Use format YYYY-MM-DD HH:mm."
                                        return@Button
                                    }
                                    Timestamp(parsed)
                                }
                                else -> null
                            }
                            val isPublished = scheduleOption != 4
                            val notifType = if (isImportant) NotificationType.IMPORTANT
                            else NotificationType.fromCategoryLabel(category)
                            onSave(
                                title, message, category, notifType, targetType,
                                selectedSemesters.toList(), selectedUserUid, selectedUserEmail,
                                isImportant, isPublished, scheduledTs, newAttachment, keepExistingAttachment
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_save_notif_button")
                    ) {
                        Text(if (scheduleOption == 4) "Save Draft" else if (scheduleOption == 0) "Publish Now" else "Schedule")
                    }
                }
            }
        }
    }
}

@Composable
fun AdminQueriesTab(
    queries: List<StudentQuery>,
    commStats: CommunicationStats,
    activeQueryMessages: List<QueryMessage>,
    users: List<UserProfile>,
    isWorking: Boolean,
    onOpenQueryThread: (String) -> Unit,
    onCloseQueryThread: () -> Unit,
    onReplyToQuery: (StudentQuery, String, SelectedFileMeta?, () -> Unit) -> Unit,
    onUpdateQueryStatus: (String, QueryStatus) -> Unit,
    onDeleteQuery: (String) -> Unit,
    onOpenAttachment: (AttachmentInfo) -> Unit,
    onBlockUser: (UserProfile, AccountStatus, String) -> Unit
) {
    var searchEmail by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var activeQuery by remember { mutableStateOf<StudentQuery?>(null) }
    var blockTargetQuery by remember { mutableStateOf<StudentQuery?>(null) }
    var blockReason by remember { mutableStateOf("Misuse of Student Query System") }

    LaunchedEffect(queries, activeQuery?.id) {
        val currentId = activeQuery?.id ?: return@LaunchedEffect
        val refreshed = queries.firstOrNull { it.id == currentId }
        if (refreshed != null) activeQuery = refreshed
    }

    val filtered = remember(queries, searchEmail, statusFilter, categoryFilter) {
        val q = searchEmail.trim().lowercase()
        queries.filter { item ->
            val matchesSearch = q.isEmpty() ||
                item.studentEmail.lowercase().contains(q) ||
                item.studentName.lowercase().contains(q) ||
                item.queryCode.lowercase().contains(q) ||
                item.subject.lowercase().contains(q)
            val matchesStatus = statusFilter == "ALL" || item.status.equals(statusFilter, ignoreCase = true)
            val matchesCat = categoryFilter == "ALL" || item.category.equals(categoryFilter, ignoreCase = true)
            matchesSearch && matchesStatus && matchesCat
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
                    title = "Student Queries",
                    subtitle = "Respond to student questions, resolve tickets, or moderate spam"
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactStatCard("Total", "${commStats.totalQueries}", Modifier.weight(1f))
                    CompactStatCard("New", "${commStats.newQueries}", Modifier.weight(1f))
                    CompactStatCard("Pending", "${commStats.pendingQueries}", Modifier.weight(1f))
                    CompactStatCard("Resolved", "${commStats.resolvedQueries}", Modifier.weight(1f))
                }
            }

            item {
                OutlinedTextField(
                    value = searchEmail,
                    onValueChange = { searchEmail = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    label = { Text("Search by student email, name, or query ID") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_query_search")
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "NEW", "IN_PROGRESS", "REPLIED", "RESOLVED")) { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text(st.replace('_', ' ')) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL") + AppConstants.QUERY_CATEGORIES) { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = cat },
                            label = { Text(if (cat == "ALL") "All Categories" else cat, maxLines = 1) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        title = "No Student Queries",
                        subtitle = "Queries submitted from the student \"Ask Your Query\" section will appear here in real time."
                    )
                }
            } else {
                items(filtered, key = { it.id }) { q ->
                    QuerySummaryCard(
                        query = q,
                        showStudentIdentity = true,
                        highlightUnread = q.hasUnreadAdminMessage,
                        onClick = {
                            activeQuery = q
                            onOpenQueryThread(q.id)
                        }
                    )
                }
            }

            item { AppFooter() }
        }
    }

    activeQuery?.let { q ->
        QueryConversationDialog(
            query = q,
            messages = activeQueryMessages,
            isAdminView = true,
            isWorking = isWorking,
            onDismiss = {
                activeQuery = null
                onCloseQueryThread()
            },
            onSendReply = { text, att, onDone ->
                onReplyToQuery(q, text, att, onDone)
            },
            onOpenAttachment = onOpenAttachment,
            onUpdateStatus = { status -> onUpdateQueryStatus(q.id, status) },
            onDeleteQuery = { onDeleteQuery(q.id) },
            onBlockStudent = { blockTargetQuery = q }
        )
    }

    blockTargetQuery?.let { targetQ ->
        val matchedUser = users.firstOrNull { it.id == targetQ.studentUid || it.email.equals(targetQ.studentEmail, true) }
        AlertDialog(
            onDismissRequest = { blockTargetQuery = null },
            title = { Text("Block Student Account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Block ${targetQ.studentName} (${targetQ.studentEmail}) from accessing DGC BCA?")
                    OutlinedTextField(
                        value = blockReason,
                        onValueChange = { blockReason = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (matchedUser != null) {
                            onBlockUser(matchedUser, AccountStatus.BLOCKED, blockReason)
                        }
                        blockTargetQuery = null
                    },
                    enabled = matchedUser != null,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Block User") }
            },
            dismissButton = {
                TextButton(onClick = { blockTargetQuery = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CompactStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
