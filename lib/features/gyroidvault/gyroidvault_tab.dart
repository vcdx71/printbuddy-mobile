import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/models/gyroidvault.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../providers.dart';
import '../common/dash_async.dart';
import '../common/search_debouncer.dart';
import '../common/web_link.dart';
import '../files/library_thumbnail.dart';
import 'gyroidvault_model_screen.dart';
import 'gyroidvault_providers.dart';
import 'gyroidvault_widgets.dart';

const _gyroidVaultRepoUrl = 'https://github.com/TeeCodeDev/GyroidVault';
const _formats = <String>['stl', '3mf', 'gcode', 'step', 'obj'];

/// The GyroidVault tab of Model Sources: browse, search, filter, and import
/// models from a self-hosted GyroidVault instance into Printbuddy.
class GyroidVaultTab extends ConsumerStatefulWidget {
  const GyroidVaultTab({super.key, required this.status});

  final GyroidVaultStatus status;

  @override
  ConsumerState<GyroidVaultTab> createState() => _GyroidVaultTabState();
}

class _GyroidVaultTabState extends ConsumerState<GyroidVaultTab> {
  final _debounce = SearchDebouncer(const Duration(milliseconds: 400));
  String _search = '';
  String _category = '';
  String _tag = '';
  String _format = '';
  String _sort = 'updated';
  int _page = 1;
  bool _filtersOpen = false;

  /// Previous page kept on screen across page turns so paging never flashes.
  GyroidVaultModelPage? _shown;

  @override
  void dispose() {
    _debounce.dispose();
    super.dispose();
  }

  GyroidVaultModelQuery get _query => GyroidVaultModelQuery(
    search: _search,
    category: _category,
    tag: _tag,
    format: _format,
    sort: _sort,
    page: _page,
  );

  void _onSearchChanged(String text) {
    _debounce.run(text, (trimmed) {
      if (!mounted || trimmed == _search) return;
      setState(() {
        _search = trimmed;
        _page = 1;
      });
    });
  }

