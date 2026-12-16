import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/models/current_user.dart';
import '../../core/settings/server_profile.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../providers.dart';
import '../common/api_failure_snack.dart';

/// Server-wide toggle for Printbuddy's Open Filament Database integration
/// (`PUT /api/v1/settings/` → `open_filament_database_enabled`).
class OfdbSettingsScreen extends ConsumerStatefulWidget {
  const OfdbSettingsScreen({super.key});

  @override
  ConsumerState<OfdbSettingsScreen> createState() => _OfdbSettingsScreenState();
}

class _OfdbSettingsScreenState extends ConsumerState<OfdbSettingsScreen> {
  bool _saving = false;

  Future<void> _setEnabled(bool on) async {
    if (_saving) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      await ref.read(serverSettingsRepositoryProvider).update({
        'open_filament_database_enabled': on,
      });
      ref.invalidate(serverSettingsProvider);
      if (mounted) messenger.snack(l10n.ofdbSaved);
    } on AppApiException catch (e) {
      showApiFailure(
        mounted ? messenger : null,
        e,
        l10n,
        action: 'ofdb_settings.enabled',
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final enabled = ref.watch(ofdbEnabledProvider);
    final canUpdate =
        ref.watch(serverProfileProvider)?.authMode != AuthMode.apiKey &&
        ref.watch(permissionProvider(Permissions.settingsUpdate));

    return DashBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: dashAppBar(context, title: l10n.ofdbTitle),
        body: ListView(
          padding: screenListPadding(context),
          children: [
            Container(
              padding: const EdgeInsets.all(DashSpace.lg),
              decoration: t.cardBox,
              child: SwitchListTile(
                contentPadding: EdgeInsets.zero,
                value: enabled,
                onChanged: canUpdate && !_saving ? _setEnabled : null,
                title: Text(l10n.ofdbEnabled, style: t.bodyStrong),
                subtitle: Text(l10n.ofdbEnabledDesc, style: t.bodySoft),
              ).tagged('ofdb_settings.enabled'),
            ),
          ],
        ),
      ),
    );
  }
}
