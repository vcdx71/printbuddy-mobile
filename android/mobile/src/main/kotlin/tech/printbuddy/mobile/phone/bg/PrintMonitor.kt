package tech.printbuddy.mobile.phone.bg

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import tech.printbuddy.mobile.phone.data.model.AmsTray
import tech.printbuddy.mobile.phone.data.model.EXTERNAL_TRAY_ID_BASE
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.HmsActions
import tech.printbuddy.mobile.phone.data.model.HmsError
import tech.printbuddy.mobile.phone.data.model.MaintenanceOverview
import tech.printbuddy.mobile.phone.data.model.NextPause
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.hmsIsNotifiable
import tech.printbuddy.mobile.phone.data.model.hmsLabel
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.NotificationPrefs

enum class AlertKind {
    PRINT_STARTED,
    PRINT_FINISHED,
    PRINT_FAILED,
    PRINT_PAUSED,
    PAUSE_UPCOMING,
    FIRST_LAYER,
    MILESTONE,
    PLATE_NOT_EMPTY,
    PRINTER_OFFLINE,
    HMS_ERROR,
    LOW_FILAMENT,
    AMS_HUMIDITY,
    BED_COOLED,
    DRYING_FINISHED,
    MAINTENANCE_DUE,
    OUTCOME_REQUEST,
    EDGE_SESSION_ENDED,
    TEST,
}

enum class AlarmKind {
    PRINT_FINISHED,
    PRINT_BLOCKED,
    DRYING_FINISHED,
}

sealed interface MonitorEvent {
    val notificationId: Int
    val printerId: Int
    val printerName: String
    val title: String
    val body: String

    data class Alert(
        override val notificationId: Int,
        override val printerId: Int,
        override val printerName: String,
        val kind: AlertKind,
        override val title: String,
        override val body: String,
        val silent: Boolean = false,
        val hmsCode: String? = null,
        val hmsFullCode: String? = null,
        val hmsJobId: String? = null,
        val hmsActions: List<String> = emptyList(),
        val milestonePercent: Int? = null,
        val humidityPercent: Int? = null,
        val isAmsHt: Boolean = false,
        val bedTempC: Int? = null,
        val lowFilamentPercent: Int? = null,
        val pauseLayer: Int? = null,
        val pauseMinutes: Int? = null,
        val jobName: String? = null,
        val restored: Boolean = false,
        val maintenanceItemId: Int? = null,
    ) : MonitorEvent

    data class AlarmTrigger(
        override val notificationId: Int,
        override val printerId: Int,
        override val printerName: String,
        val kind: AlarmKind,
        override val title: String,
        override val body: String,
        val ringMinutes: Int,
    ) : MonitorEvent
}

/**
 * Snapshot backing the ongoing foreground-service notification.
 *
 * [progress] is `null` while the lead printer is still preparing (renders an
 * indeterminate progress bar); [progressPercent] is always `0..100`.
 */
data class OngoingSummary(
    val leadPrinterId: Int,
    val leadPrinterName: String,
    val leadJobName: String,
    val activeCount: Int,
    val progress: Int?,
    val progressPercent: Int,
    val remainingMinutes: Int?,
    val etaMs: Long?,
    val etaSoon: Boolean,
    val paused: Boolean,
    val title: String,
    val body: String,
)

/** Minimal per-printer print state persisted across process restarts and app updates. */
data class PrinterPrintSnapshot(
    val printing: Boolean,
    val state: String? = null,
    val job: String? = null,
    val updatedAtMs: Long,
)

/** Result of evaluating maintenance overview items against the persisted dedup set. */
data class MaintenanceCheckResult(
    val alerts: List<MonitorEvent.Alert>,
    val nextNotifiedIds: Set<Int>,
    val changed: Boolean,
)

data class MonitorStep(
    val events: List<MonitorEvent>,
    val ongoing: OngoingSummary?,
    val ongoingChanged: Boolean,
    val nextDeadlineMs: Long?,
    val persistedStateChanged: Boolean = false,
    val endedPrinterIds: Set<Int> = emptySet(),
)

/**
 * Pure-Kotlin notification state machine mirroring `lib/features/notifications/print_monitor.dart`
 * and `android-and-wear-contract.md` §4.
 *
 * Deadline-driven rather than owning background timers: callers feed merged [PrinterStatus]
 * maps into [update], inspect [MonitorStep.nextDeadlineMs], and call [tick] once that
 * instant arrives (so tests can drive time deterministically via [nowMs]).
 *
 * Expects merged [PrinterStatus] snapshots (as emitted by `PrinterStatus.mergedWith`),
 * where omitted telemetry fields carry forward from previous frames and offline frames
 * have live telemetry cleared.
 */
