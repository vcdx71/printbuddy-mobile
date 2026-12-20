package tech.printbuddy.mobile.phone.data.nfc

import java.io.ByteArrayOutputStream
import kotlin.math.pow

/**
 * Minimal, bounded RFC 8949 CBOR decoder used to parse OpenPrintTag NFC tag
 * sections (`meta`, `main`, and `aux`).
 *
 * Supports definite and indefinite-length byte strings, text strings, arrays,
 * and maps, plus unsigned/negative integers, booleans, null, tags, and IEEE 754
 * half/single/double floating-point numbers.
 */
sealed interface CborValue {
    data class IntValue(val value: Long) : CborValue
    data class FloatValue(val value: Double) : CborValue
    data class BytesValue(val bytes: ByteArray) : CborValue {
        override fun equals(other: Any?): Boolean =
            this === other || (other is BytesValue && bytes.contentEquals(other.bytes))

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    data class TextValue(val text: String) : CborValue
    data class ArrayValue(val items: List<CborValue>) : CborValue
    data class MapValue(val entries: Map<CborValue, CborValue>) : CborValue {
        fun getIntKey(key: Int): CborValue? = entries[IntValue(key.toLong())]
    }

    data class BoolValue(val value: Boolean) : CborValue
    data object NullValue : CborValue
    data class SimpleValue(val value: Int) : CborValue

    fun asLongOrNull(): Long? = when (this) {
        is IntValue -> value
        else -> null
    }

    fun asIntOrNull(): Int? = when (this) {
        is IntValue -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        is FloatValue -> if (value.isFinite() && value in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) {
            value.toInt()
        } else {
            null
        }
        else -> null
    }

    fun asDoubleOrNull(): Double? = when (this) {
        is IntValue -> value.toDouble()
        is FloatValue -> value.takeIf { it.isFinite() }
        else -> null
    }

    fun asTextOrNull(): String? = (this as? TextValue)?.text

    fun asBytesOrNull(): ByteArray? = (this as? BytesValue)?.bytes

    fun asArrayOrNull(): List<CborValue>? = (this as? ArrayValue)?.items

    fun asMapOrNull(): MapValue? = this as? MapValue
}

/** One decoded CBOR item together with the byte offset immediately following it. */
data class DecodedCbor(
    val value: CborValue,
    val nextOffset: Int,
)

class CborFormatException(message: String) : IllegalArgumentException(message)

object CborDecoder {
    private const val MAX_DEPTH = 16
    private const val MAX_ITEMS = 512
    private const val MAX_BYTES = 8_192
    private const val BREAK_BYTE = 0xFF

    /** Decodes a single CBOR item starting at [offset] within [data]. */
    fun decodeOne(data: ByteArray, offset: Int = 0, limit: Int = data.size): DecodedCbor {
        if (offset < 0 || limit < offset || limit > data.size) {
            throw CborFormatException("Invalid CBOR slice bounds")
        }
        val cursor = Cursor(data, offset, limit)
        val value = cursor.readValue(depth = 0)
        return DecodedCbor(value = value, nextOffset = cursor.pos)
    }

