package tech.printbuddy.mobile.wear.data

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectOutputStream
import java.util.concurrent.atomic.AtomicInteger

class WearDataTest {

    // --- WatchWireCodec ---

    @Test
    fun wireCodecRoundTripsAndNormalizesTypesAndStripsNulls() {
        val input = linkedMapOf<String, Any?>(
            "str" to "hello",
            "int" to 42,
            "long" to 1234567890123L,
            "float" to 1.5f,
            "short" to 7.toShort(),
            "byte" to 3.toByte(),
            "bool" to true,
            "dropMe" to null,
            "list" to listOf("a", null, 2, mapOf("k" to "v", "nil" to null)),
            "nested" to mapOf("ok" to true),
        )
        val encoded = WatchWireCodec.encodeMap(input)
        val decoded = WatchWireCodec.decodeMapOrNull(encoded)
        assertNotNull(decoded)
        decoded!!
        assertEquals("hello", decoded["str"])
        assertEquals(42, decoded["int"])
        assertEquals(1234567890123L, decoded["long"])
        assertEquals(1.5, decoded["float"] as Double, 1e-6)
        assertEquals(7, decoded["short"])
        assertEquals(3, decoded["byte"])
        assertEquals(true, decoded["bool"])
        assertFalse(decoded.containsKey("dropMe"))

        @Suppress("UNCHECKED_CAST")
        val list = decoded["list"] as List<Any>
        assertEquals(3, list.size)
        assertEquals("a", list[0])
        assertEquals(2, list[1])
        @Suppress("UNCHECKED_CAST")
        val nestedInList = list[2] as Map<String, Any>
        assertEquals("v", nestedInList["k"])
        assertFalse(nestedInList.containsKey("nil"))
    }

    @Test
    fun wireCodecRejectsDisallowedClassesAndNonMaps() {
        val evilBytes = ByteArrayOutputStream().apply {
            ObjectOutputStream(this).use { it.writeObject(hashMapOf("f" to File("/tmp/x"))) }
        }.toByteArray()
        assertNull(WatchWireCodec.decodeMapOrNull(evilBytes))

        val listBytes = ByteArrayOutputStream().apply {
            ObjectOutputStream(this).use { it.writeObject(arrayListOf("not-a-map")) }
        }.toByteArray()
        assertNull(WatchWireCodec.decodeMapOrNull(listBytes))

        assertNull(WatchWireCodec.decodeMapOrNull(byteArrayOf(1, 2, 3)))
    }

    // --- WearRpcModels ---

    @Test
    fun rpcRequestResponseAndAckEncodeDecode() {
        val req = WearRpcRequest(
            id = "req-1",
            action = WearRpcAction.HMS_ACTION,
            printerId = 4,
            printError = "0300_4000",
            hmsAction = "RESUME_PRINTING",
            jobId = "99",
            args = mapOf("x" to 1, "skip" to null),
        ).encode()
        assertEquals(WEAR_RPC_VERSION, req["v"])
        assertEquals("req", req["kind"])
        assertEquals("req-1", req["id"])
        assertEquals("hmsAction", req["action"])
        assertEquals(4, req["printerId"])
        assertEquals("0300_4000", req["printError"])
        assertEquals("RESUME_PRINTING", req["hmsAction"])
        assertEquals("99", req["jobId"])
        assertEquals(mapOf("x" to 1), req["args"])

        val okRes = WearRpcResponse.decode(mapOf("kind" to "res", "id" to "req-1", "ok" to true, "data" to mapOf("v" to "1.3.1")))
        assertNotNull(okRes)
        assertTrue(okRes!!.ok)
        assertEquals("1.3.1", okRes.data?.get("v"))

        val errRes = WearRpcResponse.decode(mapOf("kind" to "res", "id" to "req-1", "ok" to false, "error" to "forbidden", "reason" to "no perm"))
        assertNotNull(errRes)
        assertFalse(errRes!!.ok)
        assertEquals("forbidden", errRes.error)
        assertEquals("no perm", errRes.reason)

        val ack = WearRpcAck.decode(mapOf("kind" to "ack", "id" to "req-1", "state" to "waking"))
        assertEquals(WearRpcAck("req-1", "waking"), ack)

        assertNull(WearRpcResponse.decode(mapOf("kind" to "ack", "id" to "req-1")))
        assertNull(WearRpcAck.decode(mapOf("kind" to "res", "id" to "req-1")))
        assertEquals(15, WearRpcAction.entries.size)
        assertEquals(14, WearQueueOp.entries.size)
        assertTrue(WearRpcAction.GET_FLEET.mayRepeatOverRest)
        assertFalse(WearRpcAction.PAUSE.mayRepeatOverRest)
        assertFalse(WearRpcAction.START_NEXT.mayRepeatOverRest)
        assertFalse(WearRpcAction.QUEUE_WRITE.mayRepeatOverRest)
        assertFalse(WearRpcAction.QUEUE_DUPLICATE.mayRepeatOverRest)
    }

