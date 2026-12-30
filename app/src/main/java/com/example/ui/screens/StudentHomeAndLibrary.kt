package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AppConfig
import com.example.data.AppConstants
import com.example.data.AppNotification
import com.example.data.StudyFolder
import com.example.data.StudyMaterial
import com.example.data.UserProfile
import com.example.ui.components.AppFooter
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.MaterialRowCard
import com.example.ui.components.PillTone
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.WelcomeNoticeBanner
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.OxfordNavyDeep
import com.example.util.FileTools

@Composable
fun HomeScreen(
    userProfile: UserProfile?,
    displayName: String,
    materials: List<StudyMaterial>,
    notifications: List<AppNotification>,
    readNotifIds: Set<String>,
    optionalUpdateConfig: AppConfig?,
    onDismissOptionalUpdate: () -> Unit,
    onOpenSemester: (Int) -> Unit,
    onOpenCategory: (String) -> Unit,
    onOpenMaterial: (StudyMaterial) -> Unit,
    onDownloadMaterial: (StudyMaterial) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val context = LocalContext.current
    val recentMaterials = remember(materials) { materials.take(6) }
    val latestNotifs = remember(notifications) { notifications.take(2) }
    val firstName = displayName.substringBefore(' ').ifBlank { "Student" }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Editorial Hero Banner
            item {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_library_hero_1798634330732)
                } else null

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_library_hero_1798634330732,
                        contentDescription = "DGC BCA Digital Library reading room",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        OxfordNavyDeep.copy(alpha = 0.88f),
                                        OxfordNavyDeep.copy(alpha = 0.62f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.78f)
                            .padding(20.dp)
                    ) {
                        StatusPill(label = "DGC GURUGRAM", tone = PillTone.GOLD)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Hello, $firstName",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 2
                        )
                    }
                }
            }

            // Required Welcome Message
            item {
                WelcomeNoticeBanner(message = stringResource(R.string.welcome_banner_message))
            }

            // Optional App Update Banner
            if (optionalUpdateConfig != null) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AntiqueGold, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Update v${optionalUpdateConfig.latestVersion} available",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = optionalUpdateConfig.updateDescription.ifBlank { "Tap to view the latest release." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Update",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val url = optionalUpdateConfig.updateUrl.ifBlank {
                                            "https://play.google.com/store/apps/details?id=${context.packageName}"
                                        }
                                        FileTools.openSafeWebUrl(context, url)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 14.dp)
                            )
                            IconButton(onClick = onDismissOptionalUpdate) {
                                Icon(Icons.Outlined.Close, contentDescription = "Dismiss update banner", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Quick Categories
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Browse Resources",
                        subtitle = "Direct access to curated academic collections"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val quickItems = listOf(
                            Triple("Previous Year Papers", "Previous Year Question Papers", Icons.Outlined.Description),
                            Triple("Sample Papers", "Sample Question Papers", Icons.Outlined.Quiz),
                            Triple("Subject Syllabus", "Subject Syllabus", Icons.Outlined.MenuBook),
                            Triple("Study Materials", "Study Materials", Icons.Outlined.School)
                        )
                        items(quickItems) { (label, categoryKey, icon) ->
                            QuickCategoryTile(
                                label = label,
                                icon = icon,
                                count = materials.count { it.category.equals(categoryKey, ignoreCase = true) },
                                onClick = { onOpenCategory(categoryKey) }
                            )
                        }
                    }
                }
            }

            // Semester-wise Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Semester Library",
                        subtitle = "Select your BCA semester (1 to 6)",
                        actionLabel = "Search",
                        onActionClick = onOpenSearch
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppConstants.SEMESTERS.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { sem ->
                                    val count = materials.count { it.semester.toInt() == sem }
                                    SemesterGridCard(
                                        semester = sem,
                                        resourceCount = count,
                                        onClick = { onOpenSemester(sem) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Latest Notifications Strip
            if (latestNotifs.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Latest Notices",
                            actionLabel = "View All",
                            onActionClick = onOpenNotifications
                        )
                        latestNotifs.forEach { notif ->
                            val isUnread = notif.id !in readNotifIds
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        1.dp,
                                        if (isUnread) AntiqueGold.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable(onClick = onOpenNotifications),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Notifications,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = notif.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isUnread) {
                                                Spacer(Modifier.width(6.dp))
                                                StatusPill(label = "NEW", tone = PillTone.GOLD)
                                            }
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = notif.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Recently Uploaded
            item {
                SectionHeader(
                    title = "Recently Uploaded",
                    subtitle = if (recentMaterials.isEmpty()) "New papers and notes appear here automatically" else "${materials.size} published resources available"
                )
            }
            if (recentMaterials.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        title = "Your Library is Ready",
                        subtitle = "No study materials have been published yet. As soon as Yashu uploads PDFs, images, or syllabi, they will sync here automatically."
                    )
                }
            } else {
                items(recentMaterials, key = { it.id }) { mat ->
                    MaterialRowCard(
                        material = mat,
                        onOpen = { onOpenMaterial(mat) },
                        onDownload = { onDownloadMaterial(mat) }
                    )
                }
            }

            item { AppFooter() }
        }
    }
}

