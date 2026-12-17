package tech.printbuddy.mobile.phone.data.store

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.bg.PrinterPrintSnapshot
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Decrypted credentials loaded from [PhoneStore] for a specific server URL.
 * Secrets are redacted in [toString].
 */
data class StoredCredentials(
    val apiKey: String? = null,
    val jwt: String? = null,
    val username: String? = null,
    val password: String? = null,
    val ca: CustomCaConfig? = null,
    val clientCert: ClientCertConfig? = null,
    val edge: EdgeAccessConfig? = null,
    val edgeRawJson: String? = null,
) {
    override fun toString(): String =
        "StoredCredentials(hasApiKey=${!apiKey.isNullOrEmpty()}, hasJwt=${!jwt.isNullOrEmpty()}, " +
            "hasLogin=${!username.isNullOrEmpty() && password != null}, " +
            "hasCa=${ca != null}, hasClientCert=${clientCert != null}, " +
            "hasEdge=${edge != null || !edgeRawJson.isNullOrBlank()})"
}

/**
 * Phone-local persistence:
 * - Non-secret preferences (profile, cached user info, server version, app settings)
 *   in `printbuddy_mobile_prefs` (`MODE_PRIVATE`).
 * - Secrets (API key, JWT, remembered login, custom CA PEM, PKCS#12 client cert,
 *   Cloudflare Access edge credential) encrypted via `AndroidKeyStore` AES-256-GCM
 *   (Keystore-generated random 12-byte IV, `GCMParameterSpec(128, iv)`, stored as
 *   `base64(iv):base64(ct)` under key alias `printbuddy_mobile_aes_key`) in
 *   `printbuddy_mobile_secrets` (`MODE_PRIVATE`).
 *
 * Never stores `access_code`, `auth_token`, `external_camera_url`, or `2fa_challenge`.
 *
 * Performs a one-time upgrade migration of non-secret settings and server profile
 * from `FlutterSharedPreferences` gated by `migrated_flutter`. Legacy encrypted
 * `flutter_secure_storage` entries are intentionally not decrypted; callers check
 * [hasCredentialsFor] / [needsReauth] and prompt sign-in with the server pre-filled.
 */
class PhoneStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secretPrefs: SharedPreferences =
        appContext.getSharedPreferences(SECRET_PREFS_NAME, Context.MODE_PRIVATE)
    private val migrationLock = Any()

    fun loadProfile(): ServerProfile? {
        ensureMigrated()
        return ServerProfile.fromJsonString(prefs.getString(K_PROFILE, null))
    }

    fun saveProfile(profile: ServerProfile) {
        ensureMigrated()
        val previous = ServerProfile.fromJsonString(prefs.getString(K_PROFILE, null))
        val editor = prefs.edit().putString(K_PROFILE, profile.toJsonString())
        if (previous != null && previous.baseUrl != profile.baseUrl) {
            editor.remove(K_CURRENT_USER)
                .remove(K_SERVER_VERSION)
                .remove(K_MONITOR_PRINT_STATES)
                .remove(K_MAINTENANCE_NOTIFIED_IDS)
        }
        editor.commit()
    }

    /**
     * Saves [profile] along with any supplied credentials. By default, transport
     * credentials ([ca], [clientCert], [edge]) are preserved when passed as `null`
     * so signing in does not erase a previously configured CA, client cert, or
     * Cloudflare Access credential; pass `update* = true` (or call [saveCustomCa],
     * [saveClientCert], [saveEdgeAccess]) to explicitly replace or clear them.
     */
    fun saveConfig(
        profile: ServerProfile,
        apiKey: String? = null,
        jwt: String? = null,
        username: String? = null,
        password: String? = null,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
        edgeRawJson: String? = null,
        updateCa: Boolean = false,
        updateClientCert: Boolean = false,
        updateEdge: Boolean = false,
        clearOtherAuthSecrets: Boolean = true,
    ) {
        ensureMigrated()
        val editor = secretPrefs.edit()

        if (clearOtherAuthSecrets) {
            when (profile.authMode) {
                AuthMode.NONE -> {
                    editor.remove(K_API_KEY)
                        .remove(K_JWT)
                        .remove(K_USERNAME)
                        .remove(K_PASSWORD)
                }
                AuthMode.API_KEY -> {
                    editor.remove(K_JWT)
                        .remove(K_USERNAME)
                        .remove(K_PASSWORD)
                }
                AuthMode.JWT -> {
                    editor.remove(K_API_KEY)
                }
            }
        }

        apiKey?.takeIf { it.isNotEmpty() }?.let { editor.putString(K_API_KEY, encrypt(it)) }
        jwt?.takeIf { it.isNotEmpty() }?.let { editor.putString(K_JWT, encrypt(it)) }
        if (!username.isNullOrEmpty() && password != null) {
            editor.putString(K_USERNAME, encrypt(username))
            editor.putString(K_PASSWORD, encrypt(password))
        }

        if (ca != null || updateCa) {
            if (ca != null && ca.name.isNotBlank() && ca.pem.isNotBlank()) {
                editor.putString(K_CA_NAME, ca.name)
                editor.putString(K_CA_PEM, encrypt(ca.pem))
            } else {
                editor.remove(K_CA_NAME).remove(K_CA_PEM)
            }
        }

        if (clientCert != null || updateClientCert) {
            if (clientCert != null && clientCert.name.isNotBlank() && clientCert.dataBase64.isNotBlank()) {
                editor.putString(K_CERT_NAME, clientCert.name)
                editor.putString(K_CERT_DATA, encrypt(clientCert.dataBase64))
                editor.putString(K_CERT_PASSWORD, encrypt(clientCert.password))
                prefs.edit().remove(K_NEEDS_CLIENT_CERT_REIMPORT).apply()
            } else {
                editor.remove(K_CERT_NAME).remove(K_CERT_DATA).remove(K_CERT_PASSWORD)
            }
        }

        val resolvedEdgeJson = edgeRawJson?.takeIf { it.isNotBlank() } ?: edge?.toJsonString()
        if (resolvedEdgeJson != null || updateEdge) {
            if (resolvedEdgeJson != null) {
                editor.putString(K_EDGE, encrypt(resolvedEdgeJson))
                prefs.edit().remove(K_NEEDS_EDGE_REIMPORT).apply()
            } else {
                editor.remove(K_EDGE)
            }
        }

        check(editor.commit()) { "Failed to persist encrypted phone credentials" }
        saveProfile(profile)
    }

    /** Saves a full [WatchConfig] snapshot, replacing CA/client cert/edge entries. */
    fun saveConfig(config: WatchConfig) {
        saveConfig(
            profile = config.profile,
            apiKey = config.apiKey,
            jwt = config.jwt,
            username = config.username,
            password = config.password,
            ca = config.ca,
            clientCert = config.clientCert,
            edge = config.edge,
            edgeRawJson = config.edgeRawJson,
            updateCa = true,
            updateClientCert = true,
            updateEdge = true,
        )
    }

    fun saveCustomCa(ca: CustomCaConfig?) {
        ensureMigrated()
        val editor = secretPrefs.edit()
        if (ca != null && ca.name.isNotBlank() && ca.pem.isNotBlank()) {
            editor.putString(K_CA_NAME, ca.name)
            editor.putString(K_CA_PEM, encrypt(ca.pem))
        } else {
            editor.remove(K_CA_NAME).remove(K_CA_PEM)
        }
        check(editor.commit()) { "Failed to persist custom CA" }
    }

    fun saveClientCert(cert: ClientCertConfig?) {
        ensureMigrated()
        val editor = secretPrefs.edit()
        if (cert != null && cert.name.isNotBlank() && cert.dataBase64.isNotBlank()) {
            editor.putString(K_CERT_NAME, cert.name)
            editor.putString(K_CERT_DATA, encrypt(cert.dataBase64))
            editor.putString(K_CERT_PASSWORD, encrypt(cert.password))
            prefs.edit().remove(K_NEEDS_CLIENT_CERT_REIMPORT).apply()
        } else {
            editor.remove(K_CERT_NAME).remove(K_CERT_DATA).remove(K_CERT_PASSWORD)
        }
        check(editor.commit()) { "Failed to persist client certificate" }
    }

    fun saveEdgeAccess(edge: EdgeAccessConfig?) {
        ensureMigrated()
        val editor = secretPrefs.edit()
        if (edge != null) {
            editor.putString(K_EDGE, encrypt(edge.toJsonString()))
            prefs.edit().remove(K_NEEDS_EDGE_REIMPORT).apply()
        } else {
            editor.remove(K_EDGE)
        }
        check(editor.commit()) { "Failed to persist edge access credential" }
    }

    fun updateJwt(token: String) {
        ensureMigrated()
        check(secretPrefs.edit().putString(K_JWT, encrypt(token)).commit()) {
            "Failed to persist refreshed JWT"
        }
    }

    /** Clears remembered username/password (e.g. on 401, 2FA, OIDC, or API-key sign-in). */
    fun clearRememberedLogin() {
        secretPrefs.edit().remove(K_USERNAME).remove(K_PASSWORD).commit()
    }

    /**
     * Clears account credentials (API key, JWT, remembered login) and cached user
     * while preserving custom CA, client cert, and Cloudflare Access credentials.
     */
    fun clearAccountCredentials() {
        secretPrefs.edit()
            .remove(K_API_KEY)
            .remove(K_JWT)
            .remove(K_USERNAME)
            .remove(K_PASSWORD)
            .commit()
        prefs.edit()
            .remove(K_CURRENT_USER)
            .remove(K_MONITOR_PRINT_STATES)
            .remove(K_MAINTENANCE_NOTIFIED_IDS)
            .commit()
    }

    fun loadCredentials(baseUrl: String): StoredCredentials {
        ensureMigrated()
        val caName = secretPrefs.getString(K_CA_NAME, null)
        val caPem = decrypt(secretPrefs.getString(K_CA_PEM, null))
        val certName = secretPrefs.getString(K_CERT_NAME, null)
        val certData = decrypt(secretPrefs.getString(K_CERT_DATA, null))
        val certPw = decrypt(secretPrefs.getString(K_CERT_PASSWORD, null))
        val edgeRaw = decrypt(secretPrefs.getString(K_EDGE, null))
        val edge = EdgeAccessConfig.parse(edgeRaw, baseUrl)
        return StoredCredentials(
            apiKey = decrypt(secretPrefs.getString(K_API_KEY, null)),
            jwt = decrypt(secretPrefs.getString(K_JWT, null)),
            username = decrypt(secretPrefs.getString(K_USERNAME, null)),
            password = decrypt(secretPrefs.getString(K_PASSWORD, null)),
            ca = if (!caName.isNullOrBlank() && !caPem.isNullOrBlank()) {
                CustomCaConfig(caName, caPem)
            } else {
                null
            },
            clientCert = if (!certName.isNullOrBlank() && !certData.isNullOrBlank() && certPw != null) {
                ClientCertConfig(certName, certData, certPw)
            } else {
                null
            },
            edge = edge,
            edgeRawJson = if (edge != null) edgeRaw else null,
        )
    }

    fun hasCredentialsFor(profile: ServerProfile): Boolean {
        val creds = loadCredentials(profile.baseUrl)
        return when (profile.authMode) {
            AuthMode.NONE -> true
            AuthMode.API_KEY -> !creds.apiKey.isNullOrEmpty()
            AuthMode.JWT -> !creds.jwt.isNullOrEmpty()
        }
    }

    fun needsReauth(profile: ServerProfile): Boolean = !hasCredentialsFor(profile)

    fun needsClientCertReimport(): Boolean {
        ensureMigrated()
        return prefs.getBoolean(K_NEEDS_CLIENT_CERT_REIMPORT, false)
    }

    fun needsEdgeAccessReimport(): Boolean {
        ensureMigrated()
        return prefs.getBoolean(K_NEEDS_EDGE_REIMPORT, false)
    }

    fun clearServer() {
        secretPrefs.edit().clear().commit()
        prefs.edit()
            .putBoolean(K_MIGRATED_FLUTTER, true)
            .remove(K_PROFILE)
            .remove(K_CURRENT_USER)
            .remove(K_SERVER_VERSION)
            .remove(K_NEEDS_CLIENT_CERT_REIMPORT)
            .remove(K_NEEDS_EDGE_REIMPORT)
            .remove(K_MONITOR_PRINT_STATES)
            .remove(K_MAINTENANCE_NOTIFIED_IDS)
            .commit()
    }

    fun saveSettings(settings: AppSettings) {
        ensureMigrated()
        prefs.edit().putString(K_SETTINGS, settings.toJsonString()).apply()
    }

    fun loadMonitorPrintStates(serverUrl: String): Map<Int, PrinterPrintSnapshot> {
        ensureMigrated()
        val raw = prefs.safeGetString(K_MONITOR_PRINT_STATES) ?: return emptyMap()
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return emptyMap()
        }
        if (root.optString("server") != serverUrl) return emptyMap()
        val items = root.optJSONObject("printers") ?: return emptyMap()
        val out = LinkedHashMap<Int, PrinterPrintSnapshot>(items.length())
        val keys = items.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val id = key.toIntOrNull() ?: continue
            val obj = items.optJSONObject(key) ?: continue
            val updatedAt = obj.optLong("updatedAtMs", 0L)
            if (updatedAt <= 0L) continue
            val state = if (obj.isNull("state")) null else obj.optString("state").takeIf { it.isNotEmpty() }
            val job = if (obj.isNull("job")) null else obj.optString("job").takeIf { it.isNotEmpty() }
            out[id] = PrinterPrintSnapshot(
                printing = obj.optBoolean("printing", false),
                state = state,
                job = job,
                updatedAtMs = updatedAt,
            )
        }
        return out
    }

    fun saveMonitorPrintStates(serverUrl: String, states: Map<Int, PrinterPrintSnapshot>): Boolean {
        ensureMigrated()
        val printers = JSONObject()
        for ((id, snap) in states) {
            printers.put(
                id.toString(),
                JSONObject()
                    .put("printing", snap.printing)
                    .put("state", snap.state)
                    .put("job", snap.job)
                    .put("updatedAtMs", snap.updatedAtMs),
            )
        }
        val root = JSONObject()
            .put("server", serverUrl)
            .put("printers", printers)
        return prefs.edit().putString(K_MONITOR_PRINT_STATES, root.toString()).commit()
    }

    fun loadNotifiedMaintenanceIds(serverUrl: String): Set<Int> {
        ensureMigrated()
        val raw = prefs.safeGetString(K_MAINTENANCE_NOTIFIED_IDS) ?: return emptySet()
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return emptySet()
        }
        if (root.optString("server") != serverUrl) return emptySet()
        val arr = root.optJSONArray("ids") ?: return emptySet()
        val out = LinkedHashSet<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val id = arr.optInt(i, -1)
            if (id > 0) out.add(id)
        }
        return out
    }

    fun saveNotifiedMaintenanceIds(serverUrl: String, ids: Set<Int>) {
        ensureMigrated()
        val arr = JSONArray()
        for (id in ids) {
            if (id > 0) arr.put(id)
        }
        val root = JSONObject()
            .put("server", serverUrl)
            .put("ids", arr)
        prefs.edit().putString(K_MAINTENANCE_NOTIFIED_IDS, root.toString()).apply()
    }

    fun loadSettings(): AppSettings {
        ensureMigrated()
        return AppSettings.fromJsonString(prefs.getString(K_SETTINGS, null))
    }

    fun saveCurrentUser(user: CurrentUser?) {
        ensureMigrated()
        prefs.edit().apply {
            if (user != null) putString(K_CURRENT_USER, user.toJsonString())
            else remove(K_CURRENT_USER)
        }.apply()
    }

    fun loadCurrentUser(): CurrentUser? {
        ensureMigrated()
        return CurrentUser.fromJsonString(prefs.getString(K_CURRENT_USER, null))
    }

    fun saveServerVersion(version: String?) {
        ensureMigrated()
        val clean = version?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().apply {
            if (clean != null) putString(K_SERVER_VERSION, clean)
            else remove(K_SERVER_VERSION)
        }.apply()
    }

    fun loadServerVersion(): String? {
        ensureMigrated()
        return prefs.getString(K_SERVER_VERSION, null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun buildWatchConfig(): WatchConfig? {
        val profile = loadProfile() ?: return null
        val creds = loadCredentials(profile.baseUrl)
        val settings = loadSettings()
        return WatchConfig(
            profile = profile,
            apiKey = creds.apiKey,
            jwt = creds.jwt,
            username = creds.username,
            password = creds.password,
            theme = settings.toWatchThemeConfig(),
            ca = creds.ca,
            clientCert = creds.clientCert,
            edge = creds.edge,
            edgeRawJson = creds.edgeRawJson,
        )
    }

    private fun ensureMigrated() {
        if (prefs.getBoolean(K_MIGRATED_FLUTTER, false)) return
        synchronized(migrationLock) {
            if (prefs.getBoolean(K_MIGRATED_FLUTTER, false)) return
            val legacy = appContext.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit().putBoolean(K_MIGRATED_FLUTTER, true)

            if (!prefs.contains(K_PROFILE)) {
                val rawProfile = legacy.safeGetString(FLUTTER_PROFILE_KEY)
                val migratedProfile = ServerProfile.fromJsonString(rawProfile)
                if (migratedProfile != null && migratedProfile.baseUrl.isNotBlank()) {
                    editor.putString(K_PROFILE, migratedProfile.toJsonString())
                }
            }

            if (!prefs.contains(K_SETTINGS)) {
                var settings = AppSettings()
                var changed = false

                val bgEnabled = legacy.safeGetBoolean(FLUTTER_BG_MONITORING_KEY)
                if (bgEnabled != null) {
                    settings = settings.copy(bgMonitoringEnabled = bgEnabled)
                    changed = true
                }

                val rawNotif = legacy.safeGetString(FLUTTER_NOTIFICATION_PREFS_KEY)
                val migratedNotif = rawNotif?.let(NotificationPrefs::fromLegacyFlutterJson)
                if (migratedNotif != null) {
                    settings = settings.copy(notifications = migratedNotif)
                    changed = true
                }

                val rawAppearance = legacy.safeGetString(FLUTTER_APPEARANCE_PREFS_KEY)
                if (rawAppearance != null) {
                    try {
                        val appearance = JSONObject(rawAppearance)
                        val mode = ThemeMode.fromWire(appearance.optNonBlankString("mode"))
                        val accentRaw = appearance.optNonBlankString("accent")
                        val dynamic = accentRaw.equals("system", ignoreCase = true)
                        val preset = if (dynamic) AccentPreset.CYAN
                        else AppSettings.accentFromLegacyFlutter(accentRaw)
                        settings = settings.copy(
                            themeMode = mode,
                            dynamicColor = dynamic,
                            accentPreset = preset,
                        )
                        changed = true
                    } catch (_: Exception) {
                        // Ignore malformed legacy appearance JSON.
                    }
                }

                if (changed) {
                    editor.putString(K_SETTINGS, settings.toJsonString())
                }
            }

            if (legacy.safeGetBoolean(FLUTTER_HAS_CLIENT_CERT_KEY) == true) {
                editor.putBoolean(K_NEEDS_CLIENT_CERT_REIMPORT, true)
            }
            if (legacy.safeGetBoolean(FLUTTER_HAS_EDGE_ACCESS_KEY) == true) {
                editor.putBoolean(K_NEEDS_EDGE_REIMPORT, true)
            }

            editor.commit()

            if (!secretPrefs.contains(K_CA_PEM)) {
                val rawCa = legacy.safeGetString(FLUTTER_CUSTOM_CA_KEY)
                if (rawCa != null) {
                    try {
                        val ca = CustomCaConfig.fromJson(JSONObject(rawCa))
                        if (ca != null) {
                            secretPrefs.edit()
                                .putString(K_CA_NAME, ca.name)
                                .putString(K_CA_PEM, encrypt(ca.pem))
                                .commit()
                        }
                    } catch (_: Exception) {
                        // Ignore malformed legacy CA JSON; user can re-import.
                    }
                }
            }
        }
    }

    private fun secretKey(): SecretKey = synchronized(KEY_LOCK) {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        gen.generateKey()
    }

    /**
     * Encrypts [plaintext] with a Keystore-generated random 12-byte IV and
     * encodes as `base64(iv):base64(ciphertext)`.
     */
    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        require(iv.size == IV_LENGTH_BYTES) { "Expected $IV_LENGTH_BYTES-byte GCM IV, got ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return "${iv.toByteString().base64()}:${ciphertext.toByteString().base64()}"
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrEmpty()) return null
        val sep = encoded.indexOf(':')
        if (sep <= 0 || sep != encoded.lastIndexOf(':')) return null
        return try {
            val iv = encoded.substring(0, sep).decodeBase64()?.toByteArray() ?: return null
            val ciphertext = encoded.substring(sep + 1).decodeBase64()?.toByteArray() ?: return null
            if (iv.size != IV_LENGTH_BYTES || ciphertext.isEmpty()) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun SharedPreferences.safeGetString(key: String): String? = try {
        getString(key, null)
    } catch (_: ClassCastException) {
        null
    }

    private fun SharedPreferences.safeGetBoolean(key: String): Boolean? {
        if (!contains(key)) return null
        return try {
            getBoolean(key, false)
        } catch (_: ClassCastException) {
            null
        }
    }

    companion object {
        const val PREFS_NAME = "printbuddy_mobile_prefs"
        const val SECRET_PREFS_NAME = "printbuddy_mobile_secrets"
        const val KEY_ALIAS = "printbuddy_mobile_aes_key"

        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private val KEY_LOCK = Any()

        private const val FLUTTER_PREFS_NAME = "FlutterSharedPreferences"
        private const val FLUTTER_PROFILE_KEY = "flutter.server_profile"
        private const val FLUTTER_CUSTOM_CA_KEY = "flutter.custom_ca"
        private const val FLUTTER_NOTIFICATION_PREFS_KEY = "flutter.notification_prefs"
        private const val FLUTTER_BG_MONITORING_KEY = "flutter.bg_monitoring_enabled"
        private const val FLUTTER_APPEARANCE_PREFS_KEY = "flutter.appearance_prefs"
        private const val FLUTTER_HAS_CLIENT_CERT_KEY = "flutter.has_client_cert"
        private const val FLUTTER_HAS_EDGE_ACCESS_KEY = "flutter.has_edge_access"

        private const val K_MIGRATED_FLUTTER = "migrated_flutter"
        private const val K_PROFILE = "server_profile"
        private const val K_CURRENT_USER = "current_user"
        private const val K_SERVER_VERSION = "server_version"
        private const val K_SETTINGS = "app_settings"
        private const val K_MONITOR_PRINT_STATES = "monitor_print_states"
        private const val K_MAINTENANCE_NOTIFIED_IDS = "maintenance_notified_ids"
        private const val K_NEEDS_CLIENT_CERT_REIMPORT = "migrated_needs_client_cert"
        private const val K_NEEDS_EDGE_REIMPORT = "migrated_needs_edge_access"

        private const val K_API_KEY = "api_key"
        private const val K_JWT = "jwt"
        private const val K_USERNAME = "username"
        private const val K_PASSWORD = "password"
        private const val K_CA_NAME = "ca_name"
        private const val K_CA_PEM = "ca_pem"
        private const val K_CERT_NAME = "cert_name"
        private const val K_CERT_DATA = "cert_data"
        private const val K_CERT_PASSWORD = "cert_password"
        private const val K_EDGE = "edge"
    }
}
