package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.AntiqueGold
import com.example.viewmodel.AdminViewModel

@Composable
fun AdminDashboardScreen(
    adminViewModel: AdminViewModel,
    onOpenAttachment: (com.example.data.AttachmentInfo) -> Unit,
    onExitAdmin: () -> Unit
) {
    BackHandler(onBack = onExitAdmin)

    val allMaterials by adminViewModel.allMaterials.collectAsStateWithLifecycle()
    val allFolders by adminViewModel.allFolders.collectAsStateWithLifecycle()
    val allCategories by adminViewModel.allCategories.collectAsStateWithLifecycle()
    val allUsers by adminViewModel.allUsers.collectAsStateWithLifecycle()
    val loginLogs by adminViewModel.loginLogs.collectAsStateWithLifecycle()
    val blockingHistory by adminViewModel.blockingHistory.collectAsStateWithLifecycle()
    val updateHistory by adminViewModel.updateHistory.collectAsStateWithLifecycle()
    val uploadTasks by adminViewModel.uploadTasks.collectAsStateWithLifecycle()
    val uploadHistory by adminViewModel.uploadHistory.collectAsStateWithLifecycle()
    val appConfig by adminViewModel.appConfig.collectAsStateWithLifecycle()
    val notifications by adminViewModel.notifications.collectAsStateWithLifecycle()
    val allQueries by adminViewModel.allQueries.collectAsStateWithLifecycle()
    val activeQueryMessages by adminViewModel.activeQueryMessages.collectAsStateWithLifecycle()
    val isWorking by adminViewModel.isWorking.collectAsStateWithLifecycle()
    val workingStatus by adminViewModel.workingStatus.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    val stats = remember(allUsers, allMaterials, allFolders) {
        adminViewModel.computeStats(allUsers, allMaterials, allFolders)
    }
    val commStats = remember(notifications, allQueries) {
        adminViewModel.computeCommunicationStats(notifications, allQueries)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(adminViewModel) {
        adminViewModel.message.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "Content", "Notifications", "Queries", "Users", "Logins", "Updates")

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 3.dp
            ) {
                Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onExitAdmin,
                            modifier = Modifier.testTag("admin_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to student library",
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Icon(
                            Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = AntiqueGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Developer Dashboard",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = "Managed by Yashu • Full Control",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            )
                        }
                        if (appConfig.maintenanceMode) {
                            StatusPill(label = "MAINTENANCE", tone = PillTone.WARNING)
                            Spacer(Modifier.width(8.dp))
                        }
                    }

                    ScrollableTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        edgePadding = 12.dp
                    ) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(title, maxLines = 1) },
                                modifier = Modifier.testTag("admin_tab_${title.lowercase()}")
                            )
                        }
                    }
                    if (isWorking) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = AntiqueGold
                        )
                        if (workingStatus.isNotBlank()) {
                            Text(
                                text = workingStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            when (selectedTab) {
                0 -> AdminOverviewTab(
                    stats = stats,
                    materials = allMaterials,
                    loginLogs = loginLogs,
                    notifications = notifications,
                    onGoToContent = { selectedTab = 1 },
                    onGoToUsers = { selectedTab = 4 },
                    onGoToUpdates = { selectedTab = 6 },
                    onSendAnnouncement = { title, msg, sem, type, onDone ->
                        adminViewModel.sendAnnouncement(title, msg, sem, type, onDone)
                    },
                    onDeleteNotification = { adminViewModel.deleteNotification(it) }
                )
                1 -> AdminContentTab(
                    materials = allMaterials,
                    folders = allFolders,
                    categories = allCategories,
                    uploadTasks = uploadTasks,
                    uploadHistory = uploadHistory,
                    onEnqueueUploads = { files, title, desc, sem, subject, cat, year, folderId, pub, notify, onQueued ->
                        adminViewModel.enqueueResumableUploads(
                            context, files, title, desc, sem, subject, cat, year, folderId, pub, notify, onQueued
                        )
                    },
                    onEnqueueReplace = { matId, meta, sem, subject, cat, onQueued ->
                        adminViewModel.enqueueReplacementResumable(context, matId, meta, sem, subject, cat, onQueued)
                    },
                    onPauseUpload = adminViewModel::pauseUpload,
                    onResumeUpload = { id -> adminViewModel.resumeUpload(context, id) },
                    onFallbackUpload = { id -> adminViewModel.uploadFallbackFromTask(context, id) },
                    onCancelUpload = { id -> adminViewModel.cancelUpload(context, id) },
                    onDismissUpload = adminViewModel::dismissUploadTask,
                    onDeleteUploadHistory = adminViewModel::deleteUploadHistoryEntry,
                    onAddExternal = adminViewModel::addExternalMaterial,
                    onUpdateMaterial = adminViewModel::updateMaterial,
                    onTogglePublished = adminViewModel::togglePublished,
                    onDeleteMaterial = adminViewModel::deleteMaterial,
                    onCreateFolder = adminViewModel::createFolder,
                    onRenameFolder = adminViewModel::renameFolder,
                    onDeleteFolderCascade = adminViewModel::deleteFolderCascade,
                    onCreateCategory = adminViewModel::createCategory,
                    onDeleteCategory = adminViewModel::deleteCategory
                )
                2 -> AdminNotificationsTab(
                    notifications = notifications,
                    commStats = commStats,
                    users = allUsers,
                    onSaveNotification = { existing, title, message, category, type, targetType, targetSemesters, targetUid, targetEmail, isImportant, published, scheduledAt, newAtt, keepExistingAtt, onDone ->
                        adminViewModel.saveManagedNotification(
                            context, existing, title, message, category, type, targetType, targetSemesters,
                            targetUid, targetEmail, isImportant, published, scheduledAt, newAtt, keepExistingAtt, onDone
                        )
                    },
                    onPublishNow = adminViewModel::publishNotificationNow,
                    onDeleteNotification = { id, uid -> adminViewModel.deleteNotification(id, uid) }
                )
                3 -> AdminQueriesTab(
                    queries = allQueries,
                    commStats = commStats,
                    activeQueryMessages = activeQueryMessages,
                    users = allUsers,
                    isWorking = isWorking,
                    onOpenQueryThread = adminViewModel::openQueryThread,
                    onCloseQueryThread = adminViewModel::closeQueryThread,
                    onReplyToQuery = { query, body, att, onDone ->
                        adminViewModel.replyToStudentQuery(context, query, body, att, onDone)
                    },
                    onUpdateQueryStatus = adminViewModel::updateQueryStatus,
                    onDeleteQuery = adminViewModel::deleteQuery,
                    onOpenAttachment = onOpenAttachment,
                    onBlockUser = adminViewModel::changeUserStatus
                )
                4 -> AdminUsersTab(
                    users = allUsers,
                    blockingHistory = blockingHistory,
                    onChangeStatus = adminViewModel::changeUserStatus
                )
                5 -> AdminLoginsTab(loginLogs = loginLogs)
                6 -> AdminUpdatesTab(
                    config = appConfig,
                    history = updateHistory,
                    users = allUsers,
                    onPublishUpdate = adminViewModel::publishUpdate,
                    onRollback = adminViewModel::rollbackRelease,
                    onUpdateMaintenance = adminViewModel::updateMaintenance,
                    onSetAdMobEnabled = adminViewModel::setAdMobEnabled,
                    onSetAdSenseEnabled = adminViewModel::setAdSenseEnabled
                )
            }
        }
    }
}
