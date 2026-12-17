package tech.printbuddy.mobile.phone

import android.content.Context
import android.text.format.DateFormat
import coil3.ImageLoader
import java.io.Closeable
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.PrintAlarm
import tech.printbuddy.mobile.phone.bg.EdgeCookies
import tech.printbuddy.mobile.phone.bg.NotificationHelper
import tech.printbuddy.mobile.phone.bg.OngoingNotificationHost
import tech.printbuddy.mobile.phone.bg.PrintMonitor
import tech.printbuddy.mobile.phone.bg.PrintMonitorService
import tech.printbuddy.mobile.phone.bg.WidgetPublisher
import tech.printbuddy.mobile.phone.data.model.HmsCatalog
import tech.printbuddy.mobile.phone.data.model.ServerInfo
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.net.PrintbuddyWsClient
import tech.printbuddy.mobile.phone.data.repo.ArchiveRepository
import tech.printbuddy.mobile.phone.data.repo.AuthRepository
import tech.printbuddy.mobile.phone.data.repo.ExtrasRepository
import tech.printbuddy.mobile.phone.data.repo.FilesRepository
import tech.printbuddy.mobile.phone.data.repo.GyroidVaultRepository
import tech.printbuddy.mobile.phone.data.repo.MakerWorldRepository
import tech.printbuddy.mobile.phone.data.repo.InventoryRepository
import tech.printbuddy.mobile.phone.data.repo.PrintersRepository
import tech.printbuddy.mobile.phone.data.repo.QueueRepository
import tech.printbuddy.mobile.phone.data.repo.ServerIntegrationsRepository
import tech.printbuddy.mobile.phone.data.store.AppSettings
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.PhoneStore
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.ui.common.buildPrintbuddyImageLoader
import tech.printbuddy.mobile.phone.wear.WatchConfigSync
import tech.printbuddy.mobile.phone.wear.WatchQueueGateway
import tech.printbuddy.mobile.phone.wear.WearRpcDispatcher

/** Prompt state surfaced when Cloudflare Access rejects or requires credentials. */
data class EdgeAccessPrompt(
    val host: String,
    val httpsPort: Int?,
    val isRejected: Boolean,
    val isServiceToken: Boolean = false,
)

/** Active per-server dependency graph owned by [PrintbuddyContainer]. */
data class Session(
    val profile: ServerProfile,
    val api: PrintbuddyApiClient,
    val ws: PrintbuddyWsClient,
    val printers: PrintersRepository,
    val queue: QueueRepository,
    val archive: ArchiveRepository,
    val inventory: InventoryRepository,
    val files: FilesRepository,
    val gyroidVault: GyroidVaultRepository,
    val makerWorld: MakerWorldRepository,
    val extras: ExtrasRepository,
    val integrations: ServerIntegrationsRepository,
    val watchQueue: WatchQueueGateway,
    val imageLoader: ImageLoader,
) : Closeable {
    override fun close() {
        runCatching { ws.close() }
        runCatching { imageLoader.shutdown() }
        runCatching { api.close() }
    }
}

/**
 * Process-scoped manual dependency container for the single configured
 * Printbuddy server, repositories, WebSocket, background monitor, and Wear relay.
 */
class PrintbuddyContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store: PhoneStore = PhoneStore(appContext)
    val authRepo: AuthRepository = AuthRepository()
    val hmsCatalog: HmsCatalog = HmsCatalog.load(appContext)
    val notificationHelper: NotificationHelper = NotificationHelper(appContext)
    val ongoingHost: OngoingNotificationHost = OngoingNotificationHost(appContext)
    val printMonitor: PrintMonitor = PrintMonitor(
        is24Hour = { DateFormat.is24HourFormat(appContext) },
        hmsDescribe = hmsCatalog::describe,
    )
    val watchConfigSync: WatchConfigSync = WatchConfigSync(appContext, store)

    private val sessionLock = Any()
    private val initialized = AtomicBoolean(false)

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _profile = MutableStateFlow<ServerProfile?>(null)
    val profile: StateFlow<ServerProfile?> = _profile.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _currentUser = MutableStateFlow<CurrentUser?>(null)
    val currentUser: StateFlow<CurrentUser?> = _currentUser.asStateFlow()

    private val _serverInfo = MutableStateFlow<ServerInfo?>(null)
    val serverInfo: StateFlow<ServerInfo?> = _serverInfo.asStateFlow()

    private val _serverVersion = MutableStateFlow<String?>(null)
    val serverVersion: StateFlow<String?> = _serverVersion.asStateFlow()

    private val _needsReauth = MutableStateFlow(false)
    val needsReauth: StateFlow<Boolean> = _needsReauth.asStateFlow()

    private val _edgePrompt = MutableStateFlow<EdgeAccessPrompt?>(null)
    val edgePrompt: StateFlow<EdgeAccessPrompt?> = _edgePrompt.asStateFlow()

    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private val _refreshRequests = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    internal val refreshRequests: SharedFlow<Unit> = _refreshRequests.asSharedFlow()

    val wearRpcDispatcher: WearRpcDispatcher = WearRpcDispatcher(
        store = store,
        apiProvider = { _session.value?.api },
        queueGatewayProvider = { _session.value?.watchQueue },
        wsStatusesProvider = {
            _session.value?.let { s ->
                if (s.ws.connected.value) s.ws.statuses.value else emptyMap()
            } ?: emptyMap()
        },
        onStateMutated = { _refreshRequests.tryEmit(Unit) },
    )

    /**
     * Loads persisted settings, profile, cached metadata, and builds a ready
     * [Session] (without opening the WebSocket until [onForeground] or
     * [PrintMonitorService] starts it, so cold Wear wakes stay idle afterward).
     */
    fun initialize() {
        if (!initialized.compareAndSet(false, true)) return
        val startedSession: Session?
        val fg: Boolean
        val bgEnabled: Boolean
        synchronized(sessionLock) {
            val loadedSettings = store.loadSettings()
            val loadedProfile = store.loadProfile()
            _settings.value = loadedSettings
            _profile.value = loadedProfile
            _currentUser.value = store.loadCurrentUser()
            _serverVersion.value = store.loadServerVersion()

            if (loadedProfile == null) {
                _needsReauth.value = false
                startedSession = null
            } else {
                val reauth = store.needsReauth(loadedProfile)
                _needsReauth.value = reauth
                startedSession = if (reauth) {
                    null
                } else {
                    buildSession(loadedProfile).also { _session.value = it }
                }
            }
            fg = _isForeground.value
            bgEnabled = loadedSettings.bgMonitoringEnabled
        }
        if (startedSession != null && fg) {
            startedSession.ws.start()
            if (bgEnabled) PrintMonitorService.start(appContext)
        }
    }

    /** Persists [profile], swaps in a fresh [Session], and syncs metadata and watch config. */
    fun activateServer(
        profile: ServerProfile,
        currentUser: CurrentUser? = null,
        serverInfo: ServerInfo? = null,
    ) {
        val previous: Session?
        val created: Session?
        val reauth: Boolean
        val sameServer: Boolean
        val fg: Boolean
        val bgEnabled: Boolean
        synchronized(sessionLock) {
            previous = _session.value
            sameServer = _profile.value?.baseUrl == profile.baseUrl
            store.saveProfile(profile)
            _profile.value = profile
            _edgePrompt.value = null

            when {
                currentUser != null -> {
                    store.saveCurrentUser(currentUser)
                    _currentUser.value = currentUser
                }
                !sameServer -> {
                    store.saveCurrentUser(null)
                    _currentUser.value = null
                }
            }

            when {
                serverInfo != null -> {
                    _serverInfo.value = serverInfo
                    store.saveServerVersion(serverInfo.version)
                    _serverVersion.value = serverInfo.version
                }
                !sameServer -> {
                    _serverInfo.value = null
                    store.saveServerVersion(null)
                    _serverVersion.value = null
                }
            }

            if (!sameServer) {
                printMonitor.reset()
            }

            reauth = store.needsReauth(profile)
            _needsReauth.value = reauth
            created = if (reauth) null else buildSession(profile)
            _session.value = created
            fg = _isForeground.value
            bgEnabled = _settings.value.bgMonitoringEnabled
        }

        if (!sameServer) {
            WidgetPublisher.clear(appContext)
        }
        previous?.close()

        if (created == null) {
            PrintMonitorService.stop(appContext)
        } else {
            if (fg) {
                created.ws.start()
                if (bgEnabled) PrintMonitorService.start(appContext)
            } else if (!bgEnabled) {
                PrintMonitorService.stop(appContext)
            }
            refreshSessionMetadata()
        }
        if (!reauth) syncWatchConfig()
    }

    /** Atomically updates and persists [AppSettings], reacting to monitor and watch-theme edits. */
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val prev: AppSettings
        val next: AppSettings
        val active: Session?
        val fg: Boolean
        synchronized(sessionLock) {
            prev = _settings.value
            next = transform(prev)
            if (next == prev) return
            _settings.value = next
            store.saveSettings(next)
            active = _session.value
            fg = _isForeground.value
        }

        if (next.notifications.enabled && !prev.notifications.enabled) {
            notificationHelper.ensureChannels()
        }

        if (next.bgMonitoringEnabled != prev.bgMonitoringEnabled) {
            if (next.bgMonitoringEnabled) {
                if (active != null && fg) {
                    PrintMonitorService.start(appContext)
                }
            } else {
                PrintMonitorService.stop(appContext)
                if (!fg) active?.ws?.stop()
            }
        }

        val watchThemeChanged = next.accentPreset != prev.accentPreset ||
            next.watchAccentPreset != prev.watchAccentPreset ||
            next.watchThemeFollowsWatchFace != prev.watchThemeFollowsWatchFace
        if (watchThemeChanged) syncWatchConfig()
    }

    fun updateCurrentUser(user: CurrentUser?) {
        store.saveCurrentUser(user)
        _currentUser.value = user
    }

    /** Best-effort refresh of server info/version and `/api/v1/auth/me` for the active session. */
    fun refreshSessionMetadata() {
        val active = _session.value ?: return
        appScope.launch(Dispatchers.IO) {
            val info = try {
                authRepo.fetchServerInfo(active.api)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (info != null && _session.value?.api === active.api) {
                _serverInfo.value = info
                store.saveServerVersion(info.version)
                _serverVersion.value = info.version
            }

            if (active.profile.authMode == AuthMode.NONE) return@launch
            try {
                val user = authRepo.fetchCurrentUser(active.api)
                if (_session.value?.api === active.api) {
                    updateCurrentUser(user)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isUnauthorized) {
                    var expiredSession: Session? = null
                    synchronized(sessionLock) {
                        val current = _session.value
                        if (current != null && current.api === active.api &&
                            store.needsReauth(active.profile)
                        ) {
                            _needsReauth.value = true
                            _session.value = null
                            expiredSession = current
                        }
                    }
                    expiredSession?.let { stale ->
                        PrintMonitorService.stop(appContext)
                        stale.close()
                    }
                }
            } catch (_: Exception) {
                // Keep cached user on transient connectivity errors.
            }
        }
    }

    /**
     * Reloads encrypted credentials into the active [PrintbuddyApiClient], replaces
     * the Coil [ImageLoader] if TLS settings rebuilt the media client, reconnects
     * the WebSocket when active, and pushes the updated configuration to Wear.
     */
    fun reloadCredentialsAndSyncWatch() {
        var sessionToClose: Session? = null
        var loaderToShutdown: ImageLoader? = null
        var sessionToReconnect: Session? = null
        var shouldStopService = false

        synchronized(sessionLock) {
            val currentProfile = _profile.value
            val current = _session.value
            if (currentProfile != null) {
                val reauth = store.needsReauth(currentProfile)
                _needsReauth.value = reauth
                when {
                    current != null && reauth -> {
                        _session.value = null
                        sessionToClose = current
                        shouldStopService = true
                    }
                    current != null -> {
                        val beforeMedia = current.api.mediaHttpClient
                        current.api.reloadCredentials()
                        val afterMedia = current.api.mediaHttpClient
                        if (afterMedia !== beforeMedia) {
                            loaderToShutdown = current.imageLoader
                            val updated = current.copy(
                                imageLoader = buildPrintbuddyImageLoader(appContext, afterMedia),
                            )
                            _session.value = updated
                            sessionToReconnect = updated
                        } else {
                            sessionToReconnect = current
                        }
                    }
                    !reauth -> {
                        val created = buildSession(currentProfile)
                        _session.value = created
                        sessionToReconnect = created
                    }
                }
            }
        }

        if (shouldStopService) PrintMonitorService.stop(appContext)
        sessionToClose?.close()
        loaderToShutdown?.let { runCatching { it.shutdown() } }
        sessionToReconnect
            ?.takeIf { _isForeground.value || PrintMonitorService.isRunning }
            ?.ws
            ?.reconnect()
        syncWatchConfig()
    }

    fun syncWatchConfig() {
        appScope.launch(Dispatchers.IO) {
            try {
                watchConfigSync.syncNow()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort; no watch may be paired.
            }
        }
    }

    /**
     * Clears stored credentials (and server profile unless [keepUrl] is `true`),
     * stops monitoring/WebSocket/alarms, resets widgets, closes the active session,
     * and pushes the signed-out state to any paired watch.
     */
    fun signOut(keepUrl: Boolean = false) {
        val previous: Session?
        synchronized(sessionLock) {
            previous = _session.value
            _session.value = null
            _edgePrompt.value = null
            _currentUser.value = null
            if (keepUrl) {
                store.clearAccountCredentials()
                _needsReauth.value = _profile.value?.let(store::needsReauth) ?: false
            } else {
                store.clearServer()
                _profile.value = null
                _serverInfo.value = null
                _serverVersion.value = null
                _needsReauth.value = false
            }
            printMonitor.reset()
        }

        PrintMonitorService.stop(appContext)
        ongoingHost.clear()
        PrintAlarm.stopAll(appContext)
        WidgetPublisher.clear(appContext)
        previous?.close()

        if (!keepUrl) {
            appScope.launch(Dispatchers.Main.immediate) {
                runCatching { EdgeCookies.clear() }
            }
        }
        syncWatchConfig()
    }

    fun onForeground() {
        val active: Session?
        val bgEnabled: Boolean
        synchronized(sessionLock) {
            _isForeground.value = true
            active = _session.value
            bgEnabled = _settings.value.bgMonitoringEnabled
        }
        if (active != null) {
            active.ws.start()
            if (bgEnabled) PrintMonitorService.sync(appContext, shouldRun = true)
            refreshSessionMetadata()
        }
        syncWatchConfig()
    }

    fun onBackground() {
        val active: Session?
        val bgEnabled: Boolean
        synchronized(sessionLock) {
            _isForeground.value = false
            active = _session.value
            bgEnabled = _settings.value.bgMonitoringEnabled
        }
        if (active == null) {
            PrintMonitorService.stop(appContext)
            return
        }
        if (bgEnabled) {
            val running = PrintMonitorService.sync(appContext, shouldRun = true)
            if (!running && !PrintMonitorService.isRunning) {
                active.ws.stop()
            }
        } else {
            PrintMonitorService.stop(appContext)
            active.ws.stop()
        }
    }

    fun dismissEdgePrompt() {
        _edgePrompt.value = null
    }

    fun onEdgeReauthenticated() {
        _edgePrompt.value = null
        reloadCredentialsAndSyncWatch()
    }

    private fun buildSession(profile: ServerProfile): Session {
        var createdApi: PrintbuddyApiClient? = null
        val api = PrintbuddyApiClient(
            profile = profile,
            store = store,
            onEdgeRejected = { host, isServiceToken ->
                val owner = createdApi
                val active = _session.value
                if (owner == null || active?.api !== owner) {
                    return@PrintbuddyApiClient
                }
                _edgePrompt.value = EdgeAccessPrompt(
                    host = host,
                    httpsPort = httpsPortOf(profile.baseUrl),
                    isRejected = true,
                    isServiceToken = isServiceToken,
                )
            },
            onEdgeAccepted = { host ->
                val owner = createdApi
                val active = _session.value
                if (owner == null || active?.api !== owner) {
                    return@PrintbuddyApiClient
                }
                _edgePrompt.update { current ->
                    if (current != null && current.host.equals(host, ignoreCase = true)) {
                        null
                    } else {
                        current
                    }
                }
            },
        )
        createdApi = api
        val ws = PrintbuddyWsClient(api = api)
        val imageLoader = buildPrintbuddyImageLoader(appContext, api.buildMediaImageClient())
        return Session(
            profile = profile,
            api = api,
            ws = ws,
            printers = PrintersRepository(api),
            queue = QueueRepository(api),
            archive = ArchiveRepository(api),
            inventory = InventoryRepository(api),
            files = FilesRepository(api),
            gyroidVault = GyroidVaultRepository(api),
            makerWorld = MakerWorldRepository(api),
            extras = ExtrasRepository(api),
            integrations = ServerIntegrationsRepository(api),
            watchQueue = WatchQueueGateway(api, store),
            imageLoader = imageLoader,
        )
    }

    private fun httpsPortOf(baseUrl: String): Int? = try {
        val uri = URI(baseUrl)
        if (uri.scheme.equals("https", ignoreCase = true) && uri.port > 0) uri.port else null
    } catch (_: Exception) {
        null
    }
}