  Future<void> _openModel(GyroidVaultModelSummary model) =>
      Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) =>
              GyroidVaultModelScreen(modelId: model.id, title: model.name),
        ),
      );

  bool get _hasActiveFilters =>
      _category.isNotEmpty ||
      _tag.isNotEmpty ||
      _format.isNotEmpty ||
      _sort != 'updated';

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final canConfigure = ref.watch(canConfigureGyroidVaultProvider);
    final recent =
        ref.watch(gyroidvaultRecentImportsProvider).value ?? const [];

    if (!widget.status.connected) {
      return ListView(
        padding: screenListPadding(context),
        children: [
          _HeaderBar(canConfigure: canConfigure, showGitHub: true),
          const SizedBox(height: DashSpace.lg),
          _NotConnectedCard(status: widget.status, canConfigure: canConfigure),
          if (recent.isNotEmpty) ...[
            const SizedBox(height: DashSpace.xl),
            _RecentImportsSection(items: recent),
          ],
        ],
      );
    }

    final query = _query;
    final listing = ref.watch(gyroidvaultModelsProvider(query));
    if (listing.value case final page?) _shown = page;

    return RefreshIndicator(
      onRefresh: () async {
        ref
          ..invalidate(gyroidvaultStatusProvider)
          ..invalidate(gyroidvaultModelsProvider(query))
          ..invalidate(gyroidvaultRecentImportsProvider);
      },
      child: ListView(
        padding: screenListPadding(context),
        children: [
          if (canConfigure) ...[
            _HeaderBar(canConfigure: true, showGitHub: false),
            const SizedBox(height: DashSpace.md),
          ],
          DashSearchField(
            id: 'gyroidvault.search',
            hintText: l10n.gvSearchPlaceholder,
            onChanged: _onSearchChanged,
          ),
          const SizedBox(height: DashSpace.sm),
          Row(
            children: [
              TextButton.icon(
                onPressed: () => setState(() => _filtersOpen = !_filtersOpen),
                icon: Icon(
                  _filtersOpen ? Icons.expand_less : Icons.tune_rounded,
                  size: DashIcon.md,
                ),
                label: Text(
                  _hasActiveFilters
                      ? '${l10n.gvCategory} · ${l10n.gvSort} •'
                      : '${l10n.gvCategory} · ${l10n.gvSort}',
                ),
              ).tagged('gyroidvault.toggle_filters'),
              const Spacer(),
              if (_hasActiveFilters)
                TextButton(
                  onPressed: () => setState(() {
                    _category = '';
                    _tag = '';
                    _format = '';
                    _sort = 'updated';
                    _page = 1;
                  }),
                  child: Text(l10n.clear),
                ).tagged('gyroidvault.clear_filters'),
            ],
          ),
          if (_filtersOpen) ...[
            const SizedBox(height: DashSpace.sm),
            _buildFilters(context, l10n),
          ],
          const SizedBox(height: DashSpace.md),
          if (listing.hasError && !listing.isLoading)
            dashAsync(
              context,
              listing,
              onRetry: () => ref.invalidate(gyroidvaultModelsProvider(query)),
              fallbackMessage: gyroidVaultErrorText(listing.error!, l10n),
              data: (_) => const SizedBox.shrink(),
            )
          else if (_shown == null)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: DashSpace.xxl),
              child: DashLoading(),
            )
          else if (_shown!.models.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: DashSpace.xl),
              child: Text(
                l10n.gvNoModels,
                textAlign: TextAlign.center,
                style: t.bodySoft,
              ),
            )
          else
            ..._buildListing(context, _shown!, loading: listing.isLoading),
          if (recent.isNotEmpty) ...[
            const SizedBox(height: DashSpace.xl),
            _RecentImportsSection(items: recent),
          ],
        ],
      ),
    );
  }

  Widget _buildFilters(BuildContext context, AppLocalizations l10n) {
    final t = DashTokens.of(context);
    final categories =
        ref.watch(gyroidvaultCategoriesProvider).value ?? const [];
    final tags = ref.watch(gyroidvaultTagsProvider).value ?? const [];

    return Container(
      padding: const EdgeInsets.all(DashSpace.md),
      decoration: t.cardBox,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          dashCombo<String>(
            context,
            id: 'gyroidvault.filter_category',
            label: Text(l10n.gvCategory),
            initialSelection: _category,
            onSelected: (v) {
              if (v == null || v == _category) return;
              setState(() {
                _category = v;
                _page = 1;
              });
            },
            entries: [
              DropdownMenuEntry(
                value: '',
                label: l10n.gvAllCategories,
                labelWidget: Text(
                  l10n.gvAllCategories,
                ).tagged('gyroidvault.category_all'),
              ),
              for (final c in categories)
                DropdownMenuEntry(
                  value: '${c.id}',
                  label: '${c.name} (${c.modelCount})',
                  labelWidget: Text(
                    '${c.name} (${c.modelCount})',
                  ).tagged('gyroidvault.category_option'),
                ),
            ],
          ),
          const SizedBox(height: DashSpace.md),
          dashCombo<String>(
            context,
            id: 'gyroidvault.filter_tag',
            label: Text(l10n.gvTag),
            initialSelection: _tag,
            onSelected: (v) {
              if (v == null || v == _tag) return;
              setState(() {
                _tag = v;
                _page = 1;
              });
            },
            entries: [
              DropdownMenuEntry(
                value: '',
                label: l10n.gvAllTags,
                labelWidget: Text(l10n.gvAllTags).tagged('gyroidvault.tag_all'),
              ),
              for (final tg in tags)
                DropdownMenuEntry(
                  value: '${tg.id}',
                  label: tg.name,
                  labelWidget: Text(tg.name).tagged('gyroidvault.tag_option'),
                ),
            ],
          ),
          const SizedBox(height: DashSpace.md),
          dashCombo<String>(
            context,
            id: 'gyroidvault.filter_format',
            label: Text(l10n.gvFormat),
            initialSelection: _format,
            onSelected: (v) {
              if (v == null || v == _format) return;
              setState(() {
                _format = v;
                _page = 1;
              });
            },
            entries: [
              DropdownMenuEntry(
                value: '',
                label: l10n.gvAllFormats,
                labelWidget: Text(
                  l10n.gvAllFormats,
                ).tagged('gyroidvault.format_all'),
              ),
              for (final fmt in _formats)
                DropdownMenuEntry(
                  value: fmt,
                  label: fmt.toUpperCase(),
                  labelWidget: Text(
                    fmt.toUpperCase(),
                  ).tagged('gyroidvault.format_option'),
                ),
            ],
          ),
          const SizedBox(height: DashSpace.md),
          dashCombo<String>(
            context,
            id: 'gyroidvault.sort',
            label: Text(l10n.gvSort),
            initialSelection: _sort,
            onSelected: (v) {
              if (v == null || v == _sort) return;
              setState(() {
                _sort = v;
                _page = 1;
              });
            },
            entries: [
              DropdownMenuEntry(
                value: 'updated',
                label: l10n.gvSortUpdated,
                labelWidget: Text(
                  l10n.gvSortUpdated,
                ).tagged('gyroidvault.sort_updated'),
              ),
              DropdownMenuEntry(
                value: 'created',
                label: l10n.gvSortCreated,
                labelWidget: Text(
                  l10n.gvSortCreated,
                ).tagged('gyroidvault.sort_created'),
              ),
              DropdownMenuEntry(
                value: 'name',
                label: l10n.gvSortName,
                labelWidget: Text(
                  l10n.gvSortName,
                ).tagged('gyroidvault.sort_name'),
              ),
              DropdownMenuEntry(
                value: 'prints',
                label: l10n.gvSortPrints,
                labelWidget: Text(
                  l10n.gvSortPrints,
                ).tagged('gyroidvault.sort_prints'),
              ),
              DropdownMenuEntry(
                value: 'files',
                label: l10n.gvSortFiles,
                labelWidget: Text(
                  l10n.gvSortFiles,
                ).tagged('gyroidvault.sort_files'),
              ),
            ],
          ),
        ],
      ),
    );
  }

  List<Widget> _buildListing(
    BuildContext context,
    GyroidVaultModelPage page, {
    required bool loading,
  }) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    return [
      Text(l10n.gvModelCount(page.totalItems), style: t.monoLabel),
      const SizedBox(height: DashSpace.md),
      ContentGrid(
        minTileWidth: DashSize.d128,
        spacing: DashSpace.md,
        runSpacing: DashSpace.md,
        children: [
          for (final model in page.models)
            _ModelTile(model: model, onOpen: () => _openModel(model)),
        ],
      ),
      if (page.totalPages > 1) ...[
        const SizedBox(height: DashSpace.lg),
        Center(
          child: Text(
            l10n.gvPageOf(page.page, page.totalPages),
            textAlign: TextAlign.center,
            style: t.monoLabel,
          ),
        ),
        const SizedBox(height: DashSpace.sm),
        ButtonPair(
          primaryStyle: OutlinedButtonTheme.of(context).style,
          primaryLabel: l10n.mfPrevious,
          secondaryLabel: l10n.mfNext,
          primary: OutlinedButton.icon(
            onPressed: !page.hasPrevious || loading
                ? null
                : () => setState(() => _page = page.page - 1),
            icon: const Icon(Icons.chevron_left),
            label: Text(l10n.mfPrevious),
          ).tagged('gyroidvault.prev_page'),
          secondary: OutlinedButton.icon(
            onPressed: !page.hasNext || loading
                ? null
                : () => setState(() => _page = page.page + 1),
            icon: const Icon(Icons.chevron_right),
            label: Text(l10n.mfNext),
          ).tagged('gyroidvault.next_page'),
        ),
      ],
    ];
  }
}

