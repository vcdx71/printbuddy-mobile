package tech.printbuddy.mobile.phone.data

import okio.ByteString.Companion.decodeBase64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tech.printbuddy.mobile.SharedImportPayload
import tech.printbuddy.mobile.phone.data.net.PairingParseResult
import tech.printbuddy.mobile.phone.data.net.PairingPayloadParser
import tech.printbuddy.mobile.phone.data.net.PairingSource
import tech.printbuddy.mobile.phone.data.nfc.CborDecoder
import tech.printbuddy.mobile.phone.data.nfc.CborFormatException
import tech.printbuddy.mobile.phone.data.nfc.CborValue
import tech.printbuddy.mobile.phone.data.nfc.OPENPRINTTAG_DATA_ORIGIN
import tech.printbuddy.mobile.phone.data.nfc.OpenPrintTagParser
import java.io.ByteArrayOutputStream

class PairingAndOpenPrintTagTest {

    // -------------------------------------------------------------------------
    // QR code pairing parser
    // -------------------------------------------------------------------------

    @Test
    fun parsesPrintbuddyPairUri() {
        val raw = "printbuddy://pair?server=https%3A%2F%2Fprintbuddy.example.com%2Fapp%2Fapi%2Fv1&key=pb_live_abc%2B123%3D"
        val res = PairingPayloadParser.parse(raw)
        assertTrue(res is PairingParseResult.Valid)
        val payload = (res as PairingParseResult.Valid).payload
        assertEquals(PairingSource.PAIR_URI, payload.source)
        assertEquals("https://printbuddy.example.com/app", payload.serverUrl)
        assertEquals("pb_live_abc+123=", payload.apiKey)
        assertEquals("printbuddy.example.com", payload.hostDisplay)
        assertTrue(payload.isHttps)
        assertFalse(payload.isLoopbackHost)
        assertFalse("toString must never leak API key", payload.toString().contains("pb_live_abc"))
    }

    @Test
    fun parsesPrintbuddyConfigV1Uri() {
        val raw = "printbuddy://config?v=1&url=http%3A%2F%2F10.0.1.50%3A8000%2F&key=pb_key_999"
        val res = PairingPayloadParser.parse(raw)
        assertTrue(res is PairingParseResult.Valid)
        val payload = (res as PairingParseResult.Valid).payload
        assertEquals(PairingSource.CONFIG_URI, payload.source)
        assertEquals("http://10.0.1.50:8000", payload.serverUrl)
        assertEquals("pb_key_999", payload.apiKey)
        assertEquals("10.0.1.50:8000", payload.hostDisplay)
        assertFalse(payload.isHttps)
        assertFalse(payload.isLoopbackHost)
    }

    @Test
    fun detectsLoopbackPairingHost() {
        val raw = "printbuddy://pair?server=http%3A%2F%2Flocalhost%3A8000&key=pb_key"
        val res = PairingPayloadParser.parse(raw) as PairingParseResult.Valid
        assertTrue(res.payload.isLoopbackHost)
        assertEquals("localhost:8000", res.payload.hostDisplay)
    }