    private class Cursor(
        private val data: ByteArray,
        var pos: Int,
        private val limit: Int,
    ) {
        private fun remaining(): Int = limit - pos

        private fun readU8(): Int {
            if (pos >= limit) throw CborFormatException("Unexpected end of CBOR input")
            return data[pos++].toInt() and 0xFF
        }

        private fun peekU8(): Int {
            if (pos >= limit) throw CborFormatException("Unexpected end of CBOR input")
            return data[pos].toInt() and 0xFF
        }

        private fun readBytesExact(length: Int): ByteArray {
            if (length < 0 || length > MAX_BYTES) {
                throw CborFormatException("CBOR byte/text length out of bounds: $length")
            }
            if (remaining() < length) {
                throw CborFormatException("Truncated CBOR payload (need $length bytes, have ${remaining()})")
            }
            val out = data.copyOfRange(pos, pos + length)
            pos += length
            return out
        }

        private fun readUnsignedArg(ai: Int): Long = when {
            ai < 24 -> ai.toLong()
            ai == 24 -> readU8().toLong()
            ai == 25 -> ((readU8() shl 8) or readU8()).toLong()
            ai == 26 -> {
                val b0 = readU8().toLong()
                val b1 = readU8().toLong()
                val b2 = readU8().toLong()
                val b3 = readU8().toLong()
                (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
            }
            ai == 27 -> {
                var v = 0L
                repeat(8) { v = (v shl 8) or readU8().toLong() }
                v
            }
            else -> throw CborFormatException("Unsupported CBOR additional info: $ai")
        }

        private fun readLengthArg(ai: Int): Int {
            val raw = readUnsignedArg(ai)
            if (raw < 0L || raw > MAX_BYTES) {
                throw CborFormatException("CBOR length exceeds limit: $raw")
            }
            return raw.toInt()
        }

        fun readValue(depth: Int): CborValue {
            if (depth > MAX_DEPTH) throw CborFormatException("CBOR nesting depth exceeded")
            val initial = readU8()
            val major = initial ushr 5
            val ai = initial and 0x1F

            return when (major) {
                0 -> {
                    val u = readUnsignedArg(ai)
                    if (u < 0L) {
                        // Unsigned 64-bit value >= 2^63; preserve magnitude as FloatValue.
                        CborValue.FloatValue(u.toULong().toDouble())
                    } else {
                        CborValue.IntValue(u)
                    }
                }
                1 -> {
                    val u = readUnsignedArg(ai)
                    if (u < 0L) {
                        CborValue.FloatValue(-1.0 - u.toULong().toDouble())
                    } else {
                        CborValue.IntValue(-1L - u)
                    }
                }
                2 -> readByteString(ai)
                3 -> readTextString(ai)
                4 -> readArray(ai, depth)
                5 -> readMap(ai, depth)
                6 -> {
                    // Semantic tag: consume tag number and unwrap tagged item.
                    readUnsignedArg(ai)
                    readValue(depth + 1)
                }
                7 -> readSimpleOrFloat(ai)
                else -> throw CborFormatException("Invalid CBOR major type: $major")
            }
        }

        private fun readByteString(ai: Int): CborValue.BytesValue {
            if (ai != 31) {
                return CborValue.BytesValue(readBytesExact(readLengthArg(ai)))
            }
            val out = ByteArrayOutputStream()
            var chunks = 0
            while (true) {
                if (peekU8() == BREAK_BYTE) {
                    pos++
                    return CborValue.BytesValue(out.toByteArray())
                }
                if (++chunks > MAX_ITEMS) throw CborFormatException("Too many indefinite bstr chunks")
                val hdr = readU8()
                if ((hdr ushr 5) != 2 || (hdr and 0x1F) == 31) {
                    throw CborFormatException("Invalid chunk inside indefinite byte string")
                }
                val chunkLen = readLengthArg(hdr and 0x1F)
                if (out.size() + chunkLen > MAX_BYTES) {
                    throw CborFormatException("Indefinite byte string exceeds max size")
                }
                out.write(readBytesExact(chunkLen))
            }
        }

        private fun readTextString(ai: Int): CborValue.TextValue {
            if (ai != 31) {
                return CborValue.TextValue(String(readBytesExact(readLengthArg(ai)), Charsets.UTF_8))
            }
            val sb = StringBuilder()
            var chunks = 0
            var totalBytes = 0
            while (true) {
                if (peekU8() == BREAK_BYTE) {
                    pos++
                    return CborValue.TextValue(sb.toString())
                }
                if (++chunks > MAX_ITEMS) throw CborFormatException("Too many indefinite tstr chunks")
                val hdr = readU8()
                if ((hdr ushr 5) != 3 || (hdr and 0x1F) == 31) {
                    throw CborFormatException("Invalid chunk inside indefinite text string")
                }
                val chunkLen = readLengthArg(hdr and 0x1F)
                totalBytes += chunkLen
                if (totalBytes > MAX_BYTES) {
                    throw CborFormatException("Indefinite text string exceeds max size")
                }
                sb.append(String(readBytesExact(chunkLen), Charsets.UTF_8))
            }
        }

        private fun readArray(ai: Int, depth: Int): CborValue.ArrayValue {
            val items = ArrayList<CborValue>()
            if (ai == 31) {
                while (true) {
                    if (peekU8() == BREAK_BYTE) {
                        pos++
                        return CborValue.ArrayValue(items)
                    }
                    if (items.size >= MAX_ITEMS) throw CborFormatException("CBOR array exceeds limit")
                    items.add(readValue(depth + 1))
                }
            }
            val count = readLengthArg(ai)
            if (count > MAX_ITEMS) throw CborFormatException("CBOR array exceeds limit: $count")
            repeat(count) { items.add(readValue(depth + 1)) }
            return CborValue.ArrayValue(items)
        }

        private fun readMap(ai: Int, depth: Int): CborValue.MapValue {
            val entries = LinkedHashMap<CborValue, CborValue>()
            if (ai == 31) {
                while (true) {
                    if (peekU8() == BREAK_BYTE) {
                        pos++
                        return CborValue.MapValue(entries)
                    }
                    if (entries.size >= MAX_ITEMS) throw CborFormatException("CBOR map exceeds limit")
                    val key = readValue(depth + 1)
                    val value = readValue(depth + 1)
                    entries[key] = value
                }
            }
            val count = readLengthArg(ai)
            if (count > MAX_ITEMS) throw CborFormatException("CBOR map exceeds limit: $count")
            repeat(count) {
                val key = readValue(depth + 1)
                val value = readValue(depth + 1)
                entries[key] = value
            }
            return CborValue.MapValue(entries)
        }

        private fun readSimpleOrFloat(ai: Int): CborValue = when {
            ai < 20 -> CborValue.SimpleValue(ai)
            ai == 20 -> CborValue.BoolValue(false)
            ai == 21 -> CborValue.BoolValue(true)
            ai == 22 -> CborValue.NullValue
            ai == 23 -> CborValue.NullValue // undefined
            ai == 24 -> CborValue.SimpleValue(readU8())
            ai == 25 -> {
                val bits = (readU8() shl 8) or readU8()
                CborValue.FloatValue(decodeHalfFloat(bits))
            }
            ai == 26 -> {
                val bits = (readU8() shl 24) or (readU8() shl 16) or (readU8() shl 8) or readU8()
                CborValue.FloatValue(Float.fromBits(bits).toDouble())
            }
            ai == 27 -> {
                var bits = 0L
                repeat(8) { bits = (bits shl 8) or readU8().toLong() }
                CborValue.FloatValue(Double.fromBits(bits))
            }
            else -> throw CborFormatException("Unexpected CBOR break or reserved simple value: $ai")
        }
    }

    /** Decodes an IEEE 754 binary16 (half-precision float) per RFC 8949 Appendix D. */
    internal fun decodeHalfFloat(bits: Int): Double {
        val sign = if ((bits and 0x8000) != 0) -1.0 else 1.0
        val exp = (bits ushr 10) and 0x1F
        val mant = bits and 0x03FF
        return when (exp) {
            0 -> sign * mant * 2.0.pow(-24)
            31 -> if (mant == 0) sign * Double.POSITIVE_INFINITY else Double.NaN
            else -> sign * (1024 + mant) * 2.0.pow(exp - 25)
        }
    }
}