    // --- WatchConfigCodec ---

    @Test
    fun watchConfigDecodesServiceTokenBrowserSessionAndGuardsHostHttps() {
        val stRaw = """{"kind":"service_token","host":"print.example.com","clientId":"cid","clientSecret":"sec"}"""
        val cfg = WatchConfigCodec.decode(
            mapOf(
                "baseUrl" to "https://print.example.com",
                "authMode" to "apiKey",
                "label" to "Home",
                "apiKey" to "abc",
                "accentSeed" to 0xFF00BCD4.toInt(),
                "accentVariant" to "tonal",
                "watchFace" to true,
                "edge" to stRaw,
            ),
        )!!
        assertEquals("Home", cfg.profile.displayName)
        assertEquals(AuthMode.API_KEY, cfg.profile.authMode)
        assertEquals("abc", cfg.apiKey)
        assertTrue(cfg.theme.watchFace)
        assertEquals(EdgeAccessConfig.ServiceToken("print.example.com", "cid", "sec"), cfg.edge)
        assertEquals(stRaw, cfg.edgeRawJson)

        val bsRaw = """{"kind":"browser_session","host":"print.example.com","cookie":"CF_Authorization=tok"}"""
        val bs = WatchConfigCodec.parseEdge(bsRaw, "https://print.example.com/api")
        assertEquals(EdgeAccessConfig.BrowserSession("print.example.com", "CF_Authorization=tok"), bs)

        // Plain HTTP or mismatched host must never receive edge credentials.
        assertNull(WatchConfigCodec.parseEdge(stRaw, "http://print.example.com"))
        assertNull(WatchConfigCodec.parseEdge(stRaw, "https://other.example.com"))
        assertNull(WatchConfigCodec.decode(mapOf("baseUrl" to "https://x", "authMode" to "bogus")))
    }

    // --- RelayTransport ---

    private class FakeBridge(
        var reachable: Boolean = true,
        val onSend: suspend (Map<String, Any?>, MutableSharedFlow<Map<String, Any?>>) -> Unit = { _, _ -> },
    ) : WearMessageBridge {
        override val messages = MutableSharedFlow<Map<String, Any?>>(extraBufferCapacity = 16)
        val sent = mutableListOf<Map<String, Any?>>()
        override suspend fun isReachable(): Boolean = reachable
        override suspend fun sendMessage(map: Map<String, Any?>) {
            sent.add(map)
            onSend(map, messages)
        }
    }

    @Test
    fun relayAckExtendsDeadlineAndNeverShortens() = runBlocking {
        // Ack emitted before sendMessage returns must survive the subsequent shorter reply arm.
        val bridge = FakeBridge { req, flow ->
            val id = req["id"] as String
            flow.emit(mapOf("kind" to "ack", "id" to id, "state" to "waking"))
            delay(10)
        }
        val relay = RelayTransport(bridge = bridge, timeoutMs = 80L, wakeTimeoutMs = 450L)
        try {
            val deferred = async { relay.getServerVersion() }
            delay(180L) // Past the 80ms reply timeout, well inside the 450ms wake deadline.
            val id = bridge.sent.single()["id"] as String
            bridge.messages.emit(mapOf("kind" to "res", "id" to id, "ok" to true, "data" to mapOf("version" to "1.3.1")))
            assertEquals("1.3.1", deferred.await())
        } finally {
            relay.close()
        }
    }

