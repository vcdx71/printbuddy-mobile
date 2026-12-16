package tech.printbuddy.mobile.wear.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredCredentials(
    val apiKey: String? = null,
    val jwt: String? = null,
    val username: String? = null,
    val password: String? = null,
    val ca: CustomCaConfig? = null,
    val clientCert: ClientCertConfig? = null,
    val edge: EdgeAccessConfig? = null,
)

/**
 * Watch-local persistence: profile, theme, cold-start fleet cache, and
 * AndroidKeyStore AES-256-GCM encrypted credentials for direct REST fallback.
 *
 * Also performs a one-time read of the previous Flutter install's
 * `FlutterSharedPreferences` (`flutter.server_profile`) so upgrading from the
 * Flutter Wear APK keeps the connected server without dropping back to setup.
 */
class WearStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secretPrefs: SharedPreferences =
        appContext.getSharedPreferences(SECRET_PREFS_NAME, Context.MODE_PRIVATE)
    private var lastCacheWriteMs = 0L

    fun loadProfile(): ServerProfile? {
        val raw = prefs.getString(K_PROFILE, null)
        if (raw != null) {
            return parseProfile(raw)
        }
        // One-time upgrade migration from FlutterSharedPreferences.
        if (!prefs.getBoolean(K_MIGRATED_FLUTTER, false)) {
            prefs.edit().putBoolean(K_MIGRATED_FLUTTER, true).apply()
            val legacy = appContext
                .getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(FLUTTER_PROFILE_KEY, null)
            val migrated = legacy?.let(::parseProfile)
            if (migrated != null) {
                saveProfile(migrated)
                return migrated
            }
        }
        return null
    }

    fun saveProfile(profile: ServerProfile) {
        prefs.edit().putString(K_PROFILE, profile.toJson().toString()).apply()
    }

    fun saveTheme(theme: WatchThemeConfig) {
        prefs.edit().apply {
            if (theme.accentSeed != null) putInt(K_ACCENT_SEED, theme.accentSeed) else remove(K_ACCENT_SEED)
            if (theme.accentVariant != null) putString(K_ACCENT_VARIANT, theme.accentVariant) else remove(K_ACCENT_VARIANT)
            putBoolean(K_WATCH_FACE, theme.watchFace)
        }.apply()
    }

    fun loadTheme(): WatchThemeConfig = WatchThemeConfig(
        accentSeed = if (prefs.contains(K_ACCENT_SEED)) prefs.getInt(K_ACCENT_SEED, 0) else null,
        accentVariant = prefs.getString(K_ACCENT_VARIANT, null),
        watchFace = prefs.getBoolean(K_WATCH_FACE, false),
    )

    fun saveConfig(config: WatchConfig) {
        val editor = secretPrefs.edit()
        config.apiKey?.let { editor.putString(K_API_KEY, encrypt(it)) }
        config.jwt?.let { editor.putString(K_JWT, encrypt(it)) }
        if (config.username != null && config.password != null) {
            editor.putString(K_USERNAME, encrypt(config.username))
            editor.putString(K_PASSWORD, encrypt(config.password))
        }
        if (config.ca != null) {
            editor.putString(K_CA_NAME, config.ca.name)
            editor.putString(K_CA_PEM, encrypt(config.ca.pem))
        } else {
            editor.remove(K_CA_NAME).remove(K_CA_PEM)
        }
        if (config.clientCert != null) {
            editor.putString(K_CERT_NAME, config.clientCert.name)
            editor.putString(K_CERT_DATA, encrypt(config.clientCert.dataBase64))
            editor.putString(K_CERT_PASSWORD, encrypt(config.clientCert.password))
        } else {
            editor.remove(K_CERT_NAME).remove(K_CERT_DATA).remove(K_CERT_PASSWORD)
        }
        if (config.edgeRawJson != null) {
            editor.putString(K_EDGE, encrypt(config.edgeRawJson))
        } else {
            editor.remove(K_EDGE)
        }
        check(editor.commit()) { "Failed to persist encrypted watch credentials" }
        saveTheme(config.theme)
        saveProfile(config.profile)
    }

    fun updateJwt(jwt: String) {
        secretPrefs.edit().putString(K_JWT, encrypt(jwt)).apply()
    }

    fun loadCredentials(baseUrl: String): StoredCredentials {
        val caName = secretPrefs.getString(K_CA_NAME, null)
        val caPem = decrypt(secretPrefs.getString(K_CA_PEM, null))
        val certName = secretPrefs.getString(K_CERT_NAME, null)
        val certData = decrypt(secretPrefs.getString(K_CERT_DATA, null))
        val certPw = decrypt(secretPrefs.getString(K_CERT_PASSWORD, null))
        val edgeRaw = decrypt(secretPrefs.getString(K_EDGE, null))
        return StoredCredentials(
            apiKey = decrypt(secretPrefs.getString(K_API_KEY, null)),
            jwt = decrypt(secretPrefs.getString(K_JWT, null)),
            username = decrypt(secretPrefs.getString(K_USERNAME, null)),
            password = decrypt(secretPrefs.getString(K_PASSWORD, null)),
            ca = if (caName != null && caPem != null) CustomCaConfig(caName, caPem) else null,
            clientCert = if (certName != null && certData != null && certPw != null) {
                ClientCertConfig(certName, certData, certPw)
            } else null,
            edge = WatchConfigCodec.parseEdge(edgeRaw, baseUrl),
        )
    }

    fun clearServer() {
        secretPrefs.edit().clear().commit()
        prefs.edit()
            .remove(K_PROFILE)
            .remove(K_CACHE_URL)
            .remove(K_CACHE_BODY)
            .commit()
        lastCacheWriteMs = 0L
    }

    fun loadCachedFleet(profile: ServerProfile?): WearFleet? {
        if (profile == null || profile.isDemo) return null
        val savedUrl = prefs.getString(K_CACHE_URL, null) ?: return null
        if (savedUrl != profile.baseUrl) return null
        val raw = prefs.getString(K_CACHE_BODY, null) ?: return null
        return try {
            val map = WatchWireCodec.jsonToMap(JSONObject(raw))
            WearFleet.fromMap(map, stale = true)
        } catch (_: Exception) {
            null
        }
    }

    fun saveCachedFleet(fleet: WearFleet, profile: ServerProfile?) {
        if (profile == null || profile.isDemo || fleet.stale) return
        val raw = fleet.raw ?: return
        val now = System.currentTimeMillis()
        if (now - lastCacheWriteMs < CACHE_MIN_INTERVAL_MS &&
            prefs.getString(K_CACHE_URL, null) == profile.baseUrl
        ) {
            return
        }
        lastCacheWriteMs = now
        try {
            val encoded = WatchWireCodec.mapToJson(raw).toString()
            prefs.edit()
                .putString(K_CACHE_URL, profile.baseUrl)
                .putString(K_CACHE_BODY, encoded)
                .apply()
        } catch (_: Exception) {
            // Cache writes are best-effort and never fatal.
        }
    }

    private fun parseProfile(raw: String): ServerProfile? = try {
        ServerProfile.fromJson(JSONObject(raw))
    } catch (_: Exception) {
        null
    }

    private fun secretKey(): SecretKey {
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
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrEmpty()) return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.isEmpty()) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "printbuddy_wear_prefs"
        const val SECRET_PREFS_NAME = "printbuddy_wear_secrets"
        const val FLUTTER_PREFS_NAME = "FlutterSharedPreferences"
        const val FLUTTER_PROFILE_KEY = "flutter.server_profile"

        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "printbuddy_wear_credentials_aes_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val K_PROFILE = "server_profile"
        const val K_MIGRATED_FLUTTER = "migrated_flutter_profile"
        const val K_ACCENT_SEED = "accent_seed"
        const val K_ACCENT_VARIANT = "accent_variant"
        const val K_WATCH_FACE = "watch_face"
        const val K_CACHE_URL = "fleet_cache_url"
        const val K_CACHE_BODY = "fleet_cache_body"

        const val K_API_KEY = "api_key"
        const val K_JWT = "jwt"
        const val K_USERNAME = "username"
        const val K_PASSWORD = "password"
        const val K_CA_NAME = "ca_name"
        const val K_CA_PEM = "ca_pem"
        const val K_CERT_NAME = "cert_name"
        const val K_CERT_DATA = "cert_data"
        const val K_CERT_PASSWORD = "cert_password"
        const val K_EDGE = "edge"

        const val CACHE_MIN_INTERVAL_MS = 60_000L
    }
}
