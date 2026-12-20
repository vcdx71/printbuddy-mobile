package tech.printbuddy.mobile.phone.data.nfc

import android.app.Activity
import android.content.Context
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NfcV
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Availability of Android NFC hardware and system setting. */
enum class NfcAvailability {
    AVAILABLE,
    DISABLED,
    UNSUPPORTED,
}

/** Outcome of scanning one physical NFC tag. */
sealed interface NfcScanResult {
    data class OpenPrintTag(val data: OpenPrintTagData) : NfcScanResult
    data class NonOpenPrintTag(val tagUid: String?) : NfcScanResult
    data class ReadError(val message: String) : NfcScanResult
}

/**
 * Android NFC reader-mode wrapper for scanning OpenPrintTag filament spools.
 *
 * Uses [NfcAdapter.enableReaderMode] only while the scan sheet is visible
 * (supports ISO 15693 `NfcV` chips such as ICODE SLIX2 on Prusament as well as
 * ISO 14443A `Ndef` tags such as NTAG215/216). Tries Android's `Ndef` tech
 * first, then falls back to raw ISO 15693 `NfcV` block reads when `Ndef` is not
 * exposed by the controller.
 */
object OpenPrintTagNfcReader {
    private const val MAX_NFCV_BYTES = 4_096
    private const val NFCV_FLAG_ADDRESSED = 0x22.toByte()
    private const val NFCV_FLAG_UNADDRESSED = 0x02.toByte()
    private const val NFCV_CMD_READ_SINGLE_BLOCK = 0x20.toByte()
    private const val NFCV_CMD_EXT_READ_SINGLE_BLOCK = 0x30.toByte()

    private const val READER_FLAGS =
        NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V

    fun availability(context: Context): NfcAvailability {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return NfcAvailability.UNSUPPORTED
        return if (adapter.isEnabled) NfcAvailability.AVAILABLE else NfcAvailability.DISABLED
    }

