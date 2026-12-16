import 'package:bambuddy_mobile/core/api/api_exceptions.dart';
import 'package:bambuddy_mobile/core/auth/auth_service.dart';
import 'package:bambuddy_mobile/core/auth/oidc.dart';
import 'package:bambuddy_mobile/core/auth/two_factor.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http_mock_adapter/http_mock_adapter.dart';

import '../../helpers.dart';

const _baseUrl = 'https://printbuddy.example.com';

void main() {
  group('OidcProvider.tryParse', () {
    test('parses valid provider and trims name', () {
      final p = OidcProvider.tryParse({
        'id': 3,
        'name': '  Authentik  ',
        'has_icon': true,
        'is_autologin': false,
      });
      expect(p, isNotNull);
      expect(p!.id, 3);
      expect(p.name, 'Authentik');
      expect(p.hasIcon, isTrue);
      expect(p.isAutologin, isFalse);
    });

    test('rejects malformed entries', () {
      expect(OidcProvider.tryParse(null), isNull);
      expect(OidcProvider.tryParse('Authentik'), isNull);
      expect(OidcProvider.tryParse({'id': '1', 'name': 'A'}), isNull);
      expect(OidcProvider.tryParse({'id': 1, 'name': '   '}), isNull);
    });
  });

  group('parseOidcCallback', () {
    final origin = Uri.parse(_baseUrl);

    test('extracts token from matching login fragment', () {
      final res = parseOidcCallback(
        Uri.parse('https://PRINTBUDDY.example.com/login#oidc_token=abc-123_Z'),
        expectedOrigin: origin,
      );
      expect(res, isA<OidcCallbackToken>());
      expect((res! as OidcCallbackToken).token, 'abc-123_Z');
    });

    test('supports subpath origins and extra fragment parameters', () {
      final res = parseOidcCallback(
        Uri.parse('https://example.com/pb/login#foo=1&oidc_token=tok_42'),
        expectedOrigin: Uri.parse('https://example.com/pb/'),
      );
      expect((res! as OidcCallbackToken).token, 'tok_42');
    });

    test('allows matching custom port and default http->https upgrade', () {
      final samePort = parseOidcCallback(
        Uri.parse('http://lan.local:8000/login#oidc_token=lan'),
        expectedOrigin: Uri.parse('http://lan.local:8000'),
      );
      expect((samePort! as OidcCallbackToken).token, 'lan');

      final upgraded = parseOidcCallback(
        Uri.parse('https://lan.local/login#oidc_token=tls'),
        expectedOrigin: Uri.parse('http://lan.local'),
      );
      expect((upgraded! as OidcCallbackToken).token, 'tls');
    });

    test('rejects mismatched host, downgrade, mismatched port, and scheme', () {
      expect(
        parseOidcCallback(
          Uri.parse('https://evil.example.com/login#oidc_token=tok'),
          expectedOrigin: origin,
        ),
        isNull,
      );
      expect(
        parseOidcCallback(
          Uri.parse('http://printbuddy.example.com/login#oidc_token=tok'),
          expectedOrigin: origin,
        ),
        isNull,
      );
      expect(
        parseOidcCallback(
          Uri.parse('http://lan.local:9000/login#oidc_token=tok'),
          expectedOrigin: Uri.parse('http://lan.local:8000'),
        ),
        isNull,
      );
      expect(
        parseOidcCallback(
          Uri.parse('https://lan.local/login#oidc_token=tok'),
          expectedOrigin: Uri.parse('http://lan.local:8000'),
        ),
        isNull,
      );
      expect(
        parseOidcCallback(
          Uri.parse('javascript:alert(1)#oidc_token=tok'),
          expectedOrigin: origin,
        ),
        isNull,
      );
    });

    test('extracts oidc_error on root or login path only', () {
      final rootErr = parseOidcCallback(
        Uri.parse('$_baseUrl/?oidc_error=no_linked_account'),
        expectedOrigin: origin,
      );
      expect((rootErr! as OidcCallbackError).code, 'no_linked_account');

      final loginErr = parseOidcCallback(
        Uri.parse('$_baseUrl/login?oidc_error=oidc_provider_error'),
        expectedOrigin: origin,
      );
      expect((loginErr! as OidcCallbackError).code, 'oidc_provider_error');

      expect(
        parseOidcCallback(
          Uri.parse('$_baseUrl/other?oidc_error=nope'),
          expectedOrigin: origin,
        ),
        isNull,
      );
      expect(
        parseOidcCallback(
          Uri.parse('https://evil.example.com/?oidc_error=spoof'),
          expectedOrigin: origin,
        ),
        isNull,
      );
    });

    test(
      'returns null for intermediate pages, wrong path, or bad fragment',
      () {
        expect(
          parseOidcCallback(
            Uri.parse('https://auth.example.com/authorize?client_id=1'),
            expectedOrigin: origin,
          ),
          isNull,
        );
        expect(
          parseOidcCallback(
            Uri.parse('$_baseUrl/other#oidc_token=tok'),
            expectedOrigin: origin,
          ),
          isNull,
        );
        expect(
          parseOidcCallback(
            Uri.parse('$_baseUrl/login'),
            expectedOrigin: origin,
          ),
          isNull,
        );
        expect(
          parseOidcCallback(
            Uri.parse('$_baseUrl/login#oidc_token='),
            expectedOrigin: origin,
          ),
          isNull,
        );
        expect(
          parseOidcCallback(
            Uri.parse('$_baseUrl/login#oidc_token=%FF'),
            expectedOrigin: origin,
          ),
          isNull,
        );
      },
    );
  });

  group('AuthService OIDC', () {
    late DioAdapter adapter;
    late InMemoryCredentialsStore store;
    late AuthService service;

    setUp(() {
      final dio = Dio();
      adapter = mockServer(dio);
      store = InMemoryCredentialsStore();
      service = AuthService(bareDio: dio, credentials: store);
    });

    test('fetchOidcProviders parses list and drops malformed rows', () async {
      adapter.onGet(
        '$_baseUrl/api/v1/auth/oidc/providers',
        (s) => s.reply(200, [
          {'id': 1, 'name': 'Authentik', 'has_icon': true},
          {'id': 'bad', 'name': 'Skip'},
          {'id': 2, 'name': 'Keycloak', 'is_autologin': true},
        ]),
      );

      final providers = await service.fetchOidcProviders(_baseUrl);
      expect(providers.map((p) => (p.id, p.name)), [
        (1, 'Authentik'),
        (2, 'Keycloak'),
      ]);
    });

    test(
      'fetchOidcProviders returns empty on 404, non-list, or error',
      () async {
        adapter.onGet(
          '$_baseUrl/api/v1/auth/oidc/providers',
          (s) => s.reply(404, {'detail': 'Not Found'}),
        );
        expect(await service.fetchOidcProviders(_baseUrl), isEmpty);

        adapter.onGet(
          '$_baseUrl/api/v1/auth/oidc/providers',
          (s) => s.reply(200, {'unexpected': true}),
        );
        expect(await service.fetchOidcProviders(_baseUrl), isEmpty);

        adapter.onGet(
          '$_baseUrl/api/v1/auth/oidc/providers',
          (s) => s.throws(
            500,
            DioException.connectionError(
              requestOptions: RequestOptions(
                path: '/api/v1/auth/oidc/providers',
              ),
              reason: 'offline',
            ),
          ),
        );
        expect(await service.fetchOidcProviders(_baseUrl), isEmpty);
      },
    );

    test('fetchOidcAuthorizeUrl validates http(s) auth_url', () async {
      adapter.onGet(
        '$_baseUrl/api/v1/auth/oidc/authorize/1',
        (s) => s.reply(200, {
          'auth_url': 'https://auth.example.com/authorize?state=xyz',
        }),
      );
      expect(
        await service.fetchOidcAuthorizeUrl(_baseUrl, 1),
        Uri.parse('https://auth.example.com/authorize?state=xyz'),
      );

      adapter.onGet(
        '$_baseUrl/api/v1/auth/oidc/authorize/2',
        (s) => s.reply(200, {'auth_url': 'javascript:alert(1)'}),
      );
      await expectLater(
        service.fetchOidcAuthorizeUrl(_baseUrl, 2),
        throwsA(
          isA<ApiException>().having(
            (e) => e.code,
            'code',
            AppErrorCode.malformedResponse,
          ),
        ),
      );
    });

    test('exchangeOidcToken stores JWT and clears remembered login', () async {
      await store.writeRememberedLogin('old-user', 'old-pass');
      adapter.onPost(
        '$_baseUrl/api/v1/auth/oidc/exchange',
        (s) => s.reply(200, {
          'access_token': 'jwt-30-day',
          'token_type': 'bearer',
          'requires_2fa': false,
          'user': {
            'id': 7,
            'username': 'mike',
            'role': 'admin',
            'is_admin': true,
            'is_active': true,
            'permissions': ['printers:update'],
          },
        }),
        data: {'oidc_token': 'one-time', 'remember_me': true},
      );

      final result = await service.exchangeOidcToken(
        baseUrl: _baseUrl,
        oidcToken: 'one-time',
      );
      expect(result, isA<LoginCompleted>());
      final completed = result as LoginCompleted;
      expect(completed.token, 'jwt-30-day');
      expect(completed.user?.username, 'mike');
      expect(await store.readJwt(), 'jwt-30-day');
      expect(await store.readRememberedLogin(), isNull);
    });

    test('exchangeOidcToken returns 2FA challenge with cookie', () async {
      adapter.onPost(
        '$_baseUrl/api/v1/auth/oidc/exchange',
        (s) => s.reply(
          200,
          {
            'requires_2fa': true,
            'pre_auth_token': 'pre-oidc',
            'two_fa_methods': ['totp', 'backup'],
          },
          headers: {
            Headers.contentTypeHeader: [Headers.jsonContentType],
            'set-cookie': ['2fa_challenge=cookie-val; Path=/api/v1/auth/2fa'],
          },
        ),
        data: {'oidc_token': 'one-time', 'remember_me': true},
      );

      final result = await service.exchangeOidcToken(
        baseUrl: _baseUrl,
        oidcToken: 'one-time',
      );
      expect(result, isA<LoginNeedsTwoFactor>());
      final challenge = (result as LoginNeedsTwoFactor).challenge;
      expect(challenge.preAuthToken, 'pre-oidc');
      expect(challenge.challengeCookie, 'cookie-val');
      expect(challenge.methods, [TwoFactorMethod.totp, TwoFactorMethod.backup]);
    });

    test('exchangeOidcToken maps 401 to invalidCredentials', () async {
      adapter.onPost(
        '$_baseUrl/api/v1/auth/oidc/exchange',
        (s) =>
            s.reply(401, {'detail': 'Invalid or expired OIDC exchange token'}),
        data: {'oidc_token': 'expired', 'remember_me': true},
      );

      await expectLater(
        service.exchangeOidcToken(baseUrl: _baseUrl, oidcToken: 'expired'),
        throwsA(
          isA<AuthException>().having(
            (e) => e.code,
            'code',
            AppErrorCode.invalidCredentials,
          ),
        ),
      );
    });
  });
}
