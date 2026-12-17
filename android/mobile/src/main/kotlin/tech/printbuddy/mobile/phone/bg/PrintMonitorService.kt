package tech.printbuddy.mobile.phone.bg

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import tech.printbuddy.mobile.phone.PrintbuddyContainer
import tech.printbuddy.mobile.phone.PrintbuddyPhoneApp
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.ArchiveListResponse
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterBucket
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.classifyPrinter
import tech.printbuddy.mobile.phone.data.model.firstDisplayableHmsError
import tech.printbuddy.mobile.phone.data.model.hmsLabel
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.store.NotificationPrefs

/**
 * `connectedDevice` foreground service hosting background print monitoring with
 * zero wakelocks. Shares [PrintbuddyContainer.printMonitor], [Session.ws],
 * [OngoingNotificationHost], and [NotificationHelper] with the rest of the
 * single native process so UI and background monitoring never double-post.
 */
class PrintMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val maintenanceMutex = Mutex()
    private val monitorDispatchLock = Any()
    private var snapshotDirty: Boolean = false

    private val printersById = ConcurrentHashMap<Int, Printer>()
    private val pendingFinishAlerts = ConcurrentHashMap<Int, PendingFinish>()

    @Volatile
    private var initialBackfillDone: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        promoteToForeground()

        val container = PrintbuddyPhoneApp.from(this).container
        serviceScope.launch {
            combine(
                container.session,
                container.settings.map { it.bgMonitoringEnabled }.distinctUntilChanged(),
                ::Pair,
            )
                // Rebuilding only the Coil ImageLoader (on TLS reload) keeps the same ApiClient.
                .distinctUntilChanged { a, b ->
                    a.first?.api === b.first?.api && a.second == b.second
                }
                .collectLatest { (session, bgEnabled) ->
                    printersById.clear()
                    pendingFinishAlerts.clear()
                    initialBackfillDone = false
                    if (session == null || !bgEnabled) {
                        container.ongoingHost.clear()
                        ServiceCompat.stopForeground(
                            this@PrintMonitorService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE,
                        )
                        stopSelf()
                        return@collectLatest
                    }
                    runSession(container, session)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground()
        if (intent?.action == ACTION_REPOST_ONGOING) {
            PrintbuddyPhoneApp.from(this).container.ongoingHost.repostLast()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        serviceScope.cancel()
        runCatching { PrintbuddyPhoneApp.from(this).container.ongoingHost.resetCache() }
        super.onDestroy()
    }

    private fun promoteToForeground() {
        val container = PrintbuddyPhoneApp.from(this).container
        val notification = container.ongoingHost.build(
            summary = container.printMonitor.latestOngoing,
            deleteIntent = repostDeleteIntent(),
        )
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            OngoingNotificationHost.NOTIFICATION_ID,
            notification,
            fgsType,
        )
    }

    private fun repostDeleteIntent(): PendingIntent {
        val intent = Intent(this, PrintMonitorService::class.java).setAction(ACTION_REPOST_ONGOING)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, 0, intent, flags)
        } else {
            PendingIntent.getService(this, 0, intent, flags)
        }
    }

    private suspend fun runSession(container: PrintbuddyContainer, session: Session) =
        coroutineScope {
            val serverUrl = session.profile.baseUrl
            synchronized(monitorDispatchLock) {
                snapshotDirty = false
                if (container.session.value === session) {
                    container.printMonitor.loadPersistedStates(
                        container.store.loadMonitorPrintStates(serverUrl),
                    )
                }
            }
            session.ws.start()

            launch {
                observeDefaultNetwork(session)
            }

            launch {
                session.ws.statuses.collect { statuses ->
                    handleStatuses(container, session, statuses, this)
                }
            }

            launch {
                session.ws.events.collect { event ->
                    handleWsEvent(container, session, event, this)
                }
            }

            launch {
                var lastNotifiedEdge: Pair<String, Boolean>? = null
                combine(
                    container.edgePrompt,
                    container.settings
                        .map { it.notifications.enabled && it.notifications.onEdgeSessionEnded }
                        .distinctUntilChanged(),
                    ::Pair,
                ).collect { (prompt, edgeAlertsEnabled) ->
                    if (prompt == null) {
                        lastNotifiedEdge = null
                        container.notificationHelper.cancel(PrintMonitor.BAND_EDGE_SESSION)
                        return@collect
                    }
                    if (!edgeAlertsEnabled || container.session.value !== session) return@collect
                    val key = prompt.host.lowercase(Locale.US) to prompt.isServiceToken
                    if (key != lastNotifiedEdge) {
                        val prefs = container.settings.value.notifications
                        val posted = container.notificationHelper.postAlert(
                            MonitorEvent.Alert(
                                notificationId = PrintMonitor.BAND_EDGE_SESSION,
                                printerId = 0,
                                printerName = prompt.host,
                                kind = AlertKind.EDGE_SESSION_ENDED,
                                title = if (prompt.isServiceToken) {
                                    "Cloudflare Access token rejected"
                                } else {
                                    "Cloudflare Access expired"
                                },
                                body = if (prompt.isServiceToken) {
                                    "Check your service token to resume monitoring."
                                } else {
                                    "Sign in again to resume monitoring."
                                },
                            ),
                            prefs = prefs,
                        )
                        if (posted) lastNotifiedEdge = key
                    }
                }
            }

            launch {
                container.settings
                    .map { it.notifications.enabled && it.notifications.onMaintenanceDue }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { enabled ->
                        if (enabled) {
                            checkMaintenance(container, session)
                        }
                    }
            }

            launch {
                container.refreshRequests.collect {
                    launch {
                        refreshPrinters(
                            container = container,
                            session = session,
                            fetchStatuses = !session.ws.connected.value,
                        )
                    }
                }
            }

            launch {
                refreshPrinters(container = container, session = session, fetchStatuses = true)
                initialBackfillDone = true
                publishWidgets(container, session.ws.statuses.value)
                checkMaintenance(container, session)
                while (isActive) {
                    delay(ROSTER_REFRESH_MS)
                    refreshPrinters(
                        container = container,
                        session = session,
                        fetchStatuses = !session.ws.connected.value,
                    )
                    checkMaintenance(container, session)
                }
            }

            launch {
                while (isActive) {
                    val deadline = container.printMonitor.nextDeadlineMs()
                    val waitMs = if (deadline != null) {
                        (deadline - System.currentTimeMillis()).coerceIn(MIN_TICK_MS, TICK_INTERVAL_MS)
                    } else {
                        TICK_INTERVAL_MS
                    }
                    delay(waitMs)
                    val prefs = container.settings.value.notifications
                    synchronized(monitorDispatchLock) {
                        if (container.session.value !== session) return@synchronized
                        val events = container.printMonitor.tick(prefs)
                        if (events.isNotEmpty()) {
                            deliverEvents(container, session, events, prefs, this@launch)
                        }
                        if (snapshotDirty) {
                            persistPrintStatesLocked(container, session)
                        }
                    }
                }
            }
        }

    private suspend fun refreshPrinters(
        container: PrintbuddyContainer,
        session: Session,
        fetchStatuses: Boolean,
    ) {
        refreshMutex.withLock {
            val raw = try {
                session.api.get("/api/v1/printers/")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return
            }
            val array = parseJsonArrayOrNull(raw) ?: return
            val printers = array.toList().mapNotNull { it.asStringMap()?.let(Printer::fromMap) }
            val nextIds = printers.mapTo(HashSet(printers.size)) { it.id }
            val removed = printersById.keys.filter { it !in nextIds }.toSet()

            for (printer in printers) {
                printersById[printer.id] = printer
            }
            for (id in removed) {
                printersById.remove(id)
                pendingFinishAlerts.remove(id)
            }
            if (removed.isNotEmpty()) {
                synchronized(monitorDispatchLock) {
                    if (container.session.value !== session) return@synchronized
                    val step = container.printMonitor.forget(removed)
                    if (step.ongoingChanged) {
                        container.ongoingHost.show(step.ongoing, deleteIntent = repostDeleteIntent())
                    }
                    if (step.persistedStateChanged || snapshotDirty) {
                        persistPrintStatesLocked(container, session)
                    }
                }
            }

            if (fetchStatuses) {
                val existing = session.ws.statuses.value
                val seeded = coroutineScope {
                    printers.map { printer ->
                        async {
                            val fetched = try {
                                val body = session.api.get("/api/v1/printers/${printer.id}/status")
                                parseJsonObjectOrNull(body)
                                    ?.let { PrinterStatus.fromJson(it, fallbackId = printer.id) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            val resolved = fetched ?: existing[printer.id] ?: return@async null
                            printer.id to ensurePrinterName(resolved, printer.name)
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
                session.ws.seedStatuses(seeded, replaceMissing = true)
            }
        }
    }

    private fun handleStatuses(
        container: PrintbuddyContainer,
        session: Session,
        rawStatuses: Map<Int, PrinterStatus>,
        scope: CoroutineScope,
    ) {
        if (rawStatuses.isEmpty() && !initialBackfillDone) return
        val enriched = LinkedHashMap<Int, PrinterStatus>(rawStatuses.size)
        for ((id, status) in rawStatuses) {
            val fallbackName = printersById[id]?.name
            enriched[id] = ensurePrinterName(status, fallbackName)
        }

        val prefs = container.settings.value.notifications
        synchronized(monitorDispatchLock) {
            if (container.session.value !== session) return
            val step = container.printMonitor.update(enriched, prefs)
            if (step.events.isNotEmpty()) {
                deliverEvents(container, session, step.events, prefs, scope)
            }
            if (step.ongoingChanged) {
                container.ongoingHost.show(step.ongoing, deleteIntent = repostDeleteIntent())
            }
            if (step.persistedStateChanged || snapshotDirty) {
                persistPrintStatesLocked(container, session)
            }
            scheduleMaintenanceReminders(container, session, step.endedPrinterIds, prefs, scope)
        }
        publishWidgets(container, enriched)
    }

    private fun handleWsEvent(
        container: PrintbuddyContainer,
        session: Session,
        event: WsEvent,
        scope: CoroutineScope,
    ) {
        val prefs = container.settings.value.notifications
        when (event) {
            is WsEvent.PlateNotEmpty -> {
                val name = event.printerName ?: printersById[event.printerId]?.name
                val alert = container.printMonitor.onPlateNotEmpty(event.printerId, name, prefs)
                if (alert != null) {
                    container.notificationHelper.dispatch(alert, prefs)
                }
            }
            is WsEvent.PrintStarted -> {
                scope.launch {
                    refreshPrinters(container = container, session = session, fetchStatuses = false)
                }
            }
            is WsEvent.PrintCompleted -> {
                val name = printersById[event.printerId]?.name
                synchronized(monitorDispatchLock) {
                    if (container.session.value !== session) return@synchronized
                    val step = container.printMonitor.onPrintCompleted(
                        printerId = event.printerId,
                        printerName = name,
                        status = event.status,
                        printName = event.printName,
                        prefs = prefs,
                    )
                    if (step.events.isNotEmpty()) {
                        deliverEvents(container, session, step.events, prefs, scope)
                    }
                    if (step.ongoingChanged) {
                        container.ongoingHost.show(step.ongoing, deleteIntent = repostDeleteIntent())
                    }
                    if (step.persistedStateChanged || snapshotDirty) {
                        persistPrintStatesLocked(container, session)
                    }
                    scheduleMaintenanceReminders(container, session, step.endedPrinterIds, prefs, scope)
                }
                scope.launch {
                    refreshPrinters(container = container, session = session, fetchStatuses = false)
                }
            }
            is WsEvent.ArchiveUpdated -> {
                val photo = event.photoAdded?.trim()?.takeIf { isSafeFilename(it) }
                if (prefs.finishPhoto && photo != null) {
                    scope.launch {
                        attachArchivePhoto(container, session, event.archiveId, photo, prefs)
                    }
                }
            }
            is WsEvent.PrintConfirmRequest -> {
                if (prefs.enabled && prefs.onOutcomeRequest && !container.isForeground.value) {
                    val alert = container.printMonitor.onOutcomeRequest(
                        printerId = event.printerId,
                        archiveId = event.archiveId,
                        printerName = printersById[event.printerId]?.name,
                        printName = event.printName,
                        prefs = prefs,
                    )
                    if (alert != null) {
                        container.notificationHelper.dispatch(alert, prefs)
                    }
                }
            }
            is WsEvent.PrinterStatusUpdated,
            WsEvent.InventoryChanged,
            -> Unit
        }
    }

    private fun deliverEvents(
        container: PrintbuddyContainer,
        session: Session,
        events: List<MonitorEvent>,
        prefs: NotificationPrefs,
        scope: CoroutineScope,
    ) {
        container.notificationHelper.dispatchAll(
            events = events,
            prefs = prefs,
            onAlarmRefused = { container.printMonitor.clearAlarmSilence(it) },
        )
        val now = System.currentTimeMillis()
        if (!prefs.finishPhoto) return
        for (event in events) {
            if (event is MonitorEvent.Alert &&
                (event.kind == AlertKind.PRINT_FINISHED || event.kind == AlertKind.PRINT_FAILED)
            ) {
                pendingFinishAlerts[event.printerId] = PendingFinish(event, now)
                scope.launch { fetchFinishPhotoOnce(container, session, event, now, prefs) }
            }
        }
    }

    private fun persistPrintStatesLocked(container: PrintbuddyContainer, session: Session) {
        if (container.session.value !== session) {
            snapshotDirty = false
            return
        }
        val saved = container.store.saveMonitorPrintStates(
            session.profile.baseUrl,
            container.printMonitor.snapshotPrintStates(),
        )
        snapshotDirty = !saved
    }

    private fun scheduleMaintenanceReminders(
        container: PrintbuddyContainer,
        session: Session,
        endedPrinterIds: Set<Int>,
        prefs: NotificationPrefs,
        scope: CoroutineScope,
    ) {
        if (endedPrinterIds.isEmpty() || !prefs.enabled || !prefs.onMaintenanceDue) return
        for (printerId in endedPrinterIds) {
            scope.launch { remindMaintenanceOnPrintEnd(container, session, printerId) }
        }
    }

    private suspend fun checkMaintenance(container: PrintbuddyContainer, session: Session) {
        val prefs = container.settings.value.notifications
        if (!prefs.enabled || !prefs.onMaintenanceDue) return
        if (!container.notificationHelper.hasPermission()) return
        if (container.notificationHelper.isChannelBlocked(NotificationHelper.CHANNEL_PRINT_ALERTS)) return
        maintenanceMutex.withLock {
            val currentPrefs = container.settings.value.notifications
            if (!currentPrefs.enabled || !currentPrefs.onMaintenanceDue) return
            val overviews = try {
                session.extras.getMaintenanceOverview()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return
            }
            val latestPrefs = container.settings.value.notifications
            if (container.session.value !== session || !latestPrefs.enabled || !latestPrefs.onMaintenanceDue) {
                return
            }
            val serverUrl = session.profile.baseUrl
            val prior = container.store.loadNotifiedMaintenanceIds(serverUrl)
            val result = PrintMonitor.evaluateMaintenanceDue(overviews, prior, latestPrefs)
            val nextNotified = LinkedHashSet(result.nextNotifiedIds)
            for (alert in result.alerts) {
                val posted = container.notificationHelper.postAlert(alert, latestPrefs)
                if (!posted) {
                    alert.maintenanceItemId?.let(nextNotified::remove)
                }
            }
            if (nextNotified != prior) {
                container.store.saveNotifiedMaintenanceIds(serverUrl, nextNotified)
            }
        }
    }

    private suspend fun remindMaintenanceOnPrintEnd(
        container: PrintbuddyContainer,
        session: Session,
        printerId: Int,
    ) {
        val prefs = container.settings.value.notifications
        if (!prefs.enabled || !prefs.onMaintenanceDue) return
        if (!container.notificationHelper.hasPermission()) return
        val overview = try {
            session.extras.getPrinterMaintenance(printerId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        } ?: return
        val alert = PrintMonitor.buildMaintenanceReminder(overview, container.settings.value.notifications)
            ?: return
        container.notificationHelper.postAlert(alert, container.settings.value.notifications)
    }

    private suspend fun observeDefaultNetwork(session: Session) {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val lastNetwork = AtomicReference<Network?>(runCatching { cm.activeNetwork }.getOrNull())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = lastNetwork.getAndSet(network)
                session.ws.onNetworkChanged(networkSwitched = previous != network)
            }

            override fun onLost(network: Network) {
                lastNetwork.compareAndSet(network, null)
            }
        }
        val registered = runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess
        if (!registered) return
        try {
            awaitCancellation()
        } finally {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    private suspend fun fetchFinishPhotoOnce(
        container: PrintbuddyContainer,
        session: Session,
        alert: MonitorEvent.Alert,
        recordedAtMs: Long,
        prefs: NotificationPrefs,
    ) {
        withTimeoutOrNull(FINISH_PHOTO_TIMEOUT_MS) {
            if (!container.notificationHelper.isAlertActive(alert.notificationId)) return@withTimeoutOrNull
            val raw = try {
                session.api.get(
                    path = "/api/v1/archives/",
                    query = mapOf("printer_id" to alert.printerId, "limit" to 5, "offset" to 0),
                    readTimeoutSeconds = FINISH_PHOTO_READ_TIMEOUT_S,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withTimeoutOrNull
            }
            val list = parseJsonArrayOrNull(raw)?.let(ArchiveListResponse::fromJsonArray)
                ?: parseJsonObjectOrNull(raw)?.let(ArchiveListResponse::fromJson)
                ?: return@withTimeoutOrNull
            val latest = list.items.maxByOrNull { item ->
                DateTimeUtils.parseUtcEpochMillis(item.completedAt)
                    ?: DateTimeUtils.parseUtcEpochMillis(item.createdAt)
                    ?: Long.MIN_VALUE
            } ?: return@withTimeoutOrNull
            val latestTs = DateTimeUtils.parseUtcEpochMillis(latest.completedAt)
                ?: DateTimeUtils.parseUtcEpochMillis(latest.createdAt)
            if (latestTs != null && latestTs < recordedAtMs - FINISH_ARCHIVE_SKEW_MS) {
                return@withTimeoutOrNull
            }

            val photoName = latest.photos.lastOrNull()?.trim()?.takeIf { isSafeFilename(it) }
            val mediaPath = when {
                photoName != null -> "/api/v1/archives/${latest.id}/photos/${encodePathSegment(photoName)}"
                latest.hasThumbnail -> "/api/v1/archives/${latest.id}/thumbnail"
                else -> return@withTimeoutOrNull
            }
            val bitmap = fetchDecodedBitmap(session, mediaPath) ?: return@withTimeoutOrNull
            val attached = container.notificationHelper.attachFinishThumbnail(alert, bitmap, prefs)
            // Keep pending when only the preview thumbnail was attached so a later finish photo can upgrade it.
            if (attached && photoName != null) {
                pendingFinishAlerts.remove(alert.printerId)
            }
        }
    }

    private suspend fun attachArchivePhoto(
        container: PrintbuddyContainer,
        session: Session,
        archiveId: Int,
        photoFilename: String,
        prefs: NotificationPrefs,
    ) {
        pruneExpiredPendingFinishes()
        if (pendingFinishAlerts.isEmpty()) return
        withTimeoutOrNull(FINISH_PHOTO_TIMEOUT_MS) {
            val raw = try {
                session.api.get(
                    path = "/api/v1/archives/$archiveId",
                    readTimeoutSeconds = FINISH_PHOTO_READ_TIMEOUT_S,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withTimeoutOrNull
            }
            val archive = parseJsonObjectOrNull(raw)?.let(ArchiveItem::fromJson)
                ?: return@withTimeoutOrNull
            val printerId = archive.printerId ?: return@withTimeoutOrNull
            val pending = pendingFinishAlerts[printerId] ?: return@withTimeoutOrNull
            if (!container.notificationHelper.isAlertActive(pending.alert.notificationId)) {
                pendingFinishAlerts.remove(printerId)
                return@withTimeoutOrNull
            }
            val path = "/api/v1/archives/$archiveId/photos/${encodePathSegment(photoFilename)}"
            val bitmap = fetchDecodedBitmap(session, path) ?: return@withTimeoutOrNull
            if (container.notificationHelper.attachFinishThumbnail(pending.alert, bitmap, prefs)) {
                pendingFinishAlerts.remove(printerId)
            }
        }
    }

    private suspend fun fetchDecodedBitmap(session: Session, path: String): Bitmap? {
        val bytes = try {
            session.api.getMediaBytes(path = path, maxBytes = MAX_FINISH_PHOTO_BYTES)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return decodeSampledBitmap(bytes, MAX_FINISH_PHOTO_DIM)
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val widest = maxOf(bounds.outWidth, bounds.outHeight)
            if (widest <= 0) return null
            var sample = 1
            while (widest / sample > maxDim) sample *= 2
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun pruneExpiredPendingFinishes() {
        val cutoff = System.currentTimeMillis() - FINISH_PHOTO_WINDOW_MS
        val iter = pendingFinishAlerts.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.recordedAtMs < cutoff) iter.remove()
        }
    }

    private fun publishWidgets(
        container: PrintbuddyContainer,
        statuses: Map<Int, PrinterStatus>,
    ) {
        val combined = LinkedHashMap<Int, PrinterStatus>(statuses.size)
        if (initialBackfillDone) {
            for ((id, printer) in printersById) {
                if (id !in statuses) {
                    combined[id] = PrinterStatus(id = id, name = printer.name, connected = false)
                }
            }
        }
        for ((id, status) in statuses) {
            combined[id] = ensurePrinterName(status, printersById[id]?.name)
        }
        val items = combined.values.map { toWidgetData(container, it) }
        WidgetPublisher.publish(this, items)
    }

    private fun toWidgetData(
        container: PrintbuddyContainer,
        status: PrinterStatus,
    ): WidgetPrinterData {
        val describe = container.hmsCatalog::describe
        val bucket = classifyPrinter(status, describe)
        val statusKey = when (bucket) {
            PrinterBucket.OFFLINE -> WidgetPublisher.STATUS_OFFLINE
            PrinterBucket.PRINTING -> WidgetPublisher.STATUS_PRINTING
            PrinterBucket.PAUSED -> WidgetPublisher.STATUS_PAUSED
            PrinterBucket.FINISHED -> WidgetPublisher.STATUS_FINISHED
            PrinterBucket.ERROR -> WidgetPublisher.STATUS_ERROR
            PrinterBucket.IDLE -> WidgetPublisher.STATUS_IDLE
        }
        val active = status.isJobActive
        val printName = if (active) {
            status.currentPrint?.trim()?.takeIf { it.isNotEmpty() }
                ?: status.gcodeFile?.trim()?.takeIf { it.isNotEmpty() }
                ?: status.stgCurName?.trim().orEmpty()
        } else {
            ""
        }
        val errorText = if (bucket == PrinterBucket.ERROR) {
            val hms = firstDisplayableHmsError(status, describe)
            if (hms != null) hmsLabel(hms, describe(hms)) ?: hms.displayCode else ""
        } else {
            ""
        }
        return WidgetPrinterData(
            id = status.id,
            name = status.name?.trim().orEmpty(),
            statusKey = statusKey,
            printName = printName,
            errorText = errorText,
            progress = status.progressPercent,
            isPrinting = active,
            isConnected = status.connected,
            remainingMinutes = status.remainingTime,
            layerNum = status.layerNum,
            totalLayers = status.totalLayers,
        )
    }

    private fun ensurePrinterName(status: PrinterStatus, fallbackName: String?): PrinterStatus =
        if (status.name.isNullOrBlank() && !fallbackName.isNullOrBlank()) {
            status.copy(name = fallbackName)
        } else {
            status
        }

    private fun isSafeFilename(name: String): Boolean =
        name.isNotEmpty() && '/' !in name && '\\' !in name && ".." !in name

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private data class PendingFinish(
        val alert: MonitorEvent.Alert,
        val recordedAtMs: Long,
    )

    companion object {
        private const val ACTION_REPOST_ONGOING = "tech.printbuddy.mobile.REPOST_ONGOING"
        private const val TICK_INTERVAL_MS = 5_000L
        private const val MIN_TICK_MS = 250L
        private const val ROSTER_REFRESH_MS = 30 * 60 * 1_000L
        private const val FINISH_PHOTO_WINDOW_MS = 15 * 60 * 1_000L
        private const val FINISH_ARCHIVE_SKEW_MS = 5 * 60 * 1_000L
        private const val FINISH_PHOTO_TIMEOUT_MS = 10_000L
        private const val FINISH_PHOTO_READ_TIMEOUT_S = 10L
        private const val MAX_FINISH_PHOTO_BYTES = 2 * 1024 * 1024
        private const val MAX_FINISH_PHOTO_DIM = 1024

        @Volatile
        var isRunning: Boolean = false
            private set

        /**
         * Starts [PrintMonitorService] as a foreground service. Returns `false`
         * if Android denies the background start (API 31+ `ForegroundServiceStartNotAllowedException`
         * extends `IllegalStateException`, caught cleanly without referencing the API 31 type).
         */
        fun start(context: Context): Boolean {
            val app = context.applicationContext
            val intent = Intent(app, PrintMonitorService::class.java)
            return try {
                ContextCompat.startForegroundService(app, intent)
                true
            } catch (_: IllegalStateException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching { app.stopService(Intent(app, PrintMonitorService::class.java)) }
        }

        fun sync(context: Context, shouldRun: Boolean): Boolean = if (shouldRun) {
            if (isRunning) true else start(context)
        } else {
            stop(context)
            false
        }
    }
}
