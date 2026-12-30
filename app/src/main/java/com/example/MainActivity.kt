package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.data.DgcRepository
import com.example.data.ThemePreferences
import com.example.ui.screens.AboutAndProfileScreen
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BlockedAccountScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MaintenanceModeScreen
import com.example.ui.screens.MandatoryUpdateScreen
import com.example.ui.screens.MaterialViewerDialog
import com.example.ui.screens.AlertsAndCommunicationScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.DgcBcaTheme
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.AdminViewModel
import com.example.viewmodel.LibraryViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class StudentTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    LIBRARY("Library", Icons.Rounded.LibraryBooks, Icons.Outlined.LibraryBooks),
    SEARCH("Search", Icons.Rounded.Search, Icons.Outlined.Search),
    ALERTS("Alerts", Icons.Rounded.Notifications, Icons.Outlined.Notifications),
    ABOUT("Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = remember { ThemePreferences(applicationContext) }
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val dismissedVersion by prefs.dismissedOptionalVersion.collectAsStateWithLifecycle(initialValue = "")
            val localAlertsEnabled by prefs.localAlertsEnabled.collectAsStateWithLifecycle(initialValue = true)
            val scope = rememberCoroutineScope()

            DgcBcaTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DgcRoot(
                        themeMode = themeMode,
                        dismissedVersion = dismissedVersion,
                        localAlertsEnabled = localAlertsEnabled,
                        onSetThemeMode = { mode -> scope.launch { prefs.setThemeMode(mode) } },
                        onDismissOptionalVersion = { ver -> scope.launch { prefs.dismissOptionalVersion(ver) } },
                        onToggleLocalAlerts = { en -> scope.launch { prefs.setLocalAlertsEnabled(en) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun DgcRoot(
    themeMode: ThemeMode,
    dismissedVersion: String,
    localAlertsEnabled: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onDismissOptionalVersion: (String) -> Unit,
    onToggleLocalAlerts: (Boolean) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            themeMode = themeMode,
            onToggleTheme = {
                val next = if (themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                onSetThemeMode(next)
            },
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedDgcApp(
                firebaseUser = user,
                themeMode = themeMode,
                dismissedVersion = dismissedVersion,
                localAlertsEnabled = localAlertsEnabled,
                onSetThemeMode = onSetThemeMode,
                onDismissOptionalVersion = onDismissOptionalVersion,
                onToggleLocalAlerts = onToggleLocalAlerts
            )
        }
    }
}

@Composable
private fun AuthenticatedDgcApp(
    firebaseUser: FirebaseUser,
    themeMode: ThemeMode,
    dismissedVersion: String,
    localAlertsEnabled: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onDismissOptionalVersion: (String) -> Unit,
    onToggleLocalAlerts: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val libraryViewModel: LibraryViewModel = viewModel(
        key = "lib_${firebaseUser.uid}",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                LibraryViewModel(DgcRepository(db), firebaseUser.uid, firebaseUser)
            }
        }
    )

    val adminViewModel: AdminViewModel? = if (libraryViewModel.isAdmin) {
        viewModel(
            key = "adm_${firebaseUser.uid}",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                    AdminViewModel(DgcRepository(db))
                }
            }
        )
    } else null

    val syncComplete by libraryViewModel.syncComplete.collectAsStateWithLifecycle()
    val userProfile by libraryViewModel.userProfile.collectAsStateWithLifecycle()
    val appConfig by libraryViewModel.appConfig.collectAsStateWithLifecycle()
    val categories by libraryViewModel.effectiveCategories.collectAsStateWithLifecycle()
    val folders by libraryViewModel.folders.collectAsStateWithLifecycle()
    val publishedMaterials by libraryViewModel.publishedMaterials.collectAsStateWithLifecycle()
    val filteredMaterials by libraryViewModel.filteredMaterials.collectAsStateWithLifecycle()
    val searchFilter by libraryViewModel.searchFilter.collectAsStateWithLifecycle()
    val notifications by libraryViewModel.notifications.collectAsStateWithLifecycle()
    val readNotifIds by libraryViewModel.readNotificationIds.collectAsStateWithLifecycle()
    val unreadCount by libraryViewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val unreadQueryReplies by libraryViewModel.unreadQueryRepliesCount.collectAsStateWithLifecycle()
    val studentQueries by libraryViewModel.studentQueries.collectAsStateWithLifecycle()
    val activeQueryMessages by libraryViewModel.activeQueryMessages.collectAsStateWithLifecycle()
    val isSubmittingComm by libraryViewModel.isSubmittingCommunication.collectAsStateWithLifecycle()
    val selectedMaterialIds by libraryViewModel.selectedMaterialIds.collectAsStateWithLifecycle()
    val viewerState by libraryViewModel.viewerState.collectAsStateWithLifecycle()
    val isBusyDownloading by libraryViewModel.isBusyDownloading.collectAsStateWithLifecycle()
    val downloadProgressText by libraryViewModel.downloadProgressText.collectAsStateWithLifecycle()
    val activeDownload by libraryViewModel.activeDownload.collectAsStateWithLifecycle()

    val blockedStatus by libraryViewModel.isAccountBlockedOrSuspended.collectAsStateWithLifecycle()
    val mandatoryUpdateRequired by libraryViewModel.isMandatoryUpdateRequired.collectAsStateWithLifecycle()
    val optionalUpdateAvailable by libraryViewModel.isOptionalUpdateAvailable.collectAsStateWithLifecycle()

    var showAdminDashboard by remember { mutableStateOf(false) }
    var currentTab by remember { mutableStateOf(StudentTab.HOME) }
    var libraryInitialSemester by remember { mutableIntStateOf(1) }
    var libraryInitialCategory by remember { mutableStateOf<String?>(null) }

    val doSignOut = {
        signOutUser(credentialManager, scope)
    }

    LaunchedEffect(notifications, localAlertsEnabled) {
        if (!libraryViewModel.isAdmin && blockedStatus == null) {
            libraryViewModel.notifyNewItemsLocally(context, notifications, localAlertsEnabled)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(libraryViewModel) {
        libraryViewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // 1. Wait briefly for initial account sync
    if (!syncComplete && userProfile == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(12.dp))
                Text("Preparing your learning library…", style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }

    // 2. Hard Gate Checks for Students (Admin always keeps access)
    if (!libraryViewModel.isAdmin) {
        if (appConfig.maintenanceMode) {
            MaintenanceModeScreen(config = appConfig, onSignOut = doSignOut)
            return
        }
        if (mandatoryUpdateRequired) {
            MandatoryUpdateScreen(config = appConfig, onSignOut = doSignOut)
            return
        }
        blockedStatus?.let { status ->
            BlockedAccountScreen(
                status = status,
                reason = userProfile?.statusReason.orEmpty(),
                userEmail = firebaseUser.email.orEmpty(),
                onSignOut = doSignOut
            )
            return
        }
    }

    // 3. Developer Dashboard (Verified Admin only)
    if (showAdminDashboard && libraryViewModel.isAdmin && adminViewModel != null) {
        AdminDashboardScreen(
            adminViewModel = adminViewModel,
            onOpenAttachment = { att -> libraryViewModel.openAttachment(context, att) },
            onExitAdmin = { showAdminDashboard = false }
        )
        viewerState?.let { state ->
            MaterialViewerDialog(
                state = state,
                onDismiss = libraryViewModel::closeViewer,
                onDownload = { file -> libraryViewModel.downloadMaterial(context, state.material, file) },
                onOpenExternal = { file -> libraryViewModel.openMaterialExternally(context, state.material, file) }
            )
        }
        return
    }

    // Back handler returns secondary tabs to Home
    if (currentTab != StudentTab.HOME) {
        BackHandler { currentTab = StudentTab.HOME }
    }

    val optionalUpdateToShow = if (optionalUpdateAvailable && dismissedVersion != appConfig.latestVersion) {
        appConfig
    } else null

    val displayName = userProfile?.displayName?.takeIf { it.isNotBlank() }
        ?: firebaseUser.displayName?.takeIf { it.isNotBlank() }
        ?: "Student"
    val userEmail = userProfile?.email?.takeIf { it.isNotBlank() } ?: firebaseUser.email.orEmpty()
    val photoUrl = userProfile?.photoUrl?.takeIf { it.isNotBlank() } ?: firebaseUser.photoUrl?.toString().orEmpty()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Digital Academic Archive",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (libraryViewModel.isAdmin) {
                                    IconButton(
                                        onClick = { showAdminDashboard = true },
                                        modifier = Modifier.testTag("header_admin_button")
                                    ) {
                                        Icon(
                                            Icons.Outlined.AdminPanelSettings,
                                            contentDescription = "Open Developer Dashboard",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { currentTab = StudentTab.ALERTS },
                                    modifier = Modifier.testTag("header_notifications_button")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (unreadCount > 0) {
                                                Badge(containerColor = AntiqueGold) {
                                                    Text("$unreadCount")
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Outlined.Notifications,
                                            contentDescription = "Notifications",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                        if (isBusyDownloading) {
                            val dl = activeDownload
                            if (dl != null && dl.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { dl.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = AntiqueGold
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = AntiqueGold
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = downloadProgressText.ifBlank { "Downloading..." },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { libraryViewModel.cancelActiveDownload() },
                                    modifier = Modifier.testTag("cancel_download_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Cancel download",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        StudentTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == StudentTab.ALERTS && unreadCount > 0) {
                                        BadgedBox(badge = { Badge(containerColor = AntiqueGold) { Text("$unreadCount") } }) {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        Spacer(Modifier.size(12.dp))
                        StudentTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == StudentTab.ALERTS && unreadCount > 0) {
                                        BadgedBox(badge = { Badge(containerColor = AntiqueGold) { Text("$unreadCount") } }) {
                                            Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        StudentTab.HOME -> HomeScreen(
                            userProfile = userProfile,
                            displayName = displayName,
                            materials = publishedMaterials,
                            notifications = notifications,
                            readNotifIds = readNotifIds,
                            optionalUpdateConfig = optionalUpdateToShow,
                            onDismissOptionalUpdate = { onDismissOptionalVersion(appConfig.latestVersion) },
                            onOpenSemester = { sem ->
                                libraryInitialSemester = sem
                                libraryInitialCategory = null
                                currentTab = StudentTab.LIBRARY
                            },
                            onOpenCategory = { cat ->
                                libraryInitialCategory = cat
                                currentTab = StudentTab.LIBRARY
                            },
                            onOpenMaterial = { mat -> libraryViewModel.openViewer(context, mat) },
                            onDownloadMaterial = { mat -> libraryViewModel.downloadMaterial(context, mat) },
                            onOpenNotifications = { currentTab = StudentTab.ALERTS },
                            onOpenSearch = { currentTab = StudentTab.SEARCH }
                        )

                        StudentTab.LIBRARY -> LibraryScreen(
                            initialSemester = libraryInitialSemester,
                            initialCategory = libraryInitialCategory,
                            categories = categories,
                            folders = folders,
                            materials = publishedMaterials,
                            selectedIds = selectedMaterialIds,
                            onToggleSelect = libraryViewModel::toggleSelectMaterial,
                            onSelectAll = libraryViewModel::selectAllInList,
                            onClearSelection = libraryViewModel::clearSelection,
                            onOpenMaterial = { mat -> libraryViewModel.openViewer(context, mat) },
                            onDownloadMaterial = { mat -> libraryViewModel.downloadMaterial(context, mat) },
                            onDownloadZip = { zipName, list -> libraryViewModel.downloadAsZip(context, zipName, list) }
                        )

                        StudentTab.SEARCH -> SearchScreen(
                            filter = searchFilter,
                            categories = categories,
                            results = filteredMaterials,
                            onUpdateFilter = libraryViewModel::updateSearchFilter,
                            onResetFilters = libraryViewModel::resetSearchFilters,
                            onOpenMaterial = { mat -> libraryViewModel.openViewer(context, mat) },
                            onDownloadMaterial = { mat -> libraryViewModel.downloadMaterial(context, mat) }
                        )

                        StudentTab.ALERTS -> AlertsAndCommunicationScreen(
                            notifications = notifications,
                            readIds = readNotifIds,
                            queries = studentQueries,
                            activeQueryMessages = activeQueryMessages,
                            unreadQueryReplies = unreadQueryReplies,
                            materials = publishedMaterials,
                            isSubmitting = isSubmittingComm,
                            localAlertsEnabled = localAlertsEnabled,
                            onToggleLocalAlerts = onToggleLocalAlerts,
                            onMarkRead = libraryViewModel::markNotificationRead,
                            onMarkAllRead = libraryViewModel::markAllNotificationsRead,
                            onOpenMaterial = { mat -> libraryViewModel.openViewer(context, mat) },
                            onOpenAttachment = { att -> libraryViewModel.openAttachment(context, att) },
                            onSubmitQuery = { sem, cat, subj, msg, att, onDone ->
                                libraryViewModel.submitQuery(context, sem, cat, subj, msg, att, onDone)
                            },
                            onOpenQueryThread = libraryViewModel::openQueryThread,
                            onCloseQueryThread = libraryViewModel::closeQueryThread,
                            onReplyToQuery = { q, body, att, onDone ->
                                libraryViewModel.replyToQuery(context, q, body, att, onDone)
                            }
                        )

                        StudentTab.ABOUT -> AboutAndProfileScreen(
                            userProfile = userProfile,
                            userName = displayName,
                            userEmail = userEmail,
                            photoUrl = photoUrl,
                            isAdmin = libraryViewModel.isAdmin,
                            themeMode = themeMode,
                            localAlertsEnabled = localAlertsEnabled,
                            onSetThemeMode = onSetThemeMode,
                            onToggleLocalAlerts = onToggleLocalAlerts,
                            onOpenAdminDashboard = { showAdminDashboard = true },
                            onSignOut = doSignOut
                        )
                    }
                }
            }
        }
    }

    // In-App PDF & Image Viewer Dialog
    viewerState?.let { state ->
        MaterialViewerDialog(
            state = state,
            onDismiss = libraryViewModel::closeViewer,
            onDownload = { file -> libraryViewModel.downloadMaterial(context, state.material, file) },
            onOpenExternal = { file -> libraryViewModel.openMaterialExternally(context, state.material, file) }
        )
    }
}
