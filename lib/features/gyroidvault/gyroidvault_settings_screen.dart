import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/models/gyroidvault.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../providers.dart';
import '../common/api_failure_snack.dart';
import '../common/dash_async.dart';
import 'gyroidvault_providers.dart';
import 'gyroidvault_widgets.dart';

/// Server-side GyroidVault settings (`GET` / `PUT /api/v1/gyroidvault/settings`
/// and `POST /api/v1/gyroidvault/test`).
class GyroidVaultSettingsScreen extends ConsumerStatefulWidget {
  const GyroidVaultSettingsScreen({super.key});

  @override
  ConsumerState<GyroidVaultSettingsScreen> createState() =>
      _GyroidVaultSettingsScreenState();
}

class _GyroidVaultSettingsScreenState
    extends ConsumerState<GyroidVaultSettingsScreen> {
  final _url = TextEditingController();
  final _apiKey = TextEditingController();

  bool _enabled = false;
  bool _reportPrints = false;
  bool _obscureKey = true;
  bool _seeded = false;
  bool _seeding = false;
  bool _busy = false;
  GyroidVaultSettings? _loaded;
  GyroidVaultTestResult? _testResult;

  @override
  void initState() {
    super.initState();
    _url.addListener(_edited);
    _apiKey.addListener(_edited);
  }

  @override
  void dispose() {
    _url.dispose();
    _apiKey.dispose();
    super.dispose();
  }

  void _edited() {
    if (_seeding) return;
    if (_testResult != null) setState(() => _testResult = null);
    setState(() {});
  }

  void _seed(GyroidVaultSettings s) {
    _loaded = s;
    if (_seeded) return;
    _seeded = true;
    _seeding = true;
    _enabled = s.enabled;
    _reportPrints = s.reportPrints;
    _url.text = s.url;
    _seeding = false;
  }

  bool get _dirty {
    final s = _loaded;
    if (s == null) return false;
    return _enabled != s.enabled ||
        _reportPrints != s.reportPrints ||
        _url.text.trim() != s.url ||
        _apiKey.text.trim().isNotEmpty;
  }

  void _refreshProviders() {
    ref
      ..invalidate(gyroidvaultSettingsProvider)
      ..invalidate(gyroidvaultStatusProvider)
      ..invalidate(gyroidvaultModelsProvider)
      ..invalidate(gyroidvaultCategoriesProvider)
      ..invalidate(gyroidvaultTagsProvider)
      ..invalidate(serverSettingsProvider);
  }

  Future<void> _test() async {
    if (_busy) return;
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _testResult = null;
    });
    try {
      final result = await ref
          .read(gyroidvaultRepositoryProvider)
          .testConnection(
            url: _url.text.trim(),
            apiKey: _apiKey.text.trim().isEmpty ? null : _apiKey.text.trim(),
            reportPrints: _reportPrints,
          );
      if (mounted) setState(() => _testResult = result);
    } on AppApiException catch (e) {
      recordActionFailure(
        e,
        action: 'gyroidvault.settings_test',
        shown: mounted,
      );
      if (mounted) {
        setState(
          () => _testResult = GyroidVaultTestResult(
            ok: false,
            error: gyroidVaultErrorText(e, l10n),
          ),
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() async {
    if (_busy) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _busy = true);
    try {
      final saved = await ref
          .read(gyroidvaultRepositoryProvider)
          .updateSettings(
            enabled: _enabled,
            reportPrints: _reportPrints,
            url: _url.text.trim(),
            apiKey: _apiKey.text.trim().isEmpty ? null : _apiKey.text.trim(),
          );
      if (!mounted) return;
      _apiKey.clear();
      setState(() {
        _loaded = saved;
        _enabled = saved.enabled;
        _reportPrints = saved.reportPrints;
        _url.text = saved.url;
      });
      _refreshProviders();
      messenger.snack(l10n.gvSettingsSaved);
    } on AppApiException catch (e) {
      recordActionFailure(
        e,
        action: 'gyroidvault.settings_save',
        shown: mounted,
      );
      if (mounted) messenger.snack(gyroidVaultErrorText(e, l10n));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _removeKey() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final sure = await confirmDialog(
      context,
      id: 'gyroidvault.settings_remove_key',
      title: l10n.gvSettingsRemoveKeyTitle,
      message: l10n.gvSettingsRemoveKeyBody,
      confirmLabel: l10n.gvSettingsRemoveKey,
      destructive: true,
    );
    if (!sure || !mounted) return;
    setState(() => _busy = true);
    try {
      final saved = await ref
          .read(gyroidvaultRepositoryProvider)
          .updateSettings(apiKey: '');
      if (!mounted) return;
      _apiKey.clear();
      setState(() => _loaded = saved);
      _refreshProviders();
      messenger.snack(l10n.gvSettingsKeyRemoved);
    } on AppApiException catch (e) {
      recordActionFailure(
        e,
        action: 'gyroidvault.settings_remove_key',
        shown: mounted,
      );
      if (mounted) messenger.snack(gyroidVaultErrorText(e, l10n));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final canUpdate = ref.watch(canConfigureGyroidVaultProvider);
    final async = ref.watch(gyroidvaultSettingsProvider);

    return DashBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: dashAppBar(context, title: l10n.gvSettingsTitle),
        body: dashAsync(
          context,
          async,
          onRetry: () => ref.invalidate(gyroidvaultSettingsProvider),
          fallbackMessage: async.hasError
              ? gyroidVaultErrorText(async.error!, l10n)
              : null,
          data: (settings) {
            _seed(settings);
            final hasKey = _loaded?.hasApiKey ?? settings.hasApiKey;
            return ListView(
              padding: screenListPadding(context),
              children: [
                Container(
                  padding: const EdgeInsets.all(DashSpace.lg),
                  decoration: t.cardBox,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        value: _enabled,
                        onChanged: canUpdate && !_busy
                            ? (v) => setState(() => _enabled = v)
                            : null,
                        title: Text(
                          l10n.gvSettingsEnabled,
                          style: t.bodyStrong,
                        ),
                        subtitle: Text(
                          l10n.gvSettingsEnabledDesc,
                          style: t.bodySoft,
                        ),
                      ).tagged('gyroidvault.settings_enabled'),
                      const SizedBox(height: DashSpace.md),
                      logTag(
                        'gyroidvault.settings_url',
                        TextField(
                          controller: _url,
                          enabled: canUpdate && !_busy,
                          keyboardType: TextInputType.url,
                          autocorrect: false,
                          style: t.bodyStrong,
                          decoration: dashFieldDecoration(
                            t,
                            labelText: l10n.gvSettingsUrl,
                            hintText: l10n.gvSettingsUrlHint,
                          ),
                        ),
                      ),
                      const SizedBox(height: DashSpace.md),
                      logTag(
                        'gyroidvault.settings_api_key',
                        TextField(
                          controller: _apiKey,
                          enabled: canUpdate && !_busy,
                          obscureText: _obscureKey,
                          autocorrect: false,
                          style: t.bodyStrong,
                          decoration: dashFieldDecoration(
                            t,
                            labelText: l10n.gvSettingsApiKey,
                            hintText: hasKey
                                ? l10n.gvSettingsApiKeyStored
                                : l10n.gvSettingsApiKeyHint,
                            helperText: l10n.gvSettingsApiKeyHelp,
                            suffixIcon: IconButton(
                              tooltip: _obscureKey
                                  ? l10n.addPrinterRevealSecret
                                  : l10n.addPrinterHideSecret,
                              onPressed: () =>
                                  setState(() => _obscureKey = !_obscureKey),
                              icon: Icon(
                                _obscureKey
                                    ? Icons.visibility_outlined
                                    : Icons.visibility_off_outlined,
                                color: t.textSecondary,
                              ),
                            ).tagged('gyroidvault.settings_reveal_key'),
                          ),
                        ),
                      ),
                      if (hasKey && canUpdate) ...[
                        const SizedBox(height: DashSpace.xs),
                        Align(
                          alignment: Alignment.centerLeft,
                          child: TextButton(
                            onPressed: _busy ? null : _removeKey,
                            style: TextButton.styleFrom(
                              foregroundColor: t.dangerInk,
                            ),
                            child: Text(l10n.gvSettingsRemoveKey),
                          ).tagged('gyroidvault.settings_remove_key'),
                        ),
                      ],
                      const SizedBox(height: DashSpace.md),
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        value: _reportPrints,
                        onChanged: canUpdate && !_busy
                            ? (v) => setState(() {
                                _reportPrints = v;
                                _testResult = null;
                              })
                            : null,
                        title: Text(
                          l10n.gvSettingsReportPrints,
                          style: t.bodyStrong,
                        ),
                        subtitle: Text(
                          l10n.gvSettingsReportPrintsDesc,
                          style: t.bodySoft,
                        ),
                      ).tagged('gyroidvault.settings_report_prints'),
                      if (_testResult case final res?) ...[
                        const SizedBox(height: DashSpace.md),
                        _TestResultBox(result: res),
                      ],
                      if (canUpdate) ...[
                        const SizedBox(height: DashSpace.lg),
                        ButtonPair(
                          primaryLabel: l10n.mfSave,
                          secondaryLabel: l10n.gvSettingsTest,
                          primary: FilledButton(
                            style: dashPrimaryButtonStyle(t),
                            onPressed: !_dirty || _busy ? null : _save,
                            child: _busy
                                ? const DashSpinner(size: DashSize.d16)
                                : Text(l10n.mfSave),
                          ).tagged('gyroidvault.settings_save'),
                          secondary: OutlinedButton(
                            onPressed: _url.text.trim().isEmpty || _busy
                                ? null
                                : _test,
                            child: Text(l10n.gvSettingsTest),
                          ).tagged('gyroidvault.settings_test'),
                        ),
                      ],
                    ],
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _TestResultBox extends StatelessWidget {
  const _TestResultBox({required this.result});

  final GyroidVaultTestResult result;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final accent = result.ok ? t.accentGreen : t.danger;
    final ink = result.ok ? t.accentGreenInk : t.dangerInk;
    final headline = result.ok
        ? (result.version != null &&
                  result.username != null &&
                  result.role != null
              ? l10n.gvSettingsTestOk(
                  result.version!,
                  result.username!,
                  result.role!,
                )
              : l10n.gvSettingsTestOkShort)
        : (result.error ?? l10n.gvErrFailed);

    return Container(
      padding: const EdgeInsets.all(DashSpace.md),
      decoration: t.tintBox(accent),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(
                result.ok ? Icons.check_circle_outline : Icons.error_outline,
                color: ink,
                size: DashIcon.md,
              ),
              const SizedBox(width: DashSpace.sm),
              Expanded(
                child: Text(headline, style: t.body.copyWith(color: ink)),
              ),
            ],
          ),
          if (result.warning case final warn? when warn.isNotEmpty) ...[
            const SizedBox(height: DashSpace.sm),
            Text(warn, style: t.bodySoft.copyWith(color: t.warningInk)),
          ],
        ],
      ),
    );
  }
}
