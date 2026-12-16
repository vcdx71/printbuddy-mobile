import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/core/models/inventory.dart';
import 'package:bambuddy_mobile/core/models/open_filament_database.dart';
import 'package:bambuddy_mobile/data/open_filament_database_repository.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';

import '../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;
  late RequestLog log;
  late OpenFilamentDatabaseRepository repo;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
    log = captureRequests(dio);
    repo = OpenFilamentDatabaseRepository(dio, ServerVersionService(dio));
  });

  test('brands parses response and settles capability to supported', () async {
    server.onGet(
      '/api/v1/open-filament-database/brands',
      (s) => s.reply(200, {
        'source': 'openfilamentdatabase',
        'count': 2,
        'brands': [
          {
            'id': 'b1',
            'name': 'ELEGOO',
            'slug': 'elegoo',
            'origin': 'CN',
            'material_count': 3,
          },
          {
            'id': 'b2',
            'name': 'Polymaker',
            'slug': 'polymaker',
            'origin': 'US',
            'material_count': 4,
          },
        ],
      }),
    );

    final brands = await repo.brands();
    expect(brands, hasLength(2));
    expect(brands.first.name, 'ELEGOO');
    expect(brands.first.materialCount, 3);
    expect(await repo.capability.supported, isTrue);
  });

  test(
    'brands returns empty and settles capability to absent on 404',
    () async {
      server.onGet(
        '/api/v1/open-filament-database/brands',
        (s) => s.reply(404, {'detail': 'Not Found'}),
      );

      expect(await repo.brands(), isEmpty);
      expect(await repo.capability.supported, isFalse);
    },
  );

  test('walks brand → search → filament → variant prefill', () async {
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo',
      (s) => s.reply(200, {
        'id': 'b1',
        'name': 'ELEGOO',
        'slug': 'elegoo',
        'materials': [
          {'id': 'm1', 'material': 'PLA', 'slug': 'PLA', 'filament_count': 2},
        ],
      }),
    );
    server.onGet(
      '/api/v1/open-filament-database/search',
      (s) => s.reply(200, {
        'filaments': [
          {
            'id': 'f1',
            'name': 'PLA Matte',
            'slug': 'pla_matte',
            'variant_count': 2,
          },
        ],
      }),
      queryParameters: {'brand': 'elegoo', 'material': 'PLA', 'q': 'matte'},
    );
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo/materials/PLA/filaments/pla_matte',
      (s) => s.reply(200, {
        'brand_slug': 'elegoo',
        'material': 'PLA',
        'name': 'PLA Matte',
        'slug': 'pla_matte',
        'min_print_temperature': 190,
        'max_print_temperature': 230,
        'variants': [
          {
            'id': 'v1',
            'name': 'Ice Blue',
            'slug': 'ice_blue',
            'color_hex': '#67C6E3',
            'size_count': 1,
          },
        ],
        'spool_prefill': {
          'material': 'PLA',
          'subtype': 'Matte',
          'nozzle_temp_min': 190,
          'nozzle_temp_max': 230,
          'data_origin': ofdbDataOrigin,
        },
      }),
    );
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo/materials/PLA/filaments/pla_matte/variants/ice_blue',
      (s) => s.reply(200, {
        'spool_prefill': {
          'brand': 'ELEGOO',
          'material': 'PLA',
          'subtype': 'Matte',
          'color_name': 'Ice Blue',
          'rgba': '67C6E3FF',
          'label_weight': 1000,
          'nozzle_temp_min': 190,
          'nozzle_temp_max': 230,
          'slicer_filament': 'OGFE04',
          'slicer_filament_name': 'Elegoo PLA Matte',
          'data_origin': ofdbDataOrigin,
        },
      }),
    );

    final brand = await repo.brand('elegoo');
    expect(brand.materials.single.material, 'PLA');

    final filaments = await repo.search(
      brandSlug: 'elegoo',
      material: 'PLA',
      query: '  matte ',
    );
    expect(filaments.single.slug, 'pla_matte');
    expect(log.calls.last, contains('/api/v1/open-filament-database/search'));

    final filament = await repo.filament(
      brandSlug: 'elegoo',
      material: 'PLA',
      filamentSlug: 'pla_matte',
    );
    expect(filament.variants.single.rgba, '67C6E3FF');
    expect(filament.spoolPrefill?.withBrand('ELEGOO').brand, 'ELEGOO');

    final variant = await repo.variant(
      brandSlug: 'elegoo',
      material: 'PLA',
      filamentSlug: 'pla_matte',
      variantSlug: 'ice_blue',
    );
    expect(variant.spoolPrefill.colorName, 'Ice Blue');
    expect(variant.spoolPrefill.rgba, '67C6E3FF');
    expect(variant.spoolPrefill.nozzleTempMin, 190);
    expect(variant.spoolPrefill.nozzleTempMax, 230);
    expect(variant.spoolPrefill.slicerFilament, 'OGFE04');
    expect(variant.spoolPrefill.dataOrigin, ofdbDataOrigin);
  });

  test(
    'Spool dataOrigin parses, searches as OFDB, and serializes without clearing',
    () {
      final spool = Spool.fromNative(const {
        'id': 42,
        'material': 'PLA',
        'brand': 'ELEGOO',
        'color_name': 'Ice Blue',
        'data_origin': ofdbDataOrigin,
      });
      expect(spool.dataOrigin, ofdbDataOrigin);
      expect(spool.matchesSearch('ofdb'), isTrue);
      expect(spool.matchesSearch('open filament database'), isTrue);
      expect(spool.matchesSearch('openfilamentdatabase'), isTrue);
      expect(spool.matchesSearch('spoolman'), isFalse);

      const createDraft = SpoolDraft(
        material: 'PLA',
        brand: 'ELEGOO',
        dataOrigin: ofdbDataOrigin,
      );
      expect(createDraft.toNativeJson()['data_origin'], ofdbDataOrigin);

      final editDraft = const SpoolDraft(
        material: 'PLA',
        brand: 'ELEGOO',
      ).clearing(spool);
      expect(editDraft.toNativeJson().containsKey('data_origin'), isFalse);
    },
  );
}