class _HeaderBar extends StatelessWidget {
  const _HeaderBar({required this.canConfigure, required this.showGitHub});

  final bool canConfigure;
  final bool showGitHub;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: Text(l10n.gvDescription, style: t.bodySoft)),
            if (canConfigure)
              IconButton(
                tooltip: l10n.gvOpenSettings,
                onPressed: () => context.push('/settings/gyroidvault'),
                icon: Icon(Icons.settings_outlined, color: t.textSecondary),
              ).tagged('gyroidvault.open_settings_icon'),
          ],
        ),
        if (showGitHub)
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => openWebLink(context, _gyroidVaultRepoUrl),
              icon: const Icon(Icons.open_in_new, size: DashIcon.sm),
              label: Text(l10n.gvOpenOnGitHub),
            ).tagged('gyroidvault.github_link'),
          ),
      ],
    );
  }
}

class _NotConnectedCard extends StatelessWidget {
  const _NotConnectedCard({required this.status, required this.canConfigure});

  final GyroidVaultStatus status;
  final bool canConfigure;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final notConfigured = !status.enabled || !status.configured;
    return Container(
      padding: const EdgeInsets.all(DashSpace.lg),
      decoration: t.cardBox,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.info_outline, color: t.warningInk, size: DashIcon.lg),
              const SizedBox(width: DashSpace.sm),
              Expanded(
                child: Text(
                  notConfigured
                      ? l10n.gvNotConfiguredTitle
                      : l10n.gvNotConnectedTitle,
                  style: t.titleSm,
                ),
              ),
            ],
          ),
          const SizedBox(height: DashSpace.sm),
          Text(status.error ?? l10n.gvNotConfiguredBody, style: t.bodySoft),
          if (canConfigure) ...[
            const SizedBox(height: DashSpace.md),
            FilledButton.tonalIcon(
              onPressed: () => context.push('/settings/gyroidvault'),
              icon: const Icon(Icons.settings_outlined),
              label: Text(l10n.gvOpenSettings),
            ).tagged('gyroidvault.open_settings'),
          ],
        ],
      ),
    );
  }
}