    /**
     * Enables NFC reader mode on [activity], invoking [onTag] on a binder thread
     * whenever a tag enters the field. Returns `true` if reader mode started.
     */
    fun enable(activity: Activity, onTag: (Tag) -> Unit): Boolean {
        val adapter = NfcAdapter.getDefaultAdapter(activity) ?: return false
        if (!adapter.isEnabled) return false
        return try {
            adapter.enableReaderMode(activity, { tag -> onTag(tag) }, READER_FLAGS, null)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun disable(activity: Activity) {
        val adapter = NfcAdapter.getDefaultAdapter(activity) ?: return
        runCatching { adapter.disableReaderMode(activity) }
    }

    /**
     * Blocking tag read — MUST be called on a background thread (`Dispatchers.IO`).
     */
    fun readTag(tag: Tag): NfcScanResult {
        val hasNfcV = NfcV.get(tag) != null
        val uidHex = OpenPrintTagParser.normalizeNfcUidBytes(tag.id, isNfcV = hasNfcV)

        // 1. Standard Android NDEF tech (covers NTAG21x and most ICODE SLIX2 devices).
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            val ndefResult = readViaNdef(ndef, uidHex)
            if (ndefResult is NfcScanResult.OpenPrintTag) return ndefResult
            // If NDEF failed or was empty on an NfcV tag, still try raw Type 5 read below.
            if (!hasNfcV) return ndefResult
        }

        // 2. Raw ISO 15693 (NFC Forum Type 5) block read fallback for SLIX2 / ST25TV.
        val nfcv = NfcV.get(tag)
        if (nfcv != null) {
            return readViaNfcV(nfcv, tag.id, uidHex)
        }

        return NfcScanResult.NonOpenPrintTag(uidHex)
    }

    private fun readViaNdef(ndef: Ndef, uidHex: String?): NfcScanResult {
        var sawIoError = false
        val message = try {
            ndef.connect()
            ndef.ndefMessage ?: ndef.cachedNdefMessage
        } catch (_: IOException) {
            sawIoError = true
            ndef.cachedNdefMessage
        } catch (_: Throwable) {
            ndef.cachedNdefMessage
        } finally {
            runCatching { ndef.close() }
        }

        if (message == null) {
            return if (sawIoError) {
                NfcScanResult.ReadError("Tag moved too quickly. Hold the spool steady against the back of your phone.")
            } else {
                NfcScanResult.NonOpenPrintTag(uidHex)
            }
        }

        for (record in message.records) {
            if (record.tnf == NdefRecord.TNF_MIME_MEDIA) {
                val type = String(record.type, Charsets.US_ASCII)
                if (type.equals(OpenPrintTagParser.MIME_TYPE, ignoreCase = true)) {
                    val parsed = OpenPrintTagParser.parseNdefPayload(record.payload, tagUidHex = uidHex)
                    return if (parsed != null) {
                        NfcScanResult.OpenPrintTag(parsed)
                    } else {
                        NfcScanResult.ReadError("OpenPrintTag data on this spool could not be decoded.")
                    }
                }
            }
        }
        return NfcScanResult.NonOpenPrintTag(uidHex)
    }

    private fun readViaNfcV(nfcv: NfcV, rawId: ByteArray?, uidHex: String?): NfcScanResult {
        return try {
            nfcv.connect()
            val firstBlock = readNfcVBlock(nfcv, rawId, blockIndex = 0, extended = false)
                ?: return NfcScanResult.ReadError("Could not read ISO 15693 tag. Hold the spool steady and try again.")
            if (firstBlock.size < 4) {
                return NfcScanResult.NonOpenPrintTag(uidHex)
            }
            val blockSize = firstBlock.size
            val ccLen = OpenPrintTagParser.type5CapabilityContainerLength(firstBlock)
                ?: return NfcScanResult.NonOpenPrintTag(uidHex)
            val ccMagic = firstBlock[0].toInt() and 0xFF

            val out = ByteArrayOutputStream(512)
            out.write(firstBlock)

            // Magic 0xE2 enables 2-byte extended block addressing regardless of CC length (4 vs 8 bytes).
            val useExtended = ccMagic == 0xE2
            val totalCapacityBytes = if (ccLen == 4) {
                val ml = firstBlock[2].toInt() and 0xFF
                val rawCap = if (ml > 0) ml * 8 + 4 else 512
                rawCap.coerceIn(blockSize, MAX_NFCV_BYTES)
            } else {
                // 8-byte CC spans two 4-byte blocks (or one 8-byte block); read block 1 if needed.
                if (blockSize < 8) {
                    val b1 = readNfcVBlock(nfcv, rawId, blockIndex = 1, extended = useExtended)
                        ?: return NfcScanResult.ReadError("Tag moved while reading capability container.")
                    out.write(b1)
                }
                val cc = out.toByteArray()
                val mlen = if (cc.size >= 8) {
                    ((cc[6].toInt() and 0xFF) shl 8) or (cc[7].toInt() and 0xFF)
                } else {
                    0
                }
                val rawCap = if (mlen > 0) mlen * 8 + 8 else 1024
                rawCap.coerceIn(blockSize * 2, MAX_NFCV_BYTES)
            }

            val maxBlocks = (totalCapacityBytes + blockSize - 1) / blockSize
            val startBlock = out.size() / blockSize
            var readFailed = false

            for (blockIdx in startBlock until maxBlocks) {
                val block = readNfcVBlock(
                    nfcv = nfcv,
                    rawId = rawId,
                    blockIndex = blockIdx,
                    extended = useExtended || blockIdx >= 256,
                )
                if (block == null) {
                    readFailed = true
                    break
                }
                out.write(block)

                // Stop reading blocks early as soon as the NDEF TLV is complete!
                val current = out.toByteArray()
                val requiredEnd = computeType5NdefEndOffset(current)
                if (requiredEnd != null && current.size >= requiredEnd) {
                    break
                }
            }

            val memory = out.toByteArray()
            val ndefEnd = computeType5NdefEndOffset(memory)
            val ndefComplete = ndefEnd != null && memory.size >= ndefEnd
            if (readFailed && !ndefComplete) {
                return NfcScanResult.ReadError(
                    "Tag moved before reading finished. Hold the spool steady against the back of your phone.",
                )
            }
            val parsed = OpenPrintTagParser.parseType5TagMemory(memory, tagUidHex = uidHex)
            if (parsed != null) {
                NfcScanResult.OpenPrintTag(parsed)
            } else {
                NfcScanResult.NonOpenPrintTag(uidHex)
            }
        } catch (_: IOException) {
            NfcScanResult.ReadError("Tag moved too quickly. Hold the spool steady against the back of your phone.")
        } catch (_: Throwable) {
            NfcScanResult.ReadError("Could not read NFC tag. Try holding the spool steady.")
        } finally {
            runCatching { nfcv.close() }
        }
    }

    private fun readNfcVBlock(
        nfcv: NfcV,
        rawId: ByteArray?,
        blockIndex: Int,
        extended: Boolean,
    ): ByteArray? {
        val addressedCmd = buildReadCommand(rawId, blockIndex, extended, addressed = true)
        val resp = try {
            nfcv.transceive(addressedCmd)
        } catch (_: IOException) {
            null
        }
        val parsed = unwrapNfcVResponse(resp)
        if (parsed != null) return parsed

        val unaddressedCmd = buildReadCommand(null, blockIndex, extended, addressed = false)
        val fallbackResp = try {
            nfcv.transceive(unaddressedCmd)
        } catch (_: IOException) {
            null
        }
        return unwrapNfcVResponse(fallbackResp)
    }

    private fun buildReadCommand(
        rawId: ByteArray?,
        blockIndex: Int,
        extended: Boolean,
        addressed: Boolean,
    ): ByteArray {
        val useAddr = addressed && rawId != null && rawId.size == 8
        val cmd = if (extended) NFCV_CMD_EXT_READ_SINGLE_BLOCK else NFCV_CMD_READ_SINGLE_BLOCK
        val flag = if (useAddr) NFCV_FLAG_ADDRESSED else NFCV_FLAG_UNADDRESSED
        val out = ByteArrayOutputStream(if (useAddr) 12 else 4)
        out.write(flag.toInt())
        out.write(cmd.toInt())
        if (useAddr) out.write(rawId)
        out.write(blockIndex and 0xFF)
        if (extended) out.write((blockIndex ushr 8) and 0xFF)
        return out.toByteArray()
    }

    private fun unwrapNfcVResponse(resp: ByteArray?): ByteArray? {
        if (resp == null || resp.size < 2) return null
        // Byte 0 is ISO 15693 response flags; bit 0 = error flag.
        if ((resp[0].toInt() and 0x01) != 0) return null
        return resp.copyOfRange(1, resp.size)
    }

    /**
     * Returns the exact byte offset where the NDEF TLV (`0x03`) ends once enough
     * header bytes have been read, or `null` if more blocks are still needed.
     */
    private fun computeType5NdefEndOffset(memory: ByteArray): Int? {
        val start = OpenPrintTagParser.type5CapabilityContainerLength(memory) ?: return memory.size
        if (memory.size < start + 2) return null
        var pos = start
        while (pos < memory.size) {
            val tag = memory[pos++].toInt() and 0xFF
            when (tag) {
                0x00 -> continue
                0xFE -> return pos // Hit terminator before NDEF TLV; stop scanning.
            }
            if (pos >= memory.size) return null
            val firstLen = memory[pos++].toInt() and 0xFF
            val len = if (firstLen == 0xFF) {
                if (pos + 2 > memory.size) return null
                val hi = memory[pos++].toInt() and 0xFF
                val lo = memory[pos++].toInt() and 0xFF
                (hi shl 8) or lo
            } else {
                firstLen
            }
            if (tag == 0x03) {
                return pos + len
            }
            pos += len
        }
        return null
    }
}
