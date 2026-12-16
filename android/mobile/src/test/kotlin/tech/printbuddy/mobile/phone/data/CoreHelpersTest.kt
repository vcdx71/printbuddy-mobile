package tech.printbuddy.mobile.phone.data

import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.net.ClientCert
import tech.printbuddy.mobile.phone.data.net.CustomCa
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.MjpegFrameSplitter
import tech.printbuddy.mobile.phone.data.net.TlsFactory
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.wear.WEAR_RPC_ACK_WAKING
import tech.printbuddy.mobile.phone.wear.WEAR_RPC_VERSION
import tech.printbuddy.mobile.phone.wear.WearQueueOp
import tech.printbuddy.mobile.phone.wear.WearRpcAck
import tech.printbuddy.mobile.phone.wear.WearRpcAction
import tech.printbuddy.mobile.phone.wear.WearRpcRequest
import tech.printbuddy.mobile.phone.wear.WearRpcResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass
import java.io.Serializable
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Calendar
import java.util.Collections
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

class CoreHelpersTest {

    // --- WatchWireCodec ---

    @Test
    fun watchWireCodec_roundTripNestedMapAndNormalizesTypes() {
        val input = linkedMapOf<String, Any?>(
            "str" to "printbuddy",
            "int" to 42,
            "long" to 9_000_000_000L,
            "double" to 3.25,
            "float" to 1.5f,
            "short" to 7.toShort(),
            "byte" to 3.toByte(),
            "bool" to true,
            "dropMe" to null,
            "nested" to mapOf("ok" to "yes", "gone" to null),
            "list" to listOf("a", null, 2.toShort(), 2.5f),
            "emptyMap" to Collections.emptyMap<String, Any>(),
            "emptyList" to Collections.emptyList<Any>(),
            "custom" to StringBuilder("sb"),
        )

        val bytes = WatchWireCodec.encodeMap(input)
        val seenClasses = collectSerializedClassNames(bytes)
        val strictAllowed = setOf(
            "java.util.HashMap",
            "java.util.ArrayList",
            "java.lang.Integer",
            "java.lang.Long",
            "java.lang.Double",
            "java.lang.Boolean",
            "java.lang.Number",
        )
        assertTrue("Unexpected classes: $seenClasses", strictAllowed.containsAll(seenClasses))

        val decoded = WatchWireCodec.decodeMapOrNull(bytes)
        assertNotNull(decoded)
        decoded!!
        assertEquals("printbuddy", decoded["str"])
        assertEquals(42, decoded["int"])
        assertEquals(9_000_000_000L, decoded["long"])
        assertEquals(3.25, decoded["double"])
        assertEquals(1.5, decoded["float"])
        assertEquals(7, decoded["short"])
        assertEquals(3, decoded["byte"])
        assertEquals(true, decoded["bool"])
        assertFalse(decoded.containsKey("dropMe"))
        assertEquals(mapOf("ok" to "yes"), decoded["nested"])
        assertEquals(listOf("a", 2, 2.5), decoded["list"])
        assertEquals(emptyMap<String, Any>(), decoded["emptyMap"])
        assertEquals(emptyList<Any>(), decoded["emptyList"])
        assertEquals("sb", decoded["custom"])
    }

    @Test
    fun watchWireCodec_rejectsDisallowedClassDynamicProxyNonMapAndGarbage() {
        val withFile = javaSerialize(HashMap<String, Any>().apply { put("f", File("/etc/passwd")) })
        assertNull(WatchWireCodec.decodeMapOrNull(withFile))

        val proxy = Proxy.newProxyInstance(
            Runnable::class.java.classLoader,
            arrayOf(Runnable::class.java),
            SerializableHandler(),
        )
        val withProxy = javaSerialize(HashMap<String, Any>().apply { put("p", proxy) })
        assertNull(WatchWireCodec.decodeMapOrNull(withProxy))
        assertNull(WatchWireCodec.decodeMapOrNull(javaSerialize(proxy)))

        assertNull(WatchWireCodec.decodeMapOrNull(javaSerialize(ArrayList(listOf("not", "a", "map")))))
        assertNull(WatchWireCodec.decodeMapOrNull(javaSerialize("plain-string")))
        assertNull(WatchWireCodec.decodeMapOrNull(byteArrayOf(0x01, 0x02, 0x03)))
        assertNull(WatchWireCodec.decodeMapOrNull(ByteArray(0)))
    }

