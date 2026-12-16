import 'dart:io';

import 'package:bambuddy_mobile/core/api/server_version_service.dart';
import 'package:bambuddy_mobile/core/models/printer.dart';
import 'package:bambuddy_mobile/core/models/printer_status.dart';
import 'package:bambuddy_mobile/core/settings/server_profile.dart';
import 'package:bambuddy_mobile/data/printers_repository.dart';
import 'package:bambuddy_mobile/features/common/media_image.dart';
import 'package:bambuddy_mobile/features/dashboard/printer_image_section.dart';
import 'package:bambuddy_mobile/features/dashboard/widgets/printer_card.dart';
import 'package:bambuddy_mobile/providers.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers.dart';

void main() {
  late Dio dio;
  late DioAdapter server;
  late RequestLog log;
  late SharedPreferences prefs;

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    prefs = await SharedPreferences.getInstance();
    dio = testDio();
    server = mockServer(dio);
    log = captureRequests(dio);
  });

  testWidgets('PrinterCard uses MediaImage when customImageFilename is set', (
    tester,
  ) async {
    const withPhoto = Printer(
      id: 4,
      name: 'Voron 2.4',
      customImageFilename: 'printer_4.png',
      servedKeys: {PrinterKey.customImageFilename},
    );
    const status = PrinterStatus(id: 4, connected: true, state: 'IDLE');

    await tester.pumpWidget(
      ProviderScope(
        retry: neverRetry,
        overrides: [
          sharedPreferencesProvider.overrideWithValue(prefs),
          fakeServerProfileOverride(authMode: AuthMode.none),
          mediaAuthOverride(),
          ...inertPrinterCardOverrides,
        ],
        child: plApp(
          const Scaffold(
            body: SingleChildScrollView(
              child: PrinterCard(
                item: PrinterWithStatus(printer: withPhoto, status: status),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pump();

    final media = tester.widget<MediaImage>(find.byType(MediaImage));
    expect(media.path, '/api/v1/printers/4/image?v=printer_4.png');
  });

  testWidgets('PrinterCard omits MediaImage when customImageFilename is null', (
    tester,
  ) async {
    const noPhoto = Printer(id: 4, name: 'Voron 2.4');
    const status = PrinterStatus(id: 4, connected: true, state: 'IDLE');

    await tester.pumpWidget(
      ProviderScope(
        retry: neverRetry,
        overrides: [
          sharedPreferencesProvider.overrideWithValue(prefs),
          fakeServerProfileOverride(authMode: AuthMode.none),
          mediaAuthOverride(),
          ...inertPrinterCardOverrides,
        ],
        child: plApp(
          const Scaffold(
            body: SingleChildScrollView(
              child: PrinterCard(
                item: PrinterWithStatus(printer: noPhoto, status: status),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pump();

    expect(find.byType(MediaImage), findsNothing);
  });

  testWidgets('PrinterImageSection uploads and removes a printer photo', (
    tester,
  ) async {
    final dir = Directory.systemTemp.createTempSync('pb_img_widget_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final file = File('${dir.path}/photo.png')
      ..writeAsBytesSync([0x89, 0x50, 0x4E, 0x47]);

    server.onGet('/api/v1/printers/', (s) => s.reply(200, const <Object>[]));
    server.onPost(
      '/api/v1/printers/5/image',
      (s) => s.reply(200, {
        'id': 5,
        'name': 'RatRig',
        'custom_image_filename': 'printer_5_v1.png',
      }),
      data: Matchers.any,
    );
    server.onDelete(
      '/api/v1/printers/5/image',
      (s) => s.reply(200, {
        'id': 5,
        'name': 'RatRig',
        'custom_image_filename': null,
      }),
    );

    const printer = Printer(
      id: 5,
      name: 'RatRig',
      servedKeys: {PrinterKey.customImageFilename},
    );
    final repo = PrintersRepository(dio, ServerVersionService(dio));

    await tester.pumpWidget(
      ProviderScope(
        retry: neverRetry,
        overrides: [
          sharedPreferencesProvider.overrideWithValue(prefs),
          fakeServerProfileOverride(authMode: AuthMode.none),
          mediaAuthOverride(),
          printersRepositoryProvider.overrideWithValue(repo),
        ],
        child: plApp(
          Scaffold(
            body: Padding(
              padding: const EdgeInsets.all(16),
              child: PrinterImageSection(
                printer: printer,
                pickImageOverride: () async =>
                    (path: file.path, name: 'photo.png'),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text(pl.editPrinterImageUpload), findsOneWidget);
    expect(byLogId('add_printer.image_remove'), findsNothing);

    await tester.tap(byLogId('add_printer.image_upload'));
    await tester.pump();
    await tester.runAsync(
      () => Future<void>.delayed(const Duration(milliseconds: 50)),
    );
    await tester.pumpAndSettle();

    expect(find.text(pl.editPrinterImageReplace), findsOneWidget);
    expect(byLogId('add_printer.image_remove'), findsOneWidget);

    await tester.tap(byLogId('add_printer.image_remove'));
    await tester.pumpAndSettle();

    await tester.tap(find.text(pl.editPrinterImageRemove).last);
    await tester.pumpAndSettle();

    expect(find.text(pl.editPrinterImageUpload), findsOneWidget);
    expect(byLogId('add_printer.image_remove'), findsNothing);
    expect(log.calls, contains('POST /api/v1/printers/5/image'));
    expect(log.calls, contains('DELETE /api/v1/printers/5/image'));
  });

  testWidgets('PrinterImageSection refuses files over 10 MB before upload', (
    tester,
  ) async {
    final dir = Directory.systemTemp.createTempSync('pb_img_huge_');
    addTearDown(() => dir.deleteSync(recursive: true));
    final file = File('${dir.path}/huge.png');
    final raf = file.openSync(mode: FileMode.write);
    raf.setPositionSync(10 * 1024 * 1024 + 1);
    raf.writeByteSync(0);
    raf.closeSync();

    const printer = Printer(
      id: 5,
      name: 'RatRig',
      servedKeys: {PrinterKey.customImageFilename},
    );
    final repo = PrintersRepository(dio, ServerVersionService(dio));

    await tester.pumpWidget(
      ProviderScope(
        retry: neverRetry,
        overrides: [
          sharedPreferencesProvider.overrideWithValue(prefs),
          fakeServerProfileOverride(authMode: AuthMode.none),
          mediaAuthOverride(),
          printersRepositoryProvider.overrideWithValue(repo),
        ],
        child: plApp(
          Scaffold(
            body: Padding(
              padding: const EdgeInsets.all(16),
              child: PrinterImageSection(
                printer: printer,
                pickImageOverride: () async =>
                    (path: file.path, name: 'huge.png'),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(byLogId('add_printer.image_upload'));
    await tester.pump();
    await tester.runAsync(
      () => Future<void>.delayed(const Duration(milliseconds: 50)),
    );
    await tester.pumpAndSettle();

    expect(find.text(pl.editPrinterImageTooLarge), findsOneWidget);
    expect(log.calls, isEmpty);
  });

  testWidgets('PrinterImageSection disables actions under API key auth', (
    tester,
  ) async {
    const printer = Printer(
      id: 5,
      name: 'RatRig',
      customImageFilename: 'printer_5.png',
      servedKeys: {PrinterKey.customImageFilename},
    );

    await tester.pumpWidget(
      ProviderScope(
        retry: neverRetry,
        overrides: [
          sharedPreferencesProvider.overrideWithValue(prefs),
          fakeServerProfileOverride(authMode: AuthMode.apiKey),
          mediaAuthOverride(),
        ],
        child: plApp(
          const Scaffold(
            body: Padding(
              padding: EdgeInsets.all(16),
              child: PrinterImageSection(printer: printer),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final upload = tester.widget<OutlinedButton>(
      find.descendant(
        of: byLogId('add_printer.image_upload'),
        matching: find.byType(OutlinedButton),
      ),
    );
    final remove = tester.widget<TextButton>(
      find.descendant(
        of: byLogId('add_printer.image_remove'),
        matching: find.byType(TextButton),
      ),
    );
    expect(upload.onPressed, isNull);
    expect(remove.onPressed, isNull);
  });
}