class PrintMonitor(
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val is24Hour: () -> Boolean = { true },
    private val timeZone: () -> TimeZone = TimeZone::getDefault,
    private val locale: () -> Locale = Locale::getDefault,
    private val pauseLeadMinutes: () -> Int = { DEFAULT_PAUSE_LEAD_MINUTES },
    private val hmsDescribe: (HmsError) -> String? = { it.description },
) {
    private val lock = Any()
    private val memos = LinkedHashMap<Int, PrinterMemo>()
    private val persistedStates = LinkedHashMap<Int, PrinterPrintSnapshot>()
    private var latest: Map<Int, PrinterStatus> = emptyMap()
    private var lastOngoingKey: OngoingKey? = null
    private var currentOngoing: OngoingSummary? = null
    private var lastFrameAtMs: Long? = null

    val latestOngoing: OngoingSummary?
        get() = synchronized(lock) { currentOngoing }

    /**
     * Seeds last-known print states loaded from disk so a `RUNNING -> FINISH/FAILED`
     * transition missed during a process kill or app update can still be reported on
     * the first live frame. Never overwrites printers already tracked in memory.
     */
    fun loadPersistedStates(snapshots: Map<Int, PrinterPrintSnapshot>) = synchronized(lock) {
        for ((id, snapshot) in snapshots) {
            if (id !in memos) {
                persistedStates[id] = snapshot
            }
        }
    }

    /** Returns the current persisted-state snapshot for every tracked printer. */
    fun snapshotPrintStates(): Map<Int, PrinterPrintSnapshot> = synchronized(lock) {
        val out = LinkedHashMap<Int, PrinterPrintSnapshot>(memos.size + persistedStates.size)
        for ((id, snap) in persistedStates) {
            out[id] = snap
        }
        for ((id, memo) in memos) {
            // Keep deferred persisted snapshots intact while waiting on the first usable frame.
            if (id in persistedStates || memo.stateUpdatedAtMs <= 0L) continue
            out[id] = PrinterPrintSnapshot(
                printing = memo.snapshotPrinting,
                state = memo.lastState,
                job = memo.lastJob,
                updatedAtMs = memo.stateUpdatedAtMs,
            )
        }
        out
    }

    /** Evaluates the latest fleet [statuses] and returns newly fired events and ongoing state. */
    fun update(
        statuses: Map<Int, PrinterStatus>,
        prefs: NotificationPrefs = NotificationPrefs(),
    ): MonitorStep = synchronized(lock) {
        val now = nowMs()
        latest = LinkedHashMap(statuses)
        carryHmsMemoryOverFeedGapLocked(now)
        val events = mutableListOf<MonitorEvent>()
        val endedPrinters = LinkedHashSet<Int>()
        var persistedChanged = false
        var effectiveStatuses: LinkedHashMap<Int, PrinterStatus>? = null

        for ((id, status) in statuses) {
            val existing = memos[id]
            if (existing == null) {
                val memo = PrinterMemo()
                memos[id] = memo
                if (primeLocked(id, memo, status, now, prefs, events)) {
                    persistedChanged = true
                }
            } else {
                val suppressed = isStaleRunningAfterCompleteLocked(status, existing, now)
                if (suppressed) {
                    val map = effectiveStatuses ?: LinkedHashMap(statuses).also { effectiveStatuses = it }
                    map[id] = status.copy(state = existing.lastState ?: "FINISH")
                }
                if (processPrinterLocked(id, status, existing, now, prefs, events, endedPrinters)) {
                    persistedChanged = true
                }
            }
        }
        val finalStatuses = effectiveStatuses ?: statuses
        latest = LinkedHashMap(finalStatuses)

        val gone = memos.keys.filter { it !in finalStatuses }
        for (id in gone) {
            memos.remove(id)
            persistedChanged = true
        }

        expireOfflineLocked(now, prefs, events)
        val ongoingChanged = recomputeOngoingLocked(finalStatuses, now)
        MonitorStep(
            events = events,
            ongoing = currentOngoing,
            ongoingChanged = ongoingChanged,
            nextDeadlineMs = computeNextDeadlineLocked(),
            persistedStateChanged = persistedChanged,
            endedPrinterIds = endedPrinters,
        )
    }

    /** Fires any offline-debounce or HMS-hold deadlines that are due at [nowMs]. */
    fun tick(prefs: NotificationPrefs = NotificationPrefs()): List<MonitorEvent> =
        synchronized(lock) {
            val now = nowMs()
            val events = mutableListOf<MonitorEvent>()
            for ((id, memo) in memos) {
                expireHmsHoldsLocked(id, memo, now, prefs, events, justStood = null)
            }
            expireOfflineLocked(now, prefs, events)
            events
        }

    /** Earliest epoch ms when [tick] should be called next, or `null` if no timer is pending. */
    fun nextDeadlineMs(): Long? = synchronized(lock) { computeNextDeadlineLocked() }

    /** Emits a `PLATE_NOT_EMPTY` alert from the dedicated WebSocket `plate_not_empty` frame. */
    fun onPlateNotEmpty(
        printerId: Int,
        printerName: String?,
        prefs: NotificationPrefs = NotificationPrefs(),
    ): MonitorEvent.Alert? {
        if (!prefs.enabled || !prefs.onPlateNotEmpty) return null
        val name = printerName?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PRINTERS_LABEL
        return MonitorEvent.Alert(
            notificationId = BAND_PLATE_NOT_EMPTY + printerId,
            printerId = printerId,
            printerName = name,
            kind = AlertKind.PLATE_NOT_EMPTY,
            title = "Plate not empty",
            body = "$name needs the plate cleared before the next job",
        )
    }

    /**
     * Handles the dedicated WebSocket `print_complete` frame as a deduplicated
     * complement to `printer_status` transitions. Emits only when [printerId] was
     * currently printing, so arriving before or after `printer_status` never double-posts.
     */
    fun onPrintCompleted(
        printerId: Int,
        printerName: String?,
        status: String?,
        printName: String?,
        prefs: NotificationPrefs = NotificationPrefs(),
    ): MonitorStep = synchronized(lock) {
        val now = nowMs()
        val normalized = when (status?.trim()?.lowercase(Locale.US)) {
            "completed", "finish", "finished" -> "FINISH"
            "failed", "error" -> "FAILED"
            else -> null
        } ?: return MonitorStep(emptyList(), currentOngoing, false, computeNextDeadlineLocked())
        val memo = memos[printerId]
        if (memo == null || !memo.printing) {
            return MonitorStep(emptyList(), currentOngoing, false, computeNextDeadlineLocked())
        }
        val latestStatus = latest[printerId]
        val resolvedPrinterName = printerName?.trim()?.takeIf { it.isNotEmpty() }
            ?: latestStatus?.let(::printerLabel)
            ?: DEFAULT_PRINTERS_LABEL
        val resolvedJobName = printName?.trim()?.takeIf { it.isNotEmpty() }
            ?: memo.lastJob?.takeIf { it.isNotEmpty() }
            ?: latestStatus?.let(::jobLabel)
            ?: resolvedPrinterName
        val events = mutableListOf<MonitorEvent>()
        emitPrintEndLocked(
            id = printerId,
            memo = memo,
            normalizedState = normalized,
            printerName = resolvedPrinterName,
            jobName = resolvedJobName,
            now = now,
            prefs = prefs,
            allowAlarm = true,
            restored = false,
            events = events,
        )
        val previousStatusJob = memo.lastJob
        memo.printing = false
        memo.snapshotPrinting = false
        memo.lastState = normalized
        memo.lastJob = resolvedJobName
        memo.stateUpdatedAtMs = now
        memo.completedByEventAtMs = now
        // Match stale cached RUNNING snapshots against the status job key active before completion,
        // since print_complete may fall back to a raw gcode filename.
        memo.completedByEventJob = previousStatusJob ?: resolvedJobName
        persistedStates.remove(printerId)
        if (latestStatus != null && latestStatus.isPrinting) {
            latest = latest + (printerId to latestStatus.copy(state = normalized))
        }
        val ongoingChanged = recomputeOngoingLocked(latest, now)
        MonitorStep(
            events = events,
            ongoing = currentOngoing,
            ongoingChanged = ongoingChanged,
            nextDeadlineMs = computeNextDeadlineLocked(),
            persistedStateChanged = true,
            endedPrinterIds = setOf(printerId),
        )
    }

    /** Emits an `OUTCOME_REQUEST` alert from a WebSocket `print_confirm_request` frame. */
    fun onOutcomeRequest(
        printerId: Int,
        archiveId: Int,
        printerName: String?,
        printName: String?,
        prefs: NotificationPrefs = NotificationPrefs(),
    ): MonitorEvent.Alert? {
        if (!prefs.enabled || !prefs.onOutcomeRequest || archiveId <= 0) return null
        val resolvedPrinter = printerName?.trim()?.takeIf { it.isNotEmpty() }
            ?: synchronized(lock) { latest[printerId]?.let(::printerLabel) }
            ?: DEFAULT_PRINTERS_LABEL
        val trimmedPrint = printName?.trim()?.takeIf { it.isNotEmpty() }
        val title = if (trimmedPrint != null) "Did \"$trimmedPrint\" succeed?" else "Confirm print outcome"
        return MonitorEvent.Alert(
            notificationId = BAND_OUTCOME_REQUEST + archiveId % ALERT_BAND_WIDTH,
            printerId = printerId,
            printerName = resolvedPrinter,
            kind = AlertKind.OUTCOME_REQUEST,
            title = title,
            body = "Tap to confirm whether the print succeeded or failed",
            jobName = trimmedPrint,
        )
    }

    /**
     * Drops deleted printers without resetting [lastFrameAtMs] or replaying remaining
     * printers' last frames through the edge rules.
     */
    fun forget(printerIds: Set<Int>): MonitorStep = synchronized(lock) {
        var persistedChanged = false
        for (id in printerIds) {
            if (memos.remove(id) != null) persistedChanged = true
            if (persistedStates.remove(id) != null) persistedChanged = true
        }
        if (latest.isNotEmpty()) {
            latest = latest.filterKeys { it !in printerIds }
        }
        val ongoingChanged = recomputeOngoingLocked(latest, nowMs())
        MonitorStep(
            events = emptyList(),
            ongoing = currentOngoing,
            ongoingChanged = ongoingChanged,
            nextDeadlineMs = computeNextDeadlineLocked(),
            persistedStateChanged = persistedChanged,
        )
    }

    /** Clears the alarm-silence window if [PrintAlarm.ring] refused to play. */
    fun clearAlarmSilence(printerId: Int) = synchronized(lock) {
        memos[printerId]?.alarmUntilMs = null
    }

    /** Clears all tracked printer state (e.g. after switching servers). */
    fun reset() = synchronized(lock) {
        memos.clear()
        persistedStates.clear()
        latest = emptyMap()
        lastOngoingKey = null
        currentOngoing = null
        lastFrameAtMs = null
    }

    /**
     * Carries remembered HMS codes across a gap in incoming frames longer than
     * [HMS_CLEAR_GRACE_MS] so Doze or a disconnect does not age out standing faults.
     */
    private fun carryHmsMemoryOverFeedGapLocked(now: Long) {
        val last = lastFrameAtMs
        lastFrameAtMs = now
        if (last == null || now - last < HMS_CLEAR_GRACE_MS) return
        for (memo in memos.values) {
            for (key in memo.hmsLastSeenMs.keys) {
                memo.hmsLastSeenMs[key] = now
            }
        }
    }

    private fun primeLocked(
        id: Int,
        memo: PrinterMemo,
        status: PrinterStatus,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ): Boolean {
        var persistedChanged = consumePersistedIfReadyLocked(id, memo, status, now, prefs, events)
        memo.printing = status.isPrinting
        if (recordPrintSnapshotLocked(memo, status, now)) {
            persistedChanged = true
        }
        memo.paused = status.isPaused
        if (status.isPrinting && !status.isPaused) {
            memo.runningStage = status.stgCur
        }
        if (!status.jobUnderway) {
            memo.previousJob = jobFrameOf(status)
        } else {
            if (status.firstLayerPassed) memo.firstLayerFired = true
            if (status.progress != null) {
                val pct = status.progress.roundToInt()
                for (m in MILESTONES) {
                    if (pct >= m) memo.milestonesSent.add(m)
                }
            }
        }
        pauseDue(status)?.let { memo.pauseWarnedLayers.add(it.layer) }

        when (status.connectedReported) {
            true -> {
                memo.offline = false
                memo.offlineSinceMs = null
            }
            false -> {
                memo.offline = true
                memo.offlineSinceMs = null
            }
            null -> Unit
        }

        for (error in status.hmsErrors) {
            hmsKey(error)?.let { memo.hmsLastSeenMs[it] = now }
        }
        for ((trayKey, remain) in trayRemains(status)) {
            if (remain < prefs.lowFilamentThreshold) memo.lowFilamentTrays.add(trayKey)
        }
        for ((index, unit) in status.ams.withIndex()) {
            val humidity = unit.humidity ?: continue
            if (humidity > prefs.humidityThreshold) {
                val key = unit.id ?: index
                // Announced as well as latched so an already-damp unit never alerts on frame 2.
                memo.humidUnits.add(key)
                memo.humidAnnounced.add(key)
            }
        }
        processDryingLocked(0, status, memo, now, prefs, baseline = true, events = null)
        return persistedChanged
    }

    private fun consumePersistedIfReadyLocked(
        id: Int,
        memo: PrinterMemo,
        status: PrinterStatus,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ): Boolean {
        val pending = persistedStates[id] ?: return false
        // Defer while a partial or offline report does not establish a print state.
        if (status.state == null && !status.isPrinting) return false
        persistedStates.remove(id)
        val age = now - pending.updatedAtMs
        val normalized = status.state?.uppercase(Locale.US)
        val incomingJob = rawJobName(status)
        val sameOrUnknownJob = pending.job == null || incomingJob == null || pending.job == incomingJob
        if (pending.printing &&
            age in 0L..RESTORE_MAX_AGE_MS &&
            !status.isPrinting &&
            sameOrUnknownJob &&
            (normalized == "FINISH" || normalized == "FINISHED" || normalized == "FAILED")
        ) {
            emitPrintEndLocked(
                id = id,
                memo = memo,
                normalizedState = normalized,
                printerName = printerLabel(status),
                jobName = incomingJob ?: pending.job ?: jobLabel(status),
                now = now,
                prefs = prefs,
                allowAlarm = false,
                restored = true,
                events = events,
            )
        }
        return true
    }

    private fun recordPrintSnapshotLocked(
        memo: PrinterMemo,
        status: PrinterStatus,
        now: Long,
    ): Boolean {
        // Never overwrite a usable snapshot with a partial or offline report lacking print state.
        if (status.state == null && !status.isPrinting) return false
        val normalized = status.state?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val job = rawJobName(status)
        val activeRefreshDue = status.isPrinting &&
            (now < memo.stateUpdatedAtMs || now - memo.stateUpdatedAtMs >= ACTIVE_SNAPSHOT_REFRESH_MS)
        val changed = memo.stateUpdatedAtMs == 0L ||
            memo.snapshotPrinting != status.isPrinting ||
            memo.lastState != normalized ||
            memo.lastJob != job ||
            activeRefreshDue
        if (changed) {
            memo.snapshotPrinting = status.isPrinting
            memo.lastState = normalized
            memo.lastJob = job
            memo.stateUpdatedAtMs = now
        }
        return changed
    }

    private fun emitPrintEndLocked(
        id: Int,
        memo: PrinterMemo,
        normalizedState: String?,
        printerName: String,
        jobName: String,
        now: Long,
        prefs: NotificationPrefs,
        allowAlarm: Boolean,
        restored: Boolean,
        events: MutableList<MonitorEvent>,
    ) {
        when (normalizedState) {
            "FINISH", "FINISHED" -> {
                memo.awaitingBedCool = true
                val title = "Print finished"
                val body = "$jobName is done"
                val ringing = allowAlarm && maybeEmitAlarmLocked(
                    id, memo, printerName, AlarmKind.PRINT_FINISHED, title, body, now, prefs, events,
                )
                if (prefs.enabled && prefs.onFinished) {
                    events.add(
                        MonitorEvent.Alert(
                            notificationId = BAND_FINISHED + id,
                            printerId = id,
                            printerName = printerName,
                            kind = AlertKind.PRINT_FINISHED,
                            title = title,
                            body = body,
                            silent = ringing,
                            jobName = jobName,
                            restored = restored,
                        ),
                    )
                }
            }
            "FAILED" -> {
                memo.awaitingBedCool = true
                val title = "Print failed"
                val body = "$jobName failed"
                val ringing = allowAlarm && maybeEmitAlarmLocked(
                    id, memo, printerName, AlarmKind.PRINT_BLOCKED, title, body, now, prefs, events,
                )
                if (prefs.enabled && prefs.onFailed) {
                    events.add(
                        MonitorEvent.Alert(
                            notificationId = BAND_FAILED + id,
                            printerId = id,
                            printerName = printerName,
                            kind = AlertKind.PRINT_FAILED,
                            title = title,
                            body = body,
                            silent = ringing,
                            jobName = jobName,
                            restored = restored,
                        ),
                    )
                }
            }
            // IDLE / cancel / null remain silent.
        }
    }

    private fun isStaleRunningAfterCompleteLocked(
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
    ): Boolean {
        val completedAt = memo.completedByEventAtMs ?: return false
        if (memo.printing || !status.isPrinting) return false
        val incomingJob = rawJobName(status)
        val sameJob = memo.completedByEventJob == null ||
            incomingJob == null ||
            memo.completedByEventJob == incomingJob
        return sameJob && now in completedAt..(completedAt + PRINT_COMPLETE_GRACE_MS)
    }

    private fun processPrinterLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
        endedPrinters: MutableSet<Int>,
    ): Boolean {
        val wasPrinting = memo.printing
        val isPrinting = status.isPrinting
        val printerName = printerLabel(status)
        val jobName = jobLabel(status)
        var persistedChanged = if (!wasPrinting) {
            consumePersistedIfReadyLocked(id, memo, status, now, prefs, events)
        } else {
            persistedStates.remove(id) != null
        }

        // Ignore a stale cached RUNNING snapshot for the same job immediately after
        // print_complete already closed it (e.g. a sibling printer updated the fleet map).
        if (memo.completedByEventAtMs != null) {
            if (isStaleRunningAfterCompleteLocked(status, memo, now)) {
                return persistedChanged
            }
            memo.completedByEventAtMs = null
            memo.completedByEventJob = null
        }

        // 1. Print start (not-printing -> printing).
        if (!wasPrinting && isPrinting) {
            memo.resetForNewPrint()
            memo.previousJob = jobFrameOf(status)
            if (prefs.enabled && prefs.onStarted) {
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_STARTED + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.PRINT_STARTED,
                        title = "Print started",
                        body = "$jobName started printing",
                        jobName = jobName,
                    ),
                )
            }
        }

        // 2. Print end (printing -> not-printing).
        if (wasPrinting && !isPrinting) {
            val normalizedEnd = status.state?.uppercase(Locale.US)
            if (normalizedEnd == "FINISH" || normalizedEnd == "FINISHED" || normalizedEnd == "FAILED") {
                endedPrinters.add(id)
            }
            emitPrintEndLocked(
                id = id,
                memo = memo,
                normalizedState = normalizedEnd,
                printerName = printerName,
                jobName = jobName,
                now = now,
                prefs = prefs,
                allowAlarm = true,
                restored = false,
                events = events,
            )
        }
        if (recordPrintSnapshotLocked(memo, status, now)) {
            persistedChanged = true
        }
        memo.printing = isPrinting

        val describesThisPrint = describesThisPrint(status, memo)

        // 3. First layer done (once per print, window 2..10, outside named stage).
        if (isPrinting && !memo.firstLayerFired && describesThisPrint &&
            status.firstLayerInWindow && !status.inNamedStage
        ) {
            memo.firstLayerFired = true
            if (prefs.enabled && prefs.onFirstLayer) {
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_FIRST_LAYER + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.FIRST_LAYER,
                        title = "First layer done",
                        body = "$jobName finished its first layer",
                        jobName = jobName,
                    ),
                )
            }
        }

        // 4. Progress milestones (25, 50, 75), gated on jobUnderway.
        if (isPrinting && status.progress != null && describesThisPrint && status.jobUnderway) {
            val pct = status.progress.roundToInt()
            for (m in MILESTONES) {
                if (pct >= m && memo.milestonesSent.add(m) && prefs.enabled && prefs.onMilestones) {
                    events.add(
                        MonitorEvent.Alert(
                            notificationId = BAND_MILESTONE + id,
                            printerId = id,
                            printerName = printerName,
                            kind = AlertKind.MILESTONE,
                            title = "$m% printed",
                            body = "$jobName is $m% done",
                            milestonePercent = m,
                            jobName = jobName,
                        ),
                    )
                }
            }
        }

        // 5. Upcoming slicer pause within lead time.
        if (isPrinting && describesThisPrint) {
            val pause = pauseDue(status)
            if (pause != null && memo.pauseWarnedLayers.add(pause.layer) &&
                prefs.enabled && prefs.onPaused
            ) {
                val mins = pause.minutes ?: 0
                val etaPhrase = when (mins) {
                    0 -> "under a minute"
                    1 -> "1 minute"
                    else -> "$mins minutes"
                }
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_PAUSE_UPCOMING + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.PAUSE_UPCOMING,
                        title = "Pause coming up",
                        body = "$jobName: pause in $etaPhrase, at layer ${pause.layer}",
                        pauseLayer = pause.layer,
                        pauseMinutes = mins,
                        jobName = jobName,
                    ),
                )
            }
        }

        // 6. Offline debounce (actual firing happens in expireOfflineLocked).
        observeOfflineLocked(status.connectedReported, memo, now)

        // 7. HMS errors (30 s clear grace + 15 s cumulative hold).
        val justStood = HashSet<String>()
        processHmsLocked(id, status, memo, now, prefs, events, justStood)

        // 8. Pause transition (fault-triggered alarm + optional paused alert).
        if (!memo.paused && status.isPaused) {
            val faultRang = ringOnPauseLocked(id, status, memo, now, prefs, events, justStood)
            if (prefs.enabled && prefs.onPaused) {
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_PAUSED + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.PRINT_PAUSED,
                        title = "Print paused",
                        body = "$jobName paused on $printerName",
                        silent = faultRang || isAlarmActive(memo, now),
                        jobName = jobName,
                    ),
                )
            }
        }
        if (status.isPrinting && !status.isPaused) {
            if (memo.paused) memo.alarmUntilMs = null
            memo.runningStage = status.stgCur
        }
        memo.paused = status.isPaused

        // 9. Low filament (AMS/VT tray fallback).
        processLowFilamentLocked(id, status, memo, prefs, events)

        // 10. AMS humidity (3-point hysteresis + 1 h cooldown).
        processHumidityLocked(id, status, memo, now, prefs, events)

        // 11. Bed cooled after print end.
        if (memo.awaitingBedCool) {
            val bed = status.bedTemp
            if (bed != null && bed < prefs.bedCooledTemp) {
                memo.awaitingBedCool = false
                if (prefs.enabled && prefs.onBedCooled) {
                    val rounded = bed.roundToInt()
                    events.add(
                        MonitorEvent.Alert(
                            notificationId = BAND_BED_COOLED + id,
                            printerId = id,
                            printerName = printerName,
                            kind = AlertKind.BED_COOLED,
                            title = "Bed cooled",
                            body = "$printerName bed cooled to $rounded°C",
                            bedTempC = rounded,
                        ),
                    )
                }
            }
        }

        // 12. AMS drying finished (1..5 -> 0).
        processDryingLocked(id, status, memo, now, prefs, baseline = false, events = events)
        return persistedChanged
    }

    private fun observeOfflineLocked(connected: Boolean?, memo: PrinterMemo, now: Long) {
        when (connected) {
            null -> Unit
            true -> {
                memo.offline = false
                memo.offlineSinceMs = null
            }
            false -> {
                if (!memo.offline && memo.offlineSinceMs == null) {
                    memo.offlineSinceMs = now
                }
            }
        }
    }

    private fun expireOfflineLocked(
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ) {
        for ((id, memo) in memos) {
            val since = memo.offlineSinceMs ?: continue
            if (memo.offline || now - since < OFFLINE_DEBOUNCE_MS) continue
            memo.offline = true
            memo.offlineSinceMs = null
            if (prefs.enabled && prefs.onOffline) {
                val printerName = latest[id]?.let(::printerLabel) ?: DEFAULT_PRINTERS_LABEL
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_OFFLINE + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.PRINTER_OFFLINE,
                        title = "Printer offline",
                        body = "$printerName lost connection",
                    ),
                )
            }
        }
    }

    private fun processHmsLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
        justStood: MutableSet<String>,
    ) {
        val online = status.connectedReported != false
        val errors = status.hmsErrors
        if (online) {
            if (memo.hmsHeld.isNotEmpty()) {
                val present = errors.mapNotNull(::hmsKey).toSet()
                for ((key, hold) in memo.hmsHeld) {
                    if (hold.running && key !in present) hold.pause(now)
                }
            }
            val iter = memo.hmsLastSeenMs.entries.iterator()
            while (iter.hasNext()) {
                val (key, seenAt) = iter.next()
                if (now - seenAt >= HMS_CLEAR_GRACE_MS) {
                    memo.hmsHeld.remove(key)?.pause(now)
                    iter.remove()
                }
            }
            memo.hmsDeferredOffline.clear()
        }

        for (error in errors) {
            val key = hmsKey(error) ?: continue
            val isNew = key !in memo.hmsLastSeenMs
            if (isNew && !online) {
                memo.hmsDeferredOffline.add(key)
                continue
            }
            memo.hmsLastSeenMs[key] = now
            val hold = memo.hmsHeld[key]
            if (hold != null) {
                hold.fault = error
                if (!hold.running && online) hold.start(now)
            }
            if (!isNew) continue
            if (shouldSkipHms(error, prefs)) continue
            memo.hmsHeld[key] = HmsHold(fault = error, remainingMs = HMS_HOLD_MS).apply {
                if (online) start(now)
            }
        }

        expireHmsHoldsLocked(id, memo, now, prefs, events, justStood)
    }

    private fun expireHmsHoldsLocked(
        id: Int,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
        justStood: MutableSet<String>?,
    ) {
        if (memo.hmsHeld.isEmpty()) return
        val status = latest[id]
        val keys = memo.hmsHeld.keys.toList()
        for (key in keys) {
            val hold = memo.hmsHeld[key] ?: continue
            val started = hold.startedAtMs ?: continue
            if (now - started < hold.remainingMs) continue
            memo.hmsHeld.remove(key)
            if (status == null || status.connectedReported == false) {
                // Never announced, so forget it to re-hold once the printer reconnects.
                memo.hmsLastSeenMs.remove(key)
                continue
            }
            justStood?.add(key)
            emitFaultStoodLocked(id, status, memo, hold.fault, now, prefs, events)
        }
    }

    private fun emitFaultStoodLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        fault: HmsError,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ) {
        val printerName = printerLabel(status)
        val detail = hmsHumanText(fault)
        if (stopsThePrint(fault) && pausedByFault(status, memo)) {
            maybeEmitAlarmLocked(
                id,
                memo,
                printerName,
                AlarmKind.PRINT_BLOCKED,
                title = "Printer error",
                body = detail,
                now = now,
                prefs = prefs,
                events = events,
            )
        }
        if (prefs.enabled && prefs.onHms) {
            events.add(
                MonitorEvent.Alert(
                    notificationId = errorAlertId(id, fault),
                    printerId = id,
                    printerName = printerName,
                    kind = AlertKind.HMS_ERROR,
                    title = "Printer error",
                    body = "$printerName: $detail",
                    silent = isAlarmActive(memo, now),
                    hmsCode = fault.code ?: fault.displayCode,
                    hmsFullCode = fault.fullCode,
                    hmsJobId = fault.jobId,
                    hmsActions = HmsActions.renderable(fault.actions).take(MAX_ALERT_ACTIONS),
                ),
            )
        }
    }

    private fun ringOnPauseLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
        justStood: Set<String>,
    ): Boolean {
        if (!prefs.alarmOnFailed || !pausedByFault(status, memo)) return false
        for (error in status.hmsErrors) {
            val key = hmsKey(error) ?: continue
            if (key in justStood ||
                !stopsThePrint(error) ||
                key !in memo.hmsLastSeenMs ||
                key in memo.hmsHeld ||
                shouldSkipHms(error, prefs)
            ) {
                continue
            }
            return maybeEmitAlarmLocked(
                id,
                memo,
                printerLabel(status),
                AlarmKind.PRINT_BLOCKED,
                title = "Printer error",
                body = hmsHumanText(error),
                now = now,
                prefs = prefs,
                events = events,
            )
        }
        return false
    }

    private fun shouldSkipHms(error: HmsError, prefs: NotificationPrefs): Boolean {
        val wantAlert = prefs.enabled && prefs.onHms
        val wantAlarm = stopsThePrint(error) && prefs.alarmOnFailed
        if (!wantAlert && !wantAlarm) return true
        if (error.isUserActionEcho) return true
        return !hmsIsNotifiable(error, hmsDescribe(error))
    }

    private fun stopsThePrint(error: HmsError): Boolean = error.level == 1 || error.level == 2

    private fun pausedByFault(status: PrinterStatus, memo: PrinterMemo): Boolean {
        if (!status.isPaused) return false
        val stage = status.stgCur
        return stage !in REQUESTED_PAUSE_STAGES || stage == memo.runningStage
    }

    private fun hmsKey(error: HmsError): String? {
        error.ecode?.let { return it }
        error.fullCode?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return error.code?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun hmsHumanText(error: HmsError): String =
        hmsLabel(error, hmsDescribe(error)) ?: error.displayCode

    private fun processLowFilamentLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ) {
        val threshold = prefs.lowFilamentThreshold
        for ((key, tray) in allTrays(status)) {
            if (slotEmptied(tray)) memo.lowFilamentTrays.remove(key)
        }
        var lowest: Int? = null
        for ((key, remain) in trayRemains(status)) {
            if (remain < threshold) {
                if (memo.lowFilamentTrays.add(key)) {
                    if (lowest == null || remain < lowest) lowest = remain
                }
            } else {
                memo.lowFilamentTrays.remove(key)
            }
        }
        val pct = lowest ?: return
        if (prefs.enabled && prefs.onLowFilament) {
            val printerName = printerLabel(status)
            events.add(
                MonitorEvent.Alert(
                    notificationId = BAND_LOW_FILAMENT + id,
                    printerId = id,
                    printerName = printerName,
                    kind = AlertKind.LOW_FILAMENT,
                    title = "Low filament",
                    body = "$printerName has $pct% filament left",
                    lowFilamentPercent = pct,
                ),
            )
        }
    }

    private fun processHumidityLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ) {
        val threshold = prefs.humidityThreshold
        var worst: Int? = null
        var worstIsHt = false
        for ((index, unit) in status.ams.withIndex()) {
            val humidity = unit.humidity ?: continue
            val key = unit.id ?: index
            if (humidity > threshold) {
                memo.humidUnits.add(key)
                if (key in memo.humidAnnounced) continue
                val last = memo.humidAlertedAtMs[key]
                if (last != null && now - last < HUMIDITY_COOLDOWN_MS) continue
                memo.humidAlertedAtMs[key] = now
                memo.humidAnnounced.add(key)
                if (worst == null || humidity > worst) {
                    worst = humidity
                    worstIsHt = unit.isAmsHt == true
                }
            } else if (humidity <= threshold - HUMIDITY_REARM_MARGIN) {
                memo.humidUnits.remove(key)
                memo.humidAnnounced.remove(key)
            }
        }
        val value = worst ?: return
        if (prefs.enabled && prefs.onHumidity) {
            val printerName = printerLabel(status)
            events.add(
                MonitorEvent.Alert(
                    notificationId = BAND_HUMIDITY + id,
                    printerId = id,
                    printerName = printerName,
                    kind = AlertKind.AMS_HUMIDITY,
                    title = if (worstIsHt) "AMS-HT humidity high" else "AMS humidity high",
                    body = "$printerName AMS humidity is $value%",
                    humidityPercent = value,
                    isAmsHt = worstIsHt,
                ),
            )
        }
    }

    private fun processDryingLocked(
        id: Int,
        status: PrinterStatus,
        memo: PrinterMemo,
        now: Long,
        prefs: NotificationPrefs,
        baseline: Boolean,
        events: MutableList<MonitorEvent>?,
    ) {
        for ((index, unit) in status.ams.withIndex()) {
            val minutes = unit.dryTime ?: continue
            val key = unit.id ?: index
            if (minutes == 0 && unit.dryStatus in ACTIVE_DRY_STATUSES) {
                if (unit.dryStatus == DRY_STATUS_COOLING) memo.dryMinutes[key] = 1
                continue
            }
            val previous = memo.dryMinutes[key]
            memo.dryMinutes[key] = minutes
            if (baseline || previous == null || previous == 0 || minutes != 0) continue
            if (previous > DRY_ENDED_EARLY_MINUTES) continue
            if (events == null) continue

            val printerName = printerLabel(status)
            val title = "Drying finished"
            val body = "An AMS drying cycle ran to its end"
            val ringing = maybeEmitAlarmLocked(
                id, memo, printerName, AlarmKind.DRYING_FINISHED, title, body, now, prefs, events,
            )
            if (prefs.enabled && prefs.onDryingEnd) {
                events.add(
                    MonitorEvent.Alert(
                        notificationId = BAND_DRYING_FINISHED + id,
                        printerId = id,
                        printerName = printerName,
                        kind = AlertKind.DRYING_FINISHED,
                        title = title,
                        body = body,
                        silent = ringing,
                    ),
                )
            }
        }
    }

    private fun maybeEmitAlarmLocked(
        printerId: Int,
        memo: PrinterMemo,
        printerName: String,
        kind: AlarmKind,
        title: String,
        body: String,
        now: Long,
        prefs: NotificationPrefs,
        events: MutableList<MonitorEvent>,
    ): Boolean {
        if (!alarmEnabledFor(prefs, kind)) return false
        if (!inAlarmWindow(prefs, now, timeZone())) return false
        val ringMinutes = prefs.alarmRingMinutes.coerceIn(1, 30)
        memo.alarmUntilMs = now + ringMinutes * 60_000L
        events.add(
            MonitorEvent.AlarmTrigger(
                notificationId = BAND_ALARM + printerId,
                printerId = printerId,
                printerName = printerName,
                kind = kind,
                title = title,
                body = body,
                ringMinutes = ringMinutes,
            ),
        )
        return true
    }

    private fun isAlarmActive(memo: PrinterMemo, now: Long): Boolean =
        memo.alarmUntilMs?.let { it > now } == true

    private fun recomputeOngoingLocked(statuses: Map<Int, PrinterStatus>, now: Long): Boolean {
        val running = statuses.values
            .filter { it.isJobActive }
            .sortedWith(compareBy<PrinterStatus>({ it.etaRank }, { it.id }))

        if (running.isEmpty()) {
            val changed = lastOngoingKey != null
            lastOngoingKey = null
            currentOngoing = null
            return changed
        }

        val lead = running.first()
        val percent = lead.progressPercent
        val progress = if (lead.isPreparing) null else percent
        val remaining = lead.remainingTime
        val key = OngoingKey(
            printerId = lead.id,
            percent = percent,
            remainingMinutes = remaining,
            activeCount = running.size,
            paused = lead.isPaused,
        )
        if (key == lastOngoingKey && currentOngoing != null) return false

        val etaText = formatEtaText(lead, now)
        val etaMs = remaining?.takeIf { it > 0 }?.let { now + it * 60_000L }
        val etaSoon = remaining != null && remaining <= 0 && !lead.isPreparing
        val leadPrinterName = printerLabel(lead)
        val leadJobName = jobLabel(lead)
        val title: String
        val body: String
        if (running.size == 1) {
            title = leadJobName
            body = if (etaText == null) "$percent%" else "$percent% · ETA $etaText"
        } else {
            title = "${running.size} printing"
            val detail = if (etaText == null) {
                "$leadPrinterName ($percent%)"
            } else {
                "$leadPrinterName ($percent% · ETA $etaText)"
            }
            body = "Next available: $detail"
        }

        lastOngoingKey = key
        currentOngoing = OngoingSummary(
            leadPrinterId = lead.id,
            leadPrinterName = leadPrinterName,
            leadJobName = leadJobName,
            activeCount = running.size,
            progress = progress,
            progressPercent = percent,
            remainingMinutes = remaining,
            etaMs = etaMs,
            etaSoon = etaSoon,
            paused = lead.isPaused,
            title = title,
            body = body,
        )
        return true
    }

    private fun formatEtaText(status: PrinterStatus, now: Long): String? {
        val minutes = status.remainingTime ?: return null
        if (minutes <= 0) return if (status.isPreparing) null else "soon"
        val tz = timeZone()
        val loc = locale()
        val use24h = is24Hour()
        val targetMs = now + minutes * 60_000L
        return if (sameLocalDay(now, targetMs, tz)) {
            DateTimeUtils.formatEtaClock(minutes * 60L, use24h, now, tz, loc)
        } else {
            DateTimeUtils.formatShortDateTime(targetMs, use24h, tz, loc)
        }
    }

    private fun sameLocalDay(aMs: Long, bMs: Long, tz: TimeZone): Boolean {
        val a = Calendar.getInstance(tz).apply { timeInMillis = aMs }
        val b = Calendar.getInstance(tz).apply { timeInMillis = bMs }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    private fun computeNextDeadlineLocked(): Long? {
        var earliest: Long? = null
        fun consider(candidate: Long) {
            val current = earliest
            if (current == null || candidate < current) earliest = candidate
        }
        for (memo in memos.values) {
            if (!memo.offline) {
                memo.offlineSinceMs?.let { consider(it + OFFLINE_DEBOUNCE_MS) }
            }
            for (hold in memo.hmsHeld.values) {
                val started = hold.startedAtMs ?: continue
                consider(started + hold.remainingMs)
            }
        }
        return earliest
    }

    private fun pauseDue(status: PrinterStatus): NextPause? {
        val pause = status.nextPause ?: return null
        val minutes = pause.minutes ?: return null
        return if (minutes <= pauseLeadMinutes()) pause else null
    }

    private fun describesThisPrint(status: PrinterStatus, memo: PrinterMemo): Boolean {
        val previous = memo.previousJob ?: return true
        if (jobFrameOf(status) != previous) {
            memo.previousJob = null
            return true
        }
        return false
    }

    private fun jobFrameOf(status: PrinterStatus): JobFrame = JobFrame(
        layer = status.layerNum,
        progress = status.progress?.roundToInt(),
        job = status.currentPrint ?: status.gcodeFile,
    )

    private fun allTrays(status: PrinterStatus): List<Pair<Int, AmsTray>> {
        val out = mutableListOf<Pair<Int, AmsTray>>()
        for ((index, unit) in status.ams.withIndex()) {
            val unitId = unit.id ?: index
            val isHt = unit.isAmsHt == true
            for (tray in unit.trays) {
                val global = FilamentMapping.globalTrayId(
                    amsId = unitId,
                    trayId = tray.id ?: 0,
                    amsType = unit.amsType,
                    isHt = isHt,
                )
                out.add(global to tray)
            }
        }
        for (tray in status.vtTray) {
            out.add((tray.id ?: EXTERNAL_TRAY_ID_BASE) to tray)
        }
        return out
    }

    private fun trayRemains(status: PrinterStatus): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        for ((key, tray) in allTrays(status)) {
            val remain = tray.remain ?: continue
            if (remain >= 0 && !tray.isEmpty) out[key] = remain
        }
        return out
    }

    private fun slotEmptied(tray: AmsTray): Boolean =
        tray.id != null &&
            tray.trayType.isNullOrBlank() &&
            tray.exists != true &&
            tray.state != 11

    private fun printerLabel(status: PrinterStatus): String =
        status.name?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PRINTERS_LABEL

    private fun rawJobName(status: PrinterStatus): String? =
        status.currentPrint?.trim()?.takeIf { it.isNotEmpty() }
            ?: status.gcodeFile?.trim()?.takeIf { it.isNotEmpty() }

    private fun jobLabel(status: PrinterStatus): String =
        rawJobName(status) ?: printerLabel(status)

    private data class JobFrame(
        val layer: Int?,
        val progress: Int?,
        val job: String?,
    )

    private data class OngoingKey(
        val printerId: Int,
        val percent: Int,
        val remainingMinutes: Int?,
        val activeCount: Int,
        val paused: Boolean,
    )

    private class HmsHold(
        var fault: HmsError,
        var remainingMs: Long,
        var startedAtMs: Long? = null,
    ) {
        val running: Boolean get() = startedAtMs != null

        fun start(now: Long) {
            startedAtMs = now
        }

        fun pause(now: Long) {
            val started = startedAtMs ?: return
            remainingMs = (remainingMs - (now - started).coerceAtLeast(0L)).coerceAtLeast(0L)
            startedAtMs = null
        }
    }

    private class PrinterMemo {
        var printing: Boolean = false
        var snapshotPrinting: Boolean = false
        var lastState: String? = null
        var lastJob: String? = null
        var stateUpdatedAtMs: Long = 0L
        var completedByEventAtMs: Long? = null
        var completedByEventJob: String? = null
        var paused: Boolean = false
        var alarmUntilMs: Long? = null
        var runningStage: Int? = null
        var firstLayerFired: Boolean = false
        val milestonesSent = HashSet<Int>()
        val pauseWarnedLayers = HashSet<Int>()
        var offline: Boolean = false
        var offlineSinceMs: Long? = null
        val hmsLastSeenMs = LinkedHashMap<String, Long>()
        val hmsDeferredOffline = HashSet<String>()
        val hmsHeld = LinkedHashMap<String, HmsHold>()
        val lowFilamentTrays = HashSet<Int>()
        val humidUnits = HashSet<Int>()
        val humidAnnounced = HashSet<Int>()
        val humidAlertedAtMs = HashMap<Int, Long>()
        var awaitingBedCool: Boolean = false
        val dryMinutes = HashMap<Int, Int>()
        var previousJob: JobFrame? = null

        fun resetForNewPrint() {
            firstLayerFired = false
            milestonesSent.clear()
            pauseWarnedLayers.clear()
            awaitingBedCool = false
            previousJob = null
            alarmUntilMs = null
            runningStage = null
        }
    }

    companion object {
        const val ONGOING_NOTIFICATION_ID = 1
        const val ALERT_BAND_WIDTH = 1_000_000
        const val BAND_FINISHED = 1 * ALERT_BAND_WIDTH
        const val BAND_FAILED = 2 * ALERT_BAND_WIDTH
        const val BAND_STARTED = 3 * ALERT_BAND_WIDTH
        const val BAND_FIRST_LAYER = 4 * ALERT_BAND_WIDTH
        const val BAND_MILESTONE = 5 * ALERT_BAND_WIDTH
        const val BAND_PLATE_NOT_EMPTY = 6 * ALERT_BAND_WIDTH
        const val BAND_OFFLINE = 7 * ALERT_BAND_WIDTH
        const val BAND_HMS_ERROR = 8 * ALERT_BAND_WIDTH
        const val BAND_LOW_FILAMENT = 9 * ALERT_BAND_WIDTH
        const val BAND_HUMIDITY = 10 * ALERT_BAND_WIDTH
        const val BAND_BED_COOLED = 11 * ALERT_BAND_WIDTH
        const val BAND_MAINTENANCE_DUE = 12 * ALERT_BAND_WIDTH
        const val BAND_MAINTENANCE_REMINDER = 13 * ALERT_BAND_WIDTH
        const val BAND_OUTCOME_REQUEST = 14 * ALERT_BAND_WIDTH
        const val BAND_PAUSE_UPCOMING = 17 * ALERT_BAND_WIDTH
        const val BAND_ALARM = 18 * ALERT_BAND_WIDTH
        const val BAND_EDGE_SESSION = 19 * ALERT_BAND_WIDTH
        const val BAND_PAUSED = 21 * ALERT_BAND_WIDTH
        const val BAND_DRYING_FINISHED = 22 * ALERT_BAND_WIDTH
        const val BAND_TEST = 23 * ALERT_BAND_WIDTH

        const val RESTORE_MAX_AGE_MS = 24 * 60 * 60 * 1_000L
        const val ACTIVE_SNAPSHOT_REFRESH_MS = 60 * 60 * 1_000L
        const val PRINT_COMPLETE_GRACE_MS = 10_000L
        const val OFFLINE_DEBOUNCE_MS = 15_000L
        const val HMS_CLEAR_GRACE_MS = 30_000L
        const val HMS_HOLD_MS = 15_000L
        const val HUMIDITY_REARM_MARGIN = 3
        const val HUMIDITY_COOLDOWN_MS = 60 * 60 * 1_000L
        const val DRY_ENDED_EARLY_MINUTES = 5
        const val DEFAULT_PAUSE_LEAD_MINUTES = 5
        const val MAX_ALERT_ACTIONS = 3

        private const val DRY_STATUS_COOLING = 3
        private const val DEFAULT_PRINTERS_LABEL = "Printers"
        private val ACTIVE_DRY_STATUSES = setOf(1, 2, 3)
        private val REQUESTED_PAUSE_STAGES = setOf(5, 16, 30)
        private val MILESTONES = listOf(25, 50, 75)

        fun alarmEnabledFor(prefs: NotificationPrefs, kind: AlarmKind): Boolean = when (kind) {
            AlarmKind.PRINT_FINISHED -> prefs.alarmOnFinished
            AlarmKind.PRINT_BLOCKED -> prefs.alarmOnFailed
            AlarmKind.DRYING_FINISHED -> prefs.alarmOnDryingEnd
        }

        /** Start-inclusive, end-exclusive local alarm window; equal bounds cover all day. */
        fun inAlarmWindow(
            prefs: NotificationPrefs,
            nowMs: Long,
            timeZone: TimeZone = TimeZone.getDefault(),
        ): Boolean {
            if (!prefs.alarmWindowEnabled) return true
            val start = prefs.alarmWindowStartMinutes
            val end = prefs.alarmWindowEndMinutes
            if (start == end) return true
            val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
            val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            return if (start < end) {
                minuteOfDay in start until end
            } else {
                minuteOfDay >= start || minuteOfDay < end
            }
        }

        fun errorAlertId(printerId: Int, error: HmsError): Int =
            BAND_HMS_ERROR + stableDigest("$printerId:${error.dedupKey}") % ALERT_BAND_WIDTH

        /**
         * Diffs enabled, due maintenance items against [notifiedIds]. Fires once per
         * newly-due item and drops completed items so they re-arm when next due.
         */
        fun evaluateMaintenanceDue(
            overviews: List<MaintenanceOverview>,
            notifiedIds: Set<Int>,
            prefs: NotificationPrefs = NotificationPrefs(),
        ): MaintenanceCheckResult {
            if (!prefs.enabled || !prefs.onMaintenanceDue) {
                return MaintenanceCheckResult(emptyList(), notifiedIds, changed = false)
            }
            val dueNow = LinkedHashSet<Int>()
            val next = LinkedHashSet(notifiedIds)
            val alerts = mutableListOf<MonitorEvent.Alert>()
            for (overview in overviews) {
                for (item in overview.dueItems) {
                    dueNow.add(item.id)
                    if (next.add(item.id)) {
                        val printerName = item.printerName?.trim()?.takeIf { it.isNotEmpty() }
                            ?: overview.printerName.trim().ifEmpty { DEFAULT_PRINTERS_LABEL }
                        val taskName = item.maintenanceTypeName.trim().ifEmpty { "Maintenance task" }
                        alerts.add(
                            MonitorEvent.Alert(
                                notificationId = BAND_MAINTENANCE_DUE +
                                    (item.id and 0x7FFFFFFF) % ALERT_BAND_WIDTH,
                                printerId = overview.printerId,
                                printerName = printerName,
                                kind = AlertKind.MAINTENANCE_DUE,
                                title = "Maintenance due",
                                body = "$printerName · $taskName",
                                maintenanceItemId = item.id,
                            ),
                        )
                    }
                }
            }
            next.retainAll(dueNow)
            return MaintenanceCheckResult(
                alerts = alerts,
                nextNotifiedIds = next,
                changed = next != notifiedIds,
            )
        }

        /** Summary reminder posted when a print ends on a printer with due maintenance. */
        fun buildMaintenanceReminder(
            overview: MaintenanceOverview,
            prefs: NotificationPrefs = NotificationPrefs(),
        ): MonitorEvent.Alert? {
            if (!prefs.enabled || !prefs.onMaintenanceDue) return null
            val due = overview.dueItems
            if (due.isEmpty()) return null
            val printerName = overview.printerName.trim().ifEmpty { DEFAULT_PRINTERS_LABEL }
            val count = due.size
            val body = if (count == 1) {
                "$printerName · ${due.first().maintenanceTypeName.trim().ifEmpty { "1 task due" }}"
            } else {
                "$printerName has $count maintenance tasks due"
            }
            return MonitorEvent.Alert(
                notificationId = BAND_MAINTENANCE_REMINDER +
                    (overview.printerId and 0x7FFFFFFF) % ALERT_BAND_WIDTH,
                printerId = overview.printerId,
                printerName = printerName,
                kind = AlertKind.MAINTENANCE_DUE,
                title = "Maintenance reminder",
                body = body,
            )
        }

        internal fun stableDigest(input: String): Int {
            var hash = 0x811c9dc5.toInt()
            for (byte in input.encodeToByteArray()) {
                hash = hash xor (byte.toInt() and 0xFF)
                hash *= 0x01000193
            }
            return hash and 0x7FFFFFFF
        }
    }
}