class _ModelTile extends StatelessWidget {
  const _ModelTile({required this.model, required this.onOpen});

  final GyroidVaultModelSummary model;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final t = DashTokens.of(context);
    final types = model.visibleFileTypes.map((e) => e.toUpperCase()).join(', ');
    final subtitle = [
      if (model.categoryName != null && model.categoryName!.isNotEmpty)
        model.categoryName!,
      if (types.isNotEmpty) types,
    ].join(' · ');

    return Material(
      color: Colors.transparent,
      child: logTag(
        'gyroidvault.open_model',
        InkWell(
          borderRadius: BorderRadius.circular(DashRadius.xl),
          onTap: onOpen,
          child: Container(
            clipBehavior: Clip.antiAlias,
            decoration: t.cardBox,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                GyroidVaultThumbnail(path: model.thumbnailPath),
                Padding(
                  padding: const EdgeInsets.all(DashSpace.md),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        model.name,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: t.bodyStrong,
                      ),
                      if (subtitle.isNotEmpty) ...[
                        const SizedBox(height: DashSpace.xs),
                        Text(
                          subtitle,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: t.microSoft,
                        ),
                      ],
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _RecentImportsSection extends StatelessWidget {
  const _RecentImportsSection({required this.items});

  final List<GyroidVaultRecentImport> items;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    return Container(
      padding: const EdgeInsets.all(DashSpace.lg),
      decoration: t.cardBox,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.gvRecentImports, style: t.titleSm),
          const SizedBox(height: DashSpace.sm),
          for (final item in items)
            logTag(
              'gyroidvault.recent_import',
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: LibraryThumbnail(
                  fileId: item.libraryFileId,
                  hasThumbnail: item.hasThumbnail,
                  size: DashSize.d40,
                ),
                title: Text(
                  item.filename,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: t.body,
                ),
                onTap: () => context.push(
                  item.folderId == null
                      ? '/files'
                      : '/files?folder=${item.folderId}',
                ),
                trailing: item.sourceUrl == null
                    ? null
                    : IconButton(
                        tooltip: l10n.gvOpenInGyroidVault,
                        onPressed: () => openWebLink(context, item.sourceUrl!),
                        icon: Icon(
                          Icons.open_in_new,
                          size: DashIcon.sm,
                          color: t.textSecondary,
                        ),
                      ).tagged('gyroidvault.recent_source'),
              ),
            ),
        ],
      ),
    );
  }
}
