package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.AuthStatus
import tech.printbuddy.mobile.phone.data.model.LoginResult
import tech.printbuddy.mobile.phone.data.model.OidcProvider
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.ServerInfo
import tech.printbuddy.mobile.phone.data.model.TwoFactorMethod
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import java.net.URLDecoder
import java.util.Locale

/** Result of probing a Printbuddy server prior to sign-in. */
data class ServerProbeResult(
    /** Final reached base URL after following any `http -> https` redirect. */
    val baseUrl: String,
    val authStatus: AuthStatus,
    val serverInfo: ServerInfo? = null,
    val oidcProviders: List<OidcProvider> = emptyList(),
) {
    val authEnabled: Boolean get() = authStatus.authEnabled
    val requiresSetup: Boolean get() = authStatus.requiresSetup

    /** Only blocks when `requires_setup == true && auth_enabled == false`. */
    val blocksForSetup: Boolean get() = authStatus.blocksForSetup
    val version: String? get() = serverInfo?.version
    val flavor: ServerFlavor? get() = serverInfo?.flavor
}

/** Classification of a candidate URL navigated to inside the OIDC WebView. */
sealed interface OidcRedirectResult {
    /** Intermediate navigation (such as the IdP login screen); let it load. */
    data object Ignore : OidcRedirectResult

    /** Single-use exchange token intercepted from `/login#oidc_token=...`. */
    data class Token(val token: String) : OidcRedirectResult {
        override fun toString(): String = "OidcRedirectResult.Token(present=${token.isNotEmpty()})"
    }

    /** Callback returned `?oidc_error=...`. */
    data class Error(val message: String) : OidcRedirectResult

    /** Navigation rejected (HTTPS -> HTTP downgrade on server host or unsafe scheme). */
    data object Blocked : OidcRedirectResult
}

/**
 * Unauthenticated setup/probe, password login, 2FA, OIDC, API-key verification,
 * and identity/version lookup against a Printbuddy server.
 *
 * Stateless: callers persist credentials via `PhoneStore.saveConfig(...)`. The
 * `2fa_challenge` cookie returned in [LoginResult.Requires2fa] is kept strictly
 * in memory and never persisted or logged.
 */
class AuthRepository {

    /**
     * Probes `/api/v1/updates/version`, `/api/v1/auth/status`, and (when auth is
     * enabled) `/api/v1/auth/oidc/providers`. Adopts any `http -> https` redirect
     * so REST and WebSocket stay on the same scheme.
     */
    suspend fun probeServer(
        baseUrl: String,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): ServerProbeResult {
        val normalized = ServerProfile.normalizeBaseUrl(baseUrl)
        if (normalized.isEmpty()) {
            throw ApiException(ApiErrorCode.BAD_REQUEST, detail = "Server URL is empty")
        }
        return withProbeClient(
            baseUrl = normalized,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        ) { client ->
            val versionResp = client.executeRaw(
                path = ENDPOINT_UPDATES_VERSION,
                method = "GET",
                includeAuth = false,
                allowCrossOriginRedirects = true,
            )
            val serverInfo = if (versionResp.statusCode in 200..299) {
                val obj = parseJsonObjectOrNull(versionResp.body)
                obj?.let(ServerInfo::fromJson)
                    ?: throw ApiException(
                        code = ApiErrorCode.NOT_PRINTBUDDY,
                        statusCode = versionResp.statusCode,
                        detail = "Server is not Printbuddy",
                    )
            } else {
                // Non-200 (e.g. proxy-gated version route) falls through to /auth/status.
                null
            }

            val statusResp = client.executeRaw(
                path = ENDPOINT_AUTH_STATUS,
                method = "GET",
                includeAuth = false,
                allowCrossOriginRedirects = true,
            )
            if (statusResp.statusCode !in 200..299) {
                throw ApiException.fromHttpStatus(statusResp.statusCode, statusResp.body)
            }
            val authStatus = parseJsonObjectOrNull(statusResp.body)?.let(AuthStatus::fromJson)
                ?: throw ApiException(
                    code = ApiErrorCode.NOT_PRINTBUDDY,
                    statusCode = statusResp.statusCode,
                    detail = "Server is not Printbuddy",
                )

            val reachedBaseUrl = baseUrlFromReached(
                finalUrl = statusResp.finalUrl,
                requestedBaseUrl = normalized,
                endpointSuffix = ENDPOINT_AUTH_STATUS,
            )

            val oidcProviders = if (authStatus.authEnabled) {
                if (reachedBaseUrl == normalized) {
                    fetchOidcProviders(client)
                } else {
                    withProbeClient(
                        baseUrl = reachedBaseUrl,
                        ca = ca,
                        clientCert = clientCert,
                        edge = edge,
                    ) { reachedClient -> fetchOidcProviders(reachedClient) }
                }
            } else {
                emptyList()
            }

            ServerProbeResult(
                baseUrl = reachedBaseUrl,
                authStatus = authStatus,
                serverInfo = serverInfo,
                oidcProviders = oidcProviders,
            )
        }
    }

