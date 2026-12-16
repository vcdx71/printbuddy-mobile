import 'package:bambuddy_mobile/core/settings/server_profile.dart';
import 'package:bambuddy_mobile/features/setup/oidc_sign_in_screen.dart';
import 'package:bambuddy_mobile/features/setup/setup_screen.dart';
import 'package:bambuddy_mobile/providers.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers.dart';

const _baseUrl = 'https://printbuddy.example.com';
const _authUrl = 'https://auth.example.com/application/o/authorize/?state=s1';

class _FakeOidcPages {
  Uri? lastAuthorizeUrl;
  int builds = 0;
  bool Function(Uri url)? _onUrl;
  VoidCallback? _onFailed;

  Widget build(
    Uri authorizeUrl, {
    required bool Function(Uri url) onUrl,
    required VoidCallback onFailed,
  }) {
    builds++;
    lastAuthorizeUrl = authorizeUrl;
    _onUrl = onUrl;
    _onFailed = onFailed;
    return const SizedBox.expand();
  }

  bool visit(String url) => _onUrl!(Uri.parse(url));
  void fail() => _onFailed!();
}

void main() {
  late DioAdapter adapter;
  late InMemoryCredentialsStore credentials;
  late _FakeOidcPages pages;
  late ProviderContainer container;
  late bool closed;

  void closeSetup() {
    if (closed) return;
    closed = true;
    container.dispose();
  }

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    final dio = Dio();
    adapter = mockServer(dio);
    adapter.onGet(
      '$_baseUrl/api/v1/updates/version',
      (s) => s.reply(200, {
        'version': '0.2.5.7b3',
        'repo': 'vmhomelab/printbuddy',
      }),
    );
    adapter.onGet(
      '$_baseUrl/api/v1/auth/status',
      (s) => s.reply(200, {'auth_enabled': true, 'requires_setup': false}),
    );
    credentials = InMemoryCredentialsStore();
    pages = _FakeOidcPages();
    container = ProviderContainer(
      retry: neverRetry,
      overrides: [
        sharedPreferencesProvider.overrideWithValue(prefs),
        credentialsStoreProvider.overrideWithValue(credentials),
        bareDioProvider.overrideWithValue(dio),
        oidcSignInPageProvider.overrideWithValue(pages.build),
      ],
    );
    closed = false;
    addTearDown(closeSetup);
  });

  Future<void> pumpAndProbe(WidgetTester tester) async {
    usePhoneWindow(tester, dp: 2400);
    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: plApp(const SetupScreen()),
      ),
    );
    await tester.pumpAndSettle();
    await tester.enterText(byLogId('setup.server_url'), _baseUrl);
    await tester.tap(byLogId('setup.test_connection'));
    await tester.pumpAndSettle();
  }

  void stubAuthentik() {
    adapter.onGet(
      '$_baseUrl/api/v1/auth/oidc/providers',
      (s) => s.reply(200, [
        {'id': 1, 'name': 'Authentik', 'has_icon': true, 'is_autologin': false},
      ]),
    );
    adapter.onGet(
      '$_baseUrl/api/v1/auth/oidc/authorize/1',
      (s) => s.reply(200, {'auth_url': _authUrl}),
    );
  }

  testWidgets('hides OIDC buttons when server does not expose them', (
    tester,
  ) async {
    adapter.onGet(
      '$_baseUrl/api/v1/auth/oidc/providers',
      (s) => s.reply(404, {'detail': 'Not Found'}),
    );
    await pumpAndProbe(tester);

    expect(byLogId('setup.oidc_sign_in'), findsNothing);
    expect(find.text(pl.serverRequiresAuth), findsOneWidget);
    closeSetup();
  });

  testWidgets('completes OIDC login and saves JWT profile', (tester) async {
    stubAuthentik();
    adapter.onPost(
      '$_baseUrl/api/v1/auth/oidc/exchange',
      (s) => s.reply(200, readFixture('login_response_ok.json')),
      data: {'oidc_token': 'exch-123', 'remember_me': true},
    );

    await pumpAndProbe(tester);
    expect(find.text(pl.oidcSignInWith('Authentik')), findsOneWidget);

    await tester.tap(byLogId('setup.oidc_sign_in'));
    await tester.pumpAndSettle();
    expect(find.byType(OidcSignInScreen), findsOneWidget);
    expect(pages.lastAuthorizeUrl, Uri.parse(_authUrl));

    // Intermediate IdP navigation stays open; callback fragment is stopped.
    expect(pages.visit('https://auth.example.com/login'), isFalse);
    expect(pages.visit('$_baseUrl/login#oidc_token=exch-123'), isTrue);
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));

    expect(find.byType(OidcSignInScreen), findsNothing);
    expect(container.read(serverProfileProvider)?.authMode, AuthMode.jwt);
    expect(await credentials.readJwt(), isNotNull);
    closeSetup();
  });

  testWidgets('shows OIDC error when callback reports oidc_error', (
    tester,
  ) async {
    stubAuthentik();
    await pumpAndProbe(tester);
    await tester.tap(byLogId('setup.oidc_sign_in'));
    await tester.pumpAndSettle();

    expect(pages.visit('$_baseUrl/?oidc_error=no_linked_account'), isTrue);
    await tester.pumpAndSettle();

    expect(find.text(pl.errOidcSignInFailed), findsOneWidget);
    expect(container.read(serverProfileProvider), isNull);
    closeSetup();
  });

  testWidgets(
    'shows OIDC error instead of invalid credentials on 401 exchange',
    (tester) async {
      stubAuthentik();
      adapter.onPost(
        '$_baseUrl/api/v1/auth/oidc/exchange',
        (s) =>
            s.reply(401, {'detail': 'Invalid or expired OIDC exchange token'}),
        data: {'oidc_token': 'stale', 'remember_me': true},
      );

      await pumpAndProbe(tester);
      await tester.tap(byLogId('setup.oidc_sign_in'));
      await tester.pumpAndSettle();
      pages.visit('$_baseUrl/login#oidc_token=stale');
      await tester.pumpAndSettle();

      expect(find.text(pl.errOidcSignInFailed), findsOneWidget);
      expect(find.text(pl.errInvalidCredentials), findsNothing);
      expect(container.read(serverProfileProvider), isNull);
      closeSetup();
    },
  );

  testWidgets('enters 2FA step when OIDC exchange requires 2FA', (
    tester,
  ) async {
    stubAuthentik();
    adapter.onPost(
      '$_baseUrl/api/v1/auth/oidc/exchange',
      (s) => s.reply(200, {
        'requires_2fa': true,
        'pre_auth_token': 'pre-oidc-2fa',
        'two_fa_methods': ['totp'],
      }),
      data: {'oidc_token': 'exch-2fa', 'remember_me': true},
    );

    await pumpAndProbe(tester);
    await tester.tap(byLogId('setup.oidc_sign_in'));
    await tester.pumpAndSettle();
    pages.visit('$_baseUrl/login#oidc_token=exch-2fa');
    await tester.pumpAndSettle();

    expect(find.text(pl.twoFactorTitle), findsOneWidget);
    expect(container.read(serverProfileProvider), isNull);
    closeSetup();
  });

  testWidgets('backing out keeps setup form without error', (tester) async {
    stubAuthentik();
    await pumpAndProbe(tester);
    await tester.tap(byLogId('setup.oidc_sign_in'));
    await tester.pumpAndSettle();

    Navigator.of(tester.element(find.byType(OidcSignInScreen))).pop();
    await tester.pumpAndSettle();

    expect(find.byType(OidcSignInScreen), findsNothing);
    expect(find.text(pl.errOidcSignInFailed), findsNothing);
    expect(find.text(pl.serverRequiresAuth), findsOneWidget);
    closeSetup();
  });

  testWidgets('retries building the page after a main-frame load failure', (
    tester,
  ) async {
    stubAuthentik();
    await pumpAndProbe(tester);
    await tester.tap(byLogId('setup.oidc_sign_in'));
    await tester.pumpAndSettle();
    expect(pages.builds, 1);

    pages.fail();
    await tester.pumpAndSettle();
    expect(find.text(pl.edgeAccessSignInFailed), findsOneWidget);

    await tester.tap(byLogId('oidc_sign_in.retry'));
    await tester.pumpAndSettle();
    expect(pages.builds, 2);
    closeSetup();
  });
}