    @Test
    fun watchWireCodec_jsonHelpersRoundTripAndDropJsonNull() {
        val obj = JSONObject()
            .put("a", 1)
            .put("b", JSONObject.NULL)
            .put("c", JSONArray().put("x").put(JSONObject.NULL).put(2))
        val map = WatchWireCodec.jsonToMap(obj)
        assertEquals(mapOf("a" to 1, "c" to listOf("x", 2)), map)

        val back = WatchWireCodec.mapToJson(map + ("ignored" to null))
        assertEquals(1, back.getInt("a"))
        assertFalse(back.has("ignored"))
        assertEquals(2, back.getJSONArray("c").length())
    }

    // --- MjpegFrameSplitter ---

    @Test
    fun mjpegFrameSplitter_feedAndFeedSyncHandleSplitMarkersAndMultipleFrames() = runTest {
        val f1 = jpeg(0x01, 0x02, 0x03)
        val f2 = jpeg(0xAA, 0xBB)

        val syncFrames = mutableListOf<ByteArray>()
        val syncSplitter = MjpegFrameSplitter()
        val combined = byteArrayOf(0x00, 0x11) + f1 + byteArrayOf(0x22) + f2 + byteArrayOf(0x33)
        syncSplitter.feedSync(combined) { syncFrames.add(it) }
        assertEquals(2, syncFrames.size)
        assertArrayEquals(f1, syncFrames[0])
        assertArrayEquals(f2, syncFrames[1])

        // Split SOI (FF | D8) and EOI (FF | D9) across chunk boundaries via suspend feed.
        val asyncFrames = mutableListOf<ByteArray>()
        val asyncSplitter = MjpegFrameSplitter()
        asyncSplitter.feed(byteArrayOf(0x00, 0xFF.toByte())) { asyncFrames.add(it) }
        asyncSplitter.feed(byteArrayOf(0xD8.toByte(), 0x01, 0x02)) { asyncFrames.add(it) }
        asyncSplitter.feed(byteArrayOf(0x03, 0xFF.toByte())) { asyncFrames.add(it) }
        asyncSplitter.feed(byteArrayOf(0xD9.toByte(), 0xFF.toByte())) { asyncFrames.add(it) }
        asyncSplitter.feed(byteArrayOf(0xD8.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xFF.toByte(), 0xD9.toByte())) {
            asyncFrames.add(it)
        }
        assertEquals(2, asyncFrames.size)
        assertArrayEquals(f1, asyncFrames[0])
        assertArrayEquals(f2, asyncFrames[1])
    }

    @Test
    fun mjpegFrameSplitter_dropsOversizedFrameAndResyncs() {
        val splitter = MjpegFrameSplitter(maxFrameBytes = 8)
        val exact = jpeg(1, 2, 3, 4) // 8 bytes total
        val tooBig = jpeg(1, 2, 3, 4, 5) // 9 bytes total
        val recovery = jpeg(9)

        val frames = mutableListOf<ByteArray>()
        splitter.feedSync(exact + tooBig + recovery) { frames.add(it) }
        assertEquals(2, frames.size)
        assertArrayEquals(exact, frames[0])
        assertArrayEquals(recovery, frames[1])

        // Also test overflow split across chunks (mid-frame drop before EOI).
        frames.clear()
        splitter.feedSync(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5)) { frames.add(it) }
        splitter.feedSync(byteArrayOf(6, 7, 0xFF.toByte(), 0xD9.toByte())) { frames.add(it) }
        splitter.feedSync(recovery) { frames.add(it) }
        assertEquals(1, frames.size)
        assertArrayEquals(recovery, frames[0])

