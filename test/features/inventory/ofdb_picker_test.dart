import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/core/models/open_filament_database.dart';
import 'package:bambuddy_mobile/core/settings/server_profile.dart';
import 'package:bambuddy_mobile/data/open_filament_database_repository.dart';
import 'package:bambuddy_mobile/data/server_settings_repository.dart';
import 'package:bambuddy_mobile/features/inventory/ofdb_sheets.dart';
import 'package:bambuddy_mobile/features/settings/ofdb_settings_screen.dart';
import 'package:bambuddy_mobile/providers.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
  });

  testWidgets('OFDB picker walks brand → material → filament → variant', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/open-filament-database/brands',
      (s) => s.reply(200, {
        'brands': [
          {
            'id': 'b1',
            'name': 'ELEGOO',
            'slug': 'elegoo',
            'origin': 'CN',
            'material_count': 1,
          },
        ],
      }),
    );
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo',
      (s) => s.reply(200, {
        'slug': 'elegoo',
        'name': 'ELEGOO',
        'materials': [
          {'id': 'm1', 'material': 'PLA', 'slug': 'PLA', 'filament_count': 1},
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
            'variant_count': 1,
          },
        ],
      }),
      queryParameters: {'brand': 'elegoo', 'material': 'PLA', 'q': ''},
    );
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo/materials/PLA/filaments/pla_matte',
      (s) => s.reply(200, {
        'brand_slug': 'elegoo',
        'material': 'PLA',
        'name': 'PLA Matte',
        'slug': 'pla_matte',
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
          'data_origin': ofdbDataOrigin,
        },
      }),
    );
    server.onGet(
      '/api/v1/open-filament-database/brands/elegoo/materials/PLA/filaments/pla_matte/variants/ice_blue',
      (s) => s.reply(200, {
        'spool_prefill': {
          'material': 'PLA',
          'subtype': 'Matte',
          'color_name': 'Ice Blue',
          'rgba': '67C6E3FF',
          'label_weight': 1000,
          'nozzle_temp_min': 190,
          'nozzle_temp_max': 230,
          'data_origin': ofdbDataOrigin,
        },
      }),
    );

    OfdbSpoolPrefill? picked;
    final repo = OpenFilamentDatabaseRepository(dio, ServerVersionService(dio));

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          fakeServerProfileOverride(),
          ofdbRepositoryProvider.overrideWithValue(repo),
        ],
        child: plApp(
          Builder(
            builder: (context) => Scaffold(
              body: Center(
                child: FilledButton(
                  onPressed: () async => picked = await showOfdbPicker(context),
                  child: const Text('Open'),
                ),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();

    expect(find.text('ELEGOO'), findsOneWidget);
    await tester.tap(find.text('ELEGOO'));
    await tester.pumpAndSettle();

    expect(find.text('PLA'), findsOneWidget);
    await tester.tap(find.text('PLA'));
    await tester.pumpAndSettle();

    expect(find.text('PLA Matte'), findsOneWidget);
    await tester.tap(find.text('PLA Matte'));
    await tester.pumpAndSettle();

    expect(find.text('Ice Blue'), findsOneWidget);
    await tester.tap(find.text('Ice Blue'));
    await tester.pumpAndSettle();

    expect(picked, isNotNull);
    expect(picked!.brand, 'ELEGOO');
    expect(picked!.material, 'PLA');
    expect(picked!.colorName, 'Ice Blue');
    expect(picked!.rgba, '67C6E3FF');
    expect(picked!.dataOrigin, ofdbDataOrigin);
  });

  testWidgets('OFDB settings toggles open_filament_database_enabled', (
    tester,
  ) async {
    var enabled = true;
    server.onGet(
      '/api/v1/settings',
      (s) => s.reply(200, {'open_filament_database_enabled': enabled}),
    );
    server.onPut('/api/v1/settings/', (s) {
      enabled = false;
      s.reply(200, {'open_filament_database_enabled': false});
    }, data: {'open_filament_database_enabled': false});

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          fakeServerProfileOverride(),
          serverSettingsRepositoryProvider.overrideWithValue(
            ServerSettingsRepository(dio),
          ),
        ],
        child: plApp(const OfdbSettingsScreen()),
      ),
    );
    await tester.pumpAndSettle();

    final toggle = byLogId('ofdb_settings.enabled');
    expect(
      tester
          .widget<SwitchListTile>(
            find.descendant(of: toggle, matching: find.byType(SwitchListTile)),
          )
          .value,
      isTrue,
    );

    await tester.tap(toggle);
    await tester.pumpAndSettle();

    expect(enabled, isFalse);
  });

  testWidgets('OFDB settings disables toggle under API key auth', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/settings',
      (s) => s.reply(200, {'open_filament_database_enabled': true}),
    );

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          fakeServerProfileOverride(authMode: AuthMode.apiKey),
          serverSettingsRepositoryProvider.overrideWithValue(
            ServerSettingsRepository(dio),
          ),
        ],
        child: plApp(const OfdbSettingsScreen()),
      ),
    );
    await tester.pumpAndSettle();

    final tile = tester.widget<SwitchListTile>(
      find.descendant(
        of: byLogId('ofdb_settings.enabled'),
        matching: find.byType(SwitchListTile),
      ),
    );
    expect(tile.onChanged, isNull);
  });
}
