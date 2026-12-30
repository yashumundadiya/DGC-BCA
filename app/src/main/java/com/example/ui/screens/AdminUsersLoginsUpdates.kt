package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AccountStatus
import com.example.data.AppConfig
import com.example.data.AppConstants
import com.example.data.BlockingAudit
import com.example.data.LoginLog
import com.example.data.UpdateHistoryEntry
import com.example.data.UserProfile
import com.example.data.compareVersions
import com.example.ui.components.AppFooter
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.PillTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AntiqueGold
import com.example.util.FileTools

@Composable
fun AdminUsersTab(
    users: List<UserProfile>,
    blockingHistory: List<BlockingAudit>,
    onChangeStatus: (UserProfile, AccountStatus, String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<Pair<UserProfile, AccountStatus>?>(null) }

    val filtered = remember(users, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) users else users.filter {
            it.displayName.lowercase().contains(q) || it.email.lowercase().contains(q)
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
                    title = "Manage Users (${users.size})",
                    subtitle = "Block, suspend, or restore student access instantly"
                )
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search students by name or email…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("admin_user_search_input")
                )
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyLibraryCard("No Users Found", "Registered students appear here automatically after Google Sign-In.")
                }
            } else {
                items(filtered, key = { it.id }) { user ->
                    val status = AccountStatus.safeValueOf(user.accountStatus)
                    val isOwnerAdmin = user.email.equals(AppConstants.ADMIN_EMAIL, ignoreCase = true)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (user.photoUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = user.photoUrl,
                                        contentDescription = user.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(44.dp).clip(CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            user.displayName.firstOrNull()?.uppercase() ?: "U",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName.ifBlank { "Student" }, style = MaterialTheme.typography.titleSmall)
                                    Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(
                                            label = status.name,
                                            tone = when (status) {
                                                AccountStatus.ACTIVE -> PillTone.SUCCESS
                                                AccountStatus.SUSPENDED -> PillTone.WARNING
                                                AccountStatus.BLOCKED -> PillTone.DANGER
                                            }
                                        )
                                        Text("v${user.appVersion}", style = MaterialTheme.typography.labelSmall)
                                        Text("• ${user.downloadCount} dl", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Joined: ${FileTools.formatTimestamp(user.createdAt, "dd MMM yyyy")} • Last login: ${FileTools.formatTimestamp(user.lastLoginAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (user.statusReason.isNotBlank() && status != AccountStatus.ACTIVE) {
                                Text(
                                    text = "Reason: ${user.statusReason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            if (!isOwnerAdmin) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    if (status != AccountStatus.BLOCKED) {
                                        Button(
                                            onClick = { actionTarget = user to AccountStatus.BLOCKED },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("block_user_${user.id}")
                                        ) {
                                            Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Block User", maxLines = 1)
                                        }
                                    }
                                    if (status == AccountStatus.ACTIVE) {
                                        OutlinedButton(
                                            onClick = { actionTarget = user to AccountStatus.SUSPENDED },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Suspend", maxLines = 1)
                                        }
                                    }
                                    if (status != AccountStatus.ACTIVE) {
                                        Button(
                                            onClick = { actionTarget = user to AccountStatus.ACTIVE },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("unblock_user_${user.id}")
                                        ) {
                                            Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Unblock User", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Permanent Blocking Audit History
            item {
                Spacer(Modifier.height(6.dp))
                SectionHeader(
                    title = "User Activity & Blocking History",
                    subtitle = "Permanent audit log of all access restrictions"
                )
            }
            if (blockingHistory.isEmpty()) {
                item {
                    Text("No blocking or unblocking actions recorded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(blockingHistory, key = { it.id }) { audit ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(audit.targetEmail, style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    label = audit.action,
                                    tone = when (audit.action) {
                                        "BLOCK" -> PillTone.DANGER
                                        "SUSPEND" -> PillTone.WARNING
                                        else -> PillTone.SUCCESS
                                    }
                                )
                            }
                            Text(
                                "${audit.previousStatus} → ${audit.newStatus} • By ${audit.adminEmail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                FileTools.formatTimestamp(audit.performedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (audit.reason.isNotBlank()) {
                                Text("Reason: ${audit.reason}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item { AppFooter() }
        }
    }

    actionTarget?.let { (user, newStatus) ->
        var reason by remember { mutableStateOf("") }
        val verb = when (newStatus) {
            AccountStatus.BLOCKED -> "Block"
            AccountStatus.SUSPENDED -> "Suspend"
            AccountStatus.ACTIVE -> "Unblock"
        }
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text("$verb User Account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Change access for ${user.displayName} (${user.email}) to ${newStatus.name}?")
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason (Optional)") },
                        singleLine = false,
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangeStatus(user, newStatus, reason)
                        actionTarget = null
                    },
                    colors = if (newStatus == AccountStatus.BLOCKED) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else ButtonDefaults.buttonColors()
                ) { Text("Confirm $verb") }
            },
            dismissButton = { TextButton(onClick = { actionTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminLoginsTab(loginLogs: List<LoginLog>) {
    val context = LocalContext.current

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
                    title = "Login Activity (${loginLogs.size})",
                    subtitle = "Automatically logs every Google Sign-In with device & time"
                )
            }
            item {
                OutlinedButton(
                    onClick = {
                        val summary = loginLogs.take(15).joinToString("\n\n") { log ->
                            "Student Name: ${log.userName}\nEmail: ${log.userEmail}\nTime: ${FileTools.formatTimestamp(log.loginAt)}\nStatus: ${log.loginStatus}\nDevice: ${log.deviceInfo}"
                        }.ifBlank { "No logins recorded yet." }
                        FileTools.composeEmailSummary(
                            context = context,
                            subject = "Login Activity Summary – DGC BCA",
                            body = "DGC BCA Recent Student Logins:\n\n$summary"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Email Summary to ${AppConstants.ADMIN_EMAIL}", maxLines = 1)
                }
            }
            if (loginLogs.isEmpty()) {
                item {
                    EmptyLibraryCard("No Login Events Yet", "Every student Google Sign-In event will appear here in real time.")
                }
            } else {
                items(loginLogs, key = { it.id }) { log ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(log.userName, style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    label = log.loginStatus,
                                    tone = when (log.loginStatus) {
                                        "SUCCESS" -> PillTone.SUCCESS
                                        "SUSPENDED_ATTEMPT" -> PillTone.WARNING
                                        else -> PillTone.DANGER
                                    }
                                )
                            }
                            Text(log.userEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Time: ${FileTools.formatTimestamp(log.loginAt)}", style = MaterialTheme.typography.labelSmall)
                            Text("Device: ${log.deviceInfo} • v${log.appVersion}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, AntiqueGold.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "Security Note: Automated background login emails require a backend trigger (e.g., Firebase Cloud Functions + SMTP/Resend). Credentials are never stored inside the Android app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            item { AppFooter() }
        }
    }
}

@Composable
fun AdminUpdatesTab(
    config: AppConfig,
    history: List<UpdateHistoryEntry>,
    users: List<UserProfile>,
    onPublishUpdate: (String, String, String, String, Boolean, String, Boolean, () -> Unit) -> Unit,
    onRollback: (UpdateHistoryEntry) -> Unit,
    onUpdateMaintenance: (Boolean, String, String) -> Unit,
    onSetAdMobEnabled: (Boolean) -> Unit,
    onSetAdSenseEnabled: (Boolean) -> Unit
) {
    var latestVersion by remember(config.latestVersion) { mutableStateOf(config.latestVersion) }
    var minVersion by remember(config.minSupportedVersion) { mutableStateOf(config.minSupportedVersion) }
    var description by remember(config.updateDescription) { mutableStateOf(config.updateDescription) }
    var releaseNotes by remember(config.releaseNotes) { mutableStateOf(config.releaseNotes) }
    var updateUrl by remember(config.updateUrl) { mutableStateOf(config.updateUrl) }
    var mandatory by remember(config.mandatoryUpdate) { mutableStateOf(config.mandatoryUpdate) }
    var notifyAll by remember { mutableStateOf(true) }

    var maintEnabled by remember(config.maintenanceMode) { mutableStateOf(config.maintenanceMode) }
    var maintMsg by remember(config.maintenanceMessage) { mutableStateOf(config.maintenanceMessage) }
    var maintEta by remember(config.maintenanceEta) { mutableStateOf(config.maintenanceEta) }

    val updatedUsersCount = users.count { compareVersions(it.appVersion, config.latestVersion) >= 0 }
    val olderUsersCount = users.size - updatedUsersCount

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
                    title = "Version Control & Maintenance",
                    subtitle = "App binary v${AppConstants.CURRENT_APP_VERSION} • Content syncs independently"
                )
            }

            // Live Adoption Stats
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("$updatedUsersCount", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                            Text("On v${config.latestVersion}+", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("$olderUsersCount", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.secondary)
                            Text("Older Versions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Maintenance Mode Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (maintEnabled) AntiqueGold else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Maintenance Mode", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Temporarily locks student access while Admin keeps full control.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = maintEnabled, onCheckedChange = { maintEnabled = it })
                        }
                        OutlinedTextField(
                            value = maintMsg,
                            onValueChange = { maintMsg = it },
                            label = { Text("Maintenance Message") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = maintEta,
                            onValueChange = { maintEta = it },
                            label = { Text("Expected Return Time (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onUpdateMaintenance(maintEnabled, maintMsg, maintEta) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_maintenance_button")
                        ) {
                            Text(if (maintEnabled) "Activate Maintenance Mode" else "Save Maintenance Settings")
                        }
                    }
                }
            }

            // Publish App Update Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Publish Application Update", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = latestVersion,
                                onValueChange = { latestVersion = it },
                                label = { Text("Latest Version") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = minVersion,
                                onValueChange = { minVersion = it },
                                label = { Text("Min Supported") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Update Description") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = releaseNotes,
                            onValueChange = { releaseNotes = it },
                            label = { Text("Release Notes / Bug Fixes") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = updateUrl,
                            onValueChange = { updateUrl = it },
                            label = { Text("Play Store / Update HTTPS URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Mandatory Update (blocks older clients)", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = mandatory, onCheckedChange = { mandatory = it })
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Notify all registered students", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = notifyAll, onCheckedChange = { notifyAll = it })
                        }
                        Button(
                            onClick = {
                                onPublishUpdate(latestVersion, minVersion, description, releaseNotes, mandatory, updateUrl, notifyAll) {}
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("publish_update_button")
                        ) { Text("Publish Release") }
                    }
                }
            }

            // Dual-Platform Monetization & Sync Settings
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Dual-Platform Advertising & Sync", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Android Google AdMob", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Independent flag for the Android app. Downloads stay unlocked.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.adMobEnabled,
                                onCheckedChange = onSetAdMobEnabled,
                                modifier = Modifier.testTag("toggle_admob_switch")
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Website Google AdSense", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Independent flag for the companion web portal / PWA.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.adSenseEnabled,
                                onCheckedChange = onSetAdSenseEnabled,
                                modifier = Modifier.testTag("toggle_adsense_switch")
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "Shared Backend: Project gen-lang-client-0186472030 • Storage: ${AppConstants.FIREBASE_STORAGE_BUCKET}. Live AdMob/AdSense IDs, Storage rules, and web hosting are configured via DEPLOYMENT_GUIDE.md.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Update History with Rollback
            item {
                SectionHeader(title = "Update History (${history.size})")
            }
            if (history.isEmpty()) {
                item {
                    Text("No releases published yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(history, key = { it.id }) { entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("v${entry.versionNumber} (min ${entry.minSupportedVersion})", style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    label = if (entry.mandatory) "MANDATORY" else "OPTIONAL",
                                    tone = if (entry.mandatory) PillTone.DANGER else PillTone.NAVY
                                )
                            }
                            Text(entry.releaseDateLabel.ifBlank { FileTools.formatTimestamp(entry.createdAt) }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (entry.description.isNotBlank()) {
                                Text(entry.description, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { onRollback(entry) }) {
                                    Icon(Icons.Outlined.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rollback")
                                }
                            }
                        }
                    }
                }
            }

            item { AppFooter() }
        }
    }
}
