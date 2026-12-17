package tech.printbuddy.mobile.phone.bg

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.AmsUnit
import tech.printbuddy.mobile.phone.data.model.HmsError
import tech.printbuddy.mobile.phone.data.model.MaintenanceItem
import tech.printbuddy.mobile.phone.data.model.MaintenanceOverview
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.store.NotificationPrefs

class PrintMonitorTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private var clockMs: Long = utcMillis(2026, 12, 16, 10, 0)

    private fun newMonitor(
        is24Hour: Boolean = true,
        hmsDescribe: (HmsError) -> String? = { it.description },
    ): PrintMonitor = PrintMonitor(
        nowMs = { clockMs },
        is24Hour = { is24Hour },
        timeZone = { utc },
        locale = { Locale.US },
        hmsDescribe = hmsDescribe,
    )

    private fun allAlertsPrefs(
        alarmWindowEnabled: Boolean = false,
        alarmOnFinished: Boolean = false,
        alarmOnFailed: Boolean = false,
        alarmOnDryingEnd: Boolean = false,
        enabled: Boolean = true,
    ): NotificationPrefs = NotificationPrefs(
        enabled = enabled,
        onFinished = true,
        onFailed = true,
        onPaused = true,
        onFirstLayer = true,
        onMilestones = true,
        onHms = true,
        onOffline = true,
        onHumidity = true,
        onDryingEnd = true,
        onStarted = true,
        onBedCooled = true,
        alarmWindowEnabled = alarmWindowEnabled,
        alarmOnFinished = alarmOnFinished,
        alarmOnFailed = alarmOnFailed,
        alarmOnDryingEnd = alarmOnDryingEnd,
        humidityThreshold = 60,
    )

    private fun printer(
        id: Int = 1,
        name: String = "X1C",
        connected: Boolean = true,
        connectedReported: Boolean? = connected,
        state: String? = "IDLE",
        currentPrint: String? = null,
        progress: Double? = null,
        remainingTime: Int? = null,
        layerNum: Int? = null,
        totalLayers: Int? = null,
        stgCur: Int? = null,
        hmsErrors: List<HmsError> = emptyList(),
        ams: List<AmsUnit> = emptyList(),
        temperatures: Map<String, Double> = emptyMap(),
    ): PrinterStatus = PrinterStatus(
        id = id,
        name = name,
        connected = connected,
        connectedReported = connectedReported,
        state = state,
        currentPrint = currentPrint,
        progress = progress,
        remainingTime = remainingTime,
        layerNum = layerNum,
        totalLayers = totalLayers,
        stgCur = stgCur,
        hmsErrors = hmsErrors,
        ams = ams,
        temperatures = temperatures,
    )

    @Test
    fun baselineFrameEmitsNoEventsAndSeedsLatches() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs(alarmOnFinished = true, alarmOnFailed = true, alarmOnDryingEnd = true)
        val fault = hmsError(level = 1, message = "Filament runout")
        val initial = printer(
            state = "RUNNING",
            currentPrint = "Benchy.3mf",
            progress = 55.0,
            remainingTime = 20,
            layerNum = 5,
            totalLayers = 100,
            hmsErrors = listOf(fault),
            ams = listOf(AmsUnit(id = 0, humidity = 75, dryTime = 0, dryStatus = 0)),
        )

        val step1 = monitor.update(mapOf(1 to initial), prefs)
        assertTrue(step1.events.isEmpty())
        assertNull(step1.nextDeadlineMs)
        assertNotNull(step1.ongoing)
        assertTrue(step1.ongoingChanged)

        // Second identical frame must also stay quiet (first layer, 25/50%, HMS, humidity already primed).
        clockMs += 5_000L
        val step2 = monitor.update(mapOf(1 to initial), prefs)
        assertTrue(step2.events.isEmpty())
        assertFalse(step2.ongoingChanged)

        // Crossing 75% still fires once.
        clockMs += 5_000L
        val step3 = monitor.update(mapOf(1 to initial.copy(progress = 76.0, layerNum = 75)), prefs)
        val alerts = step3.events.filterIsInstance<MonitorEvent.Alert>()
        assertEquals(listOf(AlertKind.MILESTONE), alerts.map { it.kind })
        assertEquals(75, alerts.single().milestonePercent)
    }

    @Test
    fun baselineOfflineDoesNotAlert() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs()
        val step = monitor.update(mapOf(1 to printer(connected = false, state = null)), prefs)
        assertTrue(step.events.isEmpty())
        assertNull(step.nextDeadlineMs)
        clockMs += 60_000L
        assertTrue(monitor.tick(prefs).isEmpty())
    }

    @Test
    fun printFinishFailCancelAndPauseHonorAlarmFlags() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs(alarmOnFinished = true, alarmOnFailed = true)

        monitor.update(mapOf(1 to printer(state = "RUNNING", currentPrint = "Case.3mf", progress = 90.0)), prefs)

        // User-requested pause (stgCur = 16) fires pause alert without alarm.
        val paused = monitor.update(
            mapOf(1 to printer(state = "PAUSED", currentPrint = "Case.3mf", progress = 90.0, stgCur = 16)),
            prefs,
        )
        assertEquals(listOf(AlertKind.PRINT_PAUSED), paused.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(paused.events.filterIsInstance<MonitorEvent.AlarmTrigger>().isEmpty())
        assertFalse(paused.events.filterIsInstance<MonitorEvent.Alert>().single().silent)

        // Resume, then finish -> alarm + silent finish alert.
        monitor.update(mapOf(1 to printer(state = "RUNNING", currentPrint = "Case.3mf", progress = 95.0, stgCur = 0)), prefs)
        val finished = monitor.update(mapOf(1 to printer(state = "FINISH", currentPrint = "Case.3mf")), prefs)
        val finAlarms = finished.events.filterIsInstance<MonitorEvent.AlarmTrigger>()
        val finAlerts = finished.events.filterIsInstance<MonitorEvent.Alert>()
        assertEquals(listOf(AlarmKind.PRINT_FINISHED), finAlarms.map { it.kind })
        assertEquals(PrintMonitor.BAND_ALARM + 1, finAlarms.single().notificationId)
        assertEquals(listOf(AlertKind.PRINT_FINISHED), finAlerts.map { it.kind })
        assertTrue(finAlerts.single().silent)
        assertNull(finished.ongoing)

        // Start & fail -> PRINT_BLOCKED alarm + silent failed alert.
        monitor.update(mapOf(1 to printer(state = "RUNNING", currentPrint = "Gear.3mf", progress = 10.0)), prefs)
        val failed = monitor.update(mapOf(1 to printer(state = "FAILED", currentPrint = "Gear.3mf")), prefs)
        assertEquals(listOf(AlarmKind.PRINT_BLOCKED), failed.events.filterIsInstance<MonitorEvent.AlarmTrigger>().map { it.kind })
        assertEquals(listOf(AlertKind.PRINT_FAILED), failed.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(failed.events.filterIsInstance<MonitorEvent.Alert>().single().silent)

        // Start & cancel (IDLE) -> completely silent.
        monitor.update(mapOf(1 to printer(state = "RUNNING", currentPrint = "Test.3mf", progress = 5.0)), prefs)
        val cancelled = monitor.update(mapOf(1 to printer(state = "IDLE")), prefs)
        assertTrue(cancelled.events.isEmpty())
    }

    @Test
    fun alarmWindowRespectsMidnightWrapAndEqualBounds() {
        val prefs = allAlertsPrefs(alarmWindowEnabled = true, alarmOnFinished = true).copy(
            alarmWindowStartMinutes = 22 * 60,
            alarmWindowEndMinutes = 7 * 60,
        )
        assertFalse(PrintMonitor.inAlarmWindow(prefs, utcMillis(2026, 12, 16, 12, 0), utc))
        assertTrue(PrintMonitor.inAlarmWindow(prefs, utcMillis(2026, 12, 16, 22, 0), utc))
        assertTrue(PrintMonitor.inAlarmWindow(prefs, utcMillis(2026, 12, 17, 3, 30), utc))
        assertFalse(PrintMonitor.inAlarmWindow(prefs, utcMillis(2026, 12, 17, 7, 0), utc))

        val allDay = prefs.copy(alarmWindowStartMinutes = 8 * 60, alarmWindowEndMinutes = 8 * 60)
        assertTrue(PrintMonitor.inAlarmWindow(allDay, utcMillis(2026, 12, 16, 15, 0), utc))
    }

    @Test
    fun describesThisPrintFirstLayerWindowAndMilestones() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs().copy(onStarted = false)

        // Idle carrying leftover finished job numbers.
        monitor.update(mapOf(1 to printer(state = "IDLE", currentPrint = "Old.3mf", progress = 100.0, layerNum = 200)), prefs)

        // New print starts while rolling frame still carries old job metadata -> suppressed.
        val started = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "Old.3mf", progress = 100.0, layerNum = 200)),
            prefs,
        )
        assertTrue(started.events.isEmpty())

        // New job arrives, still in a named calibration stage (stgCur = 7) -> no first-layer latch, no milestones.
        val calibrating = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "New.3mf", progress = 30.0, layerNum = 2, stgCur = 7)),
            prefs,
        )
        assertTrue(calibrating.events.isEmpty())

        // Layer 11 is outside the [2..10] first-layer window (but milestones 25 & 50 fire once underway).
        val jumped = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "New.3mf", progress = 50.0, layerNum = 11, stgCur = 0)),
            prefs,
        )
        assertEquals(
            listOf(25, 50),
            jumped.events.filterIsInstance<MonitorEvent.Alert>()
                .filter { it.kind == AlertKind.MILESTONE }
                .map { it.milestonePercent },
        )
        assertTrue(jumped.events.filterIsInstance<MonitorEvent.Alert>().none { it.kind == AlertKind.FIRST_LAYER })

        // Start a second print and hit layer 2 cleanly -> fires FIRST_LAYER once.
        monitor.update(mapOf(1 to printer(state = "IDLE")), prefs)
        monitor.update(mapOf(1 to printer(state = "RUNNING", currentPrint = "Third.3mf", progress = 1.0, layerNum = 0)), prefs)
        val layer1 = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "Third.3mf", progress = 2.0, layerNum = 1, stgCur = 0)),
            prefs,
        )
        assertTrue(layer1.events.isEmpty())
        val layer2 = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "Third.3mf", progress = 3.0, layerNum = 2, stgCur = 0)),
            prefs,
        )
        assertEquals(listOf(AlertKind.FIRST_LAYER), layer2.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })

        val layer3 = monitor.update(
            mapOf(1 to printer(state = "RUNNING", currentPrint = "Third.3mf", progress = 4.0, layerNum = 3, stgCur = 0)),
            prefs,
        )
        assertTrue(layer3.events.isEmpty())
    }

    @Test
    fun offlineDebounceCancelsOnFlickerAndFiresAt15Seconds() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs()

        monitor.update(mapOf(1 to printer(connected = true)), prefs)

        // Disconnect starts 15 s countdown.
        val down = monitor.update(mapOf(1 to printer(connected = false, state = null)), prefs)
        assertTrue(down.events.isEmpty())
        assertEquals(clockMs + 15_000L, down.nextDeadlineMs)

        // Partial frame with null connectedReported does not reset countdown.
        clockMs += 5_000L
        monitor.update(mapOf(1 to printer(connected = false, connectedReported = null, state = null)), prefs)

        // Reconnect at 10 s cancels it.
        clockMs += 5_000L
        val back = monitor.update(mapOf(1 to printer(connected = true)), prefs)
        assertNull(back.nextDeadlineMs)
        clockMs += 20_000L
        assertTrue(monitor.tick(prefs).isEmpty())

        // Disconnect again and hold for 15 s -> fires exactly once.
        val startDown = clockMs
        monitor.update(mapOf(1 to printer(connected = false, state = null)), prefs)
        clockMs = startDown + 14_999L
        assertTrue(monitor.tick(prefs).isEmpty())
        clockMs = startDown + 15_000L
        val fired = monitor.tick(prefs)
        assertEquals(listOf(AlertKind.PRINTER_OFFLINE), fired.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertNull(monitor.nextDeadlineMs())
        clockMs += 10_000L
        assertTrue(monitor.tick(prefs).isEmpty())
    }

    @Test
    fun hmsCumulativeHoldGraceAndFiltering() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs(alarmOnFailed = true)
        val level1 = hmsError(attr = 0x0500_0500L, level = 1, message = "Cutter stuck")
        val echo = HmsError(attr = 0x0300_0000L, code = "0001400C", message = "Canceled")
        val silentLevel3Hms = hmsError(attr = 0x0500_0600L, level = 3, message = "Cover open", actions = emptyList())
        val undocumented = HmsError(attr = 0x0500_0700L, code = "00010001", message = null, description = null)

        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 20.0)), prefs)

        // User-action echo, actionless level-3 hms[], and undocumented faults never start a hold.
        val noisy = monitor.update(
            mapOf(1 to printer(state = "RUNNING", progress = 21.0, hmsErrors = listOf(echo, silentLevel3Hms, undocumented))),
            prefs,
        )
        assertTrue(noisy.events.isEmpty())
        assertNull(noisy.nextDeadlineMs)

        // Level-1 fault starts 15 s hold.
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 22.0, hmsErrors = listOf(level1))), prefs)
        assertEquals(clockMs + 15_000L, monitor.nextDeadlineMs())

        // Absent after 10 s -> pauses hold with 5 s remaining.
        clockMs += 10_000L
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 23.0, hmsErrors = emptyList())), prefs)
        assertNull(monitor.nextDeadlineMs())

        // Returns 10 s later (20 s < 30 s grace) -> resumes with 5 s remaining.
        clockMs += 10_000L
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 24.0, hmsErrors = listOf(level1))), prefs)
        assertEquals(clockMs + 5_000L, monitor.nextDeadlineMs())

        clockMs += 4_999L
        assertTrue(monitor.tick(prefs).isEmpty())
        clockMs += 1L
        val stood = monitor.tick(prefs)
        assertEquals(listOf(AlertKind.HMS_ERROR), stood.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(stood.filterIsInstance<MonitorEvent.AlarmTrigger>().isEmpty()) // still running, not paused

        // Now printer pauses with a non-requested stage -> rings PRINT_BLOCKED alarm for already-held fault.
        val faultPaused = monitor.update(
            mapOf(1 to printer(state = "PAUSED", progress = 24.0, stgCur = 0, hmsErrors = listOf(level1))),
            prefs,
        )
        assertEquals(listOf(AlarmKind.PRINT_BLOCKED), faultPaused.events.filterIsInstance<MonitorEvent.AlarmTrigger>().map { it.kind })
        assertTrue(faultPaused.events.filterIsInstance<MonitorEvent.Alert>().single().silent)

        // Absent for >= 30 s across healthy frames -> forgotten, so reappearing starts a fresh 15 s hold.
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 25.0, hmsErrors = emptyList())), prefs)
        clockMs += 15_000L
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 26.0, hmsErrors = emptyList())), prefs)
        clockMs += 16_000L
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 27.0, hmsErrors = emptyList())), prefs)

        clockMs += 1_000L
        monitor.update(mapOf(1 to printer(state = "RUNNING", progress = 28.0, hmsErrors = listOf(level1))), prefs)
        assertEquals(clockMs + 15_000L, monitor.nextDeadlineMs())
    }

    @Test
    fun humidityHysteresisAndOneHourCooldown() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs()

        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 55)))), prefs)

        // Crosses above 60 -> alerts once.
        val first = monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 62)))), prefs)
        val firstAlert = first.events.filterIsInstance<MonitorEvent.Alert>().single()
        assertEquals(AlertKind.AMS_HUMIDITY, firstAlert.kind)
        assertEquals(62, firstAlert.humidityPercent)

        // Dip to 58 (> 60 - 3 = 57) does not re-arm even after an hour.
        clockMs += 2 * 60 * 60 * 1_000L
        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 58)))), prefs)
        assertTrue(monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 63)))), prefs).events.isEmpty())

        // Dip to 57 re-arms, and after > 1 h it alerts again.
        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 57)))), prefs)
        val second = monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 64)))), prefs)
        assertEquals(1, second.events.size)

        // Re-arming and rising inside the 1 h cooldown suppresses immediately, then delivers once the hour elapses.
        clockMs += 10 * 60 * 1_000L
        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 50)))), prefs)
        clockMs += 10 * 60 * 1_000L
        assertTrue(monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 68)))), prefs).events.isEmpty())
        clockMs += 41 * 60 * 1_000L
        val owed = monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, humidity = 68)))), prefs)
        assertEquals(listOf(AlertKind.AMS_HUMIDITY), owed.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
    }

    @Test
    fun dryingEndFiresOnlyOnNaturalCountdownAndIgnoresEarlyStopOrActiveZero() {
        val monitor = newMonitor()
        val prefs = allAlertsPrefs(alarmOnDryingEnd = true)

        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 20, dryStatus = 2)))), prefs)

        // Transient 0 while still Drying (dryStatus = 2) is ignored.
        assertTrue(monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 0, dryStatus = 2)))), prefs).events.isEmpty())

        // Early stop (20 -> 0 with dryStatus = 0) does not ring.
        assertTrue(monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 0, dryStatus = 0)))), prefs).events.isEmpty())

        // Cooling with dryTime = 0 seeds 1 min, then dryStatus = 0 fires alarm + silent alert.
        assertTrue(monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 0, dryStatus = 3)))), prefs).events.isEmpty())
        val done = monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 0, dryStatus = 0)))), prefs)
        assertEquals(listOf(AlarmKind.DRYING_FINISHED), done.events.filterIsInstance<MonitorEvent.AlarmTrigger>().map { it.kind })
        assertEquals(listOf(AlertKind.DRYING_FINISHED), done.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(done.events.filterIsInstance<MonitorEvent.Alert>().single().silent)

        // Direct 3 -> 0 countdown with notifications disabled still fires alarm (alarms are independent of prefs.enabled).
        val alarmOnly = prefs.copy(enabled = false)
        monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 3, dryStatus = 2)))), alarmOnly)
        val done2 = monitor.update(mapOf(1 to printer(ams = listOf(AmsUnit(id = 0, dryTime = 0, dryStatus = 0)))), alarmOnly)
        assertEquals(1, done2.events.filterIsInstance<MonitorEvent.AlarmTrigger>().size)
        assertTrue(done2.events.filterIsInstance<MonitorEvent.Alert>().isEmpty())
    }

    @Test
    fun ongoingSummaryPicksEarliestPrinterHandlesPreparingPausedAndMulti() {
        val monitor = newMonitor(is24Hour = true)
        val prefs = NotificationPrefs()

        // Single preparing printer -> indeterminate (progress == null).
        val prep = monitor.update(
            mapOf(1 to printer(id = 1, name = "A1", state = "PREPARE", currentPrint = "Cube.3mf", progress = 0.0, remainingTime = 0)),
            prefs,
        )
        assertEquals("Cube.3mf", prep.ongoing?.title)
        assertEquals("0%", prep.ongoing?.body)
        assertNull(prep.ongoing?.progress)
        assertNull(prep.ongoing?.etaMs)
        assertFalse(prep.ongoing?.etaSoon == true)

        // Two printers: id=2 finishes in 10 min (paused), id=1 in 45 min -> id=2 leads.
        val multi = monitor.update(
            mapOf(
                1 to printer(id = 1, name = "A1", state = "RUNNING", currentPrint = "Cube.3mf", progress = 25.0, remainingTime = 45),
                2 to printer(id = 2, name = "P1S", state = "PAUSED", currentPrint = "Clip.3mf", progress = 80.0, remainingTime = 10),
            ),
            prefs,
        )
        val summary = requireNotNull(multi.ongoing)
        assertEquals(2, summary.leadPrinterId)
        assertEquals(2, summary.activeCount)
        assertEquals(80, summary.progress)
        assertEquals(clockMs + 10 * 60_000L, summary.etaMs)
        assertTrue(summary.paused)
        assertEquals("2 printing", summary.title)
        assertEquals("Next available: P1S (80% · ETA 10:10)", summary.body)

        // Unchanged lead/count/progress/eta/paused -> ongoingChanged is false.
        val same = monitor.update(
            mapOf(
                1 to printer(id = 1, name = "A1", state = "RUNNING", currentPrint = "Cube.3mf", progress = 26.0, remainingTime = 45),
                2 to printer(id = 2, name = "P1S", state = "PAUSED", currentPrint = "Clip.3mf", progress = 80.0, remainingTime = 10),
            ),
            prefs,
        )
        assertFalse(same.ongoingChanged)

        // Remaining time 0 while not preparing -> "soon".
        val soon = monitor.update(
            mapOf(2 to printer(id = 2, name = "P1S", state = "RUNNING", currentPrint = "Clip.3mf", progress = 99.0, remainingTime = 0)),
            prefs,
        )
        assertTrue(soon.ongoing?.etaSoon == true)
        assertEquals("99% · ETA soon", soon.ongoing?.body)
    }

    @Test
    fun restoredPrintingSnapshotEmitsMissedFinishWithoutAlarm() {
        val prefs = allAlertsPrefs(alarmOnFinished = true, alarmOnFailed = true)
        val savedAt = clockMs
        val first = newMonitor()
        val running = first.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "pixelsnap")),
            prefs,
        )
        assertTrue(running.persistedStateChanged)
        val snapshot = first.snapshotPrintStates()
        assertEquals(true, snapshot[2]?.printing)
        assertEquals("pixelsnap", snapshot[2]?.job)

        // Simulate app update restart 90 minutes later after the print finished while dead.
        clockMs = savedAt + 90 * 60_000L
        val restarted = newMonitor()
        restarted.loadPersistedStates(snapshot)
        val step = restarted.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "pixelsnap")),
            prefs,
        )
        assertTrue(step.persistedStateChanged)
        val alerts = step.events.filterIsInstance<MonitorEvent.Alert>()
        assertEquals(listOf(AlertKind.PRINT_FINISHED), alerts.map { it.kind })
        assertTrue(alerts.single().restored)
        assertTrue(step.events.filterIsInstance<MonitorEvent.AlarmTrigger>().isEmpty())

        // A second restart using the post-finish snapshot must not duplicate the alert.
        val afterFinishSnapshot = restarted.snapshotPrintStates()
        assertEquals(false, afterFinishSnapshot[2]?.printing)
        val third = newMonitor()
        third.loadPersistedStates(afterFinishSnapshot)
        val dup = third.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "pixelsnap")),
            prefs,
        )
        assertTrue(dup.events.isEmpty())
    }

    @Test
    fun restoredSnapshotDefersWhileOfflineAndIgnoresStaleOrDifferentJob() {
        val prefs = allAlertsPrefs()
        val savedAt = clockMs
        val snap = mapOf(2 to PrinterPrintSnapshot(printing = true, state = "RUNNING", job = "pixelsnap", updatedAtMs = savedAt))

        // Offline initial frame defers; subsequent connected FINISH emits.
        clockMs = savedAt + 5 * 60_000L
        val m1 = newMonitor()
        m1.loadPersistedStates(snap)
        val offline = m1.update(
            mapOf(2 to printer(id = 2, name = "H3C", connected = false, connectedReported = false, state = null)),
            prefs,
        )
        assertTrue(offline.events.isEmpty())
        val online = m1.update(
            mapOf(2 to printer(id = 2, name = "H3C", connected = true, state = "FAILED", currentPrint = "pixelsnap")),
            prefs,
        )
        assertEquals(listOf(AlertKind.PRINT_FAILED), online.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })

        // Different job name is silent.
        val m2 = newMonitor()
        m2.loadPersistedStates(snap)
        val diffJob = m2.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "other_job")),
            prefs,
        )
        assertTrue(diffJob.events.isEmpty())

        // Stale snapshot (> 24h) is silent.
        clockMs = savedAt + PrintMonitor.RESTORE_MAX_AGE_MS + 1_000L
        val m3 = newMonitor()
        m3.loadPersistedStates(snap)
        val stale = m3.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "pixelsnap")),
            prefs,
        )
        assertTrue(stale.events.isEmpty())
    }

    @Test
    fun printCompletedEventFiresOnceAndDeduplicatesWithPrinterStatus() {
        val prefs = allAlertsPrefs()
        val monitor = newMonitor()
        monitor.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "pixelsnap", progress = 80.0)),
            prefs,
        )

        // print_complete arriving before printer_status fires and clears ongoing summary.
        val fromEvent = monitor.onPrintCompleted(
            printerId = 2,
            printerName = "H3C",
            status = "completed",
            printName = "pixelsnap",
            prefs = prefs,
        )
        assertEquals(listOf(AlertKind.PRINT_FINISHED), fromEvent.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(fromEvent.ongoingChanged)
        assertNull(fromEvent.ongoing)

        // Subsequent printer_status FINISH must not double-post.
        val fromStatus = monitor.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "pixelsnap")),
            prefs,
        )
        assertTrue(fromStatus.events.isEmpty())

        // Reverse order: printer_status FINISH first, then print_complete.
        monitor.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "clip")),
            prefs,
        )
        val statusFirst = monitor.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "clip")),
            prefs,
        )
        assertEquals(listOf(AlertKind.PRINT_FINISHED), statusFirst.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        val eventSecond = monitor.onPrintCompleted(2, "H3C", "completed", "clip", prefs)
        assertTrue(eventSecond.events.isEmpty())
    }

    @Test
    fun maintenanceDueDeduplicatesAndRearmsAfterCompletion() {
        val prefs = NotificationPrefs(enabled = true, onMaintenanceDue = true)
        val dueItem = MaintenanceItem(
            id = 7,
            printerId = 2,
            printerName = "H3C",
            maintenanceTypeId = 1,
            maintenanceTypeName = "Clean Extruder",
            enabled = true,
            isDue = true,
        )
        val overviewDue = listOf(
            MaintenanceOverview(printerId = 2, printerName = "H3C", maintenanceItems = listOf(dueItem), dueCount = 1),
        )

        val first = PrintMonitor.evaluateMaintenanceDue(overviewDue, emptySet(), prefs)
        assertEquals(1, first.alerts.size)
        assertEquals(AlertKind.MAINTENANCE_DUE, first.alerts.single().kind)
        assertEquals(setOf(7), first.nextNotifiedIds)
        assertTrue(first.changed)

        val second = PrintMonitor.evaluateMaintenanceDue(overviewDue, first.nextNotifiedIds, prefs)
        assertTrue(second.alerts.isEmpty())
        assertFalse(second.changed)

        // Completed item clears from dedup set.
        val overviewOk = listOf(
            MaintenanceOverview(
                printerId = 2,
                printerName = "H3C",
                maintenanceItems = listOf(dueItem.copy(isDue = false)),
                dueCount = 0,
            ),
        )
        val cleared = PrintMonitor.evaluateMaintenanceDue(overviewOk, second.nextNotifiedIds, prefs)
        assertTrue(cleared.alerts.isEmpty())
        assertTrue(cleared.nextNotifiedIds.isEmpty())
        assertTrue(cleared.changed)

        // Reminder on print end summarizes due items.
        val reminder = PrintMonitor.buildMaintenanceReminder(overviewDue.single(), prefs)
        assertNotNull(reminder)
        assertEquals("Maintenance reminder", reminder?.title)
        assertNull(PrintMonitor.buildMaintenanceReminder(overviewOk.single(), prefs))
    }

    @Test
    fun outcomeRequestHonorsPrefToggle() {
        val monitor = newMonitor()
        val off = monitor.onOutcomeRequest(2, 42, "H3C", "Benchy", NotificationPrefs(enabled = true, onOutcomeRequest = false))
        assertNull(off)

        val on = monitor.onOutcomeRequest(2, 42, "H3C", "Benchy", NotificationPrefs(enabled = true, onOutcomeRequest = true))
        assertNotNull(on)
        assertEquals(AlertKind.OUTCOME_REQUEST, on?.kind)
        assertEquals(PrintMonitor.BAND_OUTCOME_REQUEST + 42, on?.notificationId)
    }

    @Test
    fun offlinePlaceholderPreservesSnapshotAcrossDoubleRestartAndLongPrintRefreshes() {
        val prefs = allAlertsPrefs()
        val start = clockMs
        val live = newMonitor()
        live.update(mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "long_print")), prefs)

        // Long-running print refreshes updatedAtMs once ACTIVE_SNAPSHOT_REFRESH_MS elapses.
        clockMs = start + PrintMonitor.RESTORE_MAX_AGE_MS - 60_000L
        val refreshed = live.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "long_print", progress = 92.0)),
            prefs,
        )
        assertTrue(refreshed.persistedStateChanged)
        val afterLongRun = live.snapshotPrintStates()

        // Going offline with null state must not overwrite the usable RUNNING snapshot.
        clockMs += 2 * 60_000L
        val wentOffline = live.update(
            mapOf(2 to printer(id = 2, name = "H3C", connected = false, connectedReported = false, state = null)),
            prefs,
        )
        assertFalse(wentOffline.persistedStateChanged)
        assertEquals(true, live.snapshotPrintStates()[2]?.printing)

        // Restart #1 receives only offline placeholder; re-exported snapshot still retains RUNNING.
        val restart1 = newMonitor()
        restart1.loadPersistedStates(afterLongRun)
        val r1Offline = restart1.update(
            mapOf(2 to printer(id = 2, name = "H3C", connected = false, connectedReported = false, state = null)),
            prefs,
        )
        assertFalse(r1Offline.persistedStateChanged)
        val reExported = restart1.snapshotPrintStates()
        assertEquals(true, reExported[2]?.printing)

        // Partial null-state frame (connectedReported=null) also preserves the RUNNING snapshot.
        val rPartial = newMonitor()
        rPartial.loadPersistedStates(afterLongRun)
        val partialStep = rPartial.update(
            mapOf(2 to printer(id = 2, name = "H3C", connected = false, connectedReported = null, state = null)),
            prefs,
        )
        assertFalse(partialStep.persistedStateChanged)
        assertEquals(true, rPartial.snapshotPrintStates()[2]?.printing)

        // Restart #2 past 24h from original start (but < 24h from last active refresh) still alerts.
        clockMs = start + PrintMonitor.RESTORE_MAX_AGE_MS + 10 * 60_000L
        val restart2 = newMonitor()
        restart2.loadPersistedStates(reExported)
        val r2Finish = restart2.update(
            mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "long_print")),
            prefs,
        )
        assertEquals(listOf(AlertKind.PRINT_FINISHED), r2Finish.events.filterIsInstance<MonitorEvent.Alert>().map { it.kind })
        assertTrue(r2Finish.endedPrinterIds.isEmpty())
    }

    @Test
    fun staleRunningAfterPrintCompleteDoesNotReAlertOrFlickerAndEndedPrinterIdsTracksSilentEnds() {
        val prefs = allAlertsPrefs()
        val monitor = newMonitor()
        monitor.update(
            mapOf(
                1 to printer(id = 1, name = "K2 Plus", state = "IDLE"),
                2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "pixelsnap", progress = 99.0),
            ),
            prefs,
        )
        // Completion payload falling back to raw filename still matches stale cached subtask name.
        val completed = monitor.onPrintCompleted(2, "H3C", "completed", "/data/Metadata/plate_1.gcode", prefs)
        assertEquals(setOf(2), completed.endedPrinterIds)
        assertNull(completed.ongoing)

        // Sibling printer updates with a stale cached RUNNING frame for printer 2 within grace.
        clockMs += 2_000L
        val staleFleet = monitor.update(
            mapOf(
                1 to printer(id = 1, name = "K2 Plus", state = "IDLE", temperatures = mapOf("bed" to 28.0)),
                2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "pixelsnap", progress = 99.0),
            ),
            prefs,
        )
        assertTrue(staleFleet.events.isEmpty())
        assertNull(staleFleet.ongoing)

        // Actual FINISH arrives afterward without duplicating PRINT_FINISHED or endedPrinterIds.
        clockMs += 1_000L
        val finish = monitor.update(
            mapOf(
                1 to printer(id = 1, name = "K2 Plus", state = "IDLE"),
                2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "pixelsnap"),
            ),
            prefs,
        )
        assertTrue(finish.events.isEmpty())
        assertTrue(finish.endedPrinterIds.isEmpty())

        // With onFinished=false, endedPrinterIds still reports live completion for maintenance reminders.
        val quietPrefs = NotificationPrefs(enabled = true, onFinished = false, onMaintenanceDue = true)
        monitor.update(mapOf(2 to printer(id = 2, name = "H3C", state = "RUNNING", currentPrint = "clip")), quietPrefs)
        val quietEnd = monitor.update(mapOf(2 to printer(id = 2, name = "H3C", state = "FINISH", currentPrint = "clip")), quietPrefs)
        assertTrue(quietEnd.events.isEmpty())
        assertEquals(setOf(2), quietEnd.endedPrinterIds)
    }

    @Test
    fun maintenanceIgnoresDisabledDueItems() {
        val disabled = MaintenanceItem(
            id = 9,
            printerId = 2,
            printerName = "H3C",
            maintenanceTypeId = 1,
            maintenanceTypeName = "Disabled Task",
            enabled = false,
            isDue = true,
        )
        val overview = MaintenanceOverview(printerId = 2, printerName = "H3C", maintenanceItems = listOf(disabled), dueCount = 1)
        val prefs = NotificationPrefs(enabled = true, onMaintenanceDue = true)
        val res = PrintMonitor.evaluateMaintenanceDue(listOf(overview), emptySet(), prefs)
        assertTrue(res.alerts.isEmpty())
        assertNull(PrintMonitor.buildMaintenanceReminder(overview, prefs))
    }

    private fun hmsError(
        attr: Long = 0x0500_0500L,
        level: Int,
        message: String? = "Fault",
        actions: List<String> = emptyList(),
    ): HmsError = HmsError(
        attr = attr,
        code = ((level shl 16) or 0x0007).toString(16).padStart(8, '0'),
        message = message,
        actions = actions,
    )

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        GregorianCalendar(utc, Locale.US).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
