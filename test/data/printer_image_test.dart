import 'dart:io';

import 'package:bambuddy_mobile/core/api/endpoints.dart';
import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/data/printers_repository.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';

import '../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;
  late PrintersRepository repo;

  setUp(() {
    dio = testDio();
    server = mockServer(dio);
    repo = PrintersRepository(dio, ServerVersionService(dio));
  });

  test('Endpoints.printerImage adds cache-busting version query', () {
    expect(Endpoints.printerImage(7), '/api/v1/printers/7/image');
    expect(
      Endpoints.printerImage(7, version: 'printer_7_abc.png'),
      '/api/v1/printers/7/image?v=printer_7_abc.png',
    );
  });

  test(
    'fetchPrinters observes custom_image_filename and settles capability',
    () async {
      server.onGet(
        '/api/v1/printers/',
        (s) => s.reply(200, [
          {
            'id': 3,
            'name': 'Voron 2.4',
            'custom_image_filename': 'printer_3.webp',
          },
        ]),
      );

      final printers = await repo.fetchPrinters();
      expect(printers.single.customImageFilename, 'printer_3.webp');
      expect(printers.single.servesCustomImage, isTrue);
      expect(await repo.customImageCapability.supported, isTrue);
    },
  );

  test(
    'fetchPrinters settles customImageCapability false when key absent',
    () async {
      server.onGet(
        '/api/v1/printers/',
        (s) => s.reply(200, [
          {'id': 1, 'name': 'X1C'},
        ]),
      );

      final printers = await repo.fetchPrinters();
      expect(printers.single.servesCustomImage, isFalse);
      expect(await repo.customImageCapability.supported, isFalse);
    },
  );

  test('uploadPrinterImage posts multipart file and returns Printer', () async {
    final dir = Directory.systemTemp.createTempSync('pb_printer_img_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final file = File('${dir.path}/voron.png')
      ..writeAsBytesSync([0x89, 0x50, 0x4E, 0x47]);

    server.onPost(
      '/api/v1/printers/3/image',
      (s) => s.reply(200, {
        'id': 3,
        'name': 'Voron 2.4',
        'custom_image_filename': 'printer_3_new.png',
      }),
      data: Matchers.any,
    );

    final updated = await repo.uploadPrinterImage(
      3,
      filePath: file.path,
      filename: 'voron.png',
    );
    expect(updated.customImageFilename, 'printer_3_new.png');
  });

  test(
    'deletePrinterImage sends DELETE and clears customImageFilename',
    () async {
      server.onDelete(
        '/api/v1/printers/3/image',
        (s) => s.reply(200, {
          'id': 3,
          'name': 'Voron 2.4',
          'custom_image_filename': null,
        }),
      );

      final updated = await repo.deletePrinterImage(3);
      expect(updated.customImageFilename, isNull);
      expect(updated.servesCustomImage, isTrue);
    },
  );
}
