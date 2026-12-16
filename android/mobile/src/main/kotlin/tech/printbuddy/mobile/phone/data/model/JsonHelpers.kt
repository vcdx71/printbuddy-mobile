package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec

/**
 * Shared tolerant `kotlinx.serialization` instance for Printbuddy DTOs:
 * ignores unknown server keys, coerces null/unknown enum inputs to defaults,
 * and accepts lenient JSON primitives.
 */
val ModelJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
    encodeDefaults = false
}

fun Any?.asIntOrNull(): Int? = when (this) {
    is Int -> this
    is Long -> this.toInt()
    is Number -> this.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }?.toInt()
    is String -> this.trim().toIntOrNull()
    else -> null
}

fun Any?.asLongOrNull(): Long? = when (this) {
    is Long -> this
    is Int -> this.toLong()
    is Number -> this.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }?.toLong()
    is String -> this.trim().toLongOrNull()
    else -> null
}

fun Any?.asDoubleOrNull(): Double? = when (this) {
    is Double -> if (this.isNaN() || this.isInfinite()) null else this
    is Number -> this.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
    is String -> this.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    else -> null
}

fun Any?.asBoolOrNull(): Boolean? = when (this) {
    is Boolean -> this
    is Number -> this.toInt() != 0
    is String -> when (this.trim().lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> null
    }
    else -> null
}

fun Any?.asNonBlankString(): String? = when (this) {
    is String -> this.trim().takeIf { it.isNotEmpty() }
    else -> null
}

fun Any?.asStringOrNull(): String? = when (this) {
    null -> null
    is String -> this.trim().takeIf { it.isNotEmpty() }
    is Number, is Boolean -> this.toString()
    else -> null
}

fun Any?.asStringMap(): Map<String, Any?>? {
    if (this !is Map<*, *>) return null
    val out = LinkedHashMap<String, Any?>(size)
    for ((k, v) in this) {
        if (k != null) out[k.toString()] = v
    }
    return out
}

fun Any?.asList(): List<Any?> = when (this) {
    is List<*> -> this
    is Iterable<*> -> this.toList()
    else -> emptyList()
}

fun Any?.asStringList(): List<String> =
    asList().mapNotNull { it.asNonBlankString() }

fun Any?.asIntList(): List<Int> =
    asList().mapNotNull { it.asIntOrNull() }

fun Any?.asIntListOrNull(): List<Int>? {
    if (this !is Iterable<*>) return null
    return mapNotNull { it.asIntOrNull() }
}

fun Any?.asStringIntMap(): Map<String, Int> {
    val map = asStringMap() ?: return emptyMap()
    val out = LinkedHashMap<String, Int>(map.size)
    for ((k, v) in map) {
        v.asIntOrNull()?.let { out[k] = it }
    }
    return out
}

fun Any?.asStringDoubleMap(): Map<String, Double> {
    val map = asStringMap() ?: return emptyMap()
    val out = LinkedHashMap<String, Double>(map.size)
    for ((k, v) in map) {
        v.asDoubleOrNull()?.let { out[k] = it }
    }
    return out
}

fun Any?.asStringStringMap(): Map<String, String> {
    val map = asStringMap() ?: return emptyMap()
    val out = LinkedHashMap<String, String>(map.size)
    for ((k, v) in map) {
        if (v != null) out[k] = v.toString()
    }
    return out
}

fun Any?.asIntIntMap(): Map<Int, Int> {
    val map = asStringMap() ?: return emptyMap()
    val out = LinkedHashMap<Int, Int>(map.size)
    for ((k, v) in map) {
        val ik = k.trim().toIntOrNull()
        val iv = v.asIntOrNull()
        if (ik != null && iv != null) out[ik] = iv
    }
    return out
}

fun Any?.asIntStringMap(): Map<Int, String> {
    val map = asStringMap() ?: return emptyMap()
    val out = LinkedHashMap<Int, String>(map.size)
    for ((k, v) in map) {
        val ik = k.trim().toIntOrNull()
        val sv = v.asNonBlankString()
        if (ik != null && sv != null) out[ik] = sv
    }
    return out
}

fun JSONObject.toMap(): Map<String, Any?> = WatchWireCodec.jsonToMap(this)

fun JSONArray.toList(): List<Any?> = WatchWireCodec.jsonToList(this)

fun Map<String, Any?>.toJsonObject(): JSONObject = WatchWireCodec.mapToJson(this)

fun JsonObject.toAnyMap(): Map<String, Any?> {
    val out = LinkedHashMap<String, Any?>(size)
    for ((k, v) in this) {
        out[k] = v.toAnyOrNull()
    }
    return out
}

fun JsonElement.toAnyOrNull(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> toAnyMap()
    is JsonArray -> map { it.toAnyOrNull() }
    is JsonPrimitive -> {
        if (isString) content
        else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
    }
}

fun parseJsonObjectOrNull(raw: String?): JSONObject? {
    if (raw.isNullOrBlank()) return null
    return try {
        JSONObject(raw)
    } catch (_: Exception) {
        null
    }
}

fun parseJsonArrayOrNull(raw: String?): JSONArray? {
    if (raw.isNullOrBlank()) return null
    return try {
        JSONArray(raw)
    } catch (_: Exception) {
        null
    }
}
