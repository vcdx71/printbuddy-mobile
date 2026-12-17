package tech.printbuddy.mobile.phone.data.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Server authentication mode. Every network, token-minting, and permission path
 * branches on this mode; auth-disabled servers (`NONE`) are supported.
 */
@Serializable
enum class AuthMode(val wireName: String) {
    @SerialName("none")
    NONE("none"),

    @SerialName("jwt")
    JWT("jwt"),

    @SerialName("apiKey")
    API_KEY("apiKey");

    companion object {
        fun fromWire(value: String?): AuthMode? =
            entries.firstOrNull { it.wireName == value }
    }
}

/**
 * Connection profile for the single configured Printbuddy server. Contains no
 * secrets; credentials live in [PhoneStore]'s encrypted secret preferences.
 */
@Serializable
data class ServerProfile(
    val baseUrl: String,
    val authMode: AuthMode,
    val label: String? = null,
) {
    val displayName: String
        get() {
            val clean = label?.trim()
            if (!clean.isNullOrEmpty()) return clean
            return try {
                val uri = URI(baseUrl)
                val host = uri.host
                if (host.isNullOrBlank()) {
                    baseUrl
                } else if (uri.port > 0 && uri.port != 80 && uri.port != 443) {
                    "$host:${uri.port}"
                } else {
                    host
                }
            } catch (_: Exception) {
                baseUrl
            }
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("baseUrl", baseUrl)
        put("authMode", authMode.wireName)
        label?.trim()?.takeIf { it.isNotEmpty() }?.let { put("label", it) }
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        private val SCHEME_PREFIX = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*://")
        private val TRAILING_API_V1 = Regex("/api/v1$", RegexOption.IGNORE_CASE)

        /**
         * Normalizes raw user input: defaults to `http://` when no scheme is
         * given (LAN cleartext is allowed), strips trailing slashes and a
         * trailing `/api/v1` suffix, while preserving any custom subpath.
         */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return ""
            if (!SCHEME_PREFIX.containsMatchIn(value)) {
                value = "http://$value"
            }
            value = value.trimEnd('/')
            value = TRAILING_API_V1.replace(value, "").trimEnd('/')
            return value
        }

        fun fromJson(obj: JSONObject): ServerProfile? {
            val baseUrl = obj.optNonBlankString("baseUrl")?.trimEnd('/') ?: return null
            val mode = AuthMode.fromWire(obj.optNonBlankString("authMode")) ?: AuthMode.NONE
            val label = obj.optNonBlankString("label")
            return ServerProfile(baseUrl = baseUrl, authMode = mode, label = label)
        }

        fun fromJsonString(raw: String?): ServerProfile? {
            if (raw.isNullOrBlank()) return null
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** One group the signed-in user belongs to (`GroupBrief`). */
@Serializable
data class UserGroup(
    val id: Int,
    val name: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
    }

    companion object {
        fun fromJson(obj: JSONObject): UserGroup? {
            if (obj.isNull("id")) return null
            val id = obj.optInt("id", Int.MIN_VALUE)
            if (id == Int.MIN_VALUE) return null
            return UserGroup(
                id = id,
                name = obj.optNonBlankString("name") ?: "",
            )
        }
    }
}

/**
 * Signed-in user identity from `GET /api/v1/auth/me` or the embedded `user`
 * object in login responses.
 *
 * Never assumes administrative privileges without explicit [permissions]:
 * [can] checks [permissionsKnown] and membership in [permissions] directly,
 * and rejects API-key-denied permissions when [AuthMode.API_KEY] is active.
 */
@Serializable
data class CurrentUser(
    val id: Int,
    val username: String,
    val role: String = "user",
    val permissions: Set<String> = emptySet(),
    val permissionsKnown: Boolean = true,
    val email: String? = null,
    val isActive: Boolean = true,
    val isAdmin: Boolean = false,
    val authSource: String = "local",
    val groups: List<UserGroup> = emptyList(),
    val createdAt: String? = null,
) {
    /**
     * Fails closed: returns `true` only when the server explicitly reported a
     * permission list containing [permission], and for [AuthMode.API_KEY] only
     * when the permission is not on the server's API-key denylist.
     */
    fun can(permission: String, authMode: AuthMode = AuthMode.JWT): Boolean {
        if (authMode == AuthMode.API_KEY && Permissions.isDeniedForApiKey(permission)) {
            return false
        }
        return permissionsKnown && permission in permissions
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("username", username)
        put("role", role)
        put("is_active", isActive)
        put("is_admin", isAdmin)
        put("auth_source", authSource)
        if (permissionsKnown) {
            put("permissions", JSONArray(permissions.toList()))
        }
        email?.let { put("email", it) }
        createdAt?.let { put("created_at", it) }
        if (groups.isNotEmpty()) {
            put(
                "groups",
                JSONArray().apply {
                    groups.forEach { put(it.toJson()) }
                },
            )
        }
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        fun fromJson(obj: JSONObject): CurrentUser? {
            if (obj.isNull("id")) return null
            val rawId = obj.opt("id")
            val id = if (rawId is Number) {
                rawId.toInt()
            } else if (rawId is String) {
                rawId.trim().toIntOrNull()
            } else {
                null
            } ?: return null

            val username = obj.optNonBlankString("username") ?: return null
            val rawPerms = if (obj.isNull("permissions")) null else obj.opt("permissions")
            val permissionsKnown = rawPerms is JSONArray
            val perms = LinkedHashSet<String>()
            if (rawPerms is JSONArray) {
                for (i in 0 until rawPerms.length()) {
                    val entry = if (rawPerms.isNull(i)) null else rawPerms.optString(i)
                    val clean = entry?.trim()
                    if (!clean.isNullOrEmpty()) perms.add(clean)
                }
            }

            val groups = ArrayList<UserGroup>()
            val rawGroups = if (obj.isNull("groups")) null else obj.optJSONArray("groups")
            if (rawGroups != null) {
                for (i in 0 until rawGroups.length()) {
                    rawGroups.optJSONObject(i)?.let(UserGroup::fromJson)?.let(groups::add)
                }
            }

            return CurrentUser(
                id = id,
                username = username,
                role = obj.optNonBlankString("role") ?: "user",
                permissions = perms,
                permissionsKnown = permissionsKnown,
                email = obj.optNonBlankString("email"),
                isActive = obj.optBoolean("is_active", true),
                isAdmin = obj.optBoolean("is_admin", false),
                authSource = obj.optNonBlankString("auth_source") ?: "local",
                groups = groups,
                createdAt = obj.optNonBlankString("created_at"),
            )
        }

        fun fromMap(map: Map<String, Any?>): CurrentUser? {
            val rawId = map["id"]
            val id = when (rawId) {
                is Number -> rawId.toInt()
                is String -> rawId.trim().toIntOrNull()
                else -> null
            } ?: return null
            val username = (map["username"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: return null

            val rawPerms = map["permissions"]
            val permissionsKnown = rawPerms is Iterable<*>
            val perms = LinkedHashSet<String>()
            if (rawPerms is Iterable<*>) {
                for (entry in rawPerms) {
                    val clean = (entry as? String)?.trim()
                    if (!clean.isNullOrEmpty()) perms.add(clean)
                }
            }

            val groups = ArrayList<UserGroup>()
            val rawGroups = map["groups"]
            if (rawGroups is Iterable<*>) {
                for (entry in rawGroups) {
                    val gm = entry as? Map<*, *> ?: continue
                    val gid = when (val v = gm["id"]) {
                        is Number -> v.toInt()
                        is String -> v.trim().toIntOrNull()
                        else -> null
                    } ?: continue
                    val gname = (gm["name"] as? String)?.trim().orEmpty()
                    groups.add(UserGroup(gid, gname))
                }
            }

            return CurrentUser(
                id = id,
                username = username,
                role = (map["role"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "user",
                permissions = perms,
                permissionsKnown = permissionsKnown,
                email = (map["email"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                isActive = map["is_active"] != false,
                isAdmin = map["is_admin"] == true,
                authSource = (map["auth_source"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "local",
                groups = groups,
                createdAt = (map["created_at"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        fun fromJsonString(raw: String?): CurrentUser? {
            if (raw.isNullOrBlank()) return null
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** Permission string constants used by Printbuddy endpoints. */
object Permissions {
    const val PRINTERS_READ = "printers:read"
    const val PRINTERS_CREATE = "printers:create"
    const val PRINTERS_UPDATE = "printers:update"
    const val PRINTERS_CONTROL = "printers:control"
    const val PRINTERS_CLEAR_PLATE = "printers:clear_plate"
    const val PRINTERS_AMS_RFID = "printers:ams_rfid"
    const val PRINTERS_FILES = "printers:files"
    const val CAMERA_VIEW = "camera:view"
    const val CAMERA_VIEW_OWN = "camera:view_own"
    const val DISCOVERY_SCAN = "discovery:scan"
    const val SETTINGS_READ = "settings:read"
    const val SETTINGS_UPDATE = "settings:update"
    const val QUEUE_CREATE = "queue:create"
    const val QUEUE_UPDATE_OWN = "queue:update_own"
    const val QUEUE_UPDATE_ALL = "queue:update_all"
    const val QUEUE_DELETE_OWN = "queue:delete_own"
    const val QUEUE_DELETE_ALL = "queue:delete_all"
    const val QUEUE_START_UNREVIEWED = "queue:start_unreviewed"
    const val LIBRARY_READ = "library:read"
    const val LIBRARY_UPLOAD = "library:upload"
    const val LIBRARY_UPDATE_ALL = "library:update_all"
    const val LIBRARY_DELETE_OWN = "library:delete_own"
    const val LIBRARY_DELETE_ALL = "library:delete_all"
    const val ARCHIVES_UPDATE_OWN = "archives:update_own"
    const val ARCHIVES_UPDATE_ALL = "archives:update_all"
    const val ARCHIVES_DELETE_ALL = "archives:delete_all"
    const val ARCHIVES_REPRINT_OWN = "archives:reprint_own"
    const val ARCHIVES_REPRINT_ALL = "archives:reprint_all"
    const val INVENTORY_READ = "inventory:read"
    const val INVENTORY_UPDATE = "inventory:update"
    const val FILAMENTS_UPDATE = "filaments:update"
    const val PROJECTS_UPDATE = "projects:update"
    const val USERS_READ_SLIM = "users:read_slim"
    const val SMART_PLUGS_READ = "smart_plugs:read"
    const val SMART_PLUGS_CREATE = "smart_plugs:create"
    const val SMART_PLUGS_UPDATE = "smart_plugs:update"
    const val SMART_PLUGS_DELETE = "smart_plugs:delete"
    const val SMART_PLUGS_CONTROL = "smart_plugs:control"
    const val MAKERWORLD_VIEW = "makerworld:view"
    const val MAKERWORLD_IMPORT = "makerworld:import"
    const val FIRMWARE_READ = "firmware:read"
    const val FIRMWARE_UPDATE = "firmware:update"
    const val NOTIFICATIONS_READ = "notifications:read"
    const val NOTIFICATIONS_CREATE = "notifications:create"
    const val NOTIFICATIONS_UPDATE = "notifications:update"
    const val NOTIFICATIONS_DELETE = "notifications:delete"
    const val NOTIFICATIONS_USER_EMAIL = "notifications:user_email"
    const val MAINTENANCE_READ = "maintenance:read"
    const val MAINTENANCE_CREATE = "maintenance:create"
    const val MAINTENANCE_UPDATE = "maintenance:update"
    const val MAINTENANCE_DELETE = "maintenance:delete"
    const val ARCHIVES_PURGE = "archives:purge"
    const val LIBRARY_PURGE = "library:purge"
    const val KPROFILES_CREATE = "kprofiles:create"
    const val KPROFILES_UPDATE = "kprofiles:update"
    const val KPROFILES_DELETE = "kprofiles:delete"
    const val PROJECTS_CREATE = "projects:create"
    const val PROJECTS_DELETE = "projects:delete"
    const val FILAMENTS_CREATE = "filaments:create"
    const val FILAMENTS_DELETE = "filaments:delete"
    const val PRINTERS_DELETE = "printers:delete"

    private val API_KEY_DENIED = setOf(
        SETTINGS_UPDATE,
        PRINTERS_UPDATE,
        PRINTERS_DELETE,
        FILAMENTS_CREATE,
        FILAMENTS_UPDATE,
        FILAMENTS_DELETE,
        SMART_PLUGS_CREATE,
        SMART_PLUGS_UPDATE,
        SMART_PLUGS_DELETE,
        FIRMWARE_UPDATE,
        NOTIFICATIONS_CREATE,
        NOTIFICATIONS_UPDATE,
        NOTIFICATIONS_DELETE,
        NOTIFICATIONS_USER_EMAIL,
        ARCHIVES_PURGE,
        LIBRARY_PURGE,
        KPROFILES_CREATE,
        KPROFILES_UPDATE,
        KPROFILES_DELETE,
    )

    fun isDeniedForApiKey(permission: String): Boolean {
        if (permission in API_KEY_DENIED) return true
        if (permission.startsWith("groups:")) return true
        if (permission.startsWith("users:") && permission != USERS_READ_SLIM) return true
        return false
    }
}

internal fun JSONObject.optNonBlankString(key: String): String? {
    if (isNull(key)) return null
    val raw = opt(key) as? String ?: return null
    return raw.trim().takeIf { it.isNotEmpty() }
}
