package tech.printbuddy.mobile.phone.data

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.LocationHaSensorReading
import tech.printbuddy.mobile.phone.data.model.NotificationProvider
import tech.printbuddy.mobile.phone.data.model.PlateCheckResult
import tech.printbuddy.mobile.phone.data.model.PlateDetectionStatus
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorReading
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.model.UserNotificationPreferences
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.repo.ServerIntegrationsRepository
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.extras.buildMaintenanceSearchQuery
import tech.printbuddy.mobile.phone.ui.printers.HaSelectWriteTracker
import tech.printbuddy.mobile.phone.ui.printers.isIntegrationUnsupported
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class ServerIntegrationsTest {

    @Test
    fun models_enforceFailClosedReachableRedactionAndPermissions() {
        // Missing reachable fails closed.
        val missingReachable = PrinterHaSensorReading.fromMap(
            mapOf("id" to 1, "entity_id" to "sensor.temp", "name" to "Chamber", "state" to "42", "unit" to "°C"),
        )!!
        assertFalse(missingReachable.reachable)
        assertEquals("Unavailable", missingReachable.displayValue)

        val okSensor = PrinterHaSensorReading.fromMap(
            mapOf(
                "id" to 2,
                "entity_id" to "sensor.temp",
                "name" to "Chamber",
                "state" to "42",
                "unit" to "°C",
                "reachable" to true,
                "alerting" to true,
                "block_print" to true,
            ),
        )!!
        assertTrue(okSensor.reachable)
        assertTrue(okSensor.alerting)
        assertTrue(okSensor.blockPrint)
        assertEquals("42 °C", okSensor.displayValue)

        // NotificationProvider redacts secret config in toString().
        val provider = NotificationProvider.fromMap(
            mapOf(
                "id" to 7,
                "name" to "My Pushover",
                "provider_type" to "pushover",
                "enabled" to true,
                "config" to mapOf("api_token" to "super-secret-token", "user_key" to "super-secret-user"),
                "on_print_complete" to true,
                "on_print_failed" to false,
            ),
        )!!
        assertFalse("super-secret-token" in provider.toString())
        assertFalse("super-secret-user" in provider.toString())
        assertEquals(1, provider.enabledEventCount())
        assertFalse(provider.isAppDevice)

        val appDev = NotificationProvider.fromMap(
            mapOf("id" to 8, "name" to "Pixel", "provider_type" to "printbuddy_app"),
        )!!
        assertTrue(appDev.isAppDevice)
        assertEquals("Printbuddy App", NotificationProvider.displayType(appDev.providerType))

        val prefs = UserNotificationPreferences(
            notifyPrintStart = true,
            notifyPrintComplete = true,
            notifyPrintFailed = false,
            notifyPrintStopped = true,
        )
        val roundTripped = UserNotificationPreferences.fromMap(
            mapOf(
                "notify_print_start" to prefs.toJson().getBoolean("notify_print_start"),
                "notify_print_complete" to prefs.toJson().getBoolean("notify_print_complete"),
                "notify_print_failed" to prefs.toJson().getBoolean("notify_print_failed"),
                "notify_print_stopped" to prefs.toJson().getBoolean("notify_print_stopped"),
            ),
        )
        assertEquals(prefs, roundTripped)

        // Printer parses location & plate_detection_enabled.
        val printer = Printer.fromMap(
            mapOf("id" to 3, "name" to "X1C", "location" to "Office", "plate_detection_enabled" to true),
        )!!
        assertEquals("Office", printer.location)
        assertEquals(true, printer.plateDetectionEnabled)

        // API-key denylist matches Printbuddy backend.
        assertFalse(Permissions.isDeniedForApiKey(Permissions.FIRMWARE_READ))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.FIRMWARE_UPDATE))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.NOTIFICATIONS_READ))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.NOTIFICATIONS_CREATE))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.NOTIFICATIONS_UPDATE))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.NOTIFICATIONS_DELETE))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.ARCHIVES_PURGE))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.LIBRARY_PURGE))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.MAINTENANCE_CREATE))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.MAINTENANCE_UPDATE))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.MAINTENANCE_DELETE))
    }

    @Test
    fun repository_roundTripsBulkHaFirmwarePlateAndNotifications() = runTest {
        val lastQuery = AtomicReference<String?>()
        val lastBody = AtomicReference<String?>()
        val lastMethod = AtomicReference<String?>()
        val return404 = AtomicBoolean(false)

        LoopbackServer { req ->
            lastMethod.set(req.method)
            lastQuery.set(req.query)
            lastBody.set(req.body.toString(Charsets.UTF_8))
            if (return404.get()) return@LoopbackServer Resp(404, """{"detail":"Not found"}""".toByteArray())
            when {
                req.path == "/api/v1/bulk/ha-sensor-readings" -> Resp(
                    200,
                    """{"1":[{"id":10,"entity_id":"sensor.hum","name":"Humidity","kind":"numeric","unit":"%","state":"22","reachable":true,"alerting":false,"block_print":false}]}""".toByteArray(),
                )
                req.path == "/api/v1/bulk/ha-select-states" -> Resp(
                    200,
                    """{"1":[{"id":5,"entity_id":"select.cam","name":"Lens","state":"Birdseye","options":["Main","Birdseye"],"reachable":true,"show_on_printer_card":true,"show_in_camera_view":true}]}""".toByteArray(),
                )
                req.path == "/api/v1/bulk/firmware-updates" -> Resp(
                    200,
                    """[{"printer_id":1,"printer_name":"X1C","model":"X1C","current_version":"01.07.00","latest_version":"01.08.00","update_available":true,"release_notes":"Fixes","available_versions":[{"version":"01.08.00","file_available":true}]}]""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/plate-detection/status" -> Resp(
                    200,
                    """{"available":true,"calibrated":true,"chamber_light":false,"reference_count":2,"max_references":5}""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/check-plate" -> Resp(
                    200,
                    """{"is_empty":true,"confidence":0.95,"difference_percent":1.2,"light_warning":true,"message":"Plate looks clear"}""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/plate-detection/calibrate" -> Resp(
                    200,
                    """{"success":true,"message":"Saved","index":2}""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/plate-detection/references" -> Resp(
                    200,
                    """{"references":[{"index":0,"label":"Textured PEI","timestamp":"2026-12-16T00:00:00Z"}],"max_references":5}""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/plate-detection/references/0" -> Resp(
                    200,
                    """{"success":true}""".toByteArray(),
                )
                req.path == "/api/v1/printers/camera/stream-token" -> Resp(
                    200,
                    """{"token":"cam-tok-123"}""".toByteArray(),
                )
                req.path == "/api/v1/printers/1/camera/plate-detection/references/0/thumbnail" -> {
                    assertEquals("token=cam-tok-123", req.query)
                    Resp(200, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()), "image/jpeg")
                }
                req.path == "/api/v1/user-notifications/preferences" -> Resp(
                    200,
                    """{"notify_print_start":true,"notify_print_complete":true,"notify_print_failed":true,"notify_print_stopped":false}""".toByteArray(),
                )
                req.path == "/api/v1/notifications/" -> Resp(
                    200,
                    """[{"id":1,"name":"Discord","provider_type":"discord","enabled":true,"config":{},"on_print_complete":true}]""".toByteArray(),
                )
                req.path == "/api/v1/notifications/1/test" -> Resp(
                    200,
                    """{"success":true,"message":"Sent"}""".toByteArray(),
                )
                req.path == "/api/v1/notifications/logs" && req.method == "GET" -> Resp(
                    200,
                    """[{"id":11,"provider_id":1,"provider_name":"Discord","event_type":"print_complete","title":"Done","message":"Benchy finished","success":true}]""".toByteArray(),
                )
                req.path == "/api/v1/notifications/logs" && req.method == "DELETE" -> Resp(
                    200,
                    """{"deleted":1}""".toByteArray(),
                )
                req.path == "/api/v1/ha-selects/" && req.method == "POST" -> Resp(
                    201,
                    """{"id":9,"printer_id":1,"name":"Lens","entity_id":"select.cam","show_on_printer_card":true,"show_in_camera_view":true,"sort_order":0}""".toByteArray(),
                )
                else -> Resp(404, """{"detail":"Missing"}""".toByteArray())
            }
        }.use { server ->
            PrintbuddyApiClient.forProbe(baseUrl = server.baseUrl, jwt = "jwt-1").use { api ->
                val repo = ServerIntegrationsRepository(api)

                val sensors = repo.getBulkHaSensorReadings(listOf(1))
                assertEquals("22 %", sensors[1]!!.single().displayValue)
                assertEquals("ids=1", lastQuery.get())

                val selects = repo.getBulkHaSelectStates(listOf(1), surface = "card")
                assertEquals(listOf("Main", "Birdseye"), selects[1]!!.single().options)
                assertEquals("Birdseye", selects[1]!!.single().activeOption)

                val fw: Map<Int, FirmwareUpdateInfo> = repo.getBulkFirmwareUpdates(listOf(1))
                assertTrue(fw[1]!!.updateAvailable)
                assertEquals("01.08.00", fw[1]!!.latestVersion)

                val pStatus: PlateDetectionStatus = repo.getPlateDetectionStatus(1)!!
                assertTrue(pStatus.available && pStatus.calibrated)
                assertFalse(pStatus.chamberLight)

                val check: PlateCheckResult = repo.checkPlate(1)
                assertTrue(check.isEmpty && check.lightWarning)

                val cal = repo.calibratePlate(1, label = "Smooth")
                assertTrue(cal.success)
                assertEquals(2, cal.index)

                val (refs, maxRefs) = repo.listPlateReferences(1)
                assertEquals(5, maxRefs)
                assertEquals("Textured PEI", refs.single().label)

                repo.updatePlateReferenceLabel(1, 0, "PEI")
                assertEquals("PUT", lastMethod.get())

                val thumb = repo.fetchPlateReferenceThumbnail(1, 0)
                assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()), thumb)

                val prefs = repo.getUserNotificationPreferences()!!
                assertTrue(prefs.notifyPrintStart && !prefs.notifyPrintStopped)

                val providers = repo.listNotificationProviders()
                assertEquals(1, providers.size)
                assertTrue(repo.testNotificationProvider(1).success)
                assertEquals(1, repo.listNotificationLogs(limit = 20).size)
                repo.clearNotificationLogs(olderThanDays = 30)
                assertEquals("older_than_days=30", lastQuery.get())

                val createdSel = repo.createHaSelect(
                    JSONObject()
                        .put("printer_id", 1)
                        .put("name", "Lens")
                        .put("entity_id", "select.cam"),
                )
                assertEquals(9, createdSel.id)
                assertNotNull(lastBody.get())

                // Optional routes return null cleanly on 404.
                return404.set(true)
                assertNull(repo.getPrinterFirmwareUpdate(1))
                assertNull(repo.getPlateDetectionStatus(1))
                assertNull(repo.getUserNotificationPreferences())
            }
        }
    }

    @Test
    fun maintenanceSearchQuery_stripsDuplicateModelAndQualifiesBrand() {
        assertEquals(
            "how to Clean Extruder Wheel Bambu Lab H3C",
            buildMaintenanceSearchQuery("Clean Extruder Wheel (H3C)", "H3C", PrinterProvider.BAMBU),
        )
        assertEquals(
            "how to AMS 3H Check Desiccant Bambu Lab H3C",
            buildMaintenanceSearchQuery("AMS 3H: Check Desiccant", "H3C", PrinterProvider.BAMBU),
        )
        assertEquals(
            "how to Clean Build Plate Creality K2 Plus",
            buildMaintenanceSearchQuery("Clean Build Plate", "Creality K2 Plus", PrinterProvider.FLUIDD),
        )
        assertEquals(
            "How to lubricate rails Prusa MK4",
            buildMaintenanceSearchQuery("How to lubricate rails", "MK4", PrinterProvider.PRUSALINK),
        )
        assertEquals(
            "how to Clean Nozzle",
            buildMaintenanceSearchQuery("Clean Nozzle", null, null),
        )
    }

    @Test
    fun haSensorDisplayValue_fallsBackToFiniteValueWhenStateBlank() {
        val printerWhole = PrinterHaSensorReading.fromMap(
            mapOf("id" to 1, "entity_id" to "sensor.t", "name" to "T", "reachable" to true, "value" to 42.0, "unit" to "°C"),
        )!!
        assertEquals("42 °C", printerWhole.displayValue)

        val locationFrac = LocationHaSensorReading.fromMap(
            mapOf("id" to 2, "entity_id" to "sensor.h", "name" to "H", "reachable" to true, "state" to " ", "value" to 42.5, "unit" to "%"),
        )!!
        assertEquals("42.5 %", locationFrac.displayValue)

        val empty = PrinterHaSensorReading.fromMap(
            mapOf("id" to 3, "entity_id" to "sensor.x", "name" to "X", "reachable" to true),
        )!!
        assertEquals("—", empty.displayValue)
    }

    @Test
    fun haSelectWriteTracker_andUnsupportedErrorClassification() {
        assertFalse(ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "bad json").isIntegrationUnsupported())
        assertTrue(ApiException(ApiErrorCode.NOT_FOUND, statusCode = 404).isIntegrationUnsupported())
        assertTrue(ApiException(ApiErrorCode.ROUTE_ABSENT, statusCode = 405).isIntegrationUnsupported())
        assertTrue(ApiException(ApiErrorCode.BAD_RESPONSE, statusCode = 501).isIntegrationUnsupported())

        val tracker = HaSelectWriteTracker()
        val beforePoll = tracker.currentEpoch()
        assertEquals(emptySet<Int>(), tracker.staleIdsSince(beforePoll))
        tracker.recordWrite(7)
        val afterWrite = tracker.currentEpoch()
        assertEquals(setOf(7), tracker.staleIdsSince(beforePoll))
        assertEquals(emptySet<Int>(), tracker.staleIdsSince(afterWrite))
    }

    @Test
    fun plateDetectionStatus_rethrowsTransient503() = runTest {
        LoopbackServer {
            Resp(503, """{"detail":"camera starting"}""".toByteArray())
        }.use { server ->
            PrintbuddyApiClient.forProbe(baseUrl = server.baseUrl, jwt = "jwt-1").use { api ->
                val repo = ServerIntegrationsRepository(api)
                val caught = try {
                    repo.getPlateDetectionStatus(1)
                    null
                } catch (e: ApiException) {
                    e
                }
                assertNotNull(caught)
                assertEquals(503, caught!!.statusCode)
            }
        }
    }

    private data class Req(val method: String, val path: String, val query: String?, val body: ByteArray)
    private class Resp(val status: Int, val body: ByteArray, val contentType: String = "application/json; charset=utf-8")

    private class LoopbackServer(private val handler: (Req) -> Resp) : Closeable {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val baseUrl: String = "http://127.0.0.1:${socket.localPort}"
        private val worker = thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                try { handle(client) } catch (_: Exception) {} finally { runCatching { client.close() } }
            }
        }

        private fun handle(client: Socket) {
            val input = client.getInputStream()
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(' ')
            val method = parts.getOrElse(0) { "GET" }
            val target = parts.getOrElse(1) { "/" }
            val qIdx = target.indexOf('?')
            val path = if (qIdx >= 0) target.substring(0, qIdx) else target
            val query = if (qIdx >= 0) target.substring(qIdx + 1) else null
            var contentLength = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0 && line.substring(0, colon).trim().equals("content-length", ignoreCase = true)) {
                    contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: 0
                }
            }
            val body = ByteArray(contentLength)
            var off = 0
            while (off < contentLength) {
                val n = input.read(body, off, contentLength - off)
                if (n < 0) break
                off += n
            }
            val resp = handler(Req(method, path, query, body))
            val head = "HTTP/1.1 ${resp.status} OK\r\n" +
                "Content-Type: ${resp.contentType}\r\n" +
                "Content-Length: ${resp.body.size}\r\n" +
                "Connection: close\r\n\r\n"
            val out = client.getOutputStream()
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(resp.body)
            out.flush()
        }

        private fun readLine(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            var prev = -1
            var any = false
            while (true) {
                val b = input.read()
                if (b < 0) return if (any) out.toString("ISO-8859-1") else null
                any = true
                if (b == '\n'.code) {
                    val arr = out.toByteArray()
                    val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                    return String(arr, 0, len, Charsets.ISO_8859_1)
                }
                out.write(b)
                prev = b
            }
        }

        override fun close() {
            runCatching { socket.close() }
            worker.join(500)
        }
    }
}
