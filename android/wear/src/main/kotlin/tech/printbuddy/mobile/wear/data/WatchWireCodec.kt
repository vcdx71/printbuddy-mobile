package tech.printbuddy.mobile.wear.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass

/**
 * Wire serialization compatible with the phone app's `watch_connectivity` Flutter
 * plugin (`WatchConnectivityPlugin.kt`) and `WearRelayListenerService`
 * (`WearRpcCodec.kt`).
 *
 * The plugin writes a Java-serialized `Map` on:
 * - `MessageClient` path `"watch_connectivity"` (no leading slash) for RPCs
 * - `DataClient` path `"/watch_connectivity"` (with leading slash) for latched config
 */
object WatchWireCodec {
    const val MESSAGE_PATH = "watch_connectivity"
    const val CONTEXT_PATH = "/watch_connectivity"

    /**
     * Deeply normalizes [value] into the exact JDK types accepted by the phone's
     * `WearRpcCodec.SafeObjectInputStream` and drops `null` map entries.
     */
    fun deepSanitize(value: Any?): Any? = when (value) {
        null -> null
        is Map<*, *> -> {
            val out = HashMap<String, Any>(value.size)
            for ((k, v) in value) {
                val sanitized = deepSanitize(v)
                if (k != null && sanitized != null) {
                    out[k.toString()] = sanitized
                }
            }
            out
        }
        is Iterable<*> -> {
            val out = ArrayList<Any>()
            for (item in value) {
                val sanitized = deepSanitize(item)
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
        val decoded = try {
            SafeObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
        } catch (_: Exception) {
            return null
        }
        if (decoded !is Map<*, *>) return null
        return deepSanitize(decoded) as? Map<String, Any?>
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

        private companion object {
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
