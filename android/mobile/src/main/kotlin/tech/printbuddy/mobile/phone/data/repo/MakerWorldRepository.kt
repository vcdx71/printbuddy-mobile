package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.MakerWorldImportRequest
import tech.printbuddy.mobile.phone.data.model.MakerWorldImportResponse
import tech.printbuddy.mobile.phone.data.model.MakerWorldRecentImport
import tech.printbuddy.mobile.phone.data.model.MakerWorldResolvedModel
import tech.printbuddy.mobile.phone.data.model.MakerWorldStatus
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient

/**
 * Printbuddy REST repository for MakerWorld (and future `ModelProviderRegistry`
 * hosts routed through `/api/v1/makerworld/resolve` and `/import`).
 *
 * Permissions: `makerworld:view` for status/resolve/recent-imports;
 * `makerworld:import` for downloading into the Library. Both are allowed for
 * scoped API keys on Printbuddy.
 */
class MakerWorldRepository(private val api: PrintbuddyApiClient) {

    /**
     * `GET /api/v1/makerworld/status`. Returns `null` when the route is absent
     * (`404`/`405`) or the caller lacks `makerworld:view` (`403`).
     */
    suspend fun getStatus(): MakerWorldStatus? = try {
        val raw = api.get("$ENDPOINT_BASE/status")
        MakerWorldStatus.fromJson(requireJsonObject(raw, "MakerWorld status"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode == 501 || e.isForbidden) null else throw e
    }

    /** `POST /api/v1/makerworld/resolve` — resolves a URL to design + plate instances. */
    suspend fun resolve(url: String): MakerWorldResolvedModel {
        val body = JSONObject().put("url", url.trim())
        val raw = api.post(
            path = "$ENDPOINT_BASE/resolve",
            jsonBody = body.toString(),
            readTimeoutSeconds = RESOLVE_READ_TIMEOUT_S,
        )
        return MakerWorldResolvedModel.fromJson(requireJsonObject(raw, "MakerWorld model"))
    }

    /** `POST /api/v1/makerworld/import` — downloads one plate/profile into the Library. */
    suspend fun importModel(request: MakerWorldImportRequest): MakerWorldImportResponse {
        val raw = api.post(
            path = "$ENDPOINT_BASE/import",
            jsonBody = request.toJson().toString(),
            readTimeoutSeconds = IMPORT_READ_TIMEOUT_S,
        )
        return MakerWorldImportResponse.fromJson(requireJsonObject(raw, "MakerWorld import"))
    }

    /** `GET /api/v1/makerworld/recent-imports?limit=20`. */
    suspend fun getRecentImports(limit: Int = 20): List<MakerWorldRecentImport> =
        catchNonAuth(emptyList(), allowForbidden = true) {
            val raw = api.get(
                path = "$ENDPOINT_BASE/recent-imports",
                query = mapOf("limit" to limit.coerceIn(1, 50)),
            )
            parseJsonObjectList(raw, "MakerWorld recent imports", MakerWorldRecentImport::fromMap)
        }

    /**
     * Proxied thumbnail URL on the Printbuddy server (`/api/v1/makerworld/thumbnail?url=`).
     * Loaded via `session.imageLoader` so custom CA / mTLS / Cloudflare Access headers apply.
     */
    fun thumbnailUrl(coverUrl: String?): String? {
        val trimmed = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val base = api.baseUrl.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .addPathSegments("api/v1/makerworld/thumbnail")
            .addQueryParameter("url", trimmed)
            .build()
            .toString()
    }

    companion object {
        private const val ENDPOINT_BASE = "/api/v1/makerworld"
        private const val RESOLVE_READ_TIMEOUT_S = 30L
        private const val IMPORT_READ_TIMEOUT_S = 120L
    }
}