@Composable
private fun QuickCategoryTile(
    label: String,
    icon: ImageVector,
    count: Int,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("quick_category_${label.lowercase().replace(' ', '_')}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$count files",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun SemesterGridCard(
    semester: Int,
    resourceCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("semester_card_$semester"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "S$semester",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Semester $semester",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$resourceCount items",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun LibraryScreen(
    initialSemester: Int,
    initialCategory: String?,
    categories: List<String>,
    folders: List<StudyFolder>,
    materials: List<StudyMaterial>,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onOpenMaterial: (StudyMaterial) -> Unit,
    onDownloadMaterial: (StudyMaterial) -> Unit,
    onDownloadZip: (String, List<StudyMaterial>) -> Unit
) {
    var selectedSemester by remember(initialSemester) { mutableIntStateOf(initialSemester.coerceIn(1, 6)) }
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }

    val semesterMaterials = remember(materials, selectedSemester) {
        materials.filter { it.semester.toInt() == selectedSemester }
    }
    val semesterFolders = remember(folders, selectedSemester, selectedCategory) {
        folders.filter {
            it.semester.toInt() == selectedSemester &&
                (selectedCategory == null || it.category.equals(selectedCategory, ignoreCase = true))
        }
    }
    val visibleMaterials = remember(semesterMaterials, selectedCategory, selectedFolderId) {
        semesterMaterials.filter { mat ->
            val catOk = selectedCategory == null || mat.category.equals(selectedCategory, ignoreCase = true)
            val folderOk = selectedFolderId == null || mat.folderId == selectedFolderId
            catOk && folderOk
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SectionHeader(
                        title = "Semester $selectedSemester Materials",
                        subtitle = "${semesterMaterials.size} resources • ZIP folder downloads enabled",
                        actionLabel = if (selectionMode) "Cancel" else "Select",
                        onActionClick = {
                            if (selectionMode) {
                                selectionMode = false
                                onClearSelection()
                            } else {
                                selectionMode = true
                            }
                        }
                    )
                }

                // Semester Tabs
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AppConstants.SEMESTERS) { sem ->
                            FilterChip(
                                selected = selectedSemester == sem,
                                onClick = {
                                    selectedSemester = sem
                                    selectedFolderId = null
                                    onClearSelection()
                                },
                                label = { Text("Sem $sem") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("library_sem_chip_$sem")
                            )
                        }
                    }
                }

                // Category Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = {
                                    selectedCategory = null
                                    selectedFolderId = null
                                },
                                label = { Text("All Categories") }
                            )
                        }
                        items(categories) { cat ->
                            FilterChip(
                                selected = selectedCategory.equals(cat, ignoreCase = true),
                                onClick = {
                                    selectedCategory = if (selectedCategory.equals(cat, ignoreCase = true)) null else cat
                                    selectedFolderId = null
                                },
                                label = { Text(cat) }
                            )
                        }
                    }
                }

                // Semester ZIP download action
                if (semesterMaterials.isNotEmpty()) {
                    item {
                        OutlinedButton(
                            onClick = {
                                val label = selectedCategory ?: "All"
                                onDownloadZip("DGC_BCA_Sem${selectedSemester}_${label.replace(' ', '_')}.zip", visibleMaterials)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AntiqueGold.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("download_semester_zip_button")
                        ) {
                            Icon(Icons.Outlined.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Download ${selectedCategory ?: "Semester $selectedSemester"} Folder (${visibleMaterials.size} files) as ZIP",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Subject Folders
                if (semesterFolders.isNotEmpty()) {
                    item {
                        Text(
                            text = "Folders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    items(semesterFolders, key = { it.id }) { folder ->
                        val folderMats = semesterMaterials.filter { it.folderId == folder.id }
                        val isActive = selectedFolderId == folder.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    selectedFolderId = if (isActive) null else folder.id
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${folder.category} • ${folderMats.size} files",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDownloadZip(
                                            "DGC_BCA_Sem${selectedSemester}_${folder.name.replace(' ', '_')}.zip",
                                            folderMats
                                        )
                                    },
                                    enabled = folderMats.isNotEmpty()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderZip,
                                        contentDescription = "Download folder ${folder.name} as ZIP",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                // Materials
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedFolderId != null) "Files in Selected Folder" else "Study Resources",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (selectionMode && visibleMaterials.isNotEmpty()) {
                            Text(
                                text = if (selectedIds.size == visibleMaterials.size) "Clear" else "Select All",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (selectedIds.size == visibleMaterials.size) onClearSelection()
                                        else onSelectAll(visibleMaterials.map { it.id })
                                    }
                                    .padding(horizontal = 10.dp, vertical = 14.dp)
                            )
                        }
                    }
                }

                if (visibleMaterials.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            title = "No Materials Found",
                            subtitle = "There are no published resources under this semester and category yet. Check back soon or explore another semester."
                        )
                    }
                } else {
                    items(visibleMaterials, key = { it.id }) { mat ->
                        MaterialRowCard(
                            material = mat,
                            onOpen = { onOpenMaterial(mat) },
                            onDownload = { onDownloadMaterial(mat) },
                            selectionMode = selectionMode,
                            isSelected = mat.id in selectedIds,
                            onToggleSelect = { onToggleSelect(mat.id) }
                        )
                    }
                }

                item { AppFooter() }
            }

            // Multi-select ZIP download action bar
            AnimatedVisibility(visible = selectionMode && selectedIds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Checklist, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val chosen = materials.filter { it.id in selectedIds }
                                    onDownloadZip("DGC_BCA_Selected_${chosen.size}_Files.zip", chosen)
                                    selectionMode = false
                                },
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                    containerColor = AntiqueGold,
                                    contentColor = OxfordNavyDeep
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("download_selected_zip_button")
                            ) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download ZIP")
                            }
                            IconButton(onClick = { selectionMode = false; onClearSelection() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel selection", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