    /**
     * Authenticates with username and password via `POST /api/v1/auth/login`.
     * Inspects `requires_2fa` before `access_token` and captures any HttpOnly
     * `Set-Cookie: 2fa_challenge=...` in memory on [LoginResult.Requires2fa].
     */
    suspend fun loginPassword(
        baseUrl: String,
        username: String,
        password: String,
        rememberMe: Boolean = true,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): LoginResult {
        val payload = JSONObject()
            .put("username", username)
            .put("password", password)
            .put("remember_me", rememberMe)
            .toString()
            .toRequestBody(PrintbuddyApiClient.JSON_MEDIA)
        return withProbeClient(
            baseUrl = baseUrl,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        ) { client ->
            val resp = client.executeRaw(
                path = PrintbuddyApiClient.ENDPOINT_LOGIN,
                method = "POST",
                body = payload,
                includeAuth = false,
            )
            if (resp.statusCode !in 200..299) {
                throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
            }
            val obj = parseJsonObjectOrNull(resp.body)
            obj?.let { LoginResult.fromJson(it, setCookieHeaders = resp.setCookies) }
                ?: throw ApiException(
                    code = ApiErrorCode.MALFORMED_RESPONSE,
                    statusCode = resp.statusCode,
                    detail = "Malformed login response",
                )
        }
    }

    /**
     * Completes a 2FA challenge via `POST /api/v1/auth/2fa/verify`, replaying
     * `Cookie: 2fa_challenge=...` merged with `CF_Authorization` when HTTPS and
     * host match. [rememberMe] is retained for call-site parity (2FA sessions
     * cannot silently renew from a saved password).
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun verify2fa(
        baseUrl: String,
        preAuthToken: String,
        code: String,
        challengeCookie: String? = null,
        rememberMe: Boolean = true,
        method: TwoFactorMethod = TwoFactorMethod.TOTP,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): LoginResult.Success {
        val payload = JSONObject()
            .put("pre_auth_token", preAuthToken)
            .put("code", code.trim().uppercase(Locale.US))
            .put("method", method.wireName)
            .toString()
            .toRequestBody(PrintbuddyApiClient.JSON_MEDIA)
        val cookieHeader = formatChallengeCookie(challengeCookie)
        return withProbeClient(
            baseUrl = baseUrl,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        ) { client ->
            val resp = client.executeRaw(
                path = ENDPOINT_2FA_VERIFY,
                method = "POST",
                body = payload,
                includeAuth = false,
                extraCookie = cookieHeader,
            )
            if (resp.statusCode !in 200..299) {
                throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
            }
            val obj = parseJsonObjectOrNull(resp.body)
            val token = obj?.takeIf { !it.isNull("access_token") }
                ?.let { it.opt("access_token") as? String }
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw ApiException(
                    code = ApiErrorCode.MALFORMED_RESPONSE,
                    statusCode = resp.statusCode,
                    detail = "Malformed 2FA verification response",
                )
            val user = obj.takeIf { !it.isNull("user") }
                ?.optJSONObject("user")
                ?.let(CurrentUser::fromJson)
            LoginResult.Success(token = token, user = user)
        }
    }

    /**
     * Requests a fresh email OTP via `POST /api/v1/auth/2fa/email/send` and
     * returns the rotated `pre_auth_token` (or [preAuthToken] if the server
     * omitted a non-empty replacement). Use [resendEmail2faChallenge] to also
     * retain a rotated `2fa_challenge` cookie when sent.
     */
    suspend fun resendEmail2fa(
        baseUrl: String,
        preAuthToken: String,
        challengeCookie: String? = null,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): String {
        val updated = sendEmail2faInternal(
            baseUrl = baseUrl,
            preAuthToken = preAuthToken,
            challengeCookie = challengeCookie,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        )
        return updated.first
    }

