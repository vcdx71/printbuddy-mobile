package tech.printbuddy.mobile.phone.data

import kotlinx.coroutines.test.runTest
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.LoginResult
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.TwoFactorMethod
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.net.PrintbuddyWsClient
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.repo.AuthRepository
import tech.printbuddy.mobile.phone.data.repo.OidcRedirectResult
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AuthAndApiTest {

    private val authRepo = AuthRepository()

    // --- 1. OIDC redirect validation ---

    @Test
    fun validateOidcRedirect_acceptsExactOriginDecodesAndRedactsToken() {
        val base = "https://pb.example.com"
        val exact = authRepo.validateOidcRedirect(base, "https://pb.example.com/login#oidc_token=tok-123&state=ok")
        assertEquals(OidcRedirectResult.Token("tok-123"), exact)

        val decoded = authRepo.validateOidcRedirect(base, "https://pb.example.com/login#foo=1&oidc_token=a%2Bb%3Dc+d")
        assertEquals(OidcRedirectResult.Token("a+b=c d"), decoded)
        assertFalse(decoded.toString().contains("a+b=c"))

        val secret = authRepo.validateOidcRedirect(base, "https://PB.EXAMPLE.COM/login#oidc_token=super-secret-oidc")
        assertTrue(secret is OidcRedirectResult.Token)
        assertFalse(secret.toString().contains("super-secret-oidc"))

        val err = authRepo.validateOidcRedirect(base, "https://pb.example.com/login?oidc_error=access%20denied")
        assertEquals(OidcRedirectResult.Error("access denied"), err)
        assertEquals(
            OidcRedirectResult.Error("failed"),
            authRepo.validateOidcRedirect(base, "https://pb.example.com/?oidc_error=failed"),
        )

        // Subpath base URL preserves prefix for both token and error routes.
        val subpath = "https://pb.example.com/pb/"
        assertEquals(
            OidcRedirectResult.Token("sub-tok"),
            authRepo.validateOidcRedirect(subpath, "https://pb.example.com/pb/login#oidc_token=sub-tok"),
        )
        assertEquals(
            OidcRedirectResult.Error("e1"),
            authRepo.validateOidcRedirect(subpath, "https://pb.example.com/pb?oidc_error=e1"),
        )
        assertEquals(
            OidcRedirectResult.Error("e2"),
            authRepo.validateOidcRedirect(subpath, "https://pb.example.com/pb/?oidc_error=e2"),
        )
        assertEquals(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect(subpath, "https://pb.example.com/login#oidc_token=wrong-prefix"),
        )

        // Default-port http:80 -> https:443 upgrade is allowed (implicit and explicit).
        assertEquals(
            OidcRedirectResult.Token("up-1"),
            authRepo.validateOidcRedirect("http://pb.local", "https://pb.local/login#oidc_token=up-1"),
        )
        assertEquals(
            OidcRedirectResult.Token("up-2"),
            authRepo.validateOidcRedirect("http://pb.local:80", "https://pb.local:443/login#oidc_token=up-2"),
        )
        // Explicit custom port match is allowed.
        assertEquals(
            OidcRedirectResult.Token("port-ok"),
            authRepo.validateOidcRedirect("https://pb.local:8443", "https://pb.local:8443/login#oidc_token=port-ok"),
        )
    }

    @Test
    fun validateOidcRedirect_blocksDowngradeAndUnsafeSchemesAndIgnoresOtherTargets() {
        // HTTPS -> HTTP downgrade on server host is strictly blocked.
        assertSame(
            OidcRedirectResult.Blocked,
            authRepo.validateOidcRedirect("https://pb.example.com", "http://pb.example.com/login#oidc_token=x"),
        )
        assertSame(
            OidcRedirectResult.Blocked,
            authRepo.validateOidcRedirect("https://pb.example.com:8443", "http://pb.example.com:8443/login#oidc_token=x"),
        )
        assertSame(
            OidcRedirectResult.Blocked,
            authRepo.validateOidcRedirect("https://pb.example.com", "http://pb.example.com/dashboard"),
        )

        // Non-http(s) schemes are blocked (except about:blank).
        assertSame(OidcRedirectResult.Blocked, authRepo.validateOidcRedirect("https://pb.example.com", "javascript:alert(1)"))
        assertSame(OidcRedirectResult.Blocked, authRepo.validateOidcRedirect("https://pb.example.com", "intent://scan/#Intent;end"))
        assertSame(OidcRedirectResult.Blocked, authRepo.validateOidcRedirect("https://pb.example.com", "file:///etc/passwd"))
        assertSame(OidcRedirectResult.Blocked, authRepo.validateOidcRedirect("https://pb.example.com", "data:text/html,hi"))
        assertSame(OidcRedirectResult.Ignore, authRepo.validateOidcRedirect("https://pb.example.com", "about:blank"))
        assertSame(OidcRedirectResult.Ignore, authRepo.validateOidcRedirect("https://pb.example.com", "   "))

        // Different host or port is ignored.
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://idp.example.com/authorize?client_id=1"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://evil.example.com/login#oidc_token=stolen"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("http://pb.local:8080", "https://pb.local:8443/login#oidc_token=wrong-port"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.local:8443", "https://pb.local:9443/login#oidc_token=wrong-port"),
        )

        // Non-/login path, missing/empty token, or malformed percent-encoding are ignored.
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://pb.example.com/dashboard#oidc_token=x"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://pb.example.com/other?oidc_error=x"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://pb.example.com/login#oidc_token="),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://pb.example.com/login#other=1"),
        )
        assertSame(
            OidcRedirectResult.Ignore,
            authRepo.validateOidcRedirect("https://pb.example.com", "https://pb.example.com/login#oidc_token=%ZZ"),
        )
    }

    // --- 2. Cookie merging ---

    @Test
    fun mergeCookieHeaders_mergesReplacesDuplicatesAndHandlesBlank() {
        assertEquals(
            "CF_Authorization=jwt1",
            PrintbuddyApiClient.mergeCookieHeaders(null, "CF_Authorization" to "jwt1"),
        )
        assertEquals(
            "CF_Authorization=jwt1",
            PrintbuddyApiClient.mergeCookieHeaders("   ", "CF_Authorization" to "jwt1"),
        )
        assertEquals(
            "2fa_challenge=chal-1; CF_Authorization=jwt1",
            PrintbuddyApiClient.mergeCookieHeaders("2fa_challenge=chal-1", "CF_Authorization" to "jwt1"),
        )
        assertEquals(
            "2fa_challenge=chal-1; theme=dark; CF_Authorization=jwt-new",
            PrintbuddyApiClient.mergeCookieHeaders(
                "2fa_challenge=chal-1; CF_Authorization=jwt-old; theme=dark; CF_Authorization=jwt-older",
                "CF_Authorization" to "jwt-new",
            ),
        )
        assertEquals(
            "a=1; b=2; c=3",
            PrintbuddyApiClient.mergeCookieHeaders("a=1; ; b=old", "b" to "2", "c" to "3"),
        )
    }

    // --- 3. ApiException & FastAPI error parsing ---

    @Test
    fun apiException_fromHttpStatusAndParseFastApiError() {
        val notFound = ApiException.fromHttpStatus(404, """{"detail":"Printer not found"}""")
        assertEquals(ApiErrorCode.NOT_FOUND, notFound.code)
        assertEquals(404, notFound.statusCode)
        assertEquals("Printer not found", notFound.detail)
        assertTrue(notFound.isRouteAbsent)
        assertEquals("notFound", notFound.toWearErrorCode())

        val methodNotAllowed = ApiException.fromHttpStatus(405, """{"detail":"Method Not Allowed"}""")
        assertEquals(ApiErrorCode.ROUTE_ABSENT, methodNotAllowed.code)
        assertEquals(405, methodNotAllowed.statusCode)
        assertTrue(methodNotAllowed.isRouteAbsent)
        assertEquals("routeAbsent", methodNotAllowed.toWearErrorCode())

        val objErr = ApiException.fromHttpStatus(
            400,
            """{"detail":{"code":"octoprint_permissions_missing","message":"Missing STATUS","missing_permissions":["STATUS"]}}""",
        )
        assertEquals(ApiErrorCode.BAD_REQUEST, objErr.code)
        assertEquals("octoprint_permissions_missing", objErr.detailCode)
        assertEquals("Missing STATUS", objErr.detail)
        assertNotNull(objErr.rawDetail)
        assertTrue(objErr.rawDetail!!.contains("missing_permissions"))
        assertFalse(objErr.isRouteAbsent)
        assertEquals("badRequest", objErr.toWearErrorCode())

        val pydantic = ApiException.fromHttpStatus(
            422,
            """{"detail":[{"loc":["body","pw"],"msg":"Value error, Too short"},{"loc":["body","name"],"msg":"Field required"}]}""",
        )
        assertEquals(ApiErrorCode.BAD_REQUEST, pydantic.code)
        assertEquals("Too short\nField required", pydantic.detail)

        val nginxCert = ApiException.fromHttpStatus(400, "<html>400 No required SSL certificate was sent</html>")
        assertEquals(ApiErrorCode.CLIENT_CERT_REFUSED, nginxCert.code)
        assertEquals("network", nginxCert.toWearErrorCode())

        val unauth = ApiException.fromHttpStatus(401, """{"detail":"Invalid or expired pre-auth token"}""")
        assertEquals(ApiErrorCode.UNAUTHORIZED, unauth.code)
        assertTrue(unauth.isUnauthorized)
        assertTrue(unauth.isAuthError)
        assertTrue(unauth.isTwoFactorChallengeExpired)
        assertEquals("unauthorized", unauth.toWearErrorCode())

        val forbidden = ApiException.fromHttpStatus(403, """{"detail":"API key owner account is deactivated"}""")
        assertEquals(ApiErrorCode.FORBIDDEN, forbidden.code)
        assertTrue(forbidden.isForbidden)
        assertTrue(forbidden.isAuthError)
        assertTrue(forbidden.isApiKeyOwnerDisabled)
        assertEquals("forbidden", forbidden.toWearErrorCode())

        val rateLimited = ApiException.fromHttpStatus(429, """{"detail":"Too many requests"}""")
        assertEquals(ApiErrorCode.TOO_MANY_ATTEMPTS, rateLimited.code)
        assertEquals("tooManyAttempts", rateLimited.toWearErrorCode())

        val conflict = ApiException.fromHttpStatus(409, """{"detail":"Already idle"}""")
        assertEquals(ApiErrorCode.CONFLICT, conflict.code)
        assertEquals("conflict", conflict.toWearErrorCode())

        val nullDetail = ApiException.parseFastApiError("""{"detail":null}""")
        assertNull(nullDetail.message)
        assertNull(nullDetail.code)
        assertNull(nullDetail.rawDetail)

        val redacted = ApiException.fromThrowable(IOException("GET /ws?token=leak123&x=1 failed"))
        assertEquals(ApiErrorCode.NETWORK, redacted.code)
        assertFalse(redacted.detail.orEmpty().contains("leak123"))
        assertTrue(redacted.detail.orEmpty().contains("token=[redacted]"))
    }

    @Test
    fun apiException_toWearErrorCodeCoversAllCodes() {
        val expected = mapOf(
            ApiErrorCode.UNAUTHORIZED to "unauthorized",
            ApiErrorCode.FORBIDDEN to "forbidden",
            ApiErrorCode.NOT_FOUND to "notFound",
            ApiErrorCode.ROUTE_ABSENT to "routeAbsent",
            ApiErrorCode.TOO_MANY_ATTEMPTS to "tooManyAttempts",
            ApiErrorCode.BAD_REQUEST to "badRequest",
            ApiErrorCode.CONFLICT to "conflict",
            ApiErrorCode.NETWORK to "network",
            ApiErrorCode.BAD_CERTIFICATE to "network",
            ApiErrorCode.CLIENT_CERT_REFUSED to "network",
            ApiErrorCode.EDGE_ACCESS_REQUIRED to "network",
            ApiErrorCode.EDGE_ACCESS_REJECTED to "network",
            ApiErrorCode.CANCELLED to "cancelled",
            ApiErrorCode.BAD_RESPONSE to "badResponse",
            ApiErrorCode.MALFORMED_RESPONSE to "badResponse",
            ApiErrorCode.NOT_PRINTBUDDY to "badResponse",
        )
        assertEquals(ApiErrorCode.entries.toSet(), expected.keys)
        for ((code, wire) in expected) {
            assertEquals(code.name, wire, ApiException(code).toWearErrorCode())
        }
    }

    // --- 4. Media / token / auth behavior ---

    @Test
    fun apiClient_mediaUrlAndApiKeyModeNeverCallsMediaToken() = runTest {
        val mediaTokenHits = AtomicInteger(0)
        withLocalServer({ exchange ->
            if (exchange.requestURI.path == "/api/v1/auth/media-token") {
                mediaTokenHits.incrementAndGet()
                sendJson(exchange, 200, """{"token":"should-not-mint"}""")
            } else {
                sendJson(exchange, 404, """{"detail":"not found"}""")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(
                baseUrl = baseUrl,
                apiKey = "bb_secret_key",
                authMode = AuthMode.API_KEY,
            ).use { api ->
                assertEquals("$baseUrl/api/v1/printers/1/cover", api.mediaUrl("/api/v1/printers/1/cover"))
                assertEquals("$baseUrl/api/v1/printers/1/image?v=2.png", api.mediaUrl("api/v1/printers/1/image?v=2.png"))
                assertEquals("", api.mediaUrl("//evil.example.com/steal.png"))
                assertEquals("", api.mediaUrl("///triple"))
                assertEquals("", api.mediaUrl("   "))
                assertEquals("", api.mediaUrl("/bad\r\nheader"))
                assertEquals("", api.mediaUrl("/bad\\slash"))

                // External origin and protocol-relative paths never get credentials or tokens.
                assertEquals(
                    "https://cdn.other.example/img.png" to emptyMap<String, String>(),
                    api.authorizedMediaUrl("https://cdn.other.example/img.png"),
                )
                assertEquals(
                    "" to emptyMap<String, String>(),
                    api.authorizedMediaUrl("//evil.example.com/img.png"),
                )

                // API_KEY mode skips /api/v1/auth/media-token completely and uses X-API-Key header.
                assertNull(api.mediaToken())
                assertNull(api.mediaToken(forceRefresh = true))
                val (url, headers) = api.authorizedMediaUrl("/api/v1/printers/1/cover?view=top")
                assertEquals("$baseUrl/api/v1/printers/1/cover?view=top", url)
                assertEquals(mapOf("X-API-Key" to "bb_secret_key"), headers)
                assertFalse(url.contains("token="))
                assertEquals(0, mediaTokenHits.get())
            }
        }
    }

    @Test
    fun apiClient_jwtMediaTokenCachesPreservesQueryAndFallsBackOn405() = runTest {
        val mediaHits = AtomicInteger(0)
        val cameraHits = AtomicInteger(0)
        val return405 = AtomicInteger(0)
        val lastAuthHeader = AtomicReference<String?>()

        withLocalServer({ exchange ->
            lastAuthHeader.set(exchange.requestHeaders.getFirst("Authorization"))
            when (exchange.requestURI.path) {
                "/api/v1/auth/media-token" -> {
                    val n = mediaHits.incrementAndGet()
                    if (return405.get() == 1) {
                        sendJson(exchange, 405, """{"detail":"Method Not Allowed"}""")
                    } else {
                        sendJson(exchange, 200, """{"token":"media-tok-$n"}""")
                    }
                }
                "/api/v1/printers/camera/stream-token" -> {
                    val n = cameraHits.incrementAndGet()
                    sendJson(exchange, 200, """{"token":"cam-tok-$n"}""")
                }
                else -> sendJson(exchange, 404, """{"detail":"not found"}""")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl, jwt = "jwt-abc").use { api ->
                val (url1, headers1) = api.authorizedMediaUrl("/api/v1/printers/1/cover?view=top")
                assertEquals("$baseUrl/api/v1/printers/1/cover?view=top&token=media-tok-1", url1)
                assertEquals(emptyMap<String, String>(), headers1)
                assertEquals("Bearer jwt-abc", lastAuthHeader.get())

                // Cached on second call.
                val (url2, _) = api.authorizedMediaUrl("/api/v1/archives/9/thumbnail")
                assertEquals("$baseUrl/api/v1/archives/9/thumbnail?token=media-tok-1", url2)
                assertEquals(1, mediaHits.get())

                // Force refresh hitting 405 falls back to cameraStreamToken and latches absence.
                return405.set(1)
                assertEquals("cam-tok-1", api.mediaToken(forceRefresh = true))
                assertEquals("cam-tok-1", api.mediaToken())
                assertEquals(2, mediaHits.get())
                assertEquals(1, cameraHits.get())
            }
        }
    }

    @Test
    fun extrasRepository_haSelectStatesAndChoosePreserveExactOptionCasing() = runTest {
        val lastQuery = AtomicReference<String?>()
        val lastBody = AtomicReference<String?>()
        val lastPath = AtomicReference<String?>()

        withLocalServer({ exchange ->
            lastPath.set(exchange.requestURI.path)
            lastQuery.set(exchange.requestURI.rawQuery)
            when {
                exchange.method == "GET" && exchange.requestURI.path == "/api/v1/ha-selects/by-printer/3/states" -> {
                    sendJson(
                        exchange,
                        200,
                        """[{"id":7,"name":"Live View Camera","entity_id":"select.h3c_live_view_camera","state":"main","options":["main","BirdsEye"],"reachable":true,"show_on_printer_card":true,"show_in_camera_view":true}]""",
                    )
                }
                exchange.method == "POST" && exchange.requestURI.path == "/api/v1/ha-selects/7/select" -> {
                    lastBody.set(readBody(exchange))
                    sendJson(
                        exchange,
                        200,
                        """{"id":7,"name":"Live View Camera","entity_id":"select.h3c_live_view_camera","state":"BirdsEye","options":["main","BirdsEye"],"reachable":true,"show_on_printer_card":true,"show_in_camera_view":true}""",
                    )
                }
                else -> sendJson(exchange, 404, """{"detail":"Not Found"}""")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl, jwt = "jwt-abc").use { api ->
                val extras = tech.printbuddy.mobile.phone.data.repo.ExtrasRepository(api)
                val states = extras.getHaSelectStates(printerId = 3, surface = "camera")
                assertEquals("surface=camera", lastQuery.get())
                assertEquals(1, states.size)
                assertEquals("main", states.single().activeOption)

                val updated = extras.chooseHaSelectOption(selectId = 7, option = "BirdsEye")
                assertEquals("/api/v1/ha-selects/7/select", lastPath.get())
                assertEquals("BirdsEye", JSONObject(lastBody.get()!!).getString("option"))
                assertEquals("BirdsEye", updated.activeOption)

                val err = runCatching { extras.getHaSelectStates(printerId = 99, surface = "camera") }.exceptionOrNull()
                assertTrue(err is ApiException && err.isRouteAbsent)
            }
        }
    }

    @Test
    fun apiClient_mediaHttpClientRetriesOnceOn401AndNeverOn403() = runTest {
        val mintHits = AtomicInteger(0)
        val okThumbHits = AtomicInteger(0)
        val forbiddenHits = AtomicInteger(0)
        val seenTokens = Collections.synchronizedList(ArrayList<String?>())

        withLocalServer({ exchange ->
            when (exchange.requestURI.path) {
                "/api/v1/auth/media-token" -> {
                    val n = mintHits.incrementAndGet()
                    sendJson(exchange, 200, """{"token":"mt-$n"}""")
                }
                "/api/v1/archives/1/thumbnail" -> {
                    val attempt = okThumbHits.incrementAndGet()
                    val query = exchange.requestURI.rawQuery.orEmpty()
                    seenTokens.add(query.removePrefix("token="))
                    if (attempt == 1) {
                        sendJson(exchange, 401, """{"detail":"expired"}""")
                    } else {
                        sendBytes(exchange, 200, "image/jpeg", byteArrayOf(1, 2, 3))
                    }
                }
                "/api/v1/archives/2/thumbnail" -> {
                    forbiddenHits.incrementAndGet()
                    sendJson(exchange, 403, """{"detail":"forbidden"}""")
                }
                else -> sendJson(exchange, 404, """{"detail":"not found"}""")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl, jwt = "jwt-xyz").use { api ->
                val mediaClient = api.mediaHttpClient
                mediaClient.newCall(Request.Builder().url(api.mediaUrl("/api/v1/archives/1/thumbnail")).build())
                    .execute().use { resp ->
                        assertEquals(200, resp.code)
                        assertEquals(3, resp.body.bytes().size)
                    }
                assertEquals(2, okThumbHits.get())
                assertEquals(2, mintHits.get())
                assertEquals(listOf("mt-1", "mt-2"), seenTokens)

                mediaClient.newCall(Request.Builder().url(api.mediaUrl("/api/v1/archives/2/thumbnail")).build())
                    .execute().use { resp ->
                        assertEquals(403, resp.code)
                    }
                assertEquals(1, forbiddenHits.get())
                assertEquals(2, mintHits.get())
            }
        }
    }

    @Test
    fun apiClient_wsTokenLatches405AndThrowsOn500() = runTest {
        val wsHits = AtomicInteger(0)
        val statusToReturn = AtomicInteger(500)

        withLocalServer({ exchange ->
            if (exchange.requestURI.path == "/api/v1/auth/ws-token") {
                wsHits.incrementAndGet()
                sendJson(exchange, statusToReturn.get(), """{"detail":"err"}""")
            } else {
                sendJson(exchange, 404, "{}")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl, jwt = "jwt-ws").use { api ->
                // Transient 500 must throw so WS backs off instead of falling back to header-only.
                try {
                    api.wsToken()
                    fail("Expected ApiException on 500")
                } catch (e: ApiException) {
                    assertEquals(ApiErrorCode.BAD_RESPONSE, e.code)
                    assertEquals(500, e.statusCode)
                }
                assertEquals(1, wsHits.get())

                // 405 latches route absent and returns null without further HTTP hits.
                statusToReturn.set(405)
                assertNull(api.wsToken())
                assertNull(api.wsToken())
                assertEquals(2, wsHits.get())
            }
        }
    }

    @Test
    fun apiClient_wsTokenDoesNotLatchNonJsonProxy404() = runTest {
        val wsHits = AtomicInteger(0)
        val proxyDown = AtomicInteger(1)

        withLocalServer({ exchange ->
            if (exchange.requestURI.path == "/api/v1/auth/ws-token") {
                wsHits.incrementAndGet()
                if (proxyDown.get() == 1) {
                    exchange.send(404, "text/plain; charset=utf-8", "404 page not found".toByteArray())
                } else {
                    sendJson(exchange, 200, """{"token":"ws-recovered"}""")
                }
            } else {
                sendJson(exchange, 404, "{}")
            }
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl, jwt = "jwt-ws").use { api ->
                try {
                    api.wsToken()
                    fail("Expected ApiException on proxy plain-text 404")
                } catch (e: ApiException) {
                    assertEquals(404, e.statusCode)
                }
                proxyDown.set(0)
                assertEquals("ws-recovered", api.wsToken())
                assertEquals(2, wsHits.get())
            }
        }
    }

    @Test
    fun apiClient_preservesTrailingSlashesRepeatedQueryAndBareJsonArrayContentType() = runTest {
        val seenPath = AtomicReference<String?>()
        val seenQuery = AtomicReference<String?>()
        val seenContentType = AtomicReference<String?>()
        val seenBody = AtomicReference<String?>()

        withLocalServer({ exchange ->
            seenPath.set(exchange.requestURI.rawPath)
            seenQuery.set(exchange.requestURI.rawQuery)
            seenContentType.set(exchange.requestHeaders.getFirst("Content-Type"))
            seenBody.set(readBody(exchange))
            sendJson(exchange, 200, "{}")
        }) { baseUrl ->
            PrintbuddyApiClient.forProbe(baseUrl = baseUrl).use { api ->
                api.put("/api/v1/settings/", """{"currency":"USD"}""")
                assertEquals("/api/v1/settings/", seenPath.get())

                api.get("/api/v1/library/files", mapOf("tag_ids" to listOf(1, 2), "include_root" to false, "omit" to null))
                assertEquals("/api/v1/library/files", seenPath.get())
                assertEquals("tag_ids=1&tag_ids=2&include_root=false", seenQuery.get())

                api.post("/api/v1/printers/1/print/skip-objects", "[683]")
                assertTrue(seenContentType.get().orEmpty().startsWith("application/json"))
                assertEquals("[683]", seenBody.get())
            }
        }
    }

    @Test
    fun apiClient_forProbeWrapsInvalidTlsConfig() {
        val badCa = assertThrows(ApiException::class.java) {
            PrintbuddyApiClient.forProbe(
                baseUrl = "https://pb.example.com",
                ca = CustomCaConfig("bad", "not-a-pem"),
            )
        }
        assertEquals(ApiErrorCode.BAD_CERTIFICATE, badCa.code)

        val badCert = assertThrows(ApiException::class.java) {
            PrintbuddyApiClient.forProbe(
                baseUrl = "https://pb.example.com",
                clientCert = ClientCertConfig("bad", "!!!not-base64!!!", "pw"),
            )
        }
        assertEquals(ApiErrorCode.CLIENT_CERT_REFUSED, badCert.code)
    }

    // --- 5. AuthRepository 2FA, probe, and API key verification ---

    @Test
    fun authRepository_twoFactorFlowCapturesCookieReplaysAndRotatesToken() = runTest {
        val verifyCookie = AtomicReference<String?>()
        val verifyBody = AtomicReference<String?>()
        val resendCookie = AtomicReference<String?>()
        val resendBody = AtomicReference<String?>()
        val resendCount = AtomicInteger(0)

        withLocalServer({ exchange ->
            when (exchange.requestURI.path) {
                "/api/v1/auth/login" -> {
                    readBody(exchange)
                    exchange.responseHeaders.add(
                        "Set-Cookie",
                        "2fa_challenge=chal-cookie-1; HttpOnly; Path=/; SameSite=Lax",
                    )
                    // Include access_token alongside requires_2fa to confirm requires_2fa wins.
                    sendJson(
                        exchange,
                        200,
                        """{"requires_2fa":true,"pre_auth_token":"pre-1","two_fa_methods":["totp","email","backup"],"access_token":"must-ignore"}""",
                    )
                }
                "/api/v1/auth/2fa/email/send" -> {
                    resendCookie.set(exchange.requestHeaders.getFirst("Cookie"))
                    resendBody.set(readBody(exchange))
                    if (resendCount.incrementAndGet() == 1) {
                        exchange.responseHeaders.add("Set-Cookie", "2fa_challenge=chal-cookie-2; HttpOnly")
                        sendJson(exchange, 200, """{"pre_auth_token":"pre-2"}""")
                    } else {
                        sendJson(exchange, 200, "{}")
                    }
                }
                "/api/v1/auth/2fa/verify" -> {
                    verifyCookie.set(exchange.requestHeaders.getFirst("Cookie"))
                    verifyBody.set(readBody(exchange))
                    sendJson(
                        exchange,
                        200,
                        """{"access_token":"final-jwt","user":{"id":5,"username":"mike","permissions":["printers:read"]}}""",
                    )
                }
                else -> sendJson(exchange, 404, "{}")
            }
        }) { baseUrl ->
            // Plain HTTP must NOT receive CF_Authorization even when an edge session is supplied.
            val edge = EdgeAccessConfig.BrowserSession(host = "127.0.0.1", cookie = "cf-secret")
            assertFalse(edge.appliesTo(baseUrl))
            assertTrue(edge.appliesTo("https://127.0.0.1:8443/api/v1/auth/2fa/verify"))
            assertEquals(
                "2fa_challenge=chal-cookie-2; CF_Authorization=cf-secret",
                PrintbuddyApiClient.mergeCookieHeaders("2fa_challenge=chal-cookie-2", "CF_Authorization" to edge.cookie),
            )

            val login = authRepo.loginPassword(baseUrl, "mike", "pw", edge = edge)
            assertTrue(login is LoginResult.Requires2fa)
            val challenge = login as LoginResult.Requires2fa
            assertEquals("pre-1", challenge.preAuthToken)
            assertEquals("chal-cookie-1", challenge.challengeCookie)
            assertEquals(listOf(TwoFactorMethod.TOTP, TwoFactorMethod.EMAIL, TwoFactorMethod.BACKUP), challenge.methods)
            assertFalse(challenge.toString().contains("pre-1"))
            assertFalse(challenge.toString().contains("chal-cookie-1"))

            // Resend rotates pre_auth_token and updates 2fa_challenge cookie when returned.
            val rotated = authRepo.resendEmail2faChallenge(baseUrl, challenge, edge = edge)
            assertEquals("2fa_challenge=chal-cookie-1", resendCookie.get())
            assertEquals("pre-1", JSONObject(resendBody.get()!!).getString("pre_auth_token"))
            assertEquals("pre-2", rotated.preAuthToken)
            assertEquals("chal-cookie-2", rotated.challengeCookie)

            // Resend omitting pre_auth_token preserves the existing token.
            val kept = authRepo.resendEmail2faChallenge(baseUrl, rotated, edge = edge)
            assertEquals("pre-2", kept.preAuthToken)
            assertEquals("chal-cookie-2", kept.challengeCookie)
            assertEquals("pre-2", authRepo.resendEmail2fa(baseUrl, kept.preAuthToken, kept.challengeCookie, edge = edge))

            // Verify replays Cookie: 2fa_challenge=... and uppercases/trims the code.
            val verified = authRepo.verify2fa(
                baseUrl = baseUrl,
                preAuthToken = kept.preAuthToken,
                code = " ab12cd34 ",
                challengeCookie = kept.challengeCookie,
                method = TwoFactorMethod.BACKUP,
                edge = edge,
            )
            assertEquals("final-jwt", verified.token)
            assertEquals("mike", verified.user?.username)
            assertEquals("2fa_challenge=chal-cookie-2", verifyCookie.get())
            val sentJson = JSONObject(verifyBody.get()!!)
            assertEquals("pre-2", sentJson.getString("pre_auth_token"))
            assertEquals("AB12CD34", sentJson.getString("code"))
            assertEquals("backup", sentJson.getString("method"))
        }
    }

    @Test
    fun authRepository_probeServerAndVerifyApiKey() = runTest {
        val printersStatus = AtomicInteger(200)
        val meStatus = AtomicInteger(403)
        val seenPrintersPath = AtomicReference<String?>()

        withLocalServer({ exchange ->
            when (exchange.requestURI.rawPath) {
                "/api/v1/updates/version" -> sendJson(
                    exchange,
                    200,
                    """{"version":"0.2.5.7b1","repo":"vmhomelab/Printbuddy"}""",
                )
                "/api/v1/auth/status" -> sendJson(
                    exchange,
                    200,
                    """{"auth_enabled":true,"requires_setup":true}""",
                )
                "/api/v1/auth/oidc/providers" -> sendJson(exchange, 404, """{"detail":"Not Found"}""")
                "/api/v1/printers/" -> {
                    seenPrintersPath.set(exchange.requestURI.rawPath)
                    sendJson(exchange, printersStatus.get(), if (printersStatus.get() == 200) "[]" else """{"detail":"Denied"}""")
                }
                "/api/v1/auth/me" -> sendJson(
                    exchange,
                    meStatus.get(),
                    if (meStatus.get() == 200) """{"id":2,"username":"keyuser","permissions":["printers:read"]}""" else """{"detail":"Forbidden"}""",
                )
                else -> sendJson(exchange, 404, """{"detail":"wrong path"}""")
            }
        }) { baseUrl ->
            val probed = authRepo.probeServer("$baseUrl/api/v1/")
            assertEquals(baseUrl, probed.baseUrl)
            assertEquals(ServerFlavor.PRINTBUDDY, probed.flavor)
            assertEquals("0.2.5.7b1", probed.version)
            assertTrue(probed.authEnabled)
            assertTrue(probed.requiresSetup)
            // Restored DB: requires_setup == true while auth_enabled == true must NOT block setup.
            assertFalse(probed.blocksForSetup)
            assertEquals(emptyList<Any>(), probed.oidcProviders)

            // Valid key with /auth/me 403 succeeds with null user.
            assertNull(authRepo.verifyApiKey(baseUrl, "bb_ok"))
            assertEquals("/api/v1/printers/", seenPrintersPath.get())

            // Valid key with /auth/me 200 returns CurrentUser.
            meStatus.set(200)
            val user = authRepo.verifyApiKey(baseUrl, "bb_ok")
            assertEquals("keyuser", user?.username)

            // 401 -> UNAUTHORIZED; 403 -> FORBIDDEN preserving detail.
            printersStatus.set(401)
            try {
                authRepo.verifyApiKey(baseUrl, "bb_bad")
                fail("Expected 401")
            } catch (e: ApiException) {
                assertEquals(ApiErrorCode.UNAUTHORIZED, e.code)
            }
            printersStatus.set(403)
            try {
                authRepo.verifyApiKey(baseUrl, "bb_limited")
                fail("Expected 403")
            } catch (e: ApiException) {
                assertEquals(ApiErrorCode.FORBIDDEN, e.code)
                assertEquals("Denied", e.detail)
            }
        }
    }

    // --- 6. WebSocket frame parsing ---

    @Test
    fun wsClient_parseEventHandlesAllSupportedFramesAndStripsSecrets() {
        val statusFrame = """
            {
              "type": "printer_status",
              "printer_id": 7,
              "data": {
                "connected": true,
                "state": "RUNNING",
                "progress": 42.5,
                "access_code": "top-secret-lan",
                "auth_token": "top-secret-token",
                "external_camera_url": "rtsp://admin:pass@10.0.0.9/live",
                "nested": {"auth_token": "nested-secret", "safe": 1}
              }
            }
        """.trimIndent()
        val statusEvent = PrintbuddyWsClient.parseEvent(statusFrame) as? WsEvent.PrinterStatusUpdated
        assertNotNull(statusEvent)
        statusEvent!!
        assertEquals(7, statusEvent.printerId)
        assertEquals(7, statusEvent.status.id)
        assertTrue(statusEvent.status.connected)
        assertEquals("RUNNING", statusEvent.status.state)
        assertEquals(42.5, statusEvent.status.progress!!, 0.0001)
        val raw = statusEvent.status.rawMap
        assertNotNull(raw)
        raw!!
        assertFalse(raw.containsKey("access_code"))
        assertFalse(raw.containsKey("auth_token"))
        assertFalse(raw.containsKey("external_camera_url"))
        assertFalse(raw.toString().contains("top-secret"))
        assertFalse(raw.toString().contains("nested-secret"))
        assertFalse(raw.toString().contains("rtsp://"))
        assertFalse(statusEvent.status.toString().contains("top-secret"))

        assertEquals(
            WsEvent.PlateNotEmpty(3, "X1C", "Object detected"),
            PrintbuddyWsClient.parseEvent("""{"type":"plate_not_empty","printer_id":3,"printer_name":"X1C","message":"Object detected"}"""),
        )
        assertEquals(
            WsEvent.PrintStarted(4),
            PrintbuddyWsClient.parseEvent("""{"type":"print_start","printer_id":4}"""),
        )
        assertEquals(
            WsEvent.PrintCompleted(4),
            PrintbuddyWsClient.parseEvent("""{"type":"print_complete","printer_id":4}"""),
        )
        assertEquals(
            WsEvent.PrintCompleted(4, status = "completed", printName = "pixelsnap"),
            PrintbuddyWsClient.parseEvent(
                """{"type":"print_complete","printer_id":4,"data":{"status":"completed","subtask_name":"pixelsnap","filename":"/data/Metadata/plate_1.gcode"}}""",
            ),
        )
        assertEquals(
            WsEvent.PrintCompleted(4, status = null, printName = "part.gcode"),
            PrintbuddyWsClient.parseEvent(
                """{"type":"print_complete","printer_id":4,"data":{"status":123,"subtask_name":false,"filename":"part.gcode"}}""",
            ),
        )
        assertEquals(
            WsEvent.ArchiveUpdated(42, "finish_42.jpg"),
            PrintbuddyWsClient.parseEvent("""{"type":"archive_updated","data":{"id":42,"photo_added":"finish_42.jpg"}}"""),
        )
        assertEquals(
            WsEvent.PrintConfirmRequest(2, 99, "Benchy"),
            PrintbuddyWsClient.parseEvent("""{"type":"print_confirm_request","printer_id":2,"data":{"archive_id":99,"print_name":"Benchy"}}"""),
        )
        assertSame(WsEvent.InventoryChanged, PrintbuddyWsClient.parseEvent("""{"type":"inventory_changed"}"""))
        assertSame(WsEvent.InventoryChanged, PrintbuddyWsClient.parseEvent("""{"type":"spool_assignment_changed"}"""))
        assertSame(WsEvent.InventoryChanged, PrintbuddyWsClient.parseEvent("""{"type":"spool_usage_logged"}"""))

        // Control, unknown, dropped-feature, incomplete, and malformed frames return null.
        assertNull(PrintbuddyWsClient.parseEvent("""{"type":"pong"}"""))
        assertNull(PrintbuddyWsClient.parseEvent("""{"type":"pipeline_run_updated","run":{"id":1}}"""))
        assertNull(PrintbuddyWsClient.parseEvent("""{"type":"billing_charge_failed","printer_id":1}"""))
        assertNull(PrintbuddyWsClient.parseEvent("""{"type":"printer_status","printer_id":1}"""))
        assertNull(PrintbuddyWsClient.parseEvent("""{"type":"unknown_future_event"}"""))
        assertNull(PrintbuddyWsClient.parseEvent("not json"))
        assertNull(PrintbuddyWsClient.parseEvent("[1,2,3]"))
        assertNull(PrintbuddyWsClient.parseEvent(""))
    }

    // --- Minimal loopback HTTP/1.1 test server (android.jar-compatible) ---

    private suspend fun withLocalServer(
        handler: (LocalHttpExchange) -> Unit,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        LocalHttpServer(handler).use { server ->
            block(server.baseUrl)
        }
    }

    private fun readBody(exchange: LocalHttpExchange): String =
        exchange.requestBodyBytes.toString(Charsets.UTF_8)

    private fun sendJson(exchange: LocalHttpExchange, status: Int, json: String) {
        sendBytes(exchange, status, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun sendBytes(exchange: LocalHttpExchange, status: Int, contentType: String, bytes: ByteArray) {
        exchange.send(status, contentType, bytes)
    }

    private data class LocalRequestUri(
        val rawPath: String,
        val rawQuery: String?,
    ) {
        val path: String get() = rawPath
    }

    private class LocalHeaders {
        private val entries = ArrayList<Pair<String, String>>()

        fun add(name: String, value: String) {
            entries.add(name to value)
        }

        fun set(name: String, value: String) {
            entries.removeAll { it.first.equals(name, ignoreCase = true) }
            entries.add(name to value)
        }

        fun getFirst(name: String): String? =
            entries.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

        fun all(): List<Pair<String, String>> = entries
    }

    private class LocalHttpExchange(
        @Suppress("unused") val method: String,
        val requestURI: LocalRequestUri,
        val requestHeaders: LocalHeaders,
        val requestBodyBytes: ByteArray,
        private val socket: Socket,
    ) {
        val responseHeaders = LocalHeaders()
        var responded: Boolean = false
            private set

        fun send(status: Int, contentType: String?, body: ByteArray) {
            if (responded) return
            responded = true
            if (contentType != null) responseHeaders.set("Content-Type", contentType)
            responseHeaders.set("Content-Length", body.size.toString())
            responseHeaders.set("Connection", "close")
            val head = buildString {
                append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append("\r\n")
                for ((name, value) in responseHeaders.all()) {
                    append(name).append(": ").append(value).append("\r\n")
                }
                append("\r\n")
            }
            val out = socket.getOutputStream()
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            if (body.isNotEmpty()) out.write(body)
            out.flush()
        }

        private fun reasonPhrase(status: Int): String = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            409 -> "Conflict"
            422 -> "Unprocessable Entity"
            429 -> "Too Many Requests"
            500 -> "Internal Server Error"
            else -> "Status $status"
        }
    }

    private class LocalHttpServer(
        private val handler: (LocalHttpExchange) -> Unit,
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        private val acceptThread = Thread({ acceptLoop() }, "AuthAndApiTest-http").apply {
            isDaemon = true
            start()
        }

        val baseUrl: String get() = "http://127.0.0.1:${serverSocket.localPort}"

        private fun acceptLoop() {
            while (!serverSocket.isClosed) {
                val socket = try {
                    serverSocket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    if (serverSocket.isClosed) break else continue
                }
                try {
                    executor.execute { handleSocket(socket) }
                } catch (_: RejectedExecutionException) {
                    runCatching { socket.close() }
                }
            }
        }

        private fun handleSocket(socket: Socket) {
            try {
                socket.use { s ->
                    s.soTimeout = 5_000
                    val input = BufferedInputStream(s.getInputStream())
                    val requestLine = readAsciiLine(input) ?: return
                    val parts = requestLine.split(' ')
                    if (parts.size < 2) return
                    val method = parts[0]
                    val target = parts[1]
                    val qIdx = target.indexOf('?')
                    val uri = if (qIdx >= 0) {
                        LocalRequestUri(target.substring(0, qIdx), target.substring(qIdx + 1))
                    } else {
                        LocalRequestUri(target, null)
                    }
                    val headers = LocalHeaders()
                    while (true) {
                        val line = readAsciiLine(input) ?: return
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            headers.add(line.substring(0, colon).trim(), line.substring(colon + 1).trim())
                        }
                    }
                    val body = when {
                        headers.getFirst("Transfer-Encoding")?.contains("chunked", ignoreCase = true) == true ->
                            readChunkedBody(input)
                        else -> {
                            val len = headers.getFirst("Content-Length")?.trim()?.toIntOrNull() ?: 0
                            if (len > 0) readExact(input, len) else ByteArray(0)
                        }
                    }
                    val exchange = LocalHttpExchange(method, uri, headers, body, s)
                    try {
                        handler(exchange)
                    } catch (_: Throwable) {
                        runCatching { exchange.send(500, "text/plain; charset=utf-8", ByteArray(0)) }
                    } finally {
                        if (!exchange.responded) {
                            runCatching { exchange.send(204, null, ByteArray(0)) }
                        }
                    }
                }
            } catch (_: IOException) {
                // Ignore client disconnect or shutdown-induced socket closure.
            }
        }

        override fun close() {
            runCatching { serverSocket.close() }
            executor.shutdownNow()
            runCatching { acceptThread.join(1_000L) }
        }

        private fun readAsciiLine(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            var prev = -1
            var any = false
            while (true) {
                val b = input.read()
                if (b < 0) return if (any) out.toString("ISO-8859-1") else null
                any = true
                if (b == '\n'.code) {
                    val bytes = out.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, Charsets.ISO_8859_1)
                }
                out.write(b)
                prev = b
            }
        }

        private fun readExact(input: InputStream, count: Int): ByteArray {
            val buf = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(buf, offset, count - offset)
                if (read < 0) break
                offset += read
            }
            return if (offset == count) buf else buf.copyOf(offset)
        }

        private fun readChunkedBody(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readAsciiLine(input) ?: break
                val sizeHex = sizeLine.substringBefore(';').trim()
                val size = sizeHex.toIntOrNull(16) ?: break
                if (size <= 0) {
                    while (true) {
                        val trailer = readAsciiLine(input) ?: break
                        if (trailer.isEmpty()) break
                    }
                    break
                }
                out.write(readExact(input, size))
                readAsciiLine(input)
            }
            return out.toByteArray()
        }
    }
}
