import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../gyroidvault/gyroidvault_providers.dart';
import '../gyroidvault/gyroidvault_tab.dart';
import '../makerworld/makerworld_browser.dart';
import '../makerworld/makerworld_tab.dart';
import '../manyfold/manyfold_providers.dart';
import '../manyfold/manyfold_tab.dart';

/// Where models come into the library from, one tab each — MakerWorld,
/// Manyfold, and Printbuddy's GyroidVault. The tab bar appears once there is a
/// second source to switch to.
class ModelSourcesScreen extends ConsumerStatefulWidget {
  const ModelSourcesScreen({super.key});

  @override
  ConsumerState<ModelSourcesScreen> createState() => _ModelSourcesScreenState();
}

class _ModelSourcesScreenState extends ConsumerState<ModelSourcesScreen> {
  /// Optional sources arrive after the screen does and move MakerWorld into a
  /// tab view: the key preserves whatever the user typed there.
  final _makerWorld = GlobalKey();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final mfStatus = ref.watch(manyfoldStatusProvider).value;
    final showManyfold =
        ref.watch(manyfoldTabShownProvider) && mfStatus != null;
    final gvStatus = ref.watch(gyroidvaultStatusProvider).value;
    final showGyroidVault =
        ref.watch(gyroidvaultTabShownProvider) && gvStatus != null;

    final entries = <({String label, String tag, Widget body})>[
      (
        label: l10n.makerworldTitle,
        tag: 'model_sources.tab_makerworld',
        body: MakerWorldTab(key: _makerWorld),
      ),
      if (showManyfold)
        (
          label: l10n.manyfoldTitle,
          tag: 'model_sources.tab_manyfold',
          body: ManyfoldTab(status: mfStatus),
        ),
      if (showGyroidVault)
        (
          label: l10n.gvTitle,
          tag: 'model_sources.tab_gyroidvault',
          body: GyroidVaultTab(status: gvStatus),
        ),
    ];

    final title = dashAppBar(context, title: l10n.modelSourcesTitle);
    if (entries.length == 1) {
      return DashBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: title,
          body: entries.single.body,
        ),
      );
    }

    return DefaultTabController(
      key: ValueKey(entries.length),
      length: entries.length,
      child: Consumer(
        builder: (context, ref, _) {
          final tabs = DefaultTabController.of(context);
          // A share can arrive with another tab in front, where MakerWorld is
          // not built to take it.
          ref.listen(makerWorldPickedProvider, (_, picked) {
            if (picked != null) tabs.animateTo(0);
          });
          return DashBackground(
            child: Scaffold(
              backgroundColor: Colors.transparent,
              appBar: dashAppBar(
                context,
                title: l10n.modelSourcesTitle,
                bottom: TabBar(
                  tabs: [
                    for (final (i, entry) in entries.indexed)
                      ListenableBuilder(
                        listenable: tabs,
                        builder: (_, _) => Tab(
                          text: entry.label,
                        ).tagged(entry.tag, selected: tabs.index == i),
                      ),
                  ],
                ),
              ),
              body: TabBarView(
                children: [for (final entry in entries) entry.body],
              ),
            ),
          );
        },
      ),
    );
  }
}
