package tech.printbuddy.mobile.phone.ui.shell

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.BuildConfig
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.EdgeAccessPrompt
import tech.printbuddy.mobile.SharedImportPayload
import tech.printbuddy.mobile.phone.PrintbuddyContainer
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.net.PairingParseResult
import tech.printbuddy.mobile.phone.data.net.PairingPayload
import tech.printbuddy.mobile.phone.data.net.PairingPayloadParser
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ThemeMode
import tech.printbuddy.mobile.phone.ui.archive.ArchiveDetailScreen
import tech.printbuddy.mobile.phone.ui.archive.ArchiveScreen
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.PrintbuddyAppLogo
import tech.printbuddy.mobile.phone.ui.extras.MaintenanceScreen
import tech.printbuddy.mobile.phone.ui.extras.ProjectDetailScreen
import tech.printbuddy.mobile.phone.ui.extras.ProjectsScreen
import tech.printbuddy.mobile.phone.ui.extras.StatsScreen
import tech.printbuddy.mobile.phone.ui.files.FilesScreen
import tech.printbuddy.mobile.phone.ui.files.LibraryTrashScreen
import tech.printbuddy.mobile.phone.ui.files.PrinterFilesScreen
import tech.printbuddy.mobile.phone.ui.gyroidvault.GyroidVaultScreen
import tech.printbuddy.mobile.phone.ui.inventory.InventoryScreen
import tech.printbuddy.mobile.phone.ui.inventory.OfdBrowserScreen
import tech.printbuddy.mobile.phone.ui.printers.PrinterCameraScreen
import tech.printbuddy.mobile.phone.ui.printers.PrinterDetailScreen
import tech.printbuddy.mobile.phone.ui.printers.PrintersDashboardScreen
import tech.printbuddy.mobile.phone.ui.queue.QueueMappingScreen
import tech.printbuddy.mobile.phone.ui.queue.QueueScreen
import tech.printbuddy.mobile.phone.ui.settings.AboutScreen
import tech.printbuddy.mobile.phone.ui.settings.AppSettingsScreen
import tech.printbuddy.mobile.phone.ui.settings.ServerNotificationsScreen
import tech.printbuddy.mobile.phone.ui.settings.ServerSettingsScreen
import tech.printbuddy.mobile.phone.ui.setup.EdgeAccessWebViewDialog
import tech.printbuddy.mobile.phone.ui.setup.EdgeServiceTokenDialog
import tech.printbuddy.mobile.phone.ui.setup.PairingConfirmDialog
import tech.printbuddy.mobile.phone.ui.setup.SetupScreen
import tech.printbuddy.mobile.phone.ui.theme.PrintbuddyPhoneTheme
import tech.printbuddy.mobile.phone.ui.webimport.WebImportScreen

private data class TopTabSpec(
    val route: PhoneRoute,
    val label: String,
    val icon: ImageVector,
)

private val TOP_TABS = listOf(
    TopTabSpec(PhoneRoute.Printers, "Printers", Icons.Rounded.Print),
    TopTabSpec(PhoneRoute.Queue, "Queue", Icons.AutoMirrored.Rounded.FormatListBulleted),
    TopTabSpec(PhoneRoute.Archive, "Archive", Icons.Rounded.History),
    TopTabSpec(PhoneRoute.Inventory, "Filaments", Icons.Rounded.Album),
    TopTabSpec(PhoneRoute.Files, "Library", Icons.Rounded.Folder),
)

/**
 * Root Compose entrypoint for the Printbuddy phone app. Applies the user's
 * Material 3 theme, switches between [SetupScreen] and the signed-in Navigation
 * 3 shell, requests `POST_NOTIFICATIONS` once on API 33+, and surfaces
 * Cloudflare Access re-authentication prompts from [PrintbuddyContainer].
 */
