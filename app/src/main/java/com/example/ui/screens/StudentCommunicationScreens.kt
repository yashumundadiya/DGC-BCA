package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppConstants
import com.example.data.AppNotification
import com.example.data.AttachmentInfo
import com.example.data.NotificationType
import com.example.data.QueryMessage
import com.example.data.QueryStatus
import com.example.data.StudentQuery
import com.example.data.StudyMaterial
import com.example.ui.components.AppFooter
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.PillTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.AntiqueGoldLight
import com.example.util.FileTools
import com.example.util.SelectedFileMeta
import kotlinx.coroutines.launch

@Composable
fun AlertsAndCommunicationScreen(
    notifications: List<AppNotification>,
    readIds: Set<String>,
    queries: List<StudentQuery>,
    activeQueryMessages: List<QueryMessage>,
    unreadQueryReplies: Int,
    materials: List<StudyMaterial>,
    isSubmitting: Boolean,
    localAlertsEnabled: Boolean,
    onToggleLocalAlerts: (Boolean) -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenMaterial: (StudyMaterial) -> Unit,
    onOpenAttachment: (AttachmentInfo) -> Unit,
    onSubmitQuery: (Int, String, String, String, SelectedFileMeta?, () -> Unit) -> Unit,
    onOpenQueryThread: (String) -> Unit,
    onCloseQueryThread: () -> Unit,
    onReplyToQuery: (StudentQuery, String, SelectedFileMeta?, () -> Unit) -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Notifications, 1 = Ask Your Query
    var activeQuery by remember { mutableStateOf<StudentQuery?>(null) }

    val unreadNotifCount = remember(notifications, readIds) {
        notifications.count { it.id !in readIds }
    }

    // Keep activeQuery fresh if updated in Firestore
    LaunchedEffect(queries, activeQuery?.id) {
        val currentId = activeQuery?.id ?: return@LaunchedEffect
        val refreshed = queries.firstOrNull { it.id == currentId }
        if (refreshed != null) activeQuery = refreshed
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            // Segmented Switcher: Notifications | Ask Your Query
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SegmentedCommTab(
                        label = "Notifications",
                        badgeCount = unreadNotifCount,
                        selected = selectedSection == 0,
                        testTag = "comm_tab_notifications",
                        onClick = { selectedSection = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    SegmentedCommTab(
                        label = "Ask Your Query",
                        badgeCount = unreadQueryReplies,
                        selected = selectedSection == 1,
                        testTag = "comm_tab_queries",
                        onClick = { selectedSection = 1 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (selectedSection == 0) {
                NotificationCentreSection(
                    notifications = notifications,
                    readIds = readIds,
                    materials = materials,
                    localAlertsEnabled = localAlertsEnabled,
                    onToggleLocalAlerts = onToggleLocalAlerts,
                    onMarkRead = onMarkRead,
                    onMarkAllRead = onMarkAllRead,
                    onOpenMaterial = onOpenMaterial,
                    onOpenAttachment = onOpenAttachment,
                    onOpenQueryById = { qId ->
                        val q = queries.firstOrNull { it.id == qId }
                        if (q != null) {
                            activeQuery = q
                            onOpenQueryThread(q.id)
                        } else {
                            selectedSection = 1
                        }
                    },
                    onOpenAskQuery = { selectedSection = 1 }
                )
            } else {
                AskYourQuerySection(
                    queries = queries,
                    isSubmitting = isSubmitting,
                    onSubmitQuery = onSubmitQuery,
                    onOpenQuery = { q ->
                        activeQuery = q
                        onOpenQueryThread(q.id)
                    }
                )
            }
        }
    }

    activeQuery?.let { q ->
        QueryConversationDialog(
            query = q,
            messages = activeQueryMessages,
            isAdminView = false,
            isWorking = isSubmitting,
            onDismiss = {
                activeQuery = null
                onCloseQueryThread()
            },
            onSendReply = { text, att, onSent ->
                onReplyToQuery(q, text, att, onSent)
            },
            onOpenAttachment = onOpenAttachment,
            onUpdateStatus = null,
            onDeleteQuery = null,
            onBlockStudent = null
        )
    }
}

@Composable
private fun SegmentedCommTab(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeCount > 0) {
                Spacer(Modifier.width(6.dp))
                Badge(
                    containerColor = AntiqueGold,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text("$badgeCount")
                }
            }
        }
    }
}

