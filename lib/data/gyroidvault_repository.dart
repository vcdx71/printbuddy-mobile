import 'package:dio/dio.dart';

import '../core/api/api_exceptions.dart';
import '../core/api/dio_json.dart';
import '../core/api/endpoints.dart';
import '../core/api/observed_capability.dart';
import '../core/api/server_version.dart';
import '../core/api/server_version_service.dart';
import '../core/models/gyroidvault.dart';

/// Self-hosted GyroidVault model library proxied by Printbuddy.
class GyroidVaultRepository {
  GyroidVaultRepository(this._dio, [this._version]);

  final Dio _dio;
  final ServerVersionService? _version;

  late final capability = ObservedCapability(
    ServerFeature.gyroidVault,
    _version,
  );

  /// `null` when this server has no GyroidVault routes (404) or this session
  /// lacks `library:read` (403).
  Future<GyroidVaultStatus?> status() => capability.watching(
    () =>
        _dio.getObject(Endpoints.gyroidvaultStatus, GyroidVaultStatus.fromJson),
    absent: () => null,
    observing: treat404AsAbsent,
  );

  Future<GyroidVaultSettings> settings() => guardKeepingDetail(
    () => _dio.getObject(
      Endpoints.gyroidvaultSettings,
      GyroidVaultSettings.fromJson,
    ),
  );

  /// Omit [apiKey] (null) to keep the stored key; pass `''` to clear it.
  Future<GyroidVaultSettings> updateSettings({
    bool? enabled,
    bool? reportPrints,
    String? url,
    String? apiKey,
  }) => guardKeepingDetail(
    () => _dio.putObject(
      Endpoints.gyroidvaultSettings,
      GyroidVaultSettings.fromJson,
      data: {
        'enabled': ?enabled,
        'report_prints': ?reportPrints,
        if (url != null) 'url': url.trim(),
        if (apiKey != null) 'api_key': apiKey.trim(),
      },
    ),
  );

  Future<GyroidVaultTestResult> testConnection({
    String? url,
    String? apiKey,
    bool? reportPrints,
  }) => guardKeepingDetail(
    () => _dio.postObject(
      Endpoints.gyroidvaultTest,
      GyroidVaultTestResult.fromJson,
      data: {
        if (url != null && url.trim().isNotEmpty) 'url': url.trim(),
        if (apiKey != null && apiKey.trim().isNotEmpty)
          'api_key': apiKey.trim(),
        'report_prints': ?reportPrints,
      },
    ),
  );

  Future<GyroidVaultModelPage> models(GyroidVaultModelQuery query) =>
      guardKeepingDetail(
        () => _dio.getObject(
          Endpoints.gyroidvaultModels,
          GyroidVaultModelPage.fromJson,
          query: query.toQueryParameters(),
        ),
      );

  Future<GyroidVaultModelDetail> model(int id) => guardKeepingDetail(
    () => _dio.getObject(
      Endpoints.gyroidvaultModel(id),
      GyroidVaultModelDetail.fromJson,
    ),
  );

  Future<List<GyroidVaultCategory>> categories() => guardKeepingDetail(
    () => _dio.getList(
      Endpoints.gyroidvaultCategories,
      GyroidVaultCategory.fromJson,
    ),
  );

  Future<List<GyroidVaultTag>> tags() => guardKeepingDetail(
    () => _dio.getList(Endpoints.gyroidvaultTags, GyroidVaultTag.fromJson),
  );

  /// [folderId] `null` lets the server create/use the top-level `"GyroidVault"`
  /// folder.
  Future<GyroidVaultImportResponse> importFiles({
    required int modelId,
    required List<int> fileIds,
    int? folderId,
  }) => guardKeepingDetail(
    () => _dio.postObject(
      Endpoints.gyroidvaultImport,
      GyroidVaultImportResponse.fromJson,
      data: {'model_id': modelId, 'file_ids': fileIds, 'folder_id': folderId},
    ),
  );

  Future<List<GyroidVaultRecentImport>> recentImports({int limit = 10}) =>
      guardKeepingDetail(
        () => _dio.getList(
          Endpoints.gyroidvaultRecentImports,
          GyroidVaultRecentImport.fromJson,
          query: {'limit': limit},
        ),
      );
}
