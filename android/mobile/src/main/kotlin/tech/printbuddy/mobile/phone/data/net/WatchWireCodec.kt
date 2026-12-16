package tech.printbuddy.mobile.phone.data.net

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass

/**
 * Wire serialization compatible with the paired Wear OS app (`:wear`) and the
 * legacy `watch_connectivity` Flutter plugin format.
 *
 * Payloads are Java-serialized `HashMap` instances carried as raw bytes on:
 * - `MessageClient` path [MESSAGE_PATH] (`"watch_connectivity"`, no leading slash) for RPCs
 * - `DataClient` path [CONTEXT_PATH] (`"/watch_connectivity"`, with leading slash) for latched config
 */
object WatchWireCodec {
    const val MESSAGE_PATH = "watch_connectivity"
    const val CONTEXT_PATH = "/watch_connectivity"
    private const val MAX_DEPTH = 32

    /**
     * Deeply normalizes [value] into only `HashMap`, `ArrayList`, `String`,
     * `Int`, `Long`, `Double`, and `Boolean`, dropping `null` map entries and
     * `null` list elements so both `:wear` and legacy phone/watch allowlists
     * accept the encoded bytes. Throws [IllegalArgumentException] if nesting
     * exceeds [MAX_DEPTH] (guarding against cyclic or deeply nested payloads).
     */
    fun deepSanitize(value: Any?): Any? = deepSanitize(value, depth = 0)

    private fun deepSanitize(value: Any?, depth: Int): Any? {
        require(depth <= MAX_DEPTH) { "Wear payload exceeds maximum nesting depth ($MAX_DEPTH)" }
        return when (value) {
            null -> null
            is Map<*, *> -> {
                val out = HashMap<String, Any>(value.size)
                for ((k, v) in value) {
                    val sanitized = deepSanitize(v, depth + 1)
                    if (k != null && sanitized != null) {
                        out[k.toString()] = sanitized
                    }
                }
                out
            }
            is Iterable<*> -> {
                val out = ArrayList<Any>()
                for (item in value) {
                    val sanitized = deepSanitize(item, depth + 1)
                    if (sanitized != null) out.add(sanitized)
                }
                out
            }
            is Float -> value.toDouble()
            is Short -> value.toInt()
            is Byte -> value.toInt()
            is String, is Int, is Long, is Double, is Boolean -> value
            else -> value.toString()
        }
    }

    fun encodeMap(map: Map<String, Any?>): ByteArray {
        val sanitized = deepSanitize(map) as HashMap<*, *>
        val out = ByteArrayOutputStream()
        ObjectOutputStream(out).use { it.writeObject(sanitized) }
        return out.toByteArray()
    }

    /**
     * Decodes a Java-serialized map using a strict class allowlist so unexpected
     * classes cannot be instantiated when reading Data Layer payloads.
     */
    @Suppress("UNCHECKED_CAST")
    fun decodeMapOrNull(bytes: ByteArray): Map<String, Any?>? {
        return try {
            val decoded = SafeObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
            if (decoded !is Map<*, *>) return null
            deepSanitize(decoded) as? Map<String, Any?>
        } catch (_: Exception) {
            null
        } catch (_: StackOverflowError) {
            null
        }
    }

    fun mapToJson(map: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        for ((k, v) in map) {
            if (v != null) obj.put(k, toJsonValue(v))
        }
        return obj
    }

    private fun toJsonValue(value: Any): Any = when (value) {
        is Map<*, *> -> {
            val obj = JSONObject()
            for ((k, v) in value) {
                if (k != null && v != null) obj.put(k.toString(), toJsonValue(v))
            }
            obj
        }
        is Iterable<*> -> {
            val arr = JSONArray()
            for (item in value) {
                if (item != null) arr.put(toJsonValue(item))
            }
            arr
        }
        is Int, is Long, is Double, is Boolean, is String -> value
        is Float -> value.toDouble()
        else -> value.toString()
    }

    fun jsonToMap(obj: JSONObject): Map<String, Any?> {
        val out = HashMap<String, Any?>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v != null && v !== JSONObject.NULL) {
                out[k] = fromJsonValue(v)
            }
        }
        return out
    }

    fun jsonToList(arr: JSONArray): List<Any?> {
        val out = ArrayList<Any?>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.opt(i)
            if (v != null && v !== JSONObject.NULL) {
                out.add(fromJsonValue(v))
            }
        }
        return out
    }

    private fun fromJsonValue(value: Any): Any = when (value) {
        is JSONObject -> jsonToMap(value)
        is JSONArray -> jsonToList(value)
        else -> value
    }

    private class SafeObjectInputStream(input: ByteArrayInputStream) : ObjectInputStream(input) {
        override fun resolveClass(desc: ObjectStreamClass): Class<*> {
            if (desc.name !in ALLOWED) {
                throw InvalidClassException(desc.name, "not allowed on wear data layer")
            }
            return super.resolveClass(desc)
        }

        override fun resolveProxyClass(interfaces: Array<out String>): Class<*> {
            throw InvalidClassException("dynamic proxy not allowed on wear data layer")
        }

        private companion object {
            // java.lang.String uses TC_STRING in Java serialization and never hits resolveClass.
            val ALLOWED = setOf(
                "java.util.HashMap",
                "java.util.LinkedHashMap",
                "java.util.ArrayList",
                "java.util.Collections\$EmptyMap",
                "java.util.Collections\$EmptyList",
                "java.lang.Integer",
                "java.lang.Long",
                "java.lang.Double",
                "java.lang.Float",
                "java.lang.Boolean",
                "java.lang.Number",
            )
        }
    }
}