        assertThrows(IllegalArgumentException::class.java) { MjpegFrameSplitter(maxFrameBytes = 0) }
        assertThrows(IllegalArgumentException::class.java) {
            splitter.feedSync(ByteArray(2), count = 3) {}
        }
    }

    @Test
    fun mjpegFrameSplitter_reusedCallerBufferSafetyAndReset() {
        val splitter = MjpegFrameSplitter()
        val buf = ByteArray(16)
        val frames = mutableListOf<ByteArray>()

        // Write first half of frame into buf, feed with count, then overwrite buf.
        val part1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x10, 0x20)
        System.arraycopy(part1, 0, buf, 0, part1.size)
        splitter.feedSync(buf, part1.size) { frames.add(it) }
        buf.fill(0x55)

        val part2 = byteArrayOf(0x30, 0xFF.toByte(), 0xD9.toByte())
        System.arraycopy(part2, 0, buf, 0, part2.size)
        splitter.feedSync(buf, part2.size) { frames.add(it) }
        buf.fill(0x77)

        assertEquals(1, frames.size)
        assertArrayEquals(jpeg(0x10, 0x20, 0x30), frames[0])

        // Partial frame + dangling 0xFF cleared by reset().
        frames.clear()
        splitter.feedSync(byteArrayOf(0xFF.toByte())) { frames.add(it) }
        splitter.reset()
        splitter.feedSync(byteArrayOf(0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())) { frames.add(it) }
        assertTrue(frames.isEmpty())
    }

    // --- DateTimeUtils ---

    @Test
    fun dateTimeUtils_parsesUtcQuirksAndFractionalSeconds() {
        val expectedBase = utcMillis(2026, 7, 30, 11, 42, 9, 0)
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09Z"))
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09"))
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30 11:42:09"))
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09+00:00Z"))
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30T13:42:09+02:00Z"))
        assertEquals(expectedBase, DateTimeUtils.parseUtcEpochMillis("2026-07-30T06:42:09-0500"))

        assertEquals(
            utcMillis(2026, 7, 30, 11, 42, 9, 451),
            DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09.451817Z"),
        )
        assertEquals(
            utcMillis(2026, 7, 30, 11, 42, 9, 500),
            DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09.5"),
        )
        assertEquals(
            utcMillis(2026, 7, 30, 11, 42, 9, 50),
            DateTimeUtils.parseUtcEpochMillis("2026-07-30T11:42:09.05Z"),
        )

        assertNull(DateTimeUtils.parseUtcEpochMillis(null))
        assertNull(DateTimeUtils.parseUtcEpochMillis(""))
        assertNull(DateTimeUtils.parseUtcEpochMillis("   "))
        assertNull(DateTimeUtils.parseUtcEpochMillis("not-a-date"))
        assertNull(DateTimeUtils.parseUtcEpochMillis("2026-02-30T00:00:00Z"))
        assertNull(DateTimeUtils.parseUtcEpochMillis("2026-07-30T10:00:00+25:00"))

        assertEquals("2026-07-30T11:42:09", DateTimeUtils.formatNaiveUtcIso(expectedBase + 999L))

        val ny = TimeZone.getTimeZone("America/New_York")
        val calMs = DateTimeUtils.parseCalendarDateMillis("2026-07-30", ny)
        assertNotNull(calMs)
        val cal = GregorianCalendar(ny, Locale.US).apply { timeInMillis = calMs!! }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.JULY, cal.get(Calendar.MONTH))
        assertEquals(30, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun dateTimeUtils_formatsDurationsAndRelativeTimes() {
        assertEquals("0s", DateTimeUtils.formatDurationSeconds(-5))
        assertEquals("0s", DateTimeUtils.formatDurationSeconds(0))
        assertEquals("45s", DateTimeUtils.formatDurationSeconds(45))
        assertEquals("1m", DateTimeUtils.formatDurationSeconds(60))
        assertEquals("12m", DateTimeUtils.formatDurationSeconds(12 * 60 + 34))
        assertEquals("1h", DateTimeUtils.formatDurationSeconds(3_600))
        assertEquals("1h 23m", DateTimeUtils.formatDurationSeconds(3_600 + 23 * 60))
        assertEquals("1d", DateTimeUtils.formatDurationSeconds(86_400))
        assertEquals("2d 4h", DateTimeUtils.formatDurationSeconds(2 * 86_400 + 4 * 3_600))
        assertEquals("1m", DateTimeUtils.formatDurationMillis(90_000))

        val now = 1_000_000_000_000L
        assertEquals("just now", DateTimeUtils.formatRelativeTime(now - 30_000L, now))
        assertEquals("just now", DateTimeUtils.formatRelativeTime(now + 30_000L, now))
        assertEquals("5m ago", DateTimeUtils.formatRelativeTime(now - 5 * 60_000L, now))
        assertEquals("59m ago", DateTimeUtils.formatRelativeTime(now - 3_599_000L, now))
        assertEquals("2h ago", DateTimeUtils.formatRelativeTime(now - 2 * 3_600_000L, now))
        assertEquals("3d ago", DateTimeUtils.formatRelativeTime(now - 3 * 86_400_000L, now))
        assertEquals("in 2h", DateTimeUtils.formatRelativeTime(now + 2 * 3_600_000L, now))
    }

    // --- WearRpcModels ---

    @Test
    fun wearRpcModels_all15ActionsAnd14QueueOps() {
        val expectedActions = setOf(
            "getFleet", "getServerVersion", "pause", "resume", "stop", "clearPlate",
            "startNext", "hmsClear", "hmsAction", "getPlug", "plugOn", "plugOff",
            "queueRead", "queueWrite", "queueDuplicate",
        )
        assertEquals(15, WearRpcAction.entries.size)
        assertEquals(expectedActions, WearRpcAction.entries.map { it.wireName }.toSet())
        for (action in WearRpcAction.entries) {
            assertEquals(action, WearRpcAction.fromWire(action.wireName))
        }
        assertNull(WearRpcAction.fromWire("unknown"))
        assertNull(WearRpcAction.fromWire(null))

        val expectedOps = setOf(
            "list", "history", "mapping", "reorder", "start", "saveMapping",
            "cancel", "stop", "delete", "duplicate", "resumePrinter",
            "resumeModel", "clearHistory", "rereadAms",
        )
        assertEquals(14, WearQueueOp.entries.size)
        assertEquals(expectedOps, WearQueueOp.entries.map { it.wireName }.toSet())
        for (op in WearQueueOp.entries) {
            assertEquals(op, WearQueueOp.fromWire(op.wireName))
            val expectedRpc = when {
                op.isRead -> WearRpcAction.QUEUE_READ
                op == WearQueueOp.DUPLICATE -> WearRpcAction.QUEUE_DUPLICATE
                else -> WearRpcAction.QUEUE_WRITE
            }
            assertEquals(expectedRpc, op.rpcAction())
        }
        assertNull(WearQueueOp.fromWire("unknown"))
    }

    @Test
    fun wearRpcModels_wakeGuardAndVersionPreservation() {
        val destructive = setOf(WearRpcAction.START_NEXT, WearRpcAction.QUEUE_DUPLICATE)
        for (action in WearRpcAction.entries) {
            val v1 = WearRpcRequest(id = "r1", action = action, version = 1)
            val v2 = WearRpcRequest(id = "r2", action = action, version = 2)
            assertEquals(action.wireName, action !in destructive, v1.mayRunOnWake)
            assertTrue(action.wireName, v2.mayRunOnWake)
        }

        val v1Decoded = WearRpcRequest.decode(
            mapOf(
                "v" to 1,
                "kind" to "req",
                "id" to "abc",
                "action" to "startNext",
                "printerId" to 3L,
                "printError" to "   ",
                "hmsAction" to "RESUME_PRINTING",
            ),
        )
        assertNotNull(v1Decoded)
        v1Decoded!!
        assertEquals(1, v1Decoded.version)
        assertFalse(v1Decoded.mayRunOnWake)
        assertEquals(3, v1Decoded.printerId)
        assertNull(v1Decoded.printError)
        assertEquals("RESUME_PRINTING", v1Decoded.hmsAction)
        assertEquals(1, v1Decoded.encode()["v"])

        // Absent version defaults conservatively to v1.
        val missingV = WearRpcRequest.decode(
            mapOf("kind" to "req", "id" to "abc", "action" to "queueDuplicate"),
        )
        assertEquals(1, missingV?.version)
        assertEquals(false, missingV?.mayRunOnWake)

        // Rejects non-requests, blank id, unknown action.
        assertNull(WearRpcRequest.decode(mapOf("kind" to "res", "id" to "abc", "action" to "pause")))
        assertNull(WearRpcRequest.decode(mapOf("kind" to "req", "id" to "", "action" to "pause")))
        assertNull(WearRpcRequest.decode(mapOf("kind" to "req", "id" to "abc", "action" to "nope")))
    }

    @Test
    fun wearRpcModels_responseAndAckRoundTrip() {
        val okEncoded = WearRpcResponse.ok("id-1", mapOf("version" to "0.2.5", "drop" to null)).encode()
        assertEquals(WEAR_RPC_VERSION, okEncoded["v"])
        assertEquals("res", okEncoded["kind"])
        assertEquals(true, okEncoded["ok"])
        val okDecoded = WearRpcResponse.decode(okEncoded)
        assertEquals(WearRpcResponse.ok("id-1", mapOf("version" to "0.2.5")), okDecoded)

        val failEncoded = WearRpcResponse.failure("id-2", "forbidden", "missing printers:control").encode()
        val failDecoded = WearRpcResponse.decode(failEncoded)
        assertEquals(
            WearRpcResponse.failure("id-2", "forbidden", "missing printers:control"),
            failDecoded,
        )

        val failBlankReason = WearRpcResponse.failure("id-3", "offline", "").encode()
        assertFalse(failBlankReason.containsKey("reason"))

        val ackEncoded = WearRpcAck("id-4").encode()
        assertEquals(WEAR_RPC_VERSION, ackEncoded["v"])
        assertEquals("ack", ackEncoded["kind"])
        assertEquals(WEAR_RPC_ACK_WAKING, ackEncoded["state"])
        assertEquals(WearRpcAck("id-4", WEAR_RPC_ACK_WAKING), WearRpcAck.decode(ackEncoded))
    }

    // --- TlsFactory ---

    @Test
    fun tlsFactory_rejectsEmptyPemAndRedactsSecretsInToString() {
        assertThrows(IllegalArgumentException::class.java) {
            TlsFactory.buildTrustManager(CustomCa("empty", "   "))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TlsFactory.buildKeyManagers(ClientCert("bad", "!!!not-base64!!!", "pw"))
        }
        val defaultTm = TlsFactory.buildTrustManager(null)
        assertTrue(defaultTm.acceptedIssuers.isNotEmpty())

        val ca = CustomCa("homelab", "-----BEGIN CERTIFICATE-----SECRET_PEM-----END CERTIFICATE-----")
        assertTrue(ca.toString().contains("homelab"))
        assertFalse(ca.toString().contains("SECRET_PEM"))

        val cert = ClientCert("pixel", "U0VDUkVUX1AxMg==", "hunter2-password")
        assertTrue(cert.toString().contains("pixel"))
        assertFalse(cert.toString().contains("U0VDUkVUX1AxMg=="))
        assertFalse(cert.toString().contains("hunter2-password"))
    }

    // --- Helpers ---

    private fun jpeg(vararg body: Int): ByteArray = ByteArray(body.size + 4).apply {
        this[0] = 0xFF.toByte()
        this[1] = 0xD8.toByte()
        body.forEachIndexed { idx, value -> this[idx + 2] = value.toByte() }
        this[body.size + 2] = 0xFF.toByte()
        this[body.size + 3] = 0xD9.toByte()
    }

    private fun utcMillis(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int, ms: Int): Long =
        GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(y, m - 1, d, h, min, s)
            set(Calendar.MILLISECOND, ms)
        }.timeInMillis

    private fun javaSerialize(obj: Any): ByteArray = ByteArrayOutputStream().use { out ->
        ObjectOutputStream(out).use { it.writeObject(obj) }
        out.toByteArray()
    }

    private fun collectSerializedClassNames(bytes: ByteArray): Set<String> {
        val seen = LinkedHashSet<String>()
        object : ObjectInputStream(ByteArrayInputStream(bytes)) {
            override fun resolveClass(desc: ObjectStreamClass): Class<*> {
                seen.add(desc.name)
                return super.resolveClass(desc)
            }
        }.use { it.readObject() }
        return seen
    }

    private class SerializableHandler : InvocationHandler, Serializable {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any>?): Any? = null

        companion object {
            private const val serialVersionUID = 1L
        }
    }
}
