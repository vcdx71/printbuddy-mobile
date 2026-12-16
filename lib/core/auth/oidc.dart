/// OpenID Connect (OIDC) provider metadata and callback URL parsing.
library;

/// A public OIDC identity provider advertised by the server.
class OidcProvider {
  const OidcProvider({
    required this.id,
    required this.name,
    this.hasIcon = false,
    this.isAutologin = false,
  });

  final int id;
  final String name;
  final bool hasIcon;
  final bool isAutologin;

  static OidcProvider? tryParse(Object? raw) {
    if (raw is! Map) return null;
    final id = raw['id'];
    final name = raw['name'];
    if (id is! int || name is! String || name.trim().isEmpty) return null;
    return OidcProvider(
      id: id,
      name: name.trim(),
      hasIcon: raw['has_icon'] == true,
      isAutologin: raw['is_autologin'] == true,
    );
  }
}

/// Terminal outcome intercepted from the server's OIDC callback redirect.
sealed class OidcCallbackResult {
  const OidcCallbackResult();
}

/// Callback succeeded with a single-use exchange token from `#oidc_token=…`.
class OidcCallbackToken extends OidcCallbackResult {
  const OidcCallbackToken(this.token);

  final String token;
}

/// Callback redirected back with `?oidc_error=…`.
class OidcCallbackError extends OidcCallbackResult {
  const OidcCallbackError(this.code);

  final String code;
}

/// Inspects a WebView URL and returns an [OidcCallbackResult] when it hits the
/// server's own post-callback redirect, or `null` for any intermediate page
/// (such as the identity provider's login screen).
///
/// Only accepts redirects matching [expectedOrigin]'s host and forbids HTTPS →
/// HTTP downgrades so an untrusted page cannot inject an exchange token.
OidcCallbackResult? parseOidcCallback(Uri uri, {required Uri expectedOrigin}) {
  if (!uri.isScheme('https') && !uri.isScheme('http')) return null;
  if (expectedOrigin.isScheme('https') && !uri.isScheme('https')) return null;
  if (uri.host.isEmpty ||
      uri.host.toLowerCase() != expectedOrigin.host.toLowerCase()) {
    return null;
  }
  final upgradedDefaultPort =
      expectedOrigin.isScheme('http') &&
      expectedOrigin.port == 80 &&
      uri.isScheme('https') &&
      uri.port == 443;
  if (uri.port != expectedOrigin.port && !upgradedDefaultPort) return null;

  final basePath = expectedOrigin.path.endsWith('/')
      ? expectedOrigin.path.substring(0, expectedOrigin.path.length - 1)
      : expectedOrigin.path;

  final error = uri.queryParameters['oidc_error'];
  if (error != null &&
      error.isNotEmpty &&
      (uri.path == basePath ||
          uri.path == '$basePath/' ||
          uri.path == '$basePath/login')) {
    return OidcCallbackError(error);
  }

  if (uri.path != '$basePath/login' || uri.fragment.isEmpty) return null;
  try {
    final token = Uri.splitQueryString(uri.fragment)['oidc_token'];
    if (token != null && token.isNotEmpty) return OidcCallbackToken(token);
  } on ArgumentError {
    return null;
  } on FormatException {
    return null;
  }
  return null;
}