@Composable
fun AppRoot(
    container: PrintbuddyContainer,
    pendingPrinterId: Int?,
    onConsumePendingPrinter: () -> Unit,
    pendingSharedImport: SharedImportPayload? = null,
    onConsumePendingSharedImport: () -> Unit = {},
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by container.settings.collectAsStateWithLifecycle()
    val session by container.session.collectAsStateWithLifecycle()
    val profile by container.profile.collectAsStateWithLifecycle()
    val currentUser by container.currentUser.collectAsStateWithLifecycle()
    val serverInfo by container.serverInfo.collectAsStateWithLifecycle()
    val serverVersion by container.serverVersion.collectAsStateWithLifecycle()
    val needsReauth by container.needsReauth.collectAsStateWithLifecycle()
    val edgePrompt by container.edgePrompt.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    var promptedNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}

    val activeSession = session?.takeIf { !needsReauth }

    LaunchedEffect(activeSession?.profile?.baseUrl, settings.notifications.enabled) {
        if (activeSession == null || !settings.notifications.enabled || promptedNotifications) {
            return@LaunchedEffect
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                promptedNotifications = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var edgeWebViewPrompt by remember { mutableStateOf<EdgeAccessPrompt?>(null) }
    var edgeTokenPrompt by remember { mutableStateOf<EdgeAccessPrompt?>(null) }
    var pendingDeepLinkPairing by remember { mutableStateOf<PairingPayload?>(null) }
    var deepLinkPairingError by remember { mutableStateOf<String?>(null) }
    var setupPairingPrefill by remember { mutableStateOf<PairingPayload?>(null) }

    LaunchedEffect(edgePrompt) {
        if (edgePrompt == null) {
            edgeWebViewPrompt = null
            edgeTokenPrompt = null
        }
    }

    LaunchedEffect(pendingSharedImport?.nonce) {
        val rawPairing = pendingSharedImport?.pairingUri ?: return@LaunchedEffect
        onConsumePendingSharedImport()
        when (val parsed = PairingPayloadParser.parse(rawPairing, allowBareServerUrl = false)) {
            is PairingParseResult.Valid -> {
                deepLinkPairingError = null
                pendingDeepLinkPairing = parsed.payload
            }
            is PairingParseResult.Invalid -> {
                pendingDeepLinkPairing = null
                deepLinkPairingError = parsed.message
            }
        }
    }

    val pendingFileOrTextImport = pendingSharedImport?.takeIf { it.pairingUri == null }

    PrintbuddyPhoneTheme(
        darkTheme = darkTheme,
        accentPreset = settings.accentPreset,
        dynamicColor = settings.dynamicColor,
    ) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            if (activeSession == null) {
                SetupScreen(
                    container = container,
                    initialProfile = profile,
                    needsReauth = needsReauth,
                    pendingPairingPrefill = setupPairingPrefill,
                    onConsumePairingPrefill = { setupPairingPrefill = null },
                )
            } else {
                key(activeSession.profile.baseUrl, activeSession.profile.authMode.name) {
                    SignedInShell(
                        container = container,
                        session = activeSession,
                        currentUser = currentUser,
                        serverFlavor = serverInfo?.flavor ?: ServerFlavor.OTHER,
                        serverVersion = serverInfo?.displayVersion ?: serverVersion,
                        pendingPrinterId = pendingPrinterId,
                        onConsumePendingPrinter = onConsumePendingPrinter,
                        pendingSharedImport = pendingFileOrTextImport,
                        onConsumePendingSharedImport = onConsumePendingSharedImport,
                        onRoutePairingToSetup = { failedPayload ->
                            setupPairingPrefill = failedPayload
                            container.signOut(keepUrl = false)
                        },
                        onExit = onExit,
                    )
                }
            }
        }

        val activePairing = pendingDeepLinkPairing
        val pairingError = deepLinkPairingError
        if (activePairing != null) {
            key(activePairing) {
                PairingConfirmDialog(
                    container = container,
                    payload = activePairing,
                    currentProfile = activeSession?.profile ?: profile,
                    onPaired = {
                        if (pendingDeepLinkPairing == activePairing) {
                            pendingDeepLinkPairing = null
                        }
                    },
                    onNeedsTlsOrEdge = { failedPayload, _ ->
                        if (pendingDeepLinkPairing == activePairing) {
                            pendingDeepLinkPairing = null
                        }
                        setupPairingPrefill = failedPayload
                        if (activeSession != null) {
                            container.signOut(keepUrl = false)
                        }
                    },
                    onDismiss = {
                        if (pendingDeepLinkPairing == activePairing) {
                            pendingDeepLinkPairing = null
                        }
                    },
                )
            }
        } else if (pairingError != null) {
            AlertDialog(
                onDismissRequest = { deepLinkPairingError = null },
                title = { Text("Invalid pairing link") },
                text = { Text(pairingError) },
                confirmButton = {
                    TextButton(onClick = { deepLinkPairingError = null }) {
                        Text(stringResource(R.string.action_close))
                    }
                },
            )
        }

        val activeWebView = edgeWebViewPrompt
        val activeToken = edgeTokenPrompt
        val currentEdge = edgePrompt

        when {
            activeWebView != null -> {
                EdgeAccessWebViewDialog(
                    host = activeWebView.host,
                    httpsPort = activeWebView.httpsPort,
                    clearCookiesFirst = true,
                    onSuccess = { browserSession ->
                        edgeWebViewPrompt = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                container.store.saveEdgeAccess(browserSession)
                            }
                            container.onEdgeReauthenticated()
                        }
                    },
                    onDismiss = {
                        edgeWebViewPrompt = null
                        container.dismissEdgePrompt()
                    },
                )
            }
            activeToken != null -> {
                val existingClientId = remember(activeToken.host) {
                    val url = activeSession?.profile?.baseUrl ?: profile?.baseUrl.orEmpty()
                    if (url.isBlank()) {
                        ""
                    } else {
                        (container.store.loadCredentials(url).edge as? EdgeAccessConfig.ServiceToken)
                            ?.takeIf { it.host.equals(activeToken.host, ignoreCase = true) }
                            ?.clientId
                            .orEmpty()
                    }
                }
                EdgeServiceTokenDialog(
                    host = activeToken.host,
                    initialClientId = existingClientId,
                    onSave = { token ->
                        edgeTokenPrompt = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                container.store.saveEdgeAccess(token)
                            }
                            container.onEdgeReauthenticated()
                        }
                    },
                    onDismiss = {
                        edgeTokenPrompt = null
                        container.dismissEdgePrompt()
                    },
                    onSwitchToBrowser = {
                        edgeTokenPrompt = null
                        edgeWebViewPrompt = activeToken
                    },
                )
            }
            currentEdge != null -> {
                EdgeAccessPromptDialog(
                    prompt = currentEdge,
                    onPrimary = {
                        if (currentEdge.isServiceToken) {
                            edgeTokenPrompt = currentEdge
                        } else {
                            edgeWebViewPrompt = currentEdge
                        }
                    },
                    onChangeServer = {
                        container.signOut(keepUrl = true)
                    },
                    onDismiss = {
                        container.dismissEdgePrompt()
                    },
                )
            }
        }
    }
}

