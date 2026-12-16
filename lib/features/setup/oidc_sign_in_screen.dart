import 'dart:async';

import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:webview_flutter/webview_flutter.dart';

import '../../core/auth/oidc.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';

/// Builds the page the user signs in on; replaced in tests, which have no
/// WebView. [onUrl] returns `true` when it intercepted the terminal callback
/// URL and the navigation should be stopped before the page runs.
typedef OidcSignInPageBuilder =
    Widget Function(
      Uri authorizeUrl, {
      required bool Function(Uri url) onUrl,
      required VoidCallback onFailed,
    });

/// Null in the app: the real WebView.
final oidcSignInPageProvider = Provider<OidcSignInPageBuilder?>((_) => null);

/// Runs an OIDC provider's authorization flow in a WebView and pops with the
/// intercepted [OidcCallbackResult], or `null` when the user backs out.
///
/// The redirect to `/login#oidc_token=…` is intercepted before it loads so the
/// web frontend cannot race and consume the single-use exchange token first.
class OidcSignInScreen extends ConsumerStatefulWidget {
  const OidcSignInScreen({
    super.key,
    required this.providerName,
    required this.authorizeUrl,
    required this.baseUrl,
  });

  final String providerName;
  final Uri authorizeUrl;
  final String baseUrl;

  @override
  ConsumerState<OidcSignInScreen> createState() => _OidcSignInScreenState();
}

class _OidcSignInScreenState extends ConsumerState<OidcSignInScreen> {
  late final Uri _expectedOrigin = Uri.parse(widget.baseUrl);
  bool _failed = false;
  int _attempt = 0;
  bool _done = false;

  bool _handleUrl(Uri url) {
    final result = parseOidcCallback(url, expectedOrigin: _expectedOrigin);
    if (result == null) return false;
    if (_done || !mounted) return true;
    final route = ModalRoute.of(context);
    if (route?.isCurrent != true) return true;
    _done = true;
    Navigator.of(context).pop(result);
    return true;
  }

  void _onFailed() {
    if (mounted && !_done) setState(() => _failed = true);
  }

  void _retry() => setState(() {
    _failed = false;
    _attempt++;
  });

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final builder = ref.watch(oidcSignInPageProvider) ?? _webView;
    return DashBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: dashAppBar(
          context,
          title: l10n.oidcSignInWith(widget.providerName),
        ),
        body: _failed
            ? Center(
                child: Padding(
                  padding: const EdgeInsets.all(DashSpace.gutter),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        l10n.edgeAccessSignInFailed,
                        style: t.bodySoft,
                        textAlign: TextAlign.center,
                      ),
                      const SizedBox(height: DashSpace.md),
                      FilledButton(
                        onPressed: _retry,
                        child: Text(l10n.retry),
                      ).tagged('oidc_sign_in.retry'),
                    ],
                  ),
                ),
              )
            : KeyedSubtree(
                key: ValueKey(_attempt),
                child: builder(
                  widget.authorizeUrl,
                  onUrl: _handleUrl,
                  onFailed: _onFailed,
                ),
              ),
      ),
    );
  }

  Widget _webView(
    Uri authorizeUrl, {
    required bool Function(Uri url) onUrl,
    required VoidCallback onFailed,
  }) => _OidcWebView(url: authorizeUrl, onUrl: onUrl, onFailed: onFailed);
}

class _OidcWebView extends StatefulWidget {
  const _OidcWebView({
    required this.url,
    required this.onUrl,
    required this.onFailed,
  });

  final Uri url;
  final bool Function(Uri url) onUrl;
  final VoidCallback onFailed;

  @override
  State<_OidcWebView> createState() => _OidcWebViewState();
}

class _OidcWebViewState extends State<_OidcWebView> {
  late final WebViewController _controller;
  bool _loading = true;

  bool _check(String? raw) {
    if (raw == null) return false;
    final uri = Uri.tryParse(raw);
    return uri != null && widget.onUrl(uri);
  }

  @override
  void initState() {
    super.initState();
    _controller = WebViewController()
      ..setJavaScriptMode(JavaScriptMode.unrestricted)
      ..setNavigationDelegate(
        NavigationDelegate(
          onNavigationRequest: (request) => _check(request.url)
              ? NavigationDecision.prevent
              : NavigationDecision.navigate,
          onUrlChange: (change) => _check(change.url),
          onPageStarted: (url) {
            if (_check(url)) {
              // Defensive stop if a redirect bypassed onNavigationRequest.
              unawaited(
                _controller
                    .runJavaScript('window.stop()')
                    .catchError((Object _) {}),
              );
              return;
            }
            if (mounted) setState(() => _loading = true);
          },
          onPageFinished: (url) {
            if (_check(url)) return;
            if (mounted) setState(() => _loading = false);
          },
          onWebResourceError: (error) {
            if (error.isForMainFrame == true) {
              if (mounted) setState(() => _loading = false);
              widget.onFailed();
            }
          },
        ),
      )
      ..loadRequest(widget.url);
  }

  @override
  Widget build(BuildContext context) => Stack(
    children: [
      WebViewWidget(controller: _controller),
      if (_loading)
        const Positioned(
          top: 0,
          left: 0,
          right: 0,
          child: LinearProgressIndicator(minHeight: 2),
        ),
    ],
  );
}
