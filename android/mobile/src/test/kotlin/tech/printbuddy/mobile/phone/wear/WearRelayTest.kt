package tech.printbuddy.mobile.phone.wear

import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.data.store.WatchConfig
import tech.printbuddy.mobile.phone.data.store.WatchConfigCodec
import tech.printbuddy.mobile.phone.data.store.WatchThemeConfig
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class WearRelayTest {

    private data class RecordedRequest(
        val method: String,
        val rawPath: String,
        val rawQuery: String?,
        val headers: Map<String, String>,
        val body: String,
    )

    private data class StubResponse(
        val status: Int = 200,
        val body: String = "{}",
    )

    /**
     * Minimal `java.net.ServerSocket` loopback HTTP/1.1 server so unit tests
     * compile cleanly against AGP's `android.jar` without `jdk.httpserver`.
     */
    private class LocalStubServer(
        private val handler: (RecordedRequest) -> StubResponse,
    ) : Closeable {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        private val closed = AtomicBoolean(false)
        private val activeSockets = CopyOnWriteArrayList<Socket>()
        private val executor: ExecutorService = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "wear-relay-test-http").apply { isDaemon = true }
        }
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

        init {
            executor.execute {
                while (!closed.get()) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (_: IOException) {
                        break
                    }
                    try {
                        executor.execute { handleSocket(socket) }
                    } catch (_: RejectedExecutionException) {
                        runCatching { socket.close() }
                    }
                }
            }
        }

        val baseUrl: String get() = "http://127.0.0.1:${serverSocket.localPort}"

        private fun handleSocket(socket: Socket) {
            activeSockets.add(socket)
            try {
                socket.soTimeout = 5_000
                socket.use { conn ->
                    val input = BufferedInputStream(conn.getInputStream())
                    val requestLine = readAsciiLine(input) ?: return
                    val parts = requestLine.split(' ')
                    if (parts.size < 2) return
                    val method = parts[0]
                    val target = parts[1]
                    val qIndex = target.indexOf('?')
                    val rawPath = if (qIndex >= 0) target.substring(0, qIndex) else target
                    val rawQuery = if (qIndex >= 0) target.substring(qIndex + 1) else null

                    val headers = LinkedHashMap<String, String>()
                    while (true) {
                        val line = readAsciiLine(input) ?: return
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val name = line.substring(0, colon).trim().lowercase(Locale.US)
                            val value = line.substring(colon + 1).trim()
                            val prev = headers[name]
                            headers[name] = if (prev == null) value else "$prev, $value"
                        }
                    }

                    val isChunked = headers["transfer-encoding"]
                        ?.lowercase(Locale.US)
                        ?.contains("chunked") == true
                    val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                    val bodyBytes = when {
                        isChunked -> readChunked(input)
                        contentLength > 0 -> readExact(input, contentLength)
                        else -> ByteArray(0)
                    }
                    val req = RecordedRequest(
                        method = method,
                        rawPath = rawPath,
                        rawQuery = rawQuery,
                        headers = headers,
                        body = String(bodyBytes, Charsets.UTF_8),
                    )
                    requests.add(req)

                    val resp = try {
                        handler(req)
                    } catch (e: Exception) {
                        StubResponse(
                            500,
                            JSONObject().put("detail", e.message ?: "stub error").toString(),
                        )
                    }
                    val respBytes = if (resp.status == 204 || resp.status == 304) {
                        ByteArray(0)
                    } else {
                        resp.body.toByteArray(Charsets.UTF_8)
                    }
                    val head = buildString {
                        append("HTTP/1.1 ").append(resp.status).append(' ')
                            .append(reasonPhrase(resp.status)).append("\r\n")
                        append("Content-Type: application/json; charset=utf-8\r\n")
                        if (resp.status != 204 && resp.status != 304) {
                            append("Content-Length: ").append(respBytes.size).append("\r\n")
                        }
                        append("Connection: close\r\n\r\n")
                    }
                    val output = conn.getOutputStream()
                    output.write(head.toByteArray(Charsets.ISO_8859_1))
                    if (respBytes.isNotEmpty()) {
                        output.write(respBytes)
                    }
                    output.flush()
                }
            } catch (_: IOException) {
                // Ignore client disconnect or shutdown interruption.
            } finally {
                activeSockets.remove(socket)
            }
        }

        private fun readAsciiLine(input: InputStream): String? {
            val buf = ByteArrayOutputStream(64)
            var sawAny = false
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (sawAny) String(buf.toByteArray(), Charsets.ISO_8859_1) else null
                }
                sawAny = true
                if (b == '\n'.code) break
                buf.write(b)
            }
            val bytes = buf.toByteArray()
            val len = if (bytes.isNotEmpty() && bytes[bytes.size - 1] == '\r'.code.toByte()) {
                bytes.size - 1
            } else {
                bytes.size
            }
            return String(bytes, 0, len, Charsets.ISO_8859_1)
        }

        private fun readExact(input: InputStream, count: Int): ByteArray {
            if (count <= 0) return ByteArray(0)
            val out = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val n = input.read(out, offset, count - offset)
                if (n < 0) break
                offset += n
            }
            return if (offset == count) out else out.copyOf(offset)
        }

        private fun readChunked(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readAsciiLine(input)?.substringBefore(';')?.trim() ?: break
                val size = sizeLine.toIntOrNull(16) ?: break
                if (size <= 0) {
                    while (!readAsciiLine(input).isNullOrEmpty()) {
                        // Drain optional trailer headers.
                    }
                    break
                }
                out.write(readExact(input, size))
                readAsciiLine(input)
            }
            return out.toByteArray()
        }

        private fun reasonPhrase(status: Int): String = when (status) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            409 -> "Conflict"
            422 -> "Unprocessable Entity"
            429 -> "Too Many Requests"
            500 -> "Internal Server Error"
            else -> "Status"
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { serverSocket.close() }
            for (socket in activeSockets) {
                runCatching { socket.close() }
            }
            activeSockets.clear()
            executor.shutdownNow()
        }
    }

    private fun newApi(
        baseUrl: String,
        authMode: AuthMode = AuthMode.JWT,
        jwt: String? = "test-jwt",
        apiKey: String? = null,
    ): PrintbuddyApiClient = PrintbuddyApiClient.forProbe(
        baseUrl = baseUrl,
        authMode = authMode,
        jwt = if (authMode == AuthMode.JWT) jwt else null,
        apiKey = if (authMode == AuthMode.API_KEY) apiKey else null,
    )

    private fun newGateway(
        api: PrintbuddyApiClient,
        authMode: AuthMode = api.authMode,
        onUserSaved: (CurrentUser?) -> Unit = {},
        maxBytes: Int = WatchQueueGateway.MAX_WATCH_RESPONSE_BYTES,
    ): WatchQueueGateway = WatchQueueGateway(
        api = api,
        authModeProvider = { authMode },
        cachedUserSaver = onUserSaved,
        maxEncodedResponseBytes = maxBytes,
    )

    private fun newDispatcher(
        apiProvider: () -> PrintbuddyApiClient?,
        queueGatewayProvider: () -> WatchQueueGateway? = { null },
        wsStatusesProvider: () -> Map<Int, PrinterStatus> = { emptyMap() },
        onStateMutated: (() -> Unit)? = null,
        onVersionSaved: (String?) -> Unit = {},
        authMode: AuthMode = AuthMode.JWT,
    ): WearRpcDispatcher = WearRpcDispatcher(
        apiProvider = apiProvider,
        queueGatewayProvider = queueGatewayProvider,
        wsStatusesProvider = wsStatusesProvider,
        onStateMutated = onStateMutated,
        serverVersionSaver = onVersionSaved,
        authModeProvider = { authMode },
        cachedUserSaver = {},
    )

    private fun reqMap(
        id: String = "req-1",
        action: WearRpcAction,
        version: Int? = WEAR_RPC_VERSION,
        printerId: Int? = null,
        printError: String? = null,
        hmsAction: String? = null,
        jobId: String? = null,
        plugId: Int? = null,
        args: Map<String, Any?>? = null,
    ): Map<String, Any?> = buildMap {
        if (version != null) put("v", version)
        put("kind", "req")
        put("id", id)
        put("action", action.wireName)
        printerId?.let { put("printerId", it) }
        printError?.let { put("printError", it) }
        hmsAction?.let { put("hmsAction", it) }
        jobId?.let { put("jobId", it) }
        plugId?.let { put("plugId", it) }
        args?.let { put("args", it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun dataOf(reply: Map<String, Any?>): Map<String, Any?> =
        reply["data"] as Map<String, Any?>

    @Test
    fun allFifteenRpcActionsRouteAndSanitizeSecrets() = runTest {
        assertEquals(15, WearRpcAction.entries.size)
        val mutations = AtomicInteger(0)
        val savedVersions = CopyOnWriteArrayList<String?>()
        val versionHits = AtomicInteger(0)

        val server = LocalStubServer { req ->
            when {
                req.method == "GET" && req.rawPath == "/api/v1/printers/" -> StubResponse(
                    body = """
                        [
                          {
                            "id": 1,
                            "name": "X1C",
                            "model": "X1C",
                            "access_code": "secret-lan-code",
                            "auth_token": "secret-provider-tok",
                            "api_url": "http://admin:hunter2@10.0.0.5:7125",
                            "external_camera_enabled": true,
                            "external_camera_url": "rtsp://cam:pw@10.0.0.6/live"
                          },
                          {
                            "id": 2,
                            "name": "P1S",
                            "model": "P1S"
                          }
                        ]
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/printers/2/status" -> StubResponse(
                    body = """
                        {
                          "id": 2,
                          "connected": true,
                          "state": "FINISH",
                          "awaiting_plate_clear": true,
                          "access_code": "never-leak",
                          "ams": [{"id": 0, "tray": [{"id": 0, "tray_type": "PLA", "tray_color": "FF0000FF"}]}]
                        }
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=pending" -> StubResponse(
                    body = """
                        [
                          {"id": 10, "position": 2, "status": "pending", "printer_id": 1},
                          {"id": 11, "position": 1, "status": "pending", "printer_id": null, "target_model": "X1C"},
                          {"id": 12, "position": 3, "status": "completed", "printer_id": 1}
                        ]
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/settings/" -> StubResponse(403, """{"detail":"no settings:read"}""")
                req.method == "GET" && req.rawPath == "/api/v1/settings/ui-preferences" -> StubResponse(
                    body = """{"require_plate_clear": true}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/updates/version" -> {
                    versionHits.incrementAndGet()
                    StubResponse(body = """{"version": "0.2.5.7b1"}""")
                }
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/print/pause" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/print/resume" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/print/stop" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/clear-plate" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/10/start" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/hms/clear" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/hms/execute-action" -> StubResponse()
                req.method == "GET" && req.rawPath == "/api/v1/smart-plugs/" -> StubResponse(
                    body = """
                        [
                          {"id": 1, "printer_id": 1, "plug_type": "mqtt", "enabled": true, "show_on_printer_card": true},
                          {"id": 2, "printer_id": 1, "plug_type": "homeassistant", "controls_printer_power": false, "enabled": true, "show_on_printer_card": true},
                          {"id": 3, "printer_id": 1, "plug_type": "homeassistant", "controls_printer_power": true, "enabled": true, "show_on_printer_card": true, "ha_token": "tok-secret"}
                        ]
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/smart-plugs/3/status" -> StubResponse(
                    body = """{"state": "ON", "reachable": true, "energy": {"power": 95.5}}""",
                )
                req.method == "POST" && req.rawPath == "/api/v1/smart-plugs/3/control" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/10/cancel" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/duplicate" -> StubResponse(
                    body = """{"created_ids": [99], "skipped_count": 0}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=printing" -> StubResponse(body = "[]")
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=skipped" -> StubResponse(body = "[]")
                req.method == "GET" && req.rawPath == "/api/v1/auth/me" -> StubResponse(
                    body = """{"id": 1, "username": "mike", "permissions": ["queue:create", "queue:update_all"]}""",
                )
                else -> StubResponse(404, """{"detail":"unhandled ${req.method} ${req.rawPath}?${req.rawQuery}"}""")
            }
        }
        val api = newApi(server.baseUrl)
        val gw = newGateway(api)
        val wsMap = mapOf(
            1 to PrinterStatus.fromMap(
                mapOf(
                    "id" to 1,
                    "connected" to false,
                    "state" to "RUNNING",
                    "progress" to 55.0,
                    "awaiting_plate_clear" to true,
                    "access_code" to "ws-secret",
                ),
            ).clearedIfOffline(),
        )
        val dispatcher = newDispatcher(
            apiProvider = { api },
            queueGatewayProvider = { gw },
            wsStatusesProvider = { wsMap },
            onStateMutated = { mutations.incrementAndGet() },
            onVersionSaved = { savedVersions.add(it) },
        )

        try {
            // 1. GET_FLEET
            val fleetReply = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_FLEET))
            assertEquals(true, fleetReply["ok"])
            val fleetData = dataOf(fleetReply)
            assertEquals(2, fleetData["queuePending"]) // completed row filtered out client-side
            assertEquals(true, fleetData["plateGate"]) // fell back to ui-preferences
            val serialized = WatchWireCodec.encodeMap(fleetReply).toString(Charsets.ISO_8859_1)
            assertFalse(serialized.contains("secret-lan-code"))
            assertFalse(serialized.contains("secret-provider-tok"))
            assertFalse(serialized.contains("hunter2"))
            assertFalse(serialized.contains("rtsp://cam:pw"))
            assertFalse(serialized.contains("never-leak"))
            assertFalse(serialized.contains("ws-secret"))
            assertTrue(server.requests.none { it.rawPath == "/api/v1/printers/1/status" })

            @Suppress("UNCHECKED_CAST")
            val printers = fleetData["printers"] as List<Map<String, Any?>>
            @Suppress("UNCHECKED_CAST")
            val p1 = printers[0]["printer"] as Map<String, Any?>
            assertFalse(p1.containsKey("access_code"))
            assertFalse(p1.containsKey("auth_token"))
            assertFalse(p1.containsKey("external_camera_url"))
            assertFalse(p1.containsKey("api_url"))
            assertEquals(true, p1["has_external_camera"])
            @Suppress("UNCHECKED_CAST")
            val s1 = printers[0]["status"] as Map<String, Any?>
            assertEquals(false, s1["connected"])
            assertFalse(s1.containsKey("state"))
            assertFalse(s1.containsKey("progress"))
            assertEquals(true, s1["awaiting_plate_clear"])

            @Suppress("UNCHECKED_CAST")
            val s2 = printers[1]["status"] as Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val ams2 = s2["ams"] as List<Map<String, Any?>>
            assertTrue(ams2[0].containsKey("trays"))
            assertFalse(ams2[0].containsKey("tray"))

            // 2. GET_SERVER_VERSION (cached on second call)
            val v1 = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_SERVER_VERSION))
            val v2 = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_SERVER_VERSION))
            assertEquals("0.2.5.7b1", dataOf(v1)["version"])
            assertEquals("0.2.5.7b1", dataOf(v2)["version"])
            assertEquals(1, versionHits.get())
            assertEquals(listOf("0.2.5.7b1"), savedVersions)

            // 3-5. PAUSE / RESUME / STOP
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.PAUSE, printerId = 1))["ok"])
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.RESUME, printerId = 1))["ok"])
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.STOP, printerId = 1))["ok"])

            // 6. CLEAR_PLATE updates cached WS awaiting_plate_clear to false on next getFleet
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.CLEAR_PLATE, printerId = 1))["ok"])
            val fleetAfterClear = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_FLEET))
            @Suppress("UNCHECKED_CAST")
            val s1After = ((dataOf(fleetAfterClear)["printers"] as List<Map<String, Any?>>)[0]["status"]) as Map<String, Any?>
            assertEquals(false, s1After["awaiting_plate_clear"])

            // 7. START_NEXT prefers own-printer job 10 over unassigned job 11
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.START_NEXT, printerId = 1))["ok"])
            assertTrue(server.requests.any { it.method == "POST" && it.rawPath == "/api/v1/queue/10/start" })

            // 8. HMS_CLEAR
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.HMS_CLEAR, printerId = 1))["ok"])

            // 9. HMS_ACTION
            val hmsReply = dispatcher.dispatch(
                reqMap(
                    action = WearRpcAction.HMS_ACTION,
                    printerId = 1,
                    printError = "03004000",
                    hmsAction = "RESUME_PRINTING",
                    jobId = "42",
                ),
            )
            assertEquals(true, hmsReply["ok"])
            val hmsReq = server.requests.last { it.rawPath == "/api/v1/printers/1/hms/execute-action" }
            val hmsBody = JSONObject(hmsReq.body)
            assertEquals("03004000", hmsBody.getString("print_error"))
            assertEquals("RESUME_PRINTING", hmsBody.getString("action"))
            assertEquals("42", hmsBody.getString("job_id"))

            // 10. GET_PLUG
            val plugReply = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_PLUG, printerId = 1))
            assertEquals(true, plugReply["ok"])
            @Suppress("UNCHECKED_CAST")
            val plugMap = dataOf(plugReply)["plug"] as Map<String, Any?>
            assertEquals(3, plugMap["id"])
            assertFalse(plugMap.containsKey("ha_token"))
            val missingPlugReply = dispatcher.dispatch(reqMap(action = WearRpcAction.GET_PLUG, printerId = 99))
            assertEquals(emptyMap<String, Any?>(), dataOf(missingPlugReply))

            // 11-12. PLUG_ON / PLUG_OFF
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.PLUG_ON, printerId = 1, plugId = 3))["ok"])
            assertEquals(true, dispatcher.dispatch(reqMap(action = WearRpcAction.PLUG_OFF, printerId = 1, plugId = 3))["ok"])
            val plugBodies = server.requests
                .filter { it.rawPath == "/api/v1/smart-plugs/3/control" }
                .map { JSONObject(it.body).getString("action") }
            assertEquals(listOf("on", "off"), plugBodies)

            // 13-15. QUEUE_READ / QUEUE_WRITE / QUEUE_DUPLICATE
            assertEquals(
                true,
                dispatcher.dispatch(reqMap(action = WearRpcAction.QUEUE_READ, args = mapOf("op" to "list")))["ok"],
            )
            assertEquals(
                true,
                dispatcher.dispatch(
                    reqMap(action = WearRpcAction.QUEUE_WRITE, args = mapOf("op" to "cancel", "itemId" to 10)),
                )["ok"],
            )
            val dupReply = dispatcher.dispatch(
                reqMap(action = WearRpcAction.QUEUE_DUPLICATE, args = mapOf("op" to "duplicate", "itemId" to 10)),
            )
            assertEquals(true, dupReply["ok"])
            assertEquals(1, dataOf(dupReply)["created"])
            assertEquals(0, dataOf(dupReply)["skipped"])

            // 3 (pause/resume/stop) + 1 (clearPlate) + 1 (startNext) + 2 (hms) + 2 (plug) + 2 (queue write/dup) = 11
            assertEquals(11, mutations.get())

            // Wrong enclosing action & missing params -> bad-request
            val wrongAction = dispatcher.dispatch(
                reqMap(action = WearRpcAction.QUEUE_WRITE, args = mapOf("op" to "duplicate", "itemId" to 10)),
            )
            assertEquals(false, wrongAction["ok"])
            assertEquals(WearRpcDispatcher.ERR_BAD_REQUEST, wrongAction["error"])

            val missingPrinter = dispatcher.dispatch(reqMap(action = WearRpcAction.PAUSE))
            assertEquals(WearRpcDispatcher.ERR_BAD_REQUEST, missingPrinter["error"])

            val missingPlug = dispatcher.dispatch(reqMap(action = WearRpcAction.PLUG_ON, printerId = 1))
            assertEquals(WearRpcDispatcher.ERR_BAD_REQUEST, missingPlug["error"])

            val missingHms = dispatcher.dispatch(reqMap(action = WearRpcAction.HMS_ACTION, printerId = 1))
            assertEquals(WearRpcDispatcher.ERR_BAD_REQUEST, missingHms["error"])

            // Unconfigured phone
            val unconf = newDispatcher(apiProvider = { null })
                .dispatch(reqMap(action = WearRpcAction.GET_FLEET))
            assertEquals(false, unconf["ok"])
            assertEquals(WearRpcDispatcher.ERR_PHONE_UNCONFIGURED, unconf["error"])
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun allFourteenQueueOpsRouteCorrectlyIncludingRollbackAndFiltering() = runTest {
        assertEquals(14, WearQueueOp.entries.size)
        val startShouldFail = AtomicBoolean(false)
        val server = LocalStubServer { req ->
            when {
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=pending" -> StubResponse(
                    body = """
                        [
                          {"id": 1, "position": 2, "status": "pending", "printer_id": 1, "archive_name": "Part A", "created_by_id": 7, "extra_huge": "dropped"},
                          {"id": 2, "position": 1, "status": "pending", "printer_id": null, "target_model": "X1C", "waiting_reason": "The last print failed on every free matching printer", "archive_name": "Part B"},
                          {"id": 3, "position": 3, "status": "pending", "printer_id": 2, "archive_name": "Switching"}
                        ]
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=printing" -> StubResponse(
                    body = """[{"id": 3, "position": 3, "status": "printing", "printer_id": 2, "archive_name": "Switching"}]""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=skipped" -> StubResponse(
                    body = """[{"id": 9, "position": 1, "status": "skipped", "printer_id": 5, "printer_name": "A1", "error_message": "Previous print failed or was aborted"}]""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/auth/me" -> StubResponse(
                    body = """{"id": 7, "username": "mike", "permissions": ["queue:create", "queue:update_all", "queue:delete_own"]}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/settings/" -> StubResponse(
                    body = """{"require_plate_clear": true, "prefer_lowest_filament": true}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/history" -> StubResponse(
                    body = """
                        {
                          "items": [
                            {"id": 50, "position": 0, "status": "completed", "printer_name": "X1C", "archive_name": "Old", "created_by_id": 7, "notes": "drop"},
                            {"id": 51, "position": 0, "status": "failed", "printer_name": "X1C", "library_file_name": "Other", "created_by_id": 99}
                          ],
                          "total": 4
                        }
                    """.trimIndent(),
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/1" -> StubResponse(
                    body = """{"id": 1, "position": 1, "status": "pending", "printer_id": null, "target_model": "X1C", "archive_id": 20, "plate_id": 2}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/queue/77" -> StubResponse(
                    body = """{"id": 77, "position": 1, "status": "pending", "printer_id": null, "variants": [{"library_file_id": 1}, {"library_file_id": 2}]}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/archives/20/filament-requirements" -> StubResponse(
                    body = """{"filaments": [{"slot_id": 1, "type": "PLA", "color": "#FF0000", "tray_info_idx": "GFL01", "used_grams": 12.5}]}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/printers/1/status" -> StubResponse(
                    body = """{"id": 1, "connected": true, "ams": [{"id": 0, "tray": [{"id": 0, "tray_type": "PLA", "tray_color": "00FF00FF"}]}]}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/printers/1/inventory-remain" -> StubResponse(
                    body = """{"inventory_remain_g": {"0": 250.0}}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/archives/20" -> StubResponse(
                    body = """{"id": 20, "filename": "a.3mf", "status": "completed", "extra_data": {"slicer_ams_mapping": {"printer_id": 1, "mapping": [0, -1]}}}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/cloud/builtin-filaments" -> StubResponse(
                    body = """[{"filament_id": "GFL01", "name": "Bambu PLA"}, {"filament_id": "GFL99", "name": "Unused"}]""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/cloud/filament-id-map" -> StubResponse(
                    body = """{"GFL01": "Custom PLA", "GFL88": "Unused Cloud"}""",
                )
                req.method == "GET" && req.rawPath == "/api/v1/inventory/colors/map" -> StubResponse(
                    body = """{"colors": {"ff0000": "Red", "00ff00": "Green", "0000ff": "Blue"}, "by_material": {"pla|ff0000": "Matte Red", "petg|0000ff": "Blue PETG"}}""",
                )
                req.method == "POST" && req.rawPath == "/api/v1/queue/reorder" -> StubResponse()
                req.method == "PATCH" && req.rawPath == "/api/v1/queue/1" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/1/start" -> {
                    if (startShouldFail.get()) StubResponse(409, """{"detail":"filament deficit"}""")
                    else StubResponse()
                }
                req.method == "POST" && req.rawPath == "/api/v1/queue/77/start" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/1/cancel" -> StubResponse()
                req.method == "POST" && req.rawPath == "/api/v1/queue/1/stop" -> StubResponse()
                req.method == "DELETE" && req.rawPath == "/api/v1/queue/1" -> StubResponse(body = """{"deleted": true}""")
                req.method == "DELETE" && req.rawPath == "/api/v1/queue/2" -> StubResponse(body = """{"deleted": false}""")
                req.method == "POST" && req.rawPath == "/api/v1/queue/duplicate" -> StubResponse(body = """{"created_ids": [88, 89], "skipped_count": 1}""")
                req.method == "POST" && req.rawPath == "/api/v1/queue/printer/5/resume" -> StubResponse(body = """{"acknowledged": 1, "restored": 3}""")
                req.method == "POST" && req.rawPath == "/api/v1/queue/model/A1%20Mini/resume" -> StubResponse(body = """{"acknowledged": 2}""")
                req.method == "POST" && req.rawPath == "/api/v1/queue/history/clear" -> StubResponse(body = """{"cleared": 5, "kept": 1}""")
                req.method == "POST" && req.rawPath == "/api/v1/printers/1/refresh-status" -> StubResponse()
                else -> StubResponse(404, """{"detail":"unhandled ${req.method} ${req.rawPath}?${req.rawQuery}"}""")
            }
        }
        val api = newApi(server.baseUrl)
        val gw = newGateway(api)
        try {
            // 1. list
            val listRes = gw.handle("list", emptyMap())
            @Suppress("UNCHECKED_CAST")
            val items = listRes["items"] as List<Map<String, Any?>>
            assertEquals(3, items.size)
            // printing wins dedup and sorts first
            assertEquals(3, items[0]["id"])
            assertEquals("printing", items[0]["status"])
            assertTrue(items.all { it.size <= 22 && !it.containsKey("extra_huge") })
            assertEquals(true, listRes["mayDuplicate"])
            assertEquals(true, listRes["plateGate"])
            assertEquals(listOf(mapOf("printerId" to 5, "name" to "A1", "skipped" to 1)), listRes["blocked"])
            assertEquals(listOf(mapOf("model" to "X1C", "waiting" to 1)), listRes["blockedModels"])

            // 2. history (checks limit + offset=0 sent, <= 6 keys, own-only removable)
            val histRes = gw.handle("history", mapOf("limit" to 20))
            assertEquals(4, histRes["total"])
            assertEquals(listOf(50), histRes["removable"])
            assertEquals(false, histRes["mayClear"])
            @Suppress("UNCHECKED_CAST")
            val histItems = histRes["items"] as List<Map<String, Any?>>
            assertTrue(histItems.all { it.size <= 6 })
            val histReq = server.requests.last { it.rawPath == "/api/v1/queue/history" }
            assertTrue(histReq.rawQuery.orEmpty().contains("limit=20"))
            assertTrue(histReq.rawQuery.orEmpty().contains("offset=0"))

            // 3. mapping (filtered filamentNames + colors, slicerMapping, normalized trays)
            val mapRes = gw.handle("mapping", mapOf("itemId" to 1, "printerId" to 1))
            assertEquals(true, mapRes["preferLowest"])
            assertEquals(listOf(0, -1), mapRes["slicerMapping"])
            assertEquals(mapOf("GFL01" to "Custom PLA"), mapRes["filamentNames"])
            @Suppress("UNCHECKED_CAST")
            val colors = mapRes["colors"] as Map<String, Any?>
            assertEquals(mapOf("ff0000" to "Red", "00ff00" to "Green"), colors["colors"])
            assertEquals(mapOf("pla|ff0000" to "Matte Red"), colors["by_material"])
            val reqsReq = server.requests.last { it.rawPath == "/api/v1/archives/20/filament-requirements" }
            assertEquals("plate_id=2", reqsReq.rawQuery)

            // 4. reorder
            assertEquals(emptyMap<String, Any?>(), gw.handle("reorder", mapOf("ids" to listOf(10, 20, 30))))
            val reorderBody = JSONObject(server.requests.last { it.rawPath == "/api/v1/queue/reorder" }.body)
            val reorderItems = reorderBody.getJSONArray("items")
            assertEquals(1, reorderItems.getJSONObject(0).getInt("position"))
            assertEquals(3, reorderItems.getJSONObject(2).getInt("position"))

            // 5. start (cross-model goes straight to /start without PATCH; rollback on 409)
            assertEquals(emptyMap<String, Any?>(), gw.handle("start", mapOf("itemId" to 77, "printerId" to 1)))
            assertTrue(server.requests.none { it.method == "PATCH" && it.rawPath == "/api/v1/queue/77" })
            assertTrue(server.requests.any { it.method == "POST" && it.rawPath == "/api/v1/queue/77/start" })

            startShouldFail.set(true)
            val patchesBefore = server.requests.count { it.method == "PATCH" && it.rawPath == "/api/v1/queue/1" }
            val failed = runCatching {
                gw.handle("start", mapOf("itemId" to 1, "printerId" to 1, "mapping" to listOf(0)))
            }.exceptionOrNull()
            assertTrue(failed is ApiException && failed.code == ApiErrorCode.CONFLICT)
            val patchesAfter = server.requests.filter { it.method == "PATCH" && it.rawPath == "/api/v1/queue/1" }
            // assign + ams_mapping + rollback
            assertEquals(patchesBefore + 3, patchesAfter.size)
            val assignBody = JSONObject(patchesAfter[patchesBefore].body)
            assertEquals(1, assignBody.getInt("printer_id"))
            assertTrue(assignBody.isNull("target_model"))
            val rollbackBody = JSONObject(patchesAfter.last().body)
            assertTrue(rollbackBody.isNull("printer_id"))
            assertEquals("X1C", rollbackBody.getString("target_model"))

            // 6. saveMapping
            assertEquals(emptyMap<String, Any?>(), gw.handle("saveMapping", mapOf("itemId" to 1, "mapping" to listOf(2, -1))))

            // 7-8. cancel / stop
            assertEquals(emptyMap<String, Any?>(), gw.handle("cancel", mapOf("itemId" to 1)))
            assertEquals(emptyMap<String, Any?>(), gw.handle("stop", mapOf("itemId" to 1)))

            // 9. delete (true and false)
            assertEquals(mapOf("deleted" to true), gw.handle("delete", mapOf("itemId" to 1)))
            assertEquals(mapOf("deleted" to false), gw.handle("delete", mapOf("itemId" to 2)))

            // 10. duplicate
            assertEquals(mapOf("created" to 2, "skipped" to 1), gw.handle("duplicate", mapOf("itemId" to 1)))

            // 11. resumePrinter
            assertEquals(mapOf("restored" to 3), gw.handle("resumePrinter", mapOf("printerId" to 5)))

            // 12. resumeModel (percent-encoded space, never '+')
            assertEquals(emptyMap<String, Any?>(), gw.handle("resumeModel", mapOf("model" to "A1 Mini")))
            assertTrue(server.requests.any { it.rawPath == "/api/v1/queue/model/A1%20Mini/resume" })

            // 13. clearHistory
            assertEquals(mapOf("cleared" to 5, "kept" to 1), gw.handle("clearHistory", emptyMap()))

            // 14. rereadAms
            assertEquals(emptyMap<String, Any?>(), gw.handle("rereadAms", mapOf("printerId" to 1)))
            assertTrue(server.requests.any { it.method == "POST" && it.rawPath == "/api/v1/printers/1/refresh-status" })
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun legacyHistoryArraySortsNewestFirstAndStartNextEmptyReturnsEmptyQueue() = runTest {
        val server = LocalStubServer { req ->
            when {
                req.rawPath == "/api/v1/queue/history" -> StubResponse(
                    body = """
                        [
                          {"id": 1, "position": 1, "status": "completed", "completed_at": "2026-01-01T10:00:00"},
                          {"id": 2, "position": 2, "status": "completed", "completed_at": "2026-01-03T10:00:00+00:00Z"},
                          {"id": 3, "position": 3, "status": "failed", "created_at": "2026-01-02T10:00:00Z"}
                        ]
                    """.trimIndent(),
                )
                req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=pending" -> StubResponse(body = "[]")
                else -> StubResponse(404)
            }
        }
        val api = newApi(server.baseUrl, authMode = AuthMode.NONE)
        val gw = newGateway(api)
        val dispatcher = newDispatcher(apiProvider = { api }, queueGatewayProvider = { gw }, authMode = AuthMode.NONE)
        try {
            val hist = gw.handle("history", mapOf("limit" to 2))
            @Suppress("UNCHECKED_CAST")
            val items = hist["items"] as List<Map<String, Any?>>
            assertEquals(listOf(2, 3), items.map { it["id"] })
            assertEquals(3, hist["total"])

            val empty = dispatcher.dispatch(reqMap(action = WearRpcAction.START_NEXT, printerId = 1))
            assertEquals(false, empty["ok"])
            assertEquals(WearRpcDispatcher.ERR_EMPTY_QUEUE, empty["error"])
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun coldWakeV1GuardBlocksDestructiveAndAllowsV2OrNonWakeOrRepeatSafe() = runTest {
        val server = LocalStubServer { req ->
            when {
                req.rawPath == "/api/v1/queue/" -> StubResponse(body = """[{"id": 5, "position": 1, "status": "pending", "printer_id": 1}]""")
                req.rawPath == "/api/v1/queue/5/start" -> StubResponse()
                req.rawPath == "/api/v1/queue/duplicate" -> StubResponse(body = """{"created_ids": [6], "skipped_count": 0}""")
                req.rawPath == "/api/v1/printers/1/print/pause" -> StubResponse()
                else -> StubResponse(404)
            }
        }
        val api = newApi(server.baseUrl, authMode = AuthMode.NONE)
        val dispatcher = newDispatcher(apiProvider = { api }, authMode = AuthMode.NONE)
        try {
            // v1 + absent version blocked on cold wake for startNext and queueDuplicate
            for (v in listOf(1, null)) {
                val rStart = dispatcher.dispatch(
                    reqMap(action = WearRpcAction.START_NEXT, version = v, printerId = 1),
                    wokeFromBackground = true,
                )
                val rDup = dispatcher.dispatch(
                    reqMap(action = WearRpcAction.QUEUE_DUPLICATE, version = v, args = mapOf("op" to "duplicate", "itemId" to 5)),
                    wokeFromBackground = true,
                )
                assertTrue(rStart.isEmpty())
                assertTrue(rDup.isEmpty())
            }
            assertEquals(0, server.requests.size)

            // v1 repeat-safe allowed on cold wake
            val rPause = dispatcher.dispatch(
                reqMap(action = WearRpcAction.PAUSE, version = 1, printerId = 1),
                wokeFromBackground = true,
            )
            assertEquals(true, rPause["ok"])

            // v1 destructive allowed when NOT cold wake
            assertEquals(
                true,
                dispatcher.dispatch(
                    reqMap(action = WearRpcAction.START_NEXT, version = 1, printerId = 1),
                    wokeFromBackground = false,
                )["ok"],
            )
            assertEquals(
                true,
                dispatcher.dispatch(
                    reqMap(action = WearRpcAction.QUEUE_DUPLICATE, version = 1, args = mapOf("op" to "duplicate", "itemId" to 5)),
                    wokeFromBackground = false,
                )["ok"],
            )

            // v2 destructive allowed on cold wake
            assertEquals(
                true,
                dispatcher.dispatch(
                    reqMap(action = WearRpcAction.START_NEXT, version = 2, printerId = 1),
                    wokeFromBackground = true,
                )["ok"],
            )
            assertEquals(
                true,
                dispatcher.dispatch(
                    reqMap(action = WearRpcAction.QUEUE_DUPLICATE, version = 2, args = mapOf("op" to "duplicate", "itemId" to 5)),
                    wokeFromBackground = true,
                )["ok"],
            )
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun senderVersionPreservedAndListenerServiceValidatesPathNodeAndAck() {
        val v1Decoded = WearRpcRequest.decode(
            mapOf("v" to 1, "kind" to "req", "id" to "r1", "action" to "startNext", "printerId" to 1),
        )!!
        assertEquals(1, v1Decoded.version)
        assertFalse(v1Decoded.mayRunOnWake)
        val reencoded = v1Decoded.encode()
        assertEquals(1, reencoded["v"])
        assertFalse(WearRpcRequest.decode(reencoded)!!.mayRunOnWake)

        val missingV = WearRpcRequest.decode(
            mapOf("kind" to "req", "id" to "r2", "action" to "queueDuplicate"),
        )!!
        assertEquals(1, missingV.version)
        assertFalse(missingV.mayRunOnWake)

        val v3 = WearRpcRequest.decode(
            mapOf("v" to 3, "kind" to "req", "id" to "r3", "action" to "startNext"),
        )!!
        assertEquals(3, v3.version)
        assertEquals(3, v3.encode()["v"])
        assertTrue(v3.mayRunOnWake)

        val server = LocalStubServer { req ->
            when {
                req.rawPath == "/api/v1/updates/version" -> StubResponse(body = """{"version": "0.2.5.7b1"}""")
                req.rawPath == "/api/v1/queue/" -> StubResponse(body = """[{"id": 1, "position": 1, "status": "pending", "printer_id": 1}]""")
                req.rawPath == "/api/v1/queue/1/start" -> StubResponse()
                else -> StubResponse(404)
            }
        }
        val api = newApi(server.baseUrl, authMode = AuthMode.NONE)
        val dispatcher = newDispatcher(apiProvider = { api }, authMode = AuthMode.NONE)
        try {
            val sent = mutableListOf<Triple<String, ByteArray, Boolean>>()
            val firstFlag = AtomicBoolean(true)

            // Wrong path (leading slash) ignored
            PhoneWearRelayListenerService.processMessage(
                path = "/watch_connectivity",
                data = WatchWireCodec.encodeMap(reqMap(id = "a", action = WearRpcAction.GET_SERVER_VERSION)),
                sourceNodeId = "watch-1",
                firstRequestFlag = firstFlag,
                isConnected = { true },
                isForeground = { false },
                dispatcherProvider = { dispatcher },
                sendMessage = { _, p, b, await -> sent.add(Triple(p, b, await)) },
            )
            assertTrue(sent.isEmpty())
            assertTrue(firstFlag.get())

            // Unconnected node (and throwing node check) rejected without ack/reply or consuming firstFlag
            PhoneWearRelayListenerService.processMessage(
                path = WatchWireCodec.MESSAGE_PATH,
                data = WatchWireCodec.encodeMap(reqMap(id = "b", action = WearRpcAction.GET_SERVER_VERSION)),
                sourceNodeId = "rogue-node",
                firstRequestFlag = firstFlag,
                isConnected = { false },
                isForeground = { false },
                dispatcherProvider = { dispatcher },
                sendMessage = { _, p, b, await -> sent.add(Triple(p, b, await)) },
            )
            PhoneWearRelayListenerService.processMessage(
                path = WatchWireCodec.MESSAGE_PATH,
                data = WatchWireCodec.encodeMap(reqMap(id = "b2", action = WearRpcAction.GET_SERVER_VERSION)),
                sourceNodeId = "watch-1",
                firstRequestFlag = firstFlag,
                isConnected = { throw RuntimeException("gms timeout") },
                isForeground = { false },
                dispatcherProvider = { dispatcher },
                sendMessage = { _, p, b, await -> sent.add(Triple(p, b, await)) },
            )
            assertTrue(sent.isEmpty())
            assertTrue(firstFlag.get())

            // First background message from v1 destructive watch is dropped silently (0 acks, 0 HTTP)
            PhoneWearRelayListenerService.processMessage(
                path = WatchWireCodec.MESSAGE_PATH,
                data = WatchWireCodec.encodeMap(reqMap(id = "c", action = WearRpcAction.START_NEXT, version = 1, printerId = 1)),
                sourceNodeId = "watch-1",
                firstRequestFlag = firstFlag,
                isConnected = { it == "watch-1" },
                isForeground = { false },
                dispatcherProvider = { dispatcher },
                sendMessage = { _, p, b, await -> sent.add(Triple(p, b, await)) },
            )
            assertTrue(sent.isEmpty())
            assertFalse(firstFlag.get())
            assertEquals(0, server.requests.size)

            // Valid connected request sends waking ack first, then response, both on "watch_connectivity"
            PhoneWearRelayListenerService.processMessage(
                path = WatchWireCodec.MESSAGE_PATH,
                data = WatchWireCodec.encodeMap(reqMap(id = "d", action = WearRpcAction.GET_SERVER_VERSION)),
                sourceNodeId = "watch-1",
                firstRequestFlag = firstFlag,
                isConnected = { it == "watch-1" },
                isForeground = { false },
                dispatcherProvider = { dispatcher },
                sendMessage = { _, p, b, await -> sent.add(Triple(p, b, await)) },
            )
            assertEquals(2, sent.size)
            assertEquals("watch_connectivity", sent[0].first)
            assertEquals("watch_connectivity", sent[1].first)
            assertFalse(sent[0].third)
            assertTrue(sent[1].third)
            val ack = WearRpcAck.decode(WatchWireCodec.decodeMapOrNull(sent[0].second)!!)
            assertEquals(WearRpcAck("d", WEAR_RPC_ACK_WAKING), ack)
            val res = WearRpcResponse.decode(WatchWireCodec.decodeMapOrNull(sent[1].second)!!)
            assertNotNull(res)
            assertTrue(res!!.ok)
            assertEquals("0.2.5.7b1", res.data?.get("version"))
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun trimForWatchList150JobsStaysStrictlyUnder90Kb() = runTest {
        val pendingJson = JSONArray().apply {
            for (i in 1..150) {
                put(
                    JSONObject().apply {
                        put("id", i)
                        put("position", i)
                        put("status", "pending")
                        put("printer_id", (i % 4) + 1)
                        put("printer_name", "Printer_Workshop_Unit_${i % 4}_Very_Long_Display_Name")
                        put("archive_id", 1000 + i)
                        put("library_file_id", 2000 + i)
                        put("archive_name", "Gridfinity_Storage_Container_Rev_${i}_${"X".repeat(180)}.gcode.3mf")
                        put("library_file_name", "Library_Copy_Long_Filename_${i}_${"Y".repeat(180)}.3mf")
                        put("archive_deleted", false)
                        put("cleanup_library_after_dispatch", false)
                        put("print_time_seconds", 3600 + i * 60)
                        put("manual_start", i % 5 == 0)
                        put("created_by_id", 7)
                        put("plate_id", 1)
                        put("target_model", "X1C")
                        put("sliced_for_model", "Bambu Lab X1 Carbon")
                        put(
                            "variants",
                            JSONArray().apply {
                                for (v in 1..4) {
                                    put(JSONObject().put("library_file_id", v).put("filename", "variant_${v}_${"Z".repeat(60)}.3mf"))
                                }
                            },
                        )
                        put("ams_mapping", JSONArray(listOf(0, 1, 2, 3, -1, 128)))
                        put("nozzle_rack_choice", JSONObject().put("1", 0).put("2", 1))
                        put("completed_at", "2026-12-01T12:00:00Z")
                        put("created_at", "2026-12-01T10:00:00Z")
                        // Extra non-whitelisted bloat that must be stripped by trimForWatchList
                        put("error_message", "E".repeat(500))
                        put("waiting_reason", "W".repeat(500))
                        put("notes", "N".repeat(500))
                        put("archive_thumbnail", "/api/v1/archives/${1000 + i}/thumbnail")
                    },
                )
            }
        }.toString()

        // Also check realistic 150-job raw trimForWatchList directly.
        val sampleItem = QueueItem.fromMap(
            mapOf(
                "id" to 1,
                "position" to 1,
                "status" to "pending",
                "archive_name" to "Benchy.3mf",
                "ignored_key" to "drop-me",
            ),
        )!!
        assertTrue(sampleItem.trimForWatchList().size <= 22)
        assertFalse(sampleItem.trimForWatchList().containsKey("ignored_key"))
        assertTrue(sampleItem.trimForWatchHistory().size <= 6)

        val server = LocalStubServer { req ->
            when {
                req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=pending" -> StubResponse(body = pendingJson)
                req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=printing" -> StubResponse(body = "[]")
                req.rawPath == "/api/v1/queue/" && req.rawQuery == "status=skipped" -> StubResponse(body = "[]")
                req.rawPath == "/api/v1/settings/" -> StubResponse(body = """{"require_plate_clear": false}""")
                else -> StubResponse(404)
            }
        }
        val api = newApi(server.baseUrl, authMode = AuthMode.NONE)
        val gw = newGateway(api)
        try {
            val data = gw.handle("list", emptyMap())
            val envelope = WearRpcResponse.ok("1234567890abcdef-98765432", data).encode()
            val encoded = WatchWireCodec.encodeMap(envelope)
            assertTrue("Expected < 90_000 bytes, got ${encoded.size}", encoded.size < 90_000)

            val decoded = WatchWireCodec.decodeMapOrNull(encoded)
            assertNotNull(decoded)
            val parsed = WearRpcResponse.decode(decoded!!)!!
            assertTrue(parsed.ok)
            @Suppress("UNCHECKED_CAST")
            val rows = parsed.data?.get("items") as List<Map<String, Any?>>
            assertTrue(rows.isNotEmpty())
            assertTrue(rows.all { it.size <= 22 })
            assertTrue(rows.all { !it.containsKey("error_message") && !it.containsKey("notes") })
            // Cross-model flag remains detectable after compaction.
            @Suppress("UNCHECKED_CAST")
            val variants = rows[0]["variants"] as List<Any?>
            assertTrue(variants.isNotEmpty())
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun apiExceptionMapsToWearErrorCodesAndRedactsReasons() = runTest {
        val expected = mapOf(
            ApiErrorCode.UNAUTHORIZED to "unauthorized",
            ApiErrorCode.FORBIDDEN to "forbidden",
            ApiErrorCode.NOT_FOUND to "notFound",
            ApiErrorCode.ROUTE_ABSENT to "routeAbsent",
            ApiErrorCode.TOO_MANY_ATTEMPTS to "tooManyAttempts",
            ApiErrorCode.BAD_REQUEST to "badRequest",
            ApiErrorCode.CONFLICT to "conflict",
            ApiErrorCode.NETWORK to "network",
            ApiErrorCode.BAD_CERTIFICATE to "network",
            ApiErrorCode.CLIENT_CERT_REFUSED to "network",
            ApiErrorCode.EDGE_ACCESS_REQUIRED to "network",
            ApiErrorCode.EDGE_ACCESS_REJECTED to "network",
            ApiErrorCode.CANCELLED to "cancelled",
            ApiErrorCode.BAD_RESPONSE to "badResponse",
            ApiErrorCode.MALFORMED_RESPONSE to "badResponse",
            ApiErrorCode.NOT_PRINTBUDDY to "badResponse",
        )
        assertEquals(ApiErrorCode.entries.toSet(), expected.keys)
        for ((code, wire) in expected) {
            assertEquals(wire, ApiException(code).toWearErrorCode())
        }

        val server = LocalStubServer {
            StubResponse(
                status = 403,
                body = JSONObject().put(
                    "detail",
                    "Missing perm; token=tok123 access_code=88776655 2fa_challenge=chal9 Bearer eyJabc.def rtsp://u:p@ss@10.0.0.1/live",
                ).toString(),
            )
        }
        val api = newApi(server.baseUrl, authMode = AuthMode.NONE)
        val dispatcher = newDispatcher(apiProvider = { api }, authMode = AuthMode.NONE)
        try {
            val reply = dispatcher.dispatch(reqMap(action = WearRpcAction.PAUSE, printerId = 1))
            assertEquals(false, reply["ok"])
            assertEquals("forbidden", reply["error"])
            val reason = reply["reason"] as String
            assertFalse(reason.contains("tok123"))
            assertFalse(reason.contains("88776655"))
            assertFalse(reason.contains("chal9"))
            assertFalse(reason.contains("eyJabc.def"))
            assertFalse(reason.contains("u:p@ss"))
        } finally {
            api.close()
            server.close()
        }
    }

    @Test
    fun watchConfigRoundTripsAndOmitsClearedCredentials() = runTest {
        val full = WatchConfig(
            profile = ServerProfile(
                baseUrl = "https://print.example.com",
                authMode = AuthMode.JWT,
                label = "Home",
            ),
            jwt = "jwt-value",
            username = "mike",
            password = "pw",
            theme = WatchThemeConfig.fromPreset(AccentPreset.BLUE, watchFace = true),
            ca = CustomCaConfig("homelab.pem", "-----BEGIN CERTIFICATE-----\nABC\n-----END CERTIFICATE-----"),
            clientCert = ClientCertConfig("phone.p12", "AQID", ""),
            edge = EdgeAccessConfig.ServiceToken("print.example.com", "cid", "csec"),
        )
        val encodedBytes = WatchConfigCodec.encodeBytes(full)
        val decodedMap = WatchWireCodec.decodeMapOrNull(encodedBytes)!!
        assertEquals(0xFF2E7DD7.toInt(), decodedMap["accentSeed"])
        assertEquals("tonalSpot", decodedMap["accentVariant"])
        assertEquals(true, decodedMap["watchFace"])
        val roundTripped = WatchConfigCodec.decode(decodedMap)!!
        assertEquals(full.profile, roundTripped.profile)
        assertEquals("jwt-value", roundTripped.jwt)
        assertEquals(full.theme, roundTripped.theme)
        assertEquals(full.ca, roundTripped.ca)
        assertEquals(full.clientCert, roundTripped.clientCert)
        assertEquals(full.edge, roundTripped.edge)

        // Omitting ca, cert, edge and using default CYAN clears them on the watch.
        val cleared = WatchConfig(
            profile = ServerProfile("https://print.example.com", AuthMode.NONE),
            theme = WatchThemeConfig.fromPreset(AccentPreset.CYAN),
            edge = EdgeAccessConfig.ServiceToken("other.example.com", "cid", "csec"),
        )
        val clearedMap = WatchWireCodec.decodeMapOrNull(WatchConfigCodec.encodeBytes(cleared))!!
        assertFalse(clearedMap.containsKey("caName"))
        assertFalse(clearedMap.containsKey("caPem"))
        assertFalse(clearedMap.containsKey("certName"))
        assertFalse(clearedMap.containsKey("certData"))
        assertFalse(clearedMap.containsKey("certPassword"))
        assertFalse(clearedMap.containsKey("edge"))
        assertFalse(clearedMap.containsKey("accentSeed"))
        assertFalse(clearedMap.containsKey("accentVariant"))
        assertNull(WatchConfigCodec.decode(clearedMap)!!.edge)

        // Monochrome variant check
        val monoMap = WatchConfigCodec.encode(
            WatchConfig(
                profile = ServerProfile("http://10.0.0.10:8000", AuthMode.API_KEY),
                apiKey = "bb_123",
                theme = WatchThemeConfig.fromPreset(AccentPreset.MONOCHROME),
            ),
        )
        assertEquals(0xFF607D8B.toInt(), monoMap["accentSeed"])
        assertEquals("monochrome", monoMap["accentVariant"])
        assertEquals("bb_123", monoMap["apiKey"])

        // WatchConfigSync pushes encoded bytes when configured, null when signed out.
        val pushed = mutableListOf<ByteArray?>()
        var current: WatchConfig? = full
        val sync = WatchConfigSync(
            appContext = null,
            configProvider = { current },
            dataPusher = { bytes ->
                pushed.add(bytes)
                true
            },
        )
        assertEquals(full, sync.buildConfig())
        assertTrue(sync.syncNow())
        assertNotNull(pushed[0])
        assertEquals(full.profile, WatchConfigSync.decodePayload(pushed[0]!!)!!.profile)

        current = null
        assertNull(sync.buildConfig())
        assertTrue(sync.syncNow())
        assertNull(pushed[1])
    }
}
