import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/data/gyroidvault_repository.dart';
import 'package:bambuddy_mobile/features/gyroidvault/gyroidvault_settings_screen.dart';
import 'package:bambuddy_mobile/providers.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';

import '../../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
  });

  testWidgets('loads settings, runs connection test and saves changes', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/gyroidvault/settings',
      (s) => s.reply(200, {
        'enabled': false,
        'url': 'http://192.168.1.50:3457',
        'has_api_key': true,
        'report_prints': false,
      }),
    );
    server.onPost(
      '/api/v1/gyroidvault/test',
      (s) => s.reply(200, {
        'ok': true,
        'version': '2.3.1',
        'username': 'viewer',
        'role': 'viewer',
        'supported_version': true,
        'warning': null,
        'error': null,
      }),
      data: {'url': 'http://192.168.1.50:3457', 'report_prints': false},
    );
    server.onPut(
      '/api/v1/gyroidvault/settings',
      (s) => s.reply(200, {
        'enabled': true,
        'url': 'http://192.168.1.50:3457',
        'has_api_key': true,
        'report_prints': false,
      }),
      data: {
        'enabled': true,
        'report_prints': false,
        'url': 'http://192.168.1.50:3457',
      },
    );

    final version = ServerVersionService(dio);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          fakeServerProfileOverride(),
          gyroidvaultRepositoryProvider.overrideWithValue(
            GyroidVaultRepository(dio, version),
          ),
        ],
        child: plApp(const GyroidVaultSettingsScreen()),
      ),
    );
    await tester.pumpAndSettle();

    await tester.ensureVisible(byLogId('gyroidvault.settings_test'));
    await tester.tap(byLogId('gyroidvault.settings_test'));
    await tester.pumpAndSettle();

    expect(
      find.text(pl.gvSettingsTestOk('2.3.1', 'viewer', 'viewer')),
      findsOneWidget,
    );

    await tester.ensureVisible(byLogId('gyroidvault.settings_enabled'));
    await tester.tap(byLogId('gyroidvault.settings_enabled'));
    await tester.pumpAndSettle();

    await tester.ensureVisible(byLogId('gyroidvault.settings_save'));
    await tester.tap(byLogId('gyroidvault.settings_save'));
    await tester.pumpAndSettle();

    expect(find.text(pl.gvSettingsSaved), findsOneWidget);
  });
}