    @Test
    fun relayMapsErrorsAndFailsPendingOnClose() = runBlocking {
        val unconfigured = FakeBridge { req, flow ->
            flow.emit(mapOf("kind" to "res", "id" to req["id"], "ok" to false, "error" to "phone-unconfigured"))
        }
        val r1 = RelayTransport(unconfigured, timeoutMs = 200L)
        try {
            r1.getFleet()
            fail("expected WearRelayUnreachable")
        } catch (_: WearRelayUnreachable) {
            // expected
        } finally {
            r1.close()
        }

        val empty = FakeBridge { req, flow ->
            flow.emit(mapOf("kind" to "res", "id" to req["id"], "ok" to false, "error" to "empty-queue"))
        }
        val r2 = RelayTransport(empty, timeoutMs = 200L)
        try {
            r2.startNext(1)
            fail("expected EmptyQueueException")
        } catch (_: EmptyQueueException) {
            // expected
        } finally {
            r2.close()
        }

        val silent = FakeBridge()
        val r3 = RelayTransport(silent, timeoutMs = 5_000L)
        val pending = async {
            try {
                r3.getServerVersion()
                false
            } catch (_: WearRelayTimeout) {
                true
            }
        }
        delay(50L)
        r3.close()
        assertTrue(pending.await())
    }

    // --- HybridWearTransport ---

