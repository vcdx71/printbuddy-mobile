import 'package:bambuddy_mobile/core/api/server_version.dart';
import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/core/models/gyroidvault.dart';
import 'package:bambuddy_mobile/data/gyroidvault_repository.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';

import '../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;
  late RequestLog log;
  late GyroidVaultRepository repo;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
    log = captureRequests(dio);
    final version = ServerVersionService(dio);
    repo = GyroidVaultRepository(dio, version);
  });

  test(
    'status returns parsed status and records supported capability',
    () async {
      server.onGet(
        '/api/v1/gyroidvault/status',
        (s) => s.reply(200, {
          'enabled': true,
          'configured': true,
          'connected': true,
          'version': '2.3.1',
          'supported_version': true,
          'error': null,
        }),
      );

      final status = await repo.status();
      expect(status?.connected, isTrue);
      expect(status?.version, '2.3.1');
      expect(await repo.capability.supported, isTrue);
    },
  );

  test('status returns null on 404 and settles capability to absent', () async {
    server.onGet(
      '/api/v1/gyroidvault/status',
      (s) => s.reply(404, {'detail': 'Not Found'}),
    );

    final status = await repo.status();
    expect(status, isNull);
    expect(await repo.capability.supported, isFalse);
  });

  test('models sends only non-empty filters and parses pagination', () async {
    server.onGet(
      '/api/v1/gyroidvault/models',
      (s) => s.reply(200, {
        'models': [
          {
            'id': 7,
            'name': 'Nozzle Tray',
            'description': 'Gridfinity tray',
            'category_id': 1,
            'category_name': 'Functional',
            'thumbnail_path': '/uploads/thumb-7.png',
            'file_count': 2,
            'file_types': ['3mf', 'document'],
            'print_count': 3,
            'tags': [
              {'id': 2, 'name': 'gridfinity'},
            ],
            'updated_at': '2026-12-01T12:00:00Z',
          },
        ],
        'total_items': 25,
        'total_pages': 2,
        'page': 1,
        'limit': 24,
      }),
    );

    final page = await repo.models(
      const GyroidVaultModelQuery(
        search: 'nozzle',
        category: '1',
        format: '3mf',
        sort: 'prints',
      ),
    );
    expect(page.totalItems, 25);
    expect(page.hasNext, isTrue);
    expect(page.hasPrevious, isFalse);
    expect(page.models.single.visibleFileTypes, ['3mf']);
    expect(log.last.queryParameters, {
      'search': 'nozzle',
      'category': '1',
      'format': '3mf',
      'sort': 'prints',
      'page': 1,
      'limit': 24,
    });
  });

  test('importFiles posts batch body and parses per-file results', () async {
    server.onPost(
      '/api/v1/gyroidvault/import',
      (s) => s.reply(200, {
        'folder_id': 5,
        'files': [
          {
            'gyroidvault_file_id': 101,
            'library_file_id': 42,
            'filename': 'part.3mf',
            'was_existing': false,
            'error': null,
          },
          {
            'gyroidvault_file_id': 102,
            'library_file_id': null,
            'filename': 'too_big.stl',
            'was_existing': false,
            'error': 'Rate limit exceeded',
          },
        ],
      }),
      data: {
        'model_id': 7,
        'file_ids': [101, 102],
        'folder_id': null,
      },
    );

    final res = await repo.importFiles(modelId: 7, fileIds: [101, 102]);
    expect(res.folderId, 5);
    expect(res.importedCount, 1);
    expect(res.failedCount, 1);
  });

  test(
    'updateSettings omits api_key when null and sends empty string to clear',
    () async {
      server.onPut(
        '/api/v1/gyroidvault/settings',
        (s) => s.reply(200, {
          'enabled': true,
          'url': 'http://192.168.1.50:3457',
          'has_api_key': true,
          'report_prints': true,
        }),
        data: {
          'enabled': true,
          'report_prints': true,
          'url': 'http://192.168.1.50:3457',
        },
      );

      final saved = await repo.updateSettings(
        enabled: true,
        reportPrints: true,
        url: ' http://192.168.1.50:3457 ',
      );
      expect(saved.enabled, isTrue);
      expect(saved.reportPrints, isTrue);

      server.onPut(
        '/api/v1/gyroidvault/settings',
        (s) => s.reply(200, {
          'enabled': true,
          'url': 'http://192.168.1.50:3457',
          'has_api_key': false,
          'report_prints': true,
        }),
        data: {'api_key': ''},
      );

      final cleared = await repo.updateSettings(apiKey: '');
      expect(cleared.hasApiKey, isFalse);
    },
  );

  test('testConnection parses version, user, role and warning', () async {
    server.onPost(
      '/api/v1/gyroidvault/test',
      (s) => s.reply(200, {
        'ok': true,
        'version': '2.3.1',
        'username': 'viewer',
        'role': 'viewer',
        'supported_version': true,
        'warning': 'Viewer accounts cannot report prints',
        'error': null,
      }),
      data: {'url': 'http://gv.local:3457', 'report_prints': true},
    );

    final result = await repo.testConnection(
      url: 'http://gv.local:3457',
      reportPrints: true,
    );
    expect(result.ok, isTrue);
    expect(result.warning, contains('Viewer'));
    expect(ServerFeature.gyroidVault, isNotNull);
  });
}
