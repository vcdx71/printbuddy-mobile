package tech.printbuddy.mobile.wear.state

import android.content.Context
import android.text.format.DateFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.OngoingPayload
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.WearOngoingService
import tech.printbuddy.mobile.wear.data.DemoTransport
import tech.printbuddy.mobile.wear.data.HmsCatalog
import tech.printbuddy.mobile.wear.data.HybridWearTransport
import tech.printbuddy.mobile.wear.data.RelayTransport
import tech.printbuddy.mobile.wear.data.RestTransport
import tech.printbuddy.mobile.wear.data.ServerProfile
import tech.printbuddy.mobile.wear.data.WatchConfig
import tech.printbuddy.mobile.wear.data.WatchThemeConfig
import tech.printbuddy.mobile.wear.data.WearCameraSource
import tech.printbuddy.mobile.wear.data.WearDataLayerClient
import tech.printbuddy.mobile.wear.data.WearFleet
import tech.printbuddy.mobile.wear.data.WearPlug
import tech.printbuddy.mobile.wear.data.WearQueueOp
import tech.printbuddy.mobile.wear.data.WearStore
import tech.printbuddy.mobile.wear.data.WearTransportMode
import tech.printbuddy.mobile.wear.data.displayableHmsErrors
import tech.printbuddy.mobile.wear.data.isForbiddenError
import tech.printbuddy.mobile.wear.data.isTransportError
import tech.printbuddy.mobile.wear.data.runningByEta
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger

sealed interface FleetLoadState {
    data object Loading : FleetLoadState
    data class Data(val fleet: WearFleet) : FleetLoadState
    data class Error(val error: Throwable) : FleetLoadState
}

val FleetLoadState.drawableFleet: WearFleet?
    get() = (this as? FleetLoadState.Data)?.fleet

data class WearAppState(
    val profile: ServerProfile? = null,
    val pendingOffer: WatchConfig? = null,
    val theme: WatchThemeConfig = WatchThemeConfig(),
    val fleet: FleetLoadState = FleetLoadState.Loading,
    val offlinePlateClearSupported: Boolean = true,
    val plugForbidden: Boolean = false,
    val plugs: Map<Int, WearPlug?> = emptyMap(),
    val serverVersion: String? = null,
    val serverVersionLoaded: Boolean = false,
    val phoneHasApp: Boolean? = null,
    val notificationPermissionAsked: Boolean = false,
)

/**
 * Process-scoped state and polling controller. Lives on [PrintbuddyWearApp] so
 * swiping off the root activity does not cancel the background Ongoing Activity
 * poll (`docs/wear-fleet-poll.md`).
 */