    private open class StubTransport : WearTransport {
        override suspend fun getFleet(): WearFleet = WearFleet(emptyList())
        override suspend fun getServerVersion(): String? = null
        override suspend fun pause(printerId: Int) = Unit
        override suspend fun resume(printerId: Int) = Unit
        override suspend fun stop(printerId: Int) = Unit
        override suspend fun clearPlate(printerId: Int) = Unit
        override suspend fun startNext(printerId: Int) = Unit
        override suspend fun clearHmsErrors(printerId: Int) = Unit
        override suspend fun executeHmsAction(printerId: Int, printError: String, action: String, jobId: String?) = Unit
        override suspend fun getPlug(printerId: Int): SmartPlugReading? = null
        override suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean) = Unit
        override suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?>): Map<String, Any?> = emptyMap()
    }

    @Test
    fun hybridFallbackAllowsTimeoutOnlyForReadsAndChecksSecondOpinionForVersion() = runBlocking {
        val restReads = AtomicInteger(0)
        val restPauses = AtomicInteger(0)
        val rest = object : StubTransport() {
            override suspend fun getFleet(): WearFleet {
                restReads.incrementAndGet()
                return WearFleet(emptyList(), queuePending = 7)
            }

            override suspend fun getServerVersion(): String = "1.3.1"
            override suspend fun pause(printerId: Int) {
                restPauses.incrementAndGet()
            }
        }

        // Timeout on relay: reads fall back, commands MUST NOT fall back.
        val timeoutRelay = object : StubTransport() {
            override suspend fun getFleet(): WearFleet = throw WearRelayTimeout()
            override suspend fun pause(printerId: Int) = throw WearRelayTimeout()
        }
        val hybridTimeout = HybridWearTransport(timeoutRelay, rest)
        assertEquals(7, hybridTimeout.getFleet().queuePending)
        assertEquals(1, restReads.get())
        assertEquals(WearTransportMode.REST, hybridTimeout.lastMode)
        try {
            hybridTimeout.pause(1)
            fail("expected timeout to propagate for command")
        } catch (_: WearRelayTimeout) {
            assertEquals(0, restPauses.get())
        }

        // Unreachable on relay: commands MAY fall back.
        val unreachableRelay = object : StubTransport() {
            override suspend fun pause(printerId: Int) = throw WearRelayUnreachable()
            override suspend fun getServerVersion(): String? = null
        }
        val hybridUnreachable = HybridWearTransport(unreachableRelay, rest)
        hybridUnreachable.pause(1)
        assertEquals(1, restPauses.get())
        // Relay returning null version triggers REST second opinion.
        assertEquals("1.3.1", hybridUnreachable.getServerVersion())
    }

    // --- WearModels ---

    @Test
    fun modelsClassifyHmsPlugsQueueRemovalAndMalformedFleet() {
        val hms = HmsError(code = "0x00010002", attr = 0x05000400L)
        assertTrue(hms.isHmsChannel)
        assertEquals("0500-0400-0001-0002", hms.displayCode)
        assertEquals("0500_0002", hms.shortCode)

        val printErr = HmsError(code = "0x4000", attr = 0x0300L, fullCode = "03004000")
        assertFalse(printErr.isHmsChannel)
        assertEquals("0300-4000", printErr.displayCode)

        val running = PrinterStatus(id = 1, connected = true, state = "RUNNING")
        assertEquals(WearState.PRINTING, classifyPrinter(running) { null })
        val withFault = running.copy(hmsErrors = listOf(HmsError(code = "1", message = "Filament ran out")))
        assertEquals(WearState.ERROR, classifyPrinter(withFault) { null })
        assertEquals(WearState.OFFLINE, classifyPrinter(withFault.copy(connected = false)) { null })

        val plugs = listOf(
            SmartPlug(id = 1, printerId = 1, plugType = "mqtt"),
            SmartPlug(id = 2, printerId = 1, plugType = "homeassistant", controlsPrinterPower = false),
            SmartPlug(id = 3, printerId = 1, plugType = "homeassistant", controlsPrinterPower = true),
            SmartPlug(id = 4, printerId = 1, enabled = false),
        )
        assertEquals(3, SmartPlug.forPrinterCard(plugs, 1)?.id)

        assertEquals(QueueRemoval.CANCEL, queueRemovalFor(QueueItemStatusKind.PENDING, printerBusy = false))
        assertEquals(QueueRemoval.STOP_PRINT, queueRemovalFor(QueueItemStatusKind.PRINTING, printerBusy = true))
        assertEquals(QueueRemoval.STOP_ABANDONED, queueRemovalFor(QueueItemStatusKind.PRINTING, printerBusy = false))
        assertEquals(QueueRemoval.DELETE, queueRemovalFor(QueueItemStatusKind.COMPLETED, printerBusy = false))

        val fleet = WearFleet.fromMap(
            mapOf(
                "queuePending" to 2,
                "printers" to listOf(
                    "garbage",
                    mapOf("printer" to mapOf("name" to "missing-id")),
                    mapOf("printer" to mapOf("id" to 9, "name" to "A1"), "status" to mapOf("connected" to true, "state" to "IDLE")),
                ),
            ),
        )
        assertEquals(1, fleet.printers.size)
        assertEquals(9, fleet.printers.single().printer.id)
    }

    // --- FilamentMapping ---

    @Test
    fun filamentMappingAddressesMatchesBuildsMappingAndChecksCompat() {
        assertEquals(0, FilamentMapping.globalTrayId(0, 0))
        assertEquals(6, FilamentMapping.globalTrayId(1, 2))
        assertEquals(128, FilamentMapping.globalTrayId(128, 0, isHt = true))
        assertEquals(254, FilamentMapping.globalTrayId(254, 0))

        val loaded = listOf(
            LoadedFilament(type = "PLA", color = "#FF0000", amsId = 0, trayId = 0, isHt = false, isExternal = false, globalTrayId = 0, remain = 80),
            LoadedFilament(type = "PLA", color = "#FF0000", amsId = 0, trayId = 1, isHt = false, isExternal = false, globalTrayId = 1, remain = 25),
            LoadedFilament(type = "PETG", color = "#0000FF", amsId = 128, trayId = 0, isHt = true, isExternal = false, globalTrayId = 128),
        )
        assertEquals("A1", FilamentMapping.slotLabel(loaded[0]))
        assertEquals("HT-A", FilamentMapping.slotLabel(loaded[2]))

        val reqs = listOf(
            FilamentRequirement(slotId = 1, type = "PLA", color = "#FF0000FF"),
            FilamentRequirement(slotId = 3, type = "ABS", color = "#000000"),
            FilamentRequirement(slotId = 4, type = "PLA", color = "#00FF00", usedInPlate = false),
        )
        val comps = FilamentMapping.compare(
            requirements = reqs,
            loaded = loaded,
            manual = emptyMap(),
            inventoryGrams = mapOf(0 to 500.0, 1 to 120.0),
            preferLowest = true,
        )
        assertEquals(2, comps.size)
        assertEquals(FilamentMatch.MATCH, comps[0].status)
        assertEquals(1, comps[0].loaded?.globalTrayId)
        assertEquals(FilamentMatch.MISMATCH, comps[1].status)
        assertNull(comps[1].loaded)
        assertEquals(listOf(1, -1, -1), FilamentMapping.buildAmsMapping(comps))

        assertTrue(FilamentMapping.isGcodeCompatible("Bambu Lab X1C", "P1S"))
        assertTrue(FilamentMapping.isGcodeCompatible("C12", "X1"))
        assertFalse(FilamentMapping.isGcodeCompatible("A1 mini", "X1C"))
    }

    // --- Camera / MjpegFrameSplitter ---

    @Test
    fun mjpegSplitterExtractsSplitMarkersAndDropsOversizedFrames() = runBlocking {
        val frames = mutableListOf<ByteArray>()
        val splitter = MjpegFrameSplitter(maxFrameBytes = 10)
        // Frame 1 with SOI split across chunks and multipart garbage around it.
        splitter.feed(byteArrayOf(0x2D, 0x2D, 0xFF.toByte())) { frames.add(it) }
        splitter.feed(byteArrayOf(0xD8.toByte(), 0x01, 0x02, 0xFF.toByte())) { frames.add(it) }
        // EOI split across chunks, followed immediately by an oversized frame (>10 bytes)
        // that must be dropped and then resync on frame 2.
        splitter.feed(
            byteArrayOf(
                0xD9.toByte(),
                0x00,
                0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 9, 0xFF.toByte(), 0xD9.toByte(),
                0xFF.toByte(), 0xD8.toByte(), 0x0A, 0xFF.toByte(), 0xD9.toByte(),
            ),
        ) { frames.add(it) }

        assertEquals(2, frames.size)
        assertEquals(
            listOf(0xFF, 0xD8, 0x01, 0x02, 0xFF, 0xD9),
            frames[0].map { it.toInt() and 0xFF },
        )
        assertEquals(
            listOf(0xFF, 0xD8, 0x0A, 0xFF, 0xD9),
            frames[1].map { it.toInt() and 0xFF },
        )
    }

    @Test
    fun printerHasCameraMatchesProviderAndExternalRules() {
        val bambu = Printer.fromMap(mapOf("id" to 1, "name" to "X1C"))!!
        assertTrue(bambu.hasCamera(connected = true))
        assertTrue(bambu.hasCamera(connected = false))
        assertFalse(bambu.hasExternalCamera)

        val klipperNoCam = Printer.fromMap(mapOf("id" to 2, "name" to "Voron", "provider" to "klipper"))!!
        assertFalse(klipperNoCam.hasCamera(connected = true))

        val klipperWithCam = Printer.fromMap(
            mapOf(
                "id" to 3,
                "name" to "Voron",
                "provider" to "klipper",
                "external_camera_enabled" to true,
                "external_camera_url" to "http://user:pass@10.0.0.5/webcam",
            ),
        )!!
        assertTrue(klipperWithCam.hasExternalCamera)
        assertTrue(klipperWithCam.hasCamera(connected = false))

        val elegoo = Printer.fromMap(mapOf("id" to 4, "name" to "Centauri", "provider" to "elegoo_sdcp"))!!
        assertTrue(elegoo.hasCamera(connected = true))
        assertFalse(elegoo.hasCamera(connected = false))
    }

    @Test
    fun haSelectStatePreservesOrderCasingAndReachability() {
        val state = HaSelectState.fromMap(
            mapOf(
                "id" to 4,
                "name" to "Camera",
                "entity_id" to "select.h3c_live_view_camera",
                "state" to "BirdsEye",
                "options" to listOf("main", "BirdsEye", 123, null),
                "reachable" to true,
            ),
        )!!
        assertEquals(listOf("main", "BirdsEye"), state.options)
        assertEquals("BirdsEye", state.activeOption)
        assertNull(state.copy(state = "birdseye").activeOption)
        assertNull(state.copy(reachable = false).activeOption)
        assertFalse(
            HaSelectState.fromMap(mapOf("id" to 5, "entity_id" to "select.x"))!!.reachable,
        )
        assertNull(HaSelectState.fromMap(mapOf("id" to 6)))
    }
}
