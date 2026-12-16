package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.GyroidVaultCategory
import tech.printbuddy.mobile.phone.data.model.GyroidVaultConfig
import tech.printbuddy.mobile.phone.data.model.GyroidVaultConfigUpdate
import tech.printbuddy.mobile.phone.data.model.GyroidVaultImportRequest
import tech.printbuddy.mobile.phone.data.model.GyroidVaultImportResponse
import tech.printbuddy.mobile.phone.data.model.GyroidVaultModel
import tech.printbuddy.mobile.phone.data.model.GyroidVaultRecentImport
import tech.printbuddy.mobile.phone.data.model.GyroidVaultSearchResponse
import tech.printbuddy.mobile.phone.data.model.GyroidVaultStatus
import tech.printbuddy.mobile.phone.data.model.GyroidVaultTag
import tech.printbuddy.mobile.phone.data.model.GyroidVaultTestResult
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient

/**
 * Printbuddy REST repository for the proxied GyroidVault model library
 * (`/api/v1/gyroidvault/...`).
 *
 * Permissions & security:
 * - Status/browse require `library:read`; import requires `library:upload`.
 * - Config read/update and connection test require `settings:update` (denied to
 *   API keys; fails closed with `403`).
 * - Omit `apiKey` on [updateConfig] to preserve the stored key; set
 *   `clearApiKey = true` to send `""`. Never log API keys.
 * - There is no dedicated GyroidVault sync route in the Printbuddy contract;
 *   per-file import state is read from [GyroidVaultModel.files] on detail fetch.
 */
class GyroidVaultRepository(private val api: PrintbuddyApiClient) {