class WearFleetController(context: Context) {
    private val appContext = context.applicationContext
    val store = WearStore(appContext)
    val dataLayer = WearDataLayerClient(appContext)
    val hmsCatalog: HmsCatalog by lazy { HmsCatalog.load(appContext) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val adoptLock = Mutex()
    private val epoch = AtomicInteger(0)
    private val serverGeneration = AtomicInteger(0)

    private var transport: HybridWearTransport? = null
    private var restTransport: RestTransport? = null
    private var pollJob: Job? = null
    private var isForeground = false
    private var isBackgroundOngoing = false
    private var livePushSeen = false

    private val plugHoldJobs = HashMap<Int, Job>()
    private val plugReading = HashSet<Int>()

    private val _state = MutableStateFlow(
        WearAppState(
            profile = store.loadProfile(),
            theme = store.loadTheme(),
        ),
    )
    val state: StateFlow<WearAppState> = _state.asStateFlow()

    init {
        val initialProfile = _state.value.profile
        if (initialProfile != null) {
            rebuildTransport(initialProfile)
            seedCache(initialProfile)
        }
        startConfigWatcher()
    }

    private fun startConfigWatcher() {
        scope.launch {
            dataLayer.configs.collect { config ->
                livePushSeen = true
                routeConfig(config)
            }
        }
        scope.launch {
            val pending = withContext(Dispatchers.IO) { dataLayer.latestPendingConfig() }
            if (pending != null && !livePushSeen) {
                routeConfig(pending)
            }
        }
    }

    private suspend fun routeConfig(config: WatchConfig) {
        store.saveTheme(config.theme)
        _state.update { it.copy(theme = config.theme) }
        val current = _state.value.profile
        if (config.isSameServerAs(current)) {
            runCatching { adoptConfig(config) }
        } else {
            _state.update { it.copy(pendingOffer = config) }
        }
    }

    suspend fun adoptConfig(config: WatchConfig) {
        adoptLock.withLock {
            val previous = _state.value.profile
            withContext(Dispatchers.IO) { store.saveConfig(config) }
            val profileChanged = previous?.baseUrl != config.profile.baseUrl ||
                previous.authMode != config.profile.authMode
            _state.update {
                it.copy(
                    profile = config.profile,
                    pendingOffer = null,
                    theme = config.theme,
                    offlinePlateClearSupported = if (profileChanged) true else it.offlinePlateClearSupported,
                    plugForbidden = if (profileChanged) false else it.plugForbidden,
                    plugs = if (profileChanged) emptyMap() else it.plugs,
                    serverVersion = if (profileChanged) null else it.serverVersion,
                    serverVersionLoaded = if (profileChanged) false else it.serverVersionLoaded,
                )
            }
            if (profileChanged || transport == null) {
                serverGeneration.incrementAndGet()
                rebuildTransport(config.profile)
                seedCache(config.profile)
                if (isForeground) {
                    refreshNow()
                }
            } else {
                withContext(Dispatchers.IO) { transport?.reloadCredentials() }
            }
        }
    }

    fun dismissOffer() {
        _state.update { it.copy(pendingOffer = null) }
    }

    fun startDemo() {
        val demo = ServerProfile.demo()
        store.saveProfile(demo)
        serverGeneration.incrementAndGet()
        _state.update {
            it.copy(
                profile = demo,
                pendingOffer = null,
                fleet = FleetLoadState.Loading,
                offlinePlateClearSupported = true,
                plugForbidden = false,
                plugs = emptyMap(),
                serverVersion = null,
                serverVersionLoaded = false,
            )
        }
        rebuildTransport(demo)
        if (isForeground) refreshNow()
    }

    suspend fun clearServer() {
        pollJob?.cancel()
        pollJob = null
        isBackgroundOngoing = false
        WearOngoingService.stop(appContext)
        transport?.close()
        transport = null
        restTransport = null
        plugHoldJobs.values.forEach { it.cancel() }
        plugHoldJobs.clear()
        withContext(Dispatchers.IO) { store.clearServer() }
        serverGeneration.incrementAndGet()
        epoch.incrementAndGet()
        _state.update {
            it.copy(
                profile = null,
                fleet = FleetLoadState.Loading,
                plugs = emptyMap(),
                plugForbidden = false,
                offlinePlateClearSupported = true,
                serverVersion = null,
                serverVersionLoaded = false,
            )
        }
        checkPhoneForConfig()
    }

    suspend fun checkPhoneForConfig(): WatchConfig? {
        refreshPhoneAppInstalled()
        val found = withContext(Dispatchers.IO) { dataLayer.latestPendingConfig() }
        if (found != null) {
            routeConfig(found)
        }
        return found
    }

    fun refreshPhoneAppInstalled() {
        scope.launch {
            val installed = withContext(Dispatchers.IO) { dataLayer.isPhoneAppInstalled() }
            _state.update { it.copy(phoneHasApp = installed) }
        }
    }

    suspend fun openPhoneStore(): Boolean = withContext(Dispatchers.IO) {
        dataLayer.openPhoneStore()
    }

    fun markNotificationPermissionAsked() {
        _state.update { it.copy(notificationPermissionAsked = true) }
    }

    fun onForeground() {
        isForeground = true
        isBackgroundOngoing = false
        WearOngoingService.stop(appContext)
        if (_state.value.profile != null) {
            if (transport == null) rebuildTransport(_state.value.profile!!)
            refreshNow()
        } else {
            refreshPhoneAppInstalled()
        }
    }

    fun onBackground() {
        isForeground = false
        val payload = ongoingPayloadFor(_state.value.fleet.drawableFleet)
        if (payload == null) {
            isBackgroundOngoing = false
            pollJob?.cancel()
            pollJob = null
            WearOngoingService.stop(appContext)
            return
        }
        val shown = WearOngoingService.show(appContext, payload)
        if (shown) {
            isBackgroundOngoing = true
            scheduleNext(_state.value.fleet.drawableFleet, afterFailure = false)
        } else {
            isBackgroundOngoing = false
            pollJob?.cancel()
            pollJob = null
        }
    }

    fun retryFleet() {
        _state.update { it.copy(fleet = FleetLoadState.Loading) }
        refreshNow()
    }

    fun refreshNow() {
        if (_state.value.profile == null) return
        pollJob?.cancel()
        pollJob = scope.launch { executePoll() }
    }

    suspend fun refreshAndAwait() {
        if (_state.value.profile == null) return
        pollJob?.cancel()
        executePoll()
    }

    private suspend fun executePoll() {
        val profile = _state.value.profile ?: return
        val currentTransport = transport ?: return
        val runEpoch = epoch.incrementAndGet()
        val previousFleet = _state.value.fleet.drawableFleet
        val unconfirmed = previousFleet?.stale == true

        val result = runCatching {
            withContext(Dispatchers.IO) { currentTransport.getFleet() }
        }
        if (epoch.get() != runEpoch) return

        result.onSuccess { fleet ->
            scope.launch(Dispatchers.IO) { store.saveCachedFleet(fleet, profile) }
            _state.update { it.copy(fleet = FleetLoadState.Data(fleet)) }
            if (isBackgroundOngoing) {
                val payload = ongoingPayloadFor(fleet)
                if (payload == null) {
                    isBackgroundOngoing = false
                    WearOngoingService.stop(appContext)
                    pollJob = null
                    return
                }
                WearOngoingService.show(appContext, payload)
            }
            scheduleNext(fleet, afterFailure = false)
        }.onFailure { err ->
            if (previousFleet != null && !unconfirmed) {
                scheduleNext(previousFleet, afterFailure = true)
                return
            }
            _state.update { it.copy(fleet = FleetLoadState.Error(err)) }
            if (isBackgroundOngoing) {
                scheduleNext(null, afterFailure = true)
            }
        }
    }

    private fun scheduleNext(fleet: WearFleet?, afterFailure: Boolean) {
        if (!isForeground && !isBackgroundOngoing) return
        val delayMs = if (isBackgroundOngoing) {
            backgroundDelayMs(fleet)
        } else {
            val relaying = transport?.lastMode == WearTransportMode.RELAY
            val active = fleet?.printers?.any { it.status?.isJobActive == true } ?: true
            if ((relaying && !active) || (afterFailure && fleet != null)) {
                IDLE_POLL_MS
            } else {
                ACTIVE_POLL_MS
            }
        }
        pollJob?.cancel()
        pollJob = scope.launch {
            delay(delayMs)
            executePoll()
        }
    }

    private fun backgroundDelayMs(fleet: WearFleet?): Long {
        val statuses = fleet?.printers?.mapNotNull { it.status } ?: return BG_POLL_MS
        val lead = runningByEta(statuses).firstOrNull() ?: return BG_POLL_MS
        val minutes = lead.remainingTime ?: return BG_POLL_MS
        if (minutes <= 0 && lead.isPreparing) return BG_POLL_MS
        val untilDone = (minutes.coerceAtLeast(0) * 60_000L) + 30_000L
        return minOf(untilDone, BG_POLL_MS)
    }

    private fun ongoingPayloadFor(fleet: WearFleet?): OngoingPayload? {
        if (fleet == null || fleet.stale) return null
        val running = runningByEta(fleet.printers.mapNotNull { it.status })
        if (running.isEmpty()) return null
        val lead = running.first()
        val pct = lead.progressPercent
        val eta = etaClockText(lead.remainingTime, lead.isPreparing)
        val res = appContext.resources
        val title: String
        val body: String
        if (running.size == 1) {
            title = lead.currentPrint?.takeIf { it.isNotBlank() }
                ?: lead.gcodeFile?.takeIf { it.isNotBlank() }
                ?: lead.name?.takeIf { it.isNotBlank() }
                ?: res.getString(R.string.printers_title)
            body = if (eta == null) "$pct%" else res.getString(R.string.notif_ongoing_body, pct, eta)
        } else {
            title = res.getQuantityString(R.plurals.printing_count, running.size, running.size)
            val printerName = lead.name?.takeIf { it.isNotBlank() }
                ?: res.getString(R.string.printers_title)
            val line = if (eta == null) {
                res.getString(R.string.notif_ongoing_multi_body_no_eta, printerName, pct)
            } else {
                res.getString(R.string.notif_ongoing_multi_body, printerName, pct, eta)
            }
            body = res.getString(R.string.next_available_label) + line
        }
        val progress = if (lead.isPreparing) null else pct
        val minutes = lead.remainingTime
        return OngoingPayload(
            title = title,
            body = body,
            progress = progress,
            chip = progress?.let { "$it%" },
            etaInMs = if (minutes != null && minutes > 0) minutes * 60_000L else null,
            paused = lead.isPaused,
            channelName = res.getString(R.string.wear_ongoing_channel),
        )
    }

    private fun etaClockText(minutes: Int?, preparing: Boolean): String? {
        if (minutes == null) return null
        if (minutes > 0) {
            val done = Date(System.currentTimeMillis() + minutes * 60_000L)
            return DateFormat.getTimeFormat(appContext).format(done)
        }
        return if (preparing) null else appContext.getString(R.string.notif_eta_soon)
    }

    private fun seedCache(profile: ServerProfile) {
        val cached = store.loadCachedFleet(profile)
        _state.update {
            it.copy(fleet = if (cached != null) FleetLoadState.Data(cached) else FleetLoadState.Loading)
        }
    }

    private fun rebuildTransport(profile: ServerProfile) {
        transport?.close()
        if (profile.isDemo) {
            restTransport = null
            transport = HybridWearTransport(relay = null, rest = DemoTransport())
        } else {
            val rest = RestTransport(profile, store)
            restTransport = rest
            transport = HybridWearTransport(
                relay = RelayTransport(dataLayer),
                rest = rest,
            )
        }
    }

    fun cameraSource(): WearCameraSource? = restTransport

    private fun requireTransport(): HybridWearTransport =
        transport ?: throw IllegalStateException("No server configured")

    // ---- Printer actions ----

    suspend fun pause(printerId: Int) = runPrinterCommand { it.pause(printerId) }
    suspend fun resume(printerId: Int) = runPrinterCommand { it.resume(printerId) }
    suspend fun stop(printerId: Int) = runPrinterCommand { it.stop(printerId) }
    suspend fun startNext(printerId: Int) = runPrinterCommand { it.startNext(printerId) }

    suspend fun clearPlate(printerId: Int) {
        val t = requireTransport()
        withContext(Dispatchers.IO) { t.clearPlate(printerId) }
        plateGateAcknowledged(printerId)
        refreshAndAwait()
    }

    fun plateGateAcknowledged(printerId: Int) {
        _state.update { s ->
            val current = s.fleet.drawableFleet ?: return@update s
            s.copy(fleet = FleetLoadState.Data(current.withPlateGateCleared(printerId)))
        }
    }

    fun observeOfflinePlateClearRefusal() {
        _state.update { it.copy(offlinePlateClearSupported = false) }
    }

    /** Clears active HMS dialog and checks after a short pause how many faults remain. */
    suspend fun clearHmsErrors(printerId: Int): Int? {
        val t = requireTransport()
        withContext(Dispatchers.IO) { t.clearHmsErrors(printerId) }
        delay(1_500L)
        val remaining = runCatching {
            val fleet = withContext(Dispatchers.IO) { t.getFleet() }
            if (fleet.stale) null
            else displayableHmsErrors(fleet.byId(printerId)?.status, hmsCatalog::describe).size
        }.getOrNull()
        refreshAndAwait()
        return remaining
    }

    suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String?,
    ) = runPrinterCommand {
        it.executeHmsAction(printerId, printError, action, jobId)
    }

