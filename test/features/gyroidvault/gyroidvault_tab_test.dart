import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/core/models/gyroidvault.dart';
import 'package:bambuddy_mobile/data/gyroidvault_repository.dart';
import 'package:bambuddy_mobile/data/library_repository.dart';
import 'package:bambuddy_mobile/features/gyroidvault/gyroidvault_screen.dart';
import 'package:bambuddy_mobile/features/gyroidvault/gyroidvault_tab.dart';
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
  late RequestLog log;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
    log = captureRequests(dio);
  });

  Widget host(GyroidVaultStatus status) {
    final version = ServerVersionService(dio);
    return ProviderScope(
      overrides: [
        fakeServerProfileOverride(),
        gyroidvaultRepositoryProvider.overrideWithValue(
          GyroidVaultRepository(dio, version),
        ),
        libraryRepositoryProvider.overrideWithValue(LibraryRepository(dio)),
      ],
      child: plApp(Scaffold(body: GyroidVaultTab(status: status))),
    );
  }

  testWidgets('renders model grid and imports pre-selected files on detail', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/gyroidvault/models',
      (s) => s.reply(200, {
        'models': [
          {
            'id': 101,
            'name': 'Gridfinity Nozzle Box',
            'description': 'Holds 6 nozzles',
            'category_id': 1,
            'category_name': 'Functional',
            'thumbnail_path': null,
            'file_count': 2,
            'file_types': ['3mf', 'document'],
            'print_count': 2,
            'tags': [
              {'id': 1, 'name': 'gridfinity'},
            ],
            'updated_at': '2026-12-01T12:00:00Z',
          },
        ],
        'total_items': 1,
        'total_pages': 1,
        'page': 1,
        'limit': 24,
      }),
    );
    server.onGet(
      '/api/v1/gyroidvault/recent-imports',
      (s) => s.reply(200, const []),
    );
    server.onGet(
      '/api/v1/gyroidvault/models/101',
      (s) => s.reply(200, {
        'id': 101,
        'name': 'Gridfinity Nozzle Box',
        'description': 'Holds 6 nozzles',
        'print_tips': '0.2 mm layers',
        'category_id': 1,
        'category_name': 'Functional',
        'thumbnail_path': null,
        'file_count': 2,
        'file_types': ['3mf', 'document'],
        'print_count': 2,
        'tags': [
          {'id': 1, 'name': 'gridfinity'},
        ],
        'updated_at': '2026-12-01T12:00:00Z',
        'web_url': 'http://192.168.1.50:3457/#/models/101',
        'files': [
          {
            'id': 1001,
            'filename': 'nozzle_box.3mf',
            'file_type': '3mf',
            'file_size': 204800,
            'importable': true,
            'imported_library_file_id': null,
          },
          {
            'id': 1002,
            'filename': 'readme.pdf',
            'file_type': 'document',
            'file_size': 10240,
            'importable': false,
            'imported_library_file_id': null,
          },
        ],
      }),
    );
    server.onGet('/api/v1/library/folders', (s) => s.reply(200, const []));
    server.onPost(
      '/api/v1/gyroidvault/import',
      (s) => s.reply(200, {
        'folder_id': 9,
        'files': [
          {
            'gyroidvault_file_id': 1001,
            'library_file_id': 55,
            'filename': 'nozzle_box.3mf',
            'was_existing': false,
            'error': null,
          },
        ],
      }),
      data: {
        'model_id': 101,
        'file_ids': [1001],
        'folder_id': null,
      },
    );

    await tester.pumpWidget(
      host(
        const GyroidVaultStatus(
          enabled: true,
          configured: true,
          connected: true,
          version: '2.3.1',
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Gridfinity Nozzle Box'), findsOneWidget);
    await tester.tap(find.text('Gridfinity Nozzle Box'));
    await tester.pumpAndSettle();

    expect(find.text('nozzle_box.3mf'), findsOneWidget);
    expect(find.text(pl.gvFileNotImportable), findsOneWidget);

    await tester.ensureVisible(byLogId('gyroidvault.import_selected'));
    await tester.tap(byLogId('gyroidvault.import_selected'));
    await tester.pumpAndSettle();

    expect(
      log.calls.where((c) => c == 'POST /api/v1/gyroidvault/import'),
      hasLength(1),
    );
    expect(find.text(pl.gvViewInLibrary), findsOneWidget);
  });

  testWidgets('shows setup prompt when GyroidVault is not configured', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/gyroidvault/recent-imports',
      (s) => s.reply(200, const []),
    );

    await tester.pumpWidget(
      host(
        const GyroidVaultStatus(
          enabled: false,
          configured: false,
          connected: false,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text(pl.gvNotConfiguredTitle), findsOneWidget);
    expect(find.text(pl.gvOpenSettings), findsOneWidget);
  });

  testWidgets('GyroidVaultScreen loads status and browses models directly', (
    tester,
  ) async {
    server.onGet(
      '/api/v1/gyroidvault/status',
      (s) => s.reply(200, {
        'enabled': true,
        'configured': true,
        'connected': true,
        'version': '2.5.0',
        'supported_version': true,
        'error': null,
      }),
    );
    server.onGet(
      '/api/v1/gyroidvault/models',
      (s) => s.reply(200, {
        'models': [
          {
            'id': 202,
            'name': 'Drawer Labels',
            'file_count': 1,
            'file_types': ['3mf'],
          },
        ],
        'total_items': 1,
        'total_pages': 1,
        'page': 1,
        'limit': 24,
      }),
    );
    server.onGet(
      '/api/v1/gyroidvault/recent-imports',
      (s) => s.reply(200, const []),
    );

    final version = ServerVersionService(dio);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          fakeServerProfileOverride(),
          gyroidvaultSupportedProvider.overrideWithValue(const AsyncData(true)),
          gyroidvaultRepositoryProvider.overrideWithValue(
            GyroidVaultRepository(dio, version),
          ),
        ],
        child: plApp(const GyroidVaultScreen()),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text(pl.gvTitle), findsOneWidget);
    expect(find.text('Drawer Labels'), findsOneWidget);
  });
}