    /**
     * `GET /api/v1/gyroidvault/status`. Returns `null` when the route is absent
     * (`404`/`405`) or the session lacks `library:read` (`403`).
     */
    suspend fun getStatus(): GyroidVaultStatus? = try {
        val raw = api.get("$ENDPOINT_BASE/status")
        GyroidVaultStatus.fromJson(requireJsonObject(raw, "GyroidVault status"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.isForbidden) null else throw e
    }

    /** `GET /api/v1/gyroidvault/settings` (`settings:update`, denied to API keys). */
    suspend fun getConfig(): GyroidVaultConfig {
        requireNonApiKey(api, "API keys cannot access GyroidVault settings")
        val raw = api.get("$ENDPOINT_BASE/settings")
        return GyroidVaultConfig.fromJson(requireJsonObject(raw, "GyroidVault settings"))
    }

    /**
     * `PUT /api/v1/gyroidvault/settings` (`settings:update`, denied to API keys).
     * Omit `apiKey` to keep the stored key; set `clearApiKey = true` to clear it.
     */
    suspend fun updateConfig(update: GyroidVaultConfigUpdate): GyroidVaultConfig {
        requireNonApiKey(api, "API keys cannot modify GyroidVault settings")
        val normalized = update.copy(
            url = update.url?.trim(),
            apiKey = update.apiKey?.trim()?.takeIf { it.isNotEmpty() },
        )
        val raw = api.put("$ENDPOINT_BASE/settings", jsonBody = normalized.toJson().toString())
        return GyroidVaultConfig.fromJson(requireJsonObject(raw, "GyroidVault settings"))
    }

    /** `POST /api/v1/gyroidvault/test` (`settings:update`, denied to API keys). */
    suspend fun testConnection(
        url: String? = null,
        apiKey: String? = null,
        reportPrints: Boolean? = null,
    ): GyroidVaultTestResult {
        requireNonApiKey(api, "API keys cannot test GyroidVault settings")
        val body = JSONObject().apply {
            url?.trim()?.takeIf { it.isNotEmpty() }?.let { put("url", it) }
            apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { put("api_key", it) }
            reportPrints?.let { put("report_prints", it) }
        }
        val raw = api.post("$ENDPOINT_BASE/test", jsonBody = body.toString())
        return GyroidVaultTestResult.fromJson(requireJsonObject(raw, "GyroidVault test"))
    }

    /** `GET /api/v1/gyroidvault/models` — paginated catalog search/browse. */
    suspend fun searchCatalog(
        query: String? = null,
        categoryId: Int? = null,
        tagId: Int? = null,
        format: String? = null,
        sort: String = "updated",
        order: String? = null,
        page: Int = 1,
        limit: Int = 24,
    ): GyroidVaultSearchResponse {
        val params = linkedMapOf<String, Any?>(
            "sort" to sort.trim().ifEmpty { "updated" },
            "page" to page.coerceAtLeast(1),
            "limit" to limit.coerceAtLeast(1),
        )
        query?.trim()?.takeIf { it.isNotEmpty() }?.let { params["search"] = it }
        categoryId?.let { params["category"] = it.toString() }
        tagId?.let { params["tag"] = it.toString() }
        format?.trim()?.takeIf { it.isNotEmpty() }?.let { params["format"] = it }
        order?.trim()?.takeIf { it.isNotEmpty() }?.let { params["order"] = it }
        val raw = api.get("$ENDPOINT_BASE/models", query = params)
        return GyroidVaultSearchResponse.fromJson(requireJsonObject(raw, "GyroidVault models"))
    }

    /** `GET /api/v1/gyroidvault/models/{id}`. */
    suspend fun getModelDetail(modelId: Int): GyroidVaultModel {
        val raw = api.get("$ENDPOINT_BASE/models/$modelId")
        return GyroidVaultModel.fromJson(requireJsonObject(raw, "GyroidVault model"))
    }

    /** `GET /api/v1/gyroidvault/categories`. */
    suspend fun listCategories(): List<GyroidVaultCategory> {
        val raw = api.get("$ENDPOINT_BASE/categories")
        return parseJsonObjectList(raw, "GyroidVault categories", GyroidVaultCategory::fromMap)
    }

    /** `GET /api/v1/gyroidvault/tags`. */
    suspend fun listTags(): List<GyroidVaultTag> {
        val raw = api.get("$ENDPOINT_BASE/tags")
        return parseJsonObjectList(raw, "GyroidVault tags", GyroidVaultTag::fromMap)
    }

    /** Token-free media URL for `GET /api/v1/gyroidvault/asset?path=...`. */
    fun assetUrl(thumbnailPath: String): String =
        api.mediaUrl("$ENDPOINT_BASE/asset?path=${encodeQueryComponent(thumbnailPath)}")

    /**
     * `POST /api/v1/gyroidvault/import` — imports selected files into the
     * Printbuddy library (`folderId = null` creates/reuses `"GyroidVault"`).
     */
    suspend fun importModel(request: GyroidVaultImportRequest): GyroidVaultImportResponse {
        val raw = api.post(
            path = "$ENDPOINT_BASE/import",
            jsonBody = request.toJson().toString(),
            readTimeoutSeconds = IMPORT_READ_TIMEOUT_S,
        )
        return GyroidVaultImportResponse.fromJson(requireJsonObject(raw, "GyroidVault import"))
    }

    /** Convenience overload of [importModel]. */
    suspend fun importModel(
        modelId: Int,
        fileIds: List<Int>,
        folderId: Int? = null,
    ): GyroidVaultImportResponse = importModel(
        GyroidVaultImportRequest(modelId = modelId, fileIds = fileIds, folderId = folderId),
    )

    /** `GET /api/v1/gyroidvault/recent-imports?limit=10`. */
    suspend fun getRecentImports(limit: Int = 10): List<GyroidVaultRecentImport> {
        val raw = api.get(
            path = "$ENDPOINT_BASE/recent-imports",
            query = mapOf("limit" to limit.coerceAtLeast(1)),
        )
        return parseJsonObjectList(raw, "GyroidVault recent imports", GyroidVaultRecentImport::fromMap)
    }

    companion object {
        private const val ENDPOINT_BASE = "/api/v1/gyroidvault"
        private const val IMPORT_READ_TIMEOUT_S = 120L
    }
}