    private suspend fun runPrinterCommand(block: suspend (HybridWearTransport) -> Unit) {
        val t = requireTransport()
        withContext(Dispatchers.IO) { block(t) }
        refreshAndAwait()
    }

    // ---- Smart plugs ----

    fun refreshPlug(printerId: Int) {
        val gen = serverGeneration.get()
        val t = transport ?: return
        if (!plugReading.add(printerId)) return
        scope.launch {
            try {
                val reading = withContext(Dispatchers.IO) { t.getPlug(printerId) }
                if (serverGeneration.get() != gen) return@launch
                _state.update { s ->
                    val existingWanted = s.plugs[printerId]?.wanted
                    val next = if (reading == null) null else WearPlug(reading, existingWanted)
                    s.copy(plugs = s.plugs + (printerId to next))
                }
            } catch (e: Throwable) {
                if (!isTransportError(e)) throw e
            } finally {
                plugReading.remove(printerId)
            }
        }
    }

    suspend fun switchPlug(printerId: Int, plugId: Int, on: Boolean) {
        val gen = serverGeneration.get()
        val t = requireTransport()
        try {
            withContext(Dispatchers.IO) { t.setPlug(printerId, plugId, on) }
        } catch (e: Throwable) {
            if (isForbiddenError(e) && serverGeneration.get() == gen) {
                _state.update { it.copy(plugForbidden = true) }
            }
            throw e
        }
        if (serverGeneration.get() != gen) return
        _state.update { s ->
            val current = s.plugs[printerId] ?: return@update s
            s.copy(plugs = s.plugs + (printerId to current.copy(wanted = on)))
        }
        plugHoldJobs.remove(printerId)?.cancel()
        plugHoldJobs[printerId] = scope.launch {
            delay(PLUG_HOLD_MS)
            _state.update { s ->
                val current = s.plugs[printerId] ?: return@update s
                s.copy(plugs = s.plugs + (printerId to current.copy(wanted = null)))
            }
        }
        refreshPlug(printerId)
    }

    // ---- Queue & version ----

    suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        val t = requireTransport()
        return withContext(Dispatchers.IO) { t.queueCall(op, args) }
    }

    fun loadServerVersion() {
        val gen = serverGeneration.get()
        val t = transport ?: return
        scope.launch {
            val version = runCatching {
                withContext(Dispatchers.IO) { t.getServerVersion() }
            }.getOrNull()
            if (serverGeneration.get() == gen) {
                _state.update { it.copy(serverVersion = version, serverVersionLoaded = true) }
            }
        }
    }

    companion object {
        private const val ACTIVE_POLL_MS = 5_000L
        private const val IDLE_POLL_MS = 30_000L
        private const val BG_POLL_MS = 5 * 60_000L
        private const val PLUG_HOLD_MS = 8_000L
    }
}