@Composable
private fun NotificationCentreSection(
    notifications: List<AppNotification>,
    readIds: Set<String>,
    materials: List<StudyMaterial>,
    localAlertsEnabled: Boolean,
    onToggleLocalAlerts: (Boolean) -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenMaterial: (StudyMaterial) -> Unit,
    onOpenAttachment: (AttachmentInfo) -> Unit,
    onOpenQueryById: (String) -> Unit,
    onOpenAskQuery: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    val filterCategories = remember { listOf("All") + AppConstants.NOTIFICATION_CATEGORIES }

    val filteredNotifications = remember(notifications, selectedCategory) {
        if (selectedCategory == "All") notifications
        else notifications.filter { notif ->
            val mappedLabel = NotificationType.safeValueOf(notif.type).categoryLabel
            notif.category.equals(selectedCategory, ignoreCase = true) ||
                mappedLabel.equals(selectedCategory, ignoreCase = true)
        }
    }
    val unreadCount = remember(notifications, readIds) { notifications.count { it.id !in readIds } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Notification Centre",
                subtitle = if (unreadCount > 0) "$unreadCount unread updates from DGC BCA" else "All caught up",
                actionLabel = if (unreadCount > 0) "Mark all read" else null,
                onActionClick = onMarkAllRead
            )
        }

        // Optional Push/Device Alert Preference Toggle
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = AntiqueGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Optional Device Alerts", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Maintenance, update & security notices always stay visible here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = localAlertsEnabled,
                        onCheckedChange = onToggleLocalAlerts,
                        modifier = Modifier.testTag("notif_alerts_toggle")
                    )
                }
            }
        }

        // Category Filter Chips (all 8 categories)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filterCategories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("notif_cat_${cat.lowercase().replace(' ', '_')}")
                    )
                }
            }
        }

        if (filteredNotifications.isEmpty()) {
            item {
                EmptyLibraryCard(
                    title = "No Notifications Here",
                    subtitle = if (selectedCategory == "All") {
                        "Announcements, exam updates, new study materials, and replies to your queries will appear here."
                    } else {
                        "No updates found under \"$selectedCategory\"."
                    }
                )
            }
        } else {
            items(filteredNotifications, key = { it.id }) { notif ->
                val isRead = notif.id in readIds
                val linkedMaterial = remember(notif.materialId, materials) {
                    if (notif.materialId.isNotBlank()) materials.firstOrNull { it.id == notif.materialId } else null
                }
                NotificationCard(
                    notif = notif,
                    isRead = isRead,
                    hasLinkedMaterial = linkedMaterial != null,
                    onMarkRead = { if (!isRead) onMarkRead(notif.id) },
                    onViewDocument = {
                        if (!isRead) onMarkRead(notif.id)
                        when {
                            linkedMaterial != null -> onOpenMaterial(linkedMaterial)
                            notif.hasAttachment -> onOpenAttachment(
                                AttachmentInfo(
                                    name = notif.attachmentName,
                                    url = notif.attachmentUrl,
                                    storagePath = notif.attachmentStoragePath,
                                    fileType = notif.attachmentFileType,
                                    mimeType = notif.attachmentMimeType,
                                    sizeBytes = notif.attachmentSizeBytes
                                )
                            )
                        }
                    },
                    onViewReply = {
                        if (!isRead) onMarkRead(notif.id)
                        onOpenQueryById(notif.queryId)
                    }
                )
            }
        }

        item { AppFooter() }
    }
}