@Composable
private fun SignedInShell(
    container: PrintbuddyContainer,
    session: Session,
    currentUser: CurrentUser?,
    serverFlavor: ServerFlavor,
    serverVersion: String?,
    pendingPrinterId: Int?,
    onConsumePendingPrinter: () -> Unit,
    pendingSharedImport: SharedImportPayload?,
    onConsumePendingSharedImport: () -> Unit,
    onRoutePairingToSetup: (PairingPayload) -> Unit,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val backStack = rememberNavBackStack(PhoneRoute.Printers)
    var showChangeServerConfirm by remember { mutableStateOf(false) }

    val currentRoute = backStack.lastOrNull() as? PhoneRoute ?: PhoneRoute.Printers
    val isTopLevel = currentRoute.isTopLevel()

    fun openDrawer() {
        scope.launch { drawerState.open() }
    }

    fun closeDrawerAnd(action: () -> Unit) {
        scope.launch {
            drawerState.close()
            action()
        }
    }

    fun push(route: PhoneRoute) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    fun switchTab(tab: PhoneRoute) {
        if (backStack.size == 1 && backStack.lastOrNull() == tab) return
        backStack.clear()
        backStack.add(tab)
    }

    fun pop() {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            backStack.size > 1 -> backStack.removeAt(backStack.lastIndex)
            currentRoute.isTopLevel() && currentRoute != PhoneRoute.Printers -> {
                backStack.clear()
                backStack.add(PhoneRoute.Printers)
            }
            else -> onExit()
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(pendingPrinterId) {
        val printerId = pendingPrinterId ?: return@LaunchedEffect
        val target = PhoneRoute.PrinterDetail(printerId)
        if (backStack.lastOrNull() != target) {
            backStack.add(target)
        }
        onConsumePendingPrinter()
    }

    LaunchedEffect(pendingSharedImport?.nonce) {
        if (pendingSharedImport == null) return@LaunchedEffect
        if (backStack.lastOrNull() != PhoneRoute.WebImport) {
            backStack.add(PhoneRoute.WebImport)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isTopLevel,
        drawerContent = {
            AppDrawerContent(
                session = session,
                currentUser = currentUser,
                serverVersion = serverVersion,
                currentRoute = currentRoute,
                onNavigate = { route -> closeDrawerAnd { push(route) } },
                onChangeServer = { closeDrawerAnd { showChangeServerConfirm = true } },
            )
        },
    ) {
        // Zero content insets so inner TopAppBars consume the status bar once without double padding.
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (isTopLevel) {
                    NavigationBar {
                        TOP_TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { switchTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            val tabModifier = if (isTopLevel) {
                Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            } else {
                Modifier.fillMaxSize()
            }

            NavDisplay(
                backStack = backStack,
                onBack = ::pop,
                modifier = Modifier.fillMaxSize(),
                entryProvider = entryProvider {
                    entry<PhoneRoute.Printers> {
                        PrintersDashboardScreen(
                            session = session,
                            currentUser = currentUser,
                            onOpenDrawer = ::openDrawer,
                            onOpenPrinter = { id -> push(PhoneRoute.PrinterDetail(id)) },
                            onOpenCamera = { id, name -> push(PhoneRoute.PrinterCamera(id, name)) },
                            modifier = tabModifier,
                        )
                    }
                    entry<PhoneRoute.PrinterDetail> { key ->
                        PrinterDetailScreen(
                            session = session,
                            printerId = key.printerId,
                            currentUser = currentUser,
                            hmsCatalog = container.hmsCatalog,
                            serverFlavor = serverFlavor,
                            onBack = ::pop,
                            onOpenCamera = { id, name -> push(PhoneRoute.PrinterCamera(id, name)) },
                            onOpenQueue = { switchTab(PhoneRoute.Queue) },
                            onOpenPrinterFiles = { id, name -> push(PhoneRoute.PrinterFiles(id, name)) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.PrinterCamera> { key ->
                        PrinterCameraScreen(
                            session = session,
                            printerId = key.printerId,
                            printerName = key.printerName,
                            currentUser = currentUser,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.PrinterFiles> { key ->
                        PrinterFilesScreen(
                            session = session,
                            printerId = key.printerId,
                            printerName = key.printerName,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenQueue = { switchTab(PhoneRoute.Queue) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Queue> {
                        QueueScreen(
                            session = session,
                            currentUser = currentUser,
                            onOpenDrawer = ::openDrawer,
                            onOpenMapping = { id -> push(PhoneRoute.QueueMapping(id)) },
                            onOpenPrinter = { id -> push(PhoneRoute.PrinterDetail(id)) },
                            modifier = tabModifier,
                        )
                    }
                    entry<PhoneRoute.QueueMapping> { key ->
                        QueueMappingScreen(
                            session = session,
                            itemId = key.itemId,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Archive> {
                        ArchiveScreen(
                            session = session,
                            currentUser = currentUser,
                            onOpenDrawer = ::openDrawer,
                            onOpenArchive = { id -> push(PhoneRoute.ArchiveDetail(id)) },
                            modifier = tabModifier,
                        )
                    }
                    entry<PhoneRoute.ArchiveDetail> { key ->
                        ArchiveDetailScreen(
                            session = session,
                            archiveId = key.archiveId,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenQueue = { switchTab(PhoneRoute.Queue) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Inventory> {
                        InventoryScreen(
                            session = session,
                            currentUser = currentUser,
                            onOpenDrawer = ::openDrawer,
                            onOpenOfdBrowser = { push(PhoneRoute.OfdBrowser) },
                            modifier = tabModifier,
                        )
                    }
                    entry<PhoneRoute.OfdBrowser> {
                        OfdBrowserScreen(
                            session = session,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Files> {
                        FilesScreen(
                            session = session,
                            currentUser = currentUser,
                            onOpenDrawer = ::openDrawer,
                            onOpenGyroidVault = { push(PhoneRoute.GyroidVault) },
                            onOpenWebImport = { push(PhoneRoute.WebImport) },
                            onOpenQueue = { switchTab(PhoneRoute.Queue) },
                            onOpenPrinterFiles = { id, name -> push(PhoneRoute.PrinterFiles(id, name)) },
                            onOpenTrash = { push(PhoneRoute.LibraryTrash) },
                            modifier = tabModifier,
                        )
                    }
                    entry<PhoneRoute.LibraryTrash> {
                        LibraryTrashScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.GyroidVault> {
                        GyroidVaultScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenFiles = { switchTab(PhoneRoute.Files) },
                            onOpenServerSettings = { push(PhoneRoute.ServerSettings) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.WebImport> {
                        WebImportScreen(
                            session = session,
                            currentUser = currentUser,
                            pendingSharedText = pendingSharedImport?.rawText,
                            pendingSharedUri = pendingSharedImport?.streamUri,
                            pendingSharedMimeType = pendingSharedImport?.mimeType,
                            pendingSharedNonce = pendingSharedImport?.nonce ?: 0L,
                            onConsumePendingShare = onConsumePendingSharedImport,
                            onBack = ::pop,
                            onOpenFiles = { switchTab(PhoneRoute.Files) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Projects> {
                        ProjectsScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenProject = { id -> push(PhoneRoute.ProjectDetail(id)) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.ProjectDetail> { key ->
                        ProjectDetailScreen(
                            session = session,
                            projectId = key.projectId,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenArchive = { id -> push(PhoneRoute.ArchiveDetail(id)) },
                            onOpenQueue = { switchTab(PhoneRoute.Queue) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Maintenance> {
                        MaintenanceScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.Stats> {
                        StatsScreen(
                            session = session,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.AppSettings> {
                        AppSettingsScreen(
                            container = container,
                            onBack = ::pop,
                            onOpenNotifications = { push(PhoneRoute.AppNotifications) },
                            onRoutePairingToSetup = onRoutePairingToSetup,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.AppNotifications> {
                        AppSettingsScreen(
                            container = container,
                            onBack = ::pop,
                            notificationsOnly = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.ServerSettings> {
                        ServerSettingsScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenServerNotifications = { push(PhoneRoute.ServerNotifications) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.ServerNotifications> {
                        ServerNotificationsScreen(
                            session = session,
                            currentUser = currentUser,
                            onBack = ::pop,
                            onOpenAppSettings = { push(PhoneRoute.AppNotifications) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    entry<PhoneRoute.About> {
                        AboutScreen(
                            container = container,
                            onBack = ::pop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                },
            )
        }
    }

    if (showChangeServerConfirm) {
        ConfirmDialog(
            title = "Change server?",
            body = "You will be signed out of ${session.profile.displayName} and saved credentials will be cleared from this device.",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                showChangeServerConfirm = false
                container.signOut()
            },
            onDismiss = { showChangeServerConfirm = false },
        )
    }
}

@Composable
private fun AppDrawerContent(
    session: Session,
    currentUser: CurrentUser?,
    serverVersion: String?,
    currentRoute: PhoneRoute,
    onNavigate: (PhoneRoute) -> Unit,
    onChangeServer: () -> Unit,
) {
    ModalDrawerSheet(modifier = Modifier.widthIn(max = 320.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PrintbuddyAppLogo(size = 40.dp, cornerRadius = 12.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val versionLine = if (!serverVersion.isNullOrBlank()) {
                            "v${BuildConfig.VERSION_NAME} · Server $serverVersion"
                        } else {
                            "v${BuildConfig.VERSION_NAME}"
                        }
                        Text(
                            text = versionLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = session.profile.baseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val identityLine = when {
                    currentUser != null && session.profile.authMode == AuthMode.API_KEY ->
                        "${currentUser.username} · ${currentUser.role} (API key)"
                    currentUser != null ->
                        "${currentUser.username} · ${currentUser.role}"
                    session.profile.authMode == AuthMode.API_KEY ->
                        "Signed in with API key"
                    session.profile.authMode == AuthMode.NONE ->
                        "No authentication"
                    else -> null
                }
                if (identityLine != null) {
                    Text(
                        text = identityLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))

            DrawerEntry(
                label = "GyroidVault",
                icon = Icons.Rounded.ViewInAr,
                selected = currentRoute == PhoneRoute.GyroidVault,
                onClick = { onNavigate(PhoneRoute.GyroidVault) },
            )
            DrawerEntry(
                label = "Web import",
                icon = Icons.Rounded.Public,
                selected = currentRoute == PhoneRoute.WebImport,
                onClick = { onNavigate(PhoneRoute.WebImport) },
            )
            DrawerEntry(
                label = "Projects",
                icon = Icons.Rounded.Workspaces,
                selected = currentRoute == PhoneRoute.Projects,
                onClick = { onNavigate(PhoneRoute.Projects) },
            )
            DrawerEntry(
                label = "Maintenance",
                icon = Icons.Rounded.Build,
                selected = currentRoute == PhoneRoute.Maintenance,
                onClick = { onNavigate(PhoneRoute.Maintenance) },
            )
            DrawerEntry(
                label = "Statistics",
                icon = Icons.Rounded.BarChart,
                selected = currentRoute == PhoneRoute.Stats,
                onClick = { onNavigate(PhoneRoute.Stats) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))

            DrawerEntry(
                label = "App settings",
                icon = Icons.Rounded.Settings,
                selected = currentRoute == PhoneRoute.AppSettings,
                onClick = { onNavigate(PhoneRoute.AppSettings) },
            )
            DrawerEntry(
                label = "Notifications",
                icon = Icons.Rounded.Notifications,
                selected = currentRoute == PhoneRoute.AppNotifications,
                onClick = { onNavigate(PhoneRoute.AppNotifications) },
            )
            DrawerEntry(
                label = "Server settings",
                icon = Icons.Rounded.Tune,
                selected = currentRoute == PhoneRoute.ServerSettings,
                onClick = { onNavigate(PhoneRoute.ServerSettings) },
            )
            DrawerEntry(
                label = "Change server",
                icon = Icons.Rounded.SwapHoriz,
                selected = false,
                onClick = onChangeServer,
            )
            DrawerEntry(
                label = "About",
                icon = Icons.Rounded.Info,
                selected = currentRoute == PhoneRoute.About,
                onClick = { onNavigate(PhoneRoute.About) },
            )
        }
    }
}

@Composable
private fun DrawerEntry(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
            )
        },
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
    )
}

@Composable
private fun EdgeAccessPromptDialog(
    prompt: EdgeAccessPrompt,
    onPrimary: () -> Unit,
    onChangeServer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val body = when {
        prompt.isServiceToken ->
            "The Cloudflare Access service token for ${prompt.host} was rejected. Update the token, switch to browser sign-in, or open setup."
        prompt.isRejected ->
            "Your Cloudflare Access session for ${prompt.host} expired or was rejected. Sign in again to continue."
        else ->
            "Cloudflare Access sign-in is required to reach ${prompt.host}."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Cloudflare Access") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = body)
                if (prompt.isServiceToken) {
                    TextButton(
                        onClick = onChangeServer,
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(text = "Open setup")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onPrimary) {
                Text(text = if (prompt.isServiceToken) "Update token" else "Sign in")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Dismiss")
            }
        },
    )
}