    /**
     * Variant of [resendEmail2fa] returning an updated [LoginResult.Requires2fa]
     * with both the rotated `pre_auth_token` and any refreshed `2fa_challenge`
     * cookie.
     */
    suspend fun resendEmail2faChallenge(
        baseUrl: String,
        challenge: LoginResult.Requires2fa,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): LoginResult.Requires2fa {
        val (freshToken, freshCookie) = sendEmail2faInternal(
            baseUrl = baseUrl,
            preAuthToken = challenge.preAuthToken,
            challengeCookie = challenge.challengeCookie,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        )
        return challenge.copy(
            preAuthToken = freshToken,
            challengeCookie = freshCookie ?: challenge.challengeCookie,
        )
    }

    private suspend fun sendEmail2faInternal(
        baseUrl: String,
        preAuthToken: String,
        challengeCookie: String?,
        ca: CustomCaConfig?,
        clientCert: ClientCertConfig?,
        edge: EdgeAccessConfig?,
    ): Pair<String, String?> {
        val payload = JSONObject()
            .put("pre_auth_token", preAuthToken)
            .toString()
            .toRequestBody(PrintbuddyApiClient.JSON_MEDIA)
        val cookieHeader = formatChallengeCookie(challengeCookie)
        return withProbeClient(
            baseUrl = baseUrl,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        ) { client ->
            val resp = client.executeRaw(
                path = ENDPOINT_2FA_EMAIL_SEND,
                method = "POST",
                body = payload,
                includeAuth = false,
                extraCookie = cookieHeader,
            )
            if (resp.statusCode !in 200..299) {
                throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
            }
            val obj = parseJsonObjectOrNull(resp.body)
            val freshToken = obj?.takeIf { !it.isNull("pre_auth_token") }
                ?.let { it.opt("pre_auth_token") as? String }
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: preAuthToken
            val freshCookie = TwoFactorMethod.readChallengeCookie(resp.setCookies)
            freshToken to freshCookie
        }
    }