@Composable
private fun NotificationCard(
    notif: AppNotification,
    isRead: Boolean,
    hasLinkedMaterial: Boolean,
    onMarkRead: () -> Unit,
    onViewDocument: () -> Unit,
    onViewReply: () -> Unit
) {
    val typeEnum = NotificationType.safeValueOf(notif.type)
    val tone = when {
        notif.isImportant || typeEnum == NotificationType.IMPORTANT -> PillTone.DANGER
        typeEnum == NotificationType.MAINTENANCE -> PillTone.WARNING
        typeEnum == NotificationType.QUERY_REPLY -> PillTone.SUCCESS
        typeEnum == NotificationType.EXAM -> PillTone.GOLD
        else -> PillTone.NAVY
    }
    val borderColor = when {
        notif.isImportant || typeEnum == NotificationType.IMPORTANT -> AntiqueGold
        !isRead -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val bgColor = if (isRead) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (notif.isImportant || !isRead) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onMarkRead)
            .testTag("notif_card_${notif.id}"),
        shape = RoundedCornerShape(14.dp),
        color = bgColor
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                    if (!isRead) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(AntiqueGold)
                        )
                    }
                    if (notif.isImportant) {
                        Icon(
                            Icons.Outlined.PriorityHigh,
                            contentDescription = "Important notice",
                            tint = AntiqueGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    StatusPill(
                        label = notif.category.ifBlank { typeEnum.categoryLabel },
                        tone = tone
                    )
                    if (notif.semester in 1L..6L) {
                        StatusPill(label = "Sem ${notif.semester}", tone = PillTone.NAVY)
                    } else if (notif.targetType == "USER") {
                        StatusPill(label = "Private", tone = PillTone.GOLD)
                    }
                }
                if (!isRead) {
                    IconButton(onClick = onMarkRead) {
                        Icon(
                            Icons.Outlined.MarkEmailRead,
                            contentDescription = "Mark as read",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = notif.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isRead) FontWeight.Medium else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = notif.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (notif.hasAttachment) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${notif.attachmentName} (${FileTools.formatFileSize(notif.attachmentSizeBytes)})",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Published by: ${notif.publishedBy.ifBlank { "Yashu" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = FileTools.formatTimestamp(notif.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (hasLinkedMaterial || notif.hasAttachment) {
                    Button(
                        onClick = onViewDocument,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("notif_view_doc_${notif.id}")
                    ) {
                        Text("VIEW DOCUMENT", style = MaterialTheme.typography.labelMedium)
                    }
                } else if (notif.queryId.isNotBlank()) {
                    OutlinedButton(
                        onClick = onViewReply,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("notif_view_reply_${notif.id}")
                    ) {
                        Text("VIEW REPLY", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AskYourQuerySection(
    queries: List<StudentQuery>,
    isSubmitting: Boolean,
    onSubmitQuery: (Int, String, String, String, SelectedFileMeta?, () -> Unit) -> Unit,
    onOpenQuery: (StudentQuery) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var semester by remember { mutableIntStateOf(1) }
    var category by remember { mutableStateOf(AppConstants.QUERY_CATEGORIES.first()) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var selectedAttachment by remember { mutableStateOf<SelectedFileMeta?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val metaRes = FileTools.inspectDocumentMeta(
                    context = context,
                    uri = uri,
                    maxBytes = AppConstants.MAX_QUERY_ATTACHMENT_BYTES
                )
                metaRes.onSuccess {
                    selectedAttachment = it
                    formError = null
                }.onFailure {
                    formError = it.message ?: "Unsupported or oversized attachment (max 25 MB)."
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Ask Your Query",
                subtitle = "Reach Yashu privately for academic help, missing PDFs, or technical issues"
            )
        }

        // Submit New Query Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Query Category",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AppConstants.QUERY_CATEGORIES) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Text(
                        "Semester",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AppConstants.SEMESTERS) { sem ->
                            FilterChip(
                                selected = semester == sem,
                                onClick = { semester = sem },
                                label = { Text("Sem $sem") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it; formError = null },
                        label = { Text("Subject / Topic") },
                        placeholder = { Text("e.g., Missing DBMS 2024 paper") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("query_subject_input")
                    )

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it; formError = null },
                        label = { Text("Detailed Message") },
                        placeholder = { Text("Explain your question or issue clearly...") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("query_message_input")
                    )

                    // Optional Attachment Picker (max 25 MB)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("application/pdf", "image/*", "application/zip", "application/msword", "application/vnd.openxmlformats-officedocument.*")) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("query_attach_button")
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (selectedAttachment == null) "Attach File (Optional)" else "Change File")
                        }
                        if (selectedAttachment != null) {
                            IconButton(onClick = { selectedAttachment = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove attachment")
                            }
                        }
                    }
                    selectedAttachment?.let { att ->
                        Text(
                            text = "Attached: ${att.fileName} (${FileTools.formatFileSize(att.sizeBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    formError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }

                    if (isSubmitting) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AntiqueGold)
                    }

                    Button(
                        onClick = {
                            if (subject.isBlank()) {
                                formError = "Please enter a query subject."
                                return@Button
                            }
                            if (message.trim().length < 5) {
                                formError = "Please describe your query in at least 5 characters."
                                return@Button
                            }
                            onSubmitQuery(semester, category, subject, message, selectedAttachment) {
                                subject = ""
                                message = ""
                                selectedAttachment = null
                                formError = null
                            }
                        },
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("submit_query_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isSubmitting) "Submitting..." else "Submit Query")
                    }

                    Text(
                        text = "Private & confidential — only you and Yashu can view your queries and attachments. Max ${AppConstants.MAX_QUERIES_PER_DAY} queries/day, 25 MB attachment limit.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Student's Own Queries History
        item {
            SectionHeader(
                title = "My Queries (${queries.size})",
                subtitle = "Tap any query to read replies or continue the conversation"
            )
        }

        if (queries.isEmpty()) {
            item {
                EmptyLibraryCard(
                    title = "No Queries Submitted Yet",
                    subtitle = "Use the form above whenever you need academic help, syllabus updates, or missing question papers."
                )
            }
        } else {
            items(queries, key = { it.id }) { q ->
                QuerySummaryCard(
                    query = q,
                    showStudentIdentity = false,
                    highlightUnread = q.hasUnreadStudentReply,
                    onClick = { onOpenQuery(q) }
                )
            }
        }

        item { AppFooter() }
    }
}

@Composable
fun QuerySummaryCard(
    query: StudentQuery,
    showStudentIdentity: Boolean,
    highlightUnread: Boolean,
    onClick: () -> Unit
) {
    val status = QueryStatus.safeValueOf(query.status)
    val statusTone = when (status) {
        QueryStatus.NEW -> PillTone.GOLD
        QueryStatus.IN_PROGRESS -> PillTone.WARNING
        QueryStatus.REPLIED -> PillTone.NAVY
        QueryStatus.RESOLVED -> PillTone.SUCCESS
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (highlightUnread) 1.5.dp else 1.dp,
                color = if (highlightUnread) AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("query_card_${query.id}"),
        shape = RoundedCornerShape(14.dp),
        color = if (highlightUnread) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (highlightUnread) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(AntiqueGold)
                        )
                    }
                    Text(
                        text = query.queryCode.ifBlank { "QUERY" },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusPill(label = query.category, tone = PillTone.NAVY)
                }
                StatusPill(label = status.displayLabel, tone = statusTone)
            }

            Text(
                text = query.subject,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (showStudentIdentity) {
                Text(
                    text = "${query.studentName} • ${query.studentEmail} • Sem ${query.semester}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = if (query.lastReplyText.isNotBlank()) {
                    "${query.lastReplyBy}: ${query.lastReplyText}"
                } else query.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Outlined.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${query.replyCount} repl${if (query.replyCount == 1L) "y" else "ies"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (query.hasAttachment) {
                        Icon(
                            Icons.Outlined.AttachFile,
                            contentDescription = "Has attachment",
                            modifier = Modifier.size(15.dp),
                            tint = AntiqueGold
                        )
                    }
                }
                Text(
                    text = FileTools.formatTimestamp(query.updatedAt ?: query.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun QueryConversationDialog(
    query: StudentQuery,
    messages: List<QueryMessage>,
    isAdminView: Boolean,
    isWorking: Boolean,
    onDismiss: () -> Unit,
    onSendReply: (String, SelectedFileMeta?, () -> Unit) -> Unit,
    onOpenAttachment: (AttachmentInfo) -> Unit,
    onUpdateStatus: ((QueryStatus) -> Unit)?,
    onDeleteQuery: (() -> Unit)?,
    onBlockStudent: (() -> Unit)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var replyText by remember { mutableStateOf("") }
    var replyAttachment by remember { mutableStateOf<SelectedFileMeta?>(null) }
    var attError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = FileTools.inspectDocumentMeta(
                    context = context,
                    uri = uri,
                    maxBytes = AppConstants.MAX_QUERY_ATTACHMENT_BYTES
                )
                res.onSuccess {
                    replyAttachment = it
                    attError = null
                }.onFailure {
                    attError = it.message ?: "Attachment must be under 25 MB."
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(16.dp)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${query.queryCode} • ${QueryStatus.safeValueOf(query.status).displayLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = AntiqueGoldLight
                            )
                            Text(
                                text = query.subject,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close conversation", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }

                // Admin Actions Bar
                if (isAdminView && onUpdateStatus != null) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            OutlinedButton(
                                onClick = { onUpdateStatus(QueryStatus.IN_PROGRESS) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("In Progress") }
                        }
                        item {
                            OutlinedButton(
                                onClick = { onUpdateStatus(QueryStatus.RESOLVED) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resolve")
                            }
                        }
                        if (onBlockStudent != null) {
                            item {
                                TextButton(
                                    onClick = onBlockStudent,
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Block User")
                                }
                            }
                        }
                        if (onDeleteQuery != null) {
                            item {
                                TextButton(
                                    onClick = { confirmDelete = true },
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete")
                                }
                            }
                        }
                    }
                }

                // Thread Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Initial Query Bubble
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${query.studentName} (Sem ${query.semester})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = query.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isAdminView) {
                                Text(
                                    text = query.studentEmail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(query.message, style = MaterialTheme.typography.bodyMedium)
                            if (query.hasAttachment) {
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = {
                                        onOpenAttachment(
                                            AttachmentInfo(
                                                name = query.attachmentName,
                                                url = query.attachmentUrl,
                                                storagePath = query.attachmentStoragePath,
                                                fileType = query.attachmentFileType,
                                                mimeType = query.attachmentMimeType,
                                                sizeBytes = query.attachmentSizeBytes
                                            )
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("${query.attachmentName} (${FileTools.formatFileSize(query.attachmentSizeBytes)})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text(
                                text = FileTools.formatTimestamp(query.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Follow-up Replies
                    if (messages.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.QuestionAnswer, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAdminView) "Send the first reply below." else "Waiting for Yashu's reply.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        messages.forEach { msg ->
                            val isMsgAdmin = msg.senderRole == "ADMIN"
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (isMsgAdmin) Alignment.End else Alignment.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isMsgAdmin) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    border = if (isMsgAdmin) BorderStroke(1.dp, AntiqueGold.copy(alpha = 0.6f)) else null,
                                    modifier = Modifier.widthIn(max = 500.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = if (isMsgAdmin) "Yashu • Admin" else msg.senderName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isMsgAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(msg.body, style = MaterialTheme.typography.bodyMedium)
                                        if (msg.hasAttachment) {
                                            OutlinedButton(
                                                onClick = {
                                                    onOpenAttachment(
                                                        AttachmentInfo(
                                                            name = msg.attachmentName,
                                                            url = msg.attachmentUrl,
                                                            storagePath = msg.attachmentStoragePath,
                                                            fileType = msg.attachmentFileType,
                                                            mimeType = msg.attachmentMimeType,
                                                            sizeBytes = msg.attachmentSizeBytes
                                                        )
                                                    )
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(msg.attachmentName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        Text(
                                            text = FileTools.formatTimestamp(msg.createdAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Composer
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (isWorking) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AntiqueGold)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    replyAttachment?.let { att ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Attached: ${att.fileName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { replyAttachment = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove attachment", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    attError?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { filePicker.launch(arrayOf("application/pdf", "image/*", "application/zip", "application/msword", "application/vnd.openxmlformats-officedocument.*")) },
                            modifier = Modifier.testTag("reply_attach_button")
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = "Attach file")
                        }
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = { Text(if (isAdminView) "Write reply to student..." else "Reply to Yashu...") },
                            maxLines = 3,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reply_message_input")
                        )
                        Button(
                            onClick = {
                                val text = replyText.trim()
                                if (text.isBlank()) return@Button
                                onSendReply(text, replyAttachment) {
                                    replyText = ""
                                    replyAttachment = null
                                }
                            },
                            enabled = !isWorking && replyText.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("send_reply_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && onDeleteQuery != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Query?") },
            text = { Text("Permanently remove ${query.queryCode} and all messages in this thread?") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteQuery()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
