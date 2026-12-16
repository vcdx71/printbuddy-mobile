import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/models/gyroidvault.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../common/dash_async.dart';
import 'gyroidvault_providers.dart';
import 'gyroidvault_tab.dart';
import 'gyroidvault_widgets.dart';

/// Standalone entry point for browsing and importing models from GyroidVault,
/// reachable directly from the Drawer and File Manager without going through
/// MakerWorld first.
class GyroidVaultScreen extends ConsumerWidget {
  const GyroidVaultScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(gyroidvaultStatusProvider);
    return DashBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: dashAppBar(context, title: l10n.gvTitle),
        body: dashAsync(
          context,
          status,
          onRetry: () => ref.invalidate(gyroidvaultStatusProvider),
          fallbackMessage: status.hasError
              ? gyroidVaultErrorText(status.error!, l10n)
              : null,
          data: (s) => GyroidVaultTab(status: s ?? const GyroidVaultStatus()),
        ),
      ),
    );
  }
}