    /**
     * Fetches the IdP authorization URL (`auth_url`, carrying server-managed
     * PKCE, state, and nonce) from `GET /api/v1/auth/oidc/authorize/{providerId}`
     * and validates that it uses `http` or `https` with a non-empty host.
     */
    suspend fun oidcAuthorizeUrl(
        baseUrl: String,
        providerId: Int,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): String = withProbeClient(
        baseUrl = baseUrl,
        ca = ca,
        clientCert = clientCert,
        edge = edge,
    ) { client ->
        val resp = client.executeRaw(
            path = "$ENDPOINT_OIDC_AUTHORIZE/$providerId",
            method = "GET",
            includeAuth = false,
        )
        if (resp.statusCode !in 200..299) {
            throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
        }
        val obj = parseJsonObjectOrNull(resp.body)
        val rawUrl = obj?.takeIf { !it.isNull("auth_url") }
            ?.let { it.opt("auth_url") as? String }
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                statusCode = resp.statusCode,
                detail = "OIDC authorize response missing auth_url",
            )
        val parsed = rawUrl.toHttpUrlOrNull()
        if (parsed == null || parsed.host.isEmpty()) {
            throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                statusCode = resp.statusCode,
                detail = "OIDC authorize URL is invalid",
            )
        }
        if (client.baseUrl.startsWith("https://", ignoreCase = true) && !parsed.isHttps) {
            throw ApiException(
                code = ApiErrorCode.BAD_RESPONSE,
                statusCode = resp.statusCode,
                detail = "OIDC authorize URL must use HTTPS for an HTTPS server",
            )
        }
        rawUrl
    }

    /**
     * Validates an OIDC WebView redirect against [probedBaseUrl].
     *
     * - Rejects non-`http`/`https` schemes (except `about:blank`) and any
     *   `https -> http` downgrade targeting the server's host with
     *   [OidcRedirectResult.Blocked].
     * - Requires an exact case-insensitive host and effective port match
     *   (allowing default-port `http:80 -> https:443` upgrade).
     * - Parses `?oidc_error=...` on `basePath`, `basePath/`, or `basePath/login`,
     *   and `#oidc_token=...` on `basePath/login` (`application/x-www-form-urlencoded`).
     */
    fun validateOidcRedirect(
        probedBaseUrl: String,
        candidateUrl: String,
    ): OidcRedirectResult {
        val expected = ServerProfile.normalizeBaseUrl(probedBaseUrl).toHttpUrlOrNull()
            ?: return OidcRedirectResult.Ignore
        val trimmed = candidateUrl.trim()
        if (trimmed.isEmpty() || trimmed.equals("about:blank", ignoreCase = true)) {
            return OidcRedirectResult.Ignore
        }
        val candidate = trimmed.toHttpUrlOrNull() ?: return OidcRedirectResult.Blocked
        if (!candidate.host.equals(expected.host, ignoreCase = true)) {
            return OidcRedirectResult.Ignore
        }
        if (expected.isHttps && !candidate.isHttps) {
            return OidcRedirectResult.Blocked
        }
        val upgradedDefaultPort = !expected.isHttps &&
            expected.port == 80 &&
            candidate.isHttps &&
            candidate.port == 443
        if (candidate.port != expected.port && !upgradedDefaultPort) {
            return OidcRedirectResult.Ignore
        }

        val basePath = expected.encodedPath.trimEnd('/')
        val path = candidate.encodedPath
        val error = candidate.queryParameter("oidc_error")
        if (!error.isNullOrEmpty() &&
            (path == basePath || path == "$basePath/" || path == "$basePath/login")
        ) {
            return OidcRedirectResult.Error(error)
        }

        if (path != "$basePath/login") return OidcRedirectResult.Ignore
        val rawFragment = candidate.encodedFragment ?: return OidcRedirectResult.Ignore
        if (rawFragment.isEmpty()) return OidcRedirectResult.Ignore
        val token = extractFormParam(rawFragment, "oidc_token") ?: return OidcRedirectResult.Ignore
        return if (token.isNotEmpty()) OidcRedirectResult.Token(token) else OidcRedirectResult.Ignore
    }

    /**
     * Exchanges the single-use `#oidc_token` fragment via
     * `POST /api/v1/auth/oidc/exchange` (`remember_me: true`). Captures the
     * `2fa_challenge` cookie when the server requires a second factor.
     */
    suspend fun exchangeOidcToken(
        baseUrl: String,
        token: String,
        rememberMe: Boolean = true,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): LoginResult {
        val payload = JSONObject()
            .put("oidc_token", token)
            .put("remember_me", rememberMe)
            .toString()
            .toRequestBody(PrintbuddyApiClient.JSON_MEDIA)
        return withProbeClient(
            baseUrl = baseUrl,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
        ) { client ->
            val resp = client.executeRaw(
                path = ENDPOINT_OIDC_EXCHANGE,
                method = "POST",
                body = payload,
                includeAuth = false,
            )
            if (resp.statusCode !in 200..299) {
                throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
            }
            val obj = parseJsonObjectOrNull(resp.body)
            obj?.let { LoginResult.fromJson(it, setCookieHeaders = resp.setCookies) }
                ?: throw ApiException(
                    code = ApiErrorCode.MALFORMED_RESPONSE,
                    statusCode = resp.statusCode,
                    detail = "Malformed OIDC exchange response",
                )
        }
    }

    /**
     * Proves [apiKey] against `GET /api/v1/printers/` (trailing slash required).
     * Throws `401` ([ApiErrorCode.UNAUTHORIZED]) when the key is invalid and
     * `403` ([ApiErrorCode.FORBIDDEN], retaining server `detail`) when the key is
     * recognized but lacks scope or its owner is disabled.
     *
     * Once verified, attempts `GET /api/v1/auth/me` to populate [CurrentUser],
     * returning `null` if `/auth/me` refuses or omits the profile.
     */
    suspend fun verifyApiKey(
        baseUrl: String,
        apiKey: String,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
    ): CurrentUser? = withProbeClient(
        baseUrl = baseUrl,
        ca = ca,
        clientCert = clientCert,
        edge = edge,
        apiKey = apiKey,
    ) { client ->
        client.get(ENDPOINT_PRINTERS)
        try {
            fetchCurrentUser(client)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isEdgeAccessError) throw e
            null
        }
    }

    /** Fetches the signed-in user from `GET /api/v1/auth/me`. */
    suspend fun fetchCurrentUser(api: PrintbuddyApiClient): CurrentUser {
        val raw = api.get(ENDPOINT_AUTH_ME)
        val obj = parseJsonObjectOrNull(raw)
        return obj?.let(CurrentUser::fromJson)
            ?: throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                detail = "Malformed user profile response",
            )
    }

    /** Fetches structured server identity from `GET /api/v1/updates/version`, or `null`. */
    suspend fun fetchServerInfo(api: PrintbuddyApiClient): ServerInfo? = try {
        val raw = api.get(ENDPOINT_UPDATES_VERSION)
        parseJsonObjectOrNull(raw)?.let(ServerInfo::fromJson)
    } catch (e: CancellationException) {
        throw e
    } catch (_: ApiException) {
        null
    }

    /** Fetches the server version string from `GET /api/v1/updates/version`, or `null`. */
    suspend fun fetchServerVersion(api: PrintbuddyApiClient): String? = try {
        val raw = api.get(ENDPOINT_UPDATES_VERSION)
        val obj = parseJsonObjectOrNull(raw)
        obj?.takeIf { !it.isNull("version") }
            ?.let { it.opt("version") as? String }
            ?.trim()?.takeIf { it.isNotEmpty() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: ApiException) {
        null
    }

    private suspend fun <T> withProbeClient(
        baseUrl: String,
        ca: CustomCaConfig? = null,
        clientCert: ClientCertConfig? = null,
        edge: EdgeAccessConfig? = null,
        apiKey: String? = null,
        block: suspend (PrintbuddyApiClient) -> T,
    ): T = withContext(Dispatchers.IO) {
        PrintbuddyApiClient.forProbe(
            baseUrl = baseUrl,
            ca = ca,
            clientCert = clientCert,
            edge = edge,
            apiKey = apiKey,
        ).use { client -> block(client) }
    }

    private suspend fun fetchOidcProviders(client: PrintbuddyApiClient): List<OidcProvider> = try {
        val resp = client.executeRaw(
            path = ENDPOINT_OIDC_PROVIDERS,
            method = "GET",
            includeAuth = false,
        )
        if (resp.statusCode !in 200..299) {
            emptyList()
        } else {
            val arr = parseJsonArrayOrNull(resp.body) ?: return emptyList()
            arr.toList().mapNotNull { it.asStringMap()?.let(OidcProvider::fromMap) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: ApiException) {
        emptyList()
    }

    companion object {
        private const val ENDPOINT_UPDATES_VERSION = "/api/v1/updates/version"
        private const val ENDPOINT_AUTH_STATUS = "/api/v1/auth/status"
        private const val ENDPOINT_AUTH_ME = "/api/v1/auth/me"
        private const val ENDPOINT_2FA_VERIFY = "/api/v1/auth/2fa/verify"
        private const val ENDPOINT_2FA_EMAIL_SEND = "/api/v1/auth/2fa/email/send"
        private const val ENDPOINT_OIDC_PROVIDERS = "/api/v1/auth/oidc/providers"
        private const val ENDPOINT_OIDC_AUTHORIZE = "/api/v1/auth/oidc/authorize"
        private const val ENDPOINT_OIDC_EXCHANGE = "/api/v1/auth/oidc/exchange"
        // Trailing slash is load-bearing on FastAPI's "/" collection route.
        private const val ENDPOINT_PRINTERS = "/api/v1/printers/"

        private fun formatChallengeCookie(value: String?): String? {
            val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return "${TwoFactorMethod.CHALLENGE_COOKIE_NAME}=$clean"
        }

        private fun baseUrlFromReached(
            finalUrl: HttpUrl,
            requestedBaseUrl: String,
            endpointSuffix: String,
        ): String {
            val suffix = endpointSuffix.trimEnd('/')
            val finalPath = finalUrl.encodedPath.trimEnd('/')
            if (!finalPath.endsWith(suffix)) return requestedBaseUrl
            val prefixPath = finalPath.removeSuffix(suffix).trimEnd('/')
            val host = finalUrl.host
            if (host.isEmpty()) return requestedBaseUrl
            val hostPart = if (host.contains(':') && !host.startsWith('[')) "[$host]" else host
            val defaultPort = HttpUrl.defaultPort(finalUrl.scheme)
            val portPart = if (finalUrl.port != defaultPort) ":${finalUrl.port}" else ""
            return "${finalUrl.scheme.lowercase(Locale.US)}://$hostPart$portPart$prefixPath"
        }

        private fun extractFormParam(encodedQuery: String, key: String): String? = try {
            var found: String? = null
            for (part in encodedQuery.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val rawKey = if (eq >= 0) part.substring(0, eq) else part
                val rawVal = if (eq >= 0) part.substring(eq + 1) else ""
                if (URLDecoder.decode(rawKey, "UTF-8") == key) {
                    found = URLDecoder.decode(rawVal, "UTF-8")
                    break
                }
            }
            found
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