    @Test
    fun rejectsUnsupportedConfigVersionAndInvalidPayloads() {
        assertTrue(PairingPayloadParser.parse("") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://config?v=2&url=https://pb.example&key=abc") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?server=https://pb.example") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?key=abc") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?server=javascript:alert(1)&key=abc") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?server=file:///etc/passwd&key=abc") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?server=https://user:pass@pb.example&key=abc") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://pair?server=https://pb.example&key=bad%20key") is PairingParseResult.Invalid)
        assertTrue(PairingPayloadParser.parse("printbuddy://other?server=https://pb.example&key=abc") is PairingParseResult.Invalid)
        // Oversized pairing payloads (> 4096 chars) must be rejected intact rather than truncated.
        val oversizedKey = "a".repeat(4_100)
        assertTrue(
            PairingPayloadParser.parse("printbuddy://pair?server=https://pb.example&key=$oversizedKey") is PairingParseResult.Invalid,
        )
        // Bare URL rejected unless explicitly allowed.
        assertTrue(PairingPayloadParser.parse("https://pb.example.com", allowBareServerUrl = false) is PairingParseResult.Invalid)
        val bare = PairingPayloadParser.parse("https://pb.example.com/", allowBareServerUrl = true) as PairingParseResult.Valid
        assertEquals(PairingSource.SERVER_URL, bare.payload.source)
        assertEquals("https://pb.example.com", bare.payload.serverUrl)
        assertNull(bare.payload.apiKey)
    }

    @Test
    fun sharedImportPayloadRedactsPairingSecret() {
        val payload = SharedImportPayload(
            pairingUri = "printbuddy://pair?server=https://pb.example&key=SUPER_SECRET_KEY",
        )
        assertFalse(payload.toString().contains("SUPER_SECRET_KEY"))
        assertTrue(payload.toString().contains("hasPairing=true"))
    }

    // -------------------------------------------------------------------------
    // CBOR decoder
    // -------------------------------------------------------------------------

    @Test
    fun decodesCborPrimitivesFloatsAndIndefiniteContainers() {
        // Half-precision float 1.5 = 0xF9 0x3E 0x00
        val half = CborDecoder.decodeOne(byteArrayOf(0xF9.toByte(), 0x3E, 0x00))
        assertEquals(1.5, half.value.asDoubleOrNull()!!, 1e-6)
        assertEquals(3, half.nextOffset)

        // Negative int -100 = 0x38 0x63 (-1 - 99)
        val neg = CborDecoder.decodeOne(byteArrayOf(0x38, 0x63))
        assertEquals(-100L, neg.value.asLongOrNull())

        // Indefinite map { 0: "hi", 1: [true, null] }
        val mapBytes = byteArrayOf(
            0xBF.toByte(),
            0x00, 0x62, 'h'.code.toByte(), 'i'.code.toByte(),
            0x01, 0x9F.toByte(), 0xF5.toByte(), 0xF6.toByte(), 0xFF.toByte(),
            0xFF.toByte(),
        )
        val decoded = CborDecoder.decodeOne(mapBytes)
        assertEquals(mapBytes.size, decoded.nextOffset)
        val map = decoded.value.asMapOrNull()!!
        assertEquals("hi", map.getIntKey(0)?.asTextOrNull())
        val arr = map.getIntKey(1)?.asArrayOrNull()!!
        assertEquals(2, arr.size)
        assertEquals(CborValue.BoolValue(true), arr[0])
        assertEquals(CborValue.NullValue, arr[1])
    }

    @Test
    fun rejectsMalformedAndDeeplyNestedCbor() {
        // Truncated text string
        try {
            CborDecoder.decodeOne(byteArrayOf(0x65, 'a'.code.toByte(), 'b'.code.toByte()))
            fail("Expected CborFormatException")
        } catch (_: CborFormatException) {
            // expected
        }

        // Excessive nesting depth
        val deep = ByteArray(40) { 0x81.toByte() }
        try {
            CborDecoder.decodeOne(deep)
            fail("Expected CborFormatException")
        } catch (_: CborFormatException) {
            // expected
        }
    }

    // -------------------------------------------------------------------------
    // OpenPrintTag parser (official prusa3d/OpenPrintTag sample_tag.bin + edge cases)
    // -------------------------------------------------------------------------

    @Test
    fun parsesOfficialPrusaSampleTagBinary() {
        // Official binary fixture from prusa3d/OpenPrintTag docs_src/sample_data/sample_tag.bin
        val sampleBase64 = (
            "4UAmAQP/ASfCHAAAAQVhcHBsaWNhdGlvbi92bmQub3BlbnByaW50dGFnoQIY" +
                "4r8AUEc7uM3hKUW4n8/aHDrdnEcHYTEIAAkACnBQTEEgR2FsYXh5IEJsYWNr" +
                "C2lQcnVzYW1lbnQOGmessxoQGQPoERkD9BIYZBNDPT49GBv5MmYYHJ8X/xgi" +
                "GM0YIxjcGCQYqhglGCgYJhg8GCgYKBgpFBgqGEv/AAAAAAAAAAAAAAAAAAAA" +
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAKAA" +
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA/g=="
            )
        val memory = sampleBase64.decodeBase64()!!.toByteArray()

        val parsed = OpenPrintTagParser.parseType5TagMemory(
            memory = memory,
            tagUidHex = "E0040108662F6FBC",
        )
        assertNotNull(parsed)
        parsed!!

        assertEquals("E0040108662F6FBC", parsed.tagUid)
        assertEquals("473bb8cd-e129-45b8-9fcf-da1c3add9c47", parsed.instanceUuid)
        assertEquals("FFF", parsed.materialClass)
        assertEquals("PLA", parsed.materialType)
        assertEquals("Prusament", parsed.brandName)
        assertEquals("PLA Galaxy Black", parsed.materialName)
        assertEquals("3D3E3DFF", parsed.primaryColorRgba)
        assertEquals(1000.0, parsed.nominalWeightGrams!!, 0.01)
        assertEquals(1012.0, parsed.actualWeightGrams!!, 0.01)
        assertEquals(1012.0, parsed.fullWeightGrams!!, 0.01)
        assertEquals(1012.0, parsed.remainingWeightGrams!!, 0.01)
        assertEquals(100.0, parsed.emptyContainerWeightGrams!!, 0.01)
        assertEquals(205, parsed.minPrintTempC)
        assertEquals(220, parsed.maxPrintTempC)
        assertEquals(40, parsed.minBedTempC)
        assertEquals(60, parsed.maxBedTempC)
        assertEquals(listOf("Glitter"), parsed.tags)
        assertEquals(0.2, parsed.transmissionDistance!!, 0.01)

        val prefill = parsed.toSpoolPrefill()
        assertEquals("Prusament", prefill.brand)
        assertEquals("PLA", prefill.material)
        assertEquals("Glitter", prefill.subtype)
        assertEquals("Galaxy Black", prefill.colorName)
        assertEquals("3D3E3DFF", prefill.rgba)
        assertEquals(1012, prefill.labelWeight)
        assertEquals(1012.0, prefill.remainingWeight!!, 0.01)
        assertEquals(100, prefill.coreWeight)
        assertEquals(205, prefill.nozzleTempMin)
        assertEquals(220, prefill.nozzleTempMax)
        assertEquals("E0040108662F6FBC", prefill.tagUid)
        assertEquals(OPENPRINTTAG_DATA_ORIGIN, prefill.dataOrigin)
        assertTrue(prefill.note!!.contains("Bed 40–60 °C"))
    }

    @Test
    fun parsesAuxConsumedWeightLocationAndSurvivesCorruptAux() {
        // Meta: { 2: 40 } (aux starts at payload offset 40)
        // Main (offset 4): { 8: 0 (FFF), 9: 1 (PETG), 11: "Bambu", 16: 1000, 19: b'\x11\x22\x33\xCC' }
        val mainBytes = ByteArrayOutputStream().apply {
            write(0xA5) // 5-entry map
            write(0x08); write(0x00) // material_class = FFF
            write(0x09); write(0x01) // material_type = PETG
            write(0x0B); write(0x65); write("Bambu".toByteArray())
            write(0x10); write(0x19); write(0x03); write(0xE8) // nominal_netto_full_weight = 1000
            write(0x13); write(0x44); write(0x11); write(0x22); write(0x33); write(0xCC) // RGBA color
        }.toByteArray()

        // Aux (offset 40): { 0: 250 (consumed_weight), 4: "DryBox 1" }
        val auxBytes = ByteArrayOutputStream().apply {
            write(0xA2)
            write(0x00); write(0x18); write(0xFA) // consumed_weight = 250
            write(0x04); write(0x68); write("DryBox 1".toByteArray())
        }.toByteArray()

        val payload = ByteArray(64)
        // Meta = { 2: 40 } -> A1 02 18 28
        payload[0] = 0xA1.toByte()
        payload[1] = 0x02
        payload[2] = 0x18
        payload[3] = 40
        System.arraycopy(mainBytes, 0, payload, 4, mainBytes.size)
        System.arraycopy(auxBytes, 0, payload, 40, auxBytes.size)

        val parsed = OpenPrintTagParser.parseNdefPayload(payload, tagUidHex = "04AABBCCDD1122")!!
        assertEquals("PETG", parsed.materialType)
        assertEquals("Bambu", parsed.brandName)
        assertEquals("112233CC", parsed.primaryColorRgba)
        assertEquals(1000.0, parsed.fullWeightGrams!!, 0.01)
        assertEquals(250.0, parsed.consumedWeightGrams!!, 0.01)
        assertEquals(750.0, parsed.remainingWeightGrams!!, 0.01)
        assertEquals("DryBox 1", parsed.storageLocation)

        // Corrupt aux bytes must still allow reading main region.
        payload[40] = 0xFF.toByte()
        val withCorruptAux = OpenPrintTagParser.parseNdefPayload(payload)!!
        assertEquals("PETG", withCorruptAux.materialType)
        assertNull(withCorruptAux.consumedWeightGrams)
        assertEquals(1000.0, withCorruptAux.remainingWeightGrams!!, 0.01)
    }

    @Test
    fun normalizesNfcVLsbFirstUidAndKeepsNfcAMsbFirst() {
        // Android NfcV tag.id returns ISO 15693 UID LSB-first (0xE0 at index 7).
        val nfcVRaw = byteArrayOf(
            0xBC.toByte(), 0x6F, 0x2F, 0x66, 0x08, 0x01, 0x04, 0xE0.toByte(),
        )
        assertEquals(
            "E0040108662F6FBC",
            OpenPrintTagParser.normalizeNfcUidBytes(nfcVRaw, isNfcV = true),
        )
        // Even when serial LSB is also 0xE0, Android NfcV LSB-first tag.id must still reverse.
        val nfcVBothE0 = byteArrayOf(
            0xE0.toByte(), 0x11, 0x22, 0x33, 0x44, 0x55, 0x04, 0xE0.toByte(),
        )
        assertEquals(
            "E0045544332211E0",
            OpenPrintTagParser.normalizeNfcUidBytes(nfcVBothE0, isNfcV = true),
        )
        // Non-E0-ending 8-byte NfcV ID (already MSB-first synthetic input) stays unchanged.
        val nfcVMsb = byteArrayOf(
            0xE0.toByte(), 0x04, 0x01, 0x08, 0x66, 0x2F, 0x6F, 0xBC.toByte(),
        )
        assertEquals(
            "E0040108662F6FBC",
            OpenPrintTagParser.normalizeNfcUidBytes(nfcVMsb, isNfcV = true),
        )
        // ISO 14443A 7-byte UID stays MSB-first.
        val nfcARaw = byteArrayOf(0x04, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte(), 0xD4.toByte(), 0xE5.toByte(), 0xF6.toByte())
        assertEquals(
            "04A1B2C3D4E5F6",
            OpenPrintTagParser.normalizeNfcUidBytes(nfcARaw, isNfcV = false),
        )
    }

    @Test
    fun extractsOpenPrintTagRecordFromMultiRecordNdefMessage() {
        // Record 1: short well-known URI record (MB=1, ME=0, SR=1, TNF=1 -> 0x91)
        // Record 2: short MIME record "application/vnd.openprinttag" (MB=0, ME=1, SR=1, TNF=2 -> 0x52)
        val mimeBytes = OpenPrintTagParser.MIME_TYPE.toByteArray(Charsets.US_ASCII)
        val optPayload = byteArrayOf(
            0xA0.toByte(), // empty meta map {}
            0xA2.toByte(), 0x08, 0x00, 0x09, 0x03, // main: { 8: FFF, 9: ABS }
        )
        val ndef = ByteArrayOutputStream().apply {
            // URI record: type="U", payload="\x04prusa3d.com"
            val uriPayload = byteArrayOf(0x04) + "prusa3d.com".toByteArray(Charsets.US_ASCII)
            write(0x91); write(1); write(uriPayload.size); write('U'.code); write(uriPayload)
            // OPT record
            write(0x52); write(mimeBytes.size); write(optPayload.size); write(mimeBytes); write(optPayload)
        }.toByteArray()

        val extracted = OpenPrintTagParser.extractPayloadFromNdefMessage(ndef)
        assertNotNull(extracted)
        val parsed = OpenPrintTagParser.parseNdefPayload(extracted!!)!!
        assertEquals("FFF", parsed.materialClass)
        assertEquals("ABS", parsed.materialType)
    }

    @Test
    fun distinguishesFourByteAndEightByteE2Type5CapabilityContainers() {
        val mimeBytes = OpenPrintTagParser.MIME_TYPE.toByteArray(Charsets.US_ASCII)
        val optPayload = byteArrayOf(
            0xA0.toByte(), // empty meta {}
            0xA2.toByte(), 0x08, 0x00, 0x09, 0x01, // main: { 8: FFF, 9: PETG }
        )
        val ndefRecord = ByteArrayOutputStream().apply {
            write(0xD2) // MB=1, ME=1, SR=1, TNF=2 (MIME)
            write(mimeBytes.size)
            write(optPayload.size)
            write(mimeBytes)
            write(optPayload)
        }.toByteArray()

        // 4-byte 0xE2 CC (byte 2 MLEN = 0x20 != 0 -> NDEF TLV starts at offset 4)
        val fourByteE2 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0xE2.toByte(), 0x40, 0x20, 0x01))
            write(0x03); write(ndefRecord.size); write(ndefRecord); write(0xFE)
        }.toByteArray()
        assertEquals(4, OpenPrintTagParser.type5CapabilityContainerLength(fourByteE2))
        val parsed4 = OpenPrintTagParser.parseType5TagMemory(fourByteE2)
        assertNotNull(parsed4)
        assertEquals("PETG", parsed4!!.materialType)

        // 8-byte 0xE2 CC (byte 2 MLEN = 0x00 -> NDEF TLV starts at offset 8)
        val eightByteE2 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0xE2.toByte(), 0x40, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00))
            write(0x03); write(ndefRecord.size); write(ndefRecord); write(0xFE)
        }.toByteArray()
        assertEquals(8, OpenPrintTagParser.type5CapabilityContainerLength(eightByteE2))
        val parsed8 = OpenPrintTagParser.parseType5TagMemory(eightByteE2)
        assertNotNull(parsed8)
        assertEquals("PETG", parsed8!!.materialType)
    }

    @Test
    fun promotesFirstSecondaryColorWhenPrimaryColorIsOmitted() {
        // Coextruded spool without primary_color (key 19), with secondary_color_0 (20) & secondary_color_1 (21)
        val payload = ByteArrayOutputStream().apply {
            write(0xA0) // meta {}
            write(0xA4) // 4-entry main map
            write(0x08); write(0x00) // FFF
            write(0x09); write(0x00) // PLA
            write(0x14); write(0x43); write(0xFF); write(0x00); write(0x00) // secondary_0 = red
            write(0x15); write(0x43); write(0x00); write(0x00); write(0xFF) // secondary_1 = blue
        }.toByteArray()

        val parsed = OpenPrintTagParser.parseNdefPayload(payload)!!
        assertNull(parsed.primaryColorRgba)
        assertEquals(listOf("FF0000FF", "0000FFFF"), parsed.secondaryColorsRgba)
        val prefill = parsed.toSpoolPrefill()
        assertEquals("FF0000FF", prefill.rgba)
        assertEquals("0000FFFF", prefill.extraColors)
    }
}
