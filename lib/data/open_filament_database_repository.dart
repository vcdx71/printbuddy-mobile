import 'package:app_util/app_util.dart';
import 'package:dio/dio.dart';

import '../core/api/api_exceptions.dart';
import '../core/api/dio_json.dart';
import '../core/api/endpoints.dart';
import '../core/api/observed_capability.dart';
import '../core/api/server_version.dart';
import '../core/api/server_version_service.dart';
import '../core/models/open_filament_database.dart';

/// Printbuddy's proxy for Open Filament Database (`/api/v1/open-filament-database/*`).
class OpenFilamentDatabaseRepository {
  OpenFilamentDatabaseRepository(this._dio, [this._version]);

  final Dio _dio;
  final ServerVersionService? _version;

  late final capability = ObservedCapability(
    ServerFeature.openFilamentDatabase,
    _version,
  );

  Future<List<OfdbBrand>> brands() => capability.watching(
    () async {
      final res = await _dio.get<Map<String, dynamic>>(Endpoints.ofdbBrands);
      return parseJsonList(
        (res.data ?? const {})['brands'],
        OfdbBrand.fromJson,
      );
    },
    absent: () => const [],
    observing: treat404AsAbsent,
  );

  Future<OfdbBrandDetail> brand(String brandSlug) => guardKeepingDetail(
    () => _dio.getObject(
      Endpoints.ofdbBrand(brandSlug),
      OfdbBrandDetail.fromJson,
    ),
  );

  Future<List<OfdbFilamentSummary>> search({
    required String brandSlug,
    required String material,
    String query = '',
  }) => guardKeepingDetail(() async {
    final res = await _dio.get<Map<String, dynamic>>(
      Endpoints.ofdbSearch,
      queryParameters: {
        'brand': brandSlug,
        'material': material,
        'q': query.trim(),
      },
    );
    return parseJsonList(
      (res.data ?? const {})['filaments'],
      OfdbFilamentSummary.fromJson,
    );
  });

  Future<OfdbFilamentDetail> filament({
    required String brandSlug,
    required String material,
    required String filamentSlug,
  }) => guardKeepingDetail(
    () => _dio.getObject(
      Endpoints.ofdbFilament(brandSlug, material, filamentSlug),
      OfdbFilamentDetail.fromJson,
    ),
  );

  Future<OfdbVariantDetail> variant({
    required String brandSlug,
    required String material,
    required String filamentSlug,
    required String variantSlug,
  }) => guardKeepingDetail(
    () => _dio.getObject(
      Endpoints.ofdbVariant(brandSlug, material, filamentSlug, variantSlug),
      OfdbVariantDetail.fromJson,
    ),
  );
}
