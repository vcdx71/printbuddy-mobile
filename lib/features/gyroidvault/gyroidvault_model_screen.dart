import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:app_util/app_util.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/models/current_user.dart';
import '../../core/models/gyroidvault.dart';
import '../../core/models/library_file.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../providers.dart';
import '../common/api_failure_snack.dart';
import '../common/dash_async.dart';
import '../common/web_link.dart';
import '../files/file_manager_providers.dart';
import '../slicer/slice_providers.dart';
import '../slicer/slice_screen.dart';
import 'gyroidvault_providers.dart';
import 'gyroidvault_widgets.dart';

/// Detail screen for a single GyroidVault model: metadata, tags, files, folder
/// picker, and batch import into Printbuddy's file library.
class GyroidVaultModelScreen extends ConsumerStatefulWidget {
  const GyroidVaultModelScreen({
    super.key,
    required this.modelId,
    required this.title,
  });

  final int modelId;
  final String title;

  @override
  ConsumerState<GyroidVaultModelScreen> createState() =>
      _GyroidVaultModelScreenState();
}

class _GyroidVaultModelScreenState
    extends ConsumerState<GyroidVaultModelScreen> {
  final _selectedIds = <int>{};
  final _fileErrors = <int, String>{};
  int? _folderId;
  int? _lastImportedFolderId;
  bool _seededSelection = false;
  bool _importing = false;

  void _reload() {
    ref
      ..invalidate(gyroidvaultModelProvider(widget.modelId))
      ..invalidate(gyroidvaultRecentImportsProvider);
  }

  void _seedSelectionIfNeeded(GyroidVaultModelDetail model) {
    if (_seededSelection) return;
    _seededSelection = true;
    for (final f in model.importCandidates) {
      _selectedIds.add(f.id);
    }
  }

  Future<void> _importSelected(GyroidVaultModelDetail model) async {
    final ids = [
      for (final f in model.importCandidates)
        if (_selectedIds.contains(f.id)) f.id,
    ];
    if (ids.isEmpty || _importing) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() {
      _importing = true;
      _fileErrors.clear();
    });
    try {
      final result = await ref
          .read(gyroidvaultRepositoryProvider)
          .importFiles(
            modelId: widget.modelId,
            fileIds: ids,
            folderId: _folderId,
          );
      if (!mounted) return;
      final okCount = result.importedCount + result.existingCount;
      final failCount = result.failedCount;
      setState(() {
        for (final f in result.files) {
          if (f.error != null) {
            _fileErrors[f.gyroidvaultFileId] = f.error!;
          } else {
            _selectedIds.remove(f.gyroidvaultFileId);
          }
        }
        if (okCount > 0) _lastImportedFolderId = result.folderId;
      });
      messenger.snack(
        failCount == 0
            ? l10n.gvFilesImported(okCount)
            : l10n.gvFilesImportedPartial(okCount, failCount),
      );
      ref
        ..invalidate(gyroidvaultModelProvider(widget.modelId))
        ..invalidate(gyroidvaultRecentImportsProvider)
        ..invalidate(fileManagerProvider);
    } on AppApiException catch (e) {
      recordActionFailure(
        e,
        action: 'gyroidvault.import_selected',
        shown: mounted,
      );
      if (mounted) messenger.snack(gyroidVaultErrorText(e, l10n));
    } finally {
      if (mounted) setState(() => _importing = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final model = ref.watch(gyroidvaultModelProvider(widget.modelId));
    return DashBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: dashAppBar(context, title: widget.title),
        body: dashAsync(
          context,
          model,
          onRetry: _reload,
          fallbackMessage: model.hasError
              ? gyroidVaultErrorText(model.error!, l10n)
              : null,
          data: (detail) {
            _seedSelectionIfNeeded(detail);
            return ListView(
              padding: screenListPadding(context),
              children: [
                _HeaderCard(model: detail),
                const SizedBox(height: DashSpace.lg),
                _buildFilesCard(context, detail),
              ],
            );
          },
        ),
      ),
    );
  }

  Widget _buildFilesCard(BuildContext context, GyroidVaultModelDetail model) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final canImport = ref.watch(permissionProvider(Permissions.libraryUpload));
    final canSlice = ref.watch(slicerEnabledProvider).orFalse;
    final candidates = model.importCandidates;
    final selectedCount = candidates
        .where((f) => _selectedIds.contains(f.id))
        .length;
    final allSelected =
        candidates.isNotEmpty && selectedCount == candidates.length;
    final picking = canImport && candidates.isNotEmpty;

    return Container(
      padding: const EdgeInsets.all(DashSpace.lg),
      decoration: t.cardBox,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.mfFiles, style: t.titleSm),
          if (canImport && candidates.isNotEmpty) ...[
            const SizedBox(height: DashSpace.md),
            GyroidVaultFolderCombo(
              value: _folderId,
              onChanged: (id) => setState(() => _folderId = id),
              enabled: !_importing,
            ),
            const SizedBox(height: DashSpace.sm),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              controlAffinity: ListTileControlAffinity.leading,
              tristate: true,
              value: allSelected ? true : (selectedCount == 0 ? false : null),
              onChanged: _importing
                  ? null
                  : (_) => setState(() {
                      if (allSelected) {
                        _selectedIds.clear();
                      } else {
                        _selectedIds.addAll(candidates.map((f) => f.id));
                      }
                    }),
              title: Text(l10n.mfSelectAll, style: t.body),
            ).tagged('gyroidvault.select_all', selected: allSelected),
            FilledButton.icon(
              style: dashPrimaryButtonStyle(t),
              onPressed: _importing || selectedCount == 0
                  ? null
                  : () => _importSelected(model),
              icon: _importing
                  ? const DashSpinner(size: DashSize.d16)
                  : const Icon(Icons.download),
              label: Text(l10n.mfImportSelected(selectedCount)),
            ).tagged('gyroidvault.import_selected'),
          ],
          if (_lastImportedFolderId != null) ...[
            const SizedBox(height: DashSpace.sm),
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                onPressed: () =>
                    context.push('/files?folder=$_lastImportedFolderId'),
                icon: const Icon(Icons.folder_open_outlined, size: DashIcon.md),
                label: Text(l10n.gvViewInLibrary),
              ).tagged('gyroidvault.view_in_library'),
            ),
          ],
          const SizedBox(height: DashSpace.sm),
          if (model.files.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: DashSpace.sm),
              child: Text(l10n.mfNoFiles, style: t.bodySoft),
            )
          else
            for (final file in model.files)
              _FileRow(
                file: file,
                checkbox: picking,
                checked: _selectedIds.contains(file.id),
                busy: _importing,
                canSlice: canSlice,
                error: _fileErrors[file.id],
                onToggle: () => setState(() {
                  if (!_selectedIds.remove(file.id)) {
                    _selectedIds.add(file.id);
                  }
                }),
              ),
        ],
      ),
    );
  }
}

class _HeaderCard extends StatelessWidget {
  const _HeaderCard({required this.model});

  final GyroidVaultModelDetail model;

  static const _previewSize = 96.0;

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
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(DashRadius.lg),
                child: GyroidVaultThumbnail(
                  path: model.thumbnailPath,
                  size: _previewSize,
                ),
              ),
              const SizedBox(width: DashSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(model.name, style: t.titleMd),
                    if (model.categoryName != null &&
                        model.categoryName!.isNotEmpty) ...[
                      const SizedBox(height: DashSpace.xs),
                      DashPill(
                        label: model.categoryName!,
                        accent: t.accentGreen,
                        accentInk: t.accentGreenInk,
                        dense: true,
                      ),
                    ],
                  ],
                ),
              ),
            ],
          ),
          if (model.description.isNotEmpty) ...[
            const SizedBox(height: DashSpace.md),
            Text(model.description, style: t.body),
          ],
          if (model.printTips.isNotEmpty) ...[
            const SizedBox(height: DashSpace.md),
            Text(l10n.gvPrintTips, style: t.bodyBoldPrimary),
            const SizedBox(height: DashSpace.xs),
            Text(model.printTips, style: t.bodySoft),
          ],
          if (model.tags.isNotEmpty) ...[
            const SizedBox(height: DashSpace.md),
            Wrap(
              spacing: DashSpace.sm,
              runSpacing: DashSpace.sm,
              children: [
                for (final tag in model.tags)
                  DashPill(
                    label: tag.name,
                    accent: t.textTertiary,
                    dense: true,
                  ),
              ],
            ),
          ],
          if ((model.webUrl != null && model.webUrl!.isNotEmpty) ||
              (model.sourceUrl != null && model.sourceUrl!.isNotEmpty)) ...[
            const SizedBox(height: DashSpace.md),
            Wrap(
              spacing: DashSpace.sm,
              runSpacing: DashSpace.xs,
              children: [
                if (model.webUrl != null && model.webUrl!.isNotEmpty)
                  TextButton.icon(
                    onPressed: () => openWebLink(context, model.webUrl!),
                    icon: const Icon(Icons.open_in_new, size: DashIcon.md),
                    label: Text(l10n.gvOpenInGyroidVault),
                  ).tagged('gyroidvault.open_in_gyroidvault'),
                if (model.sourceUrl != null && model.sourceUrl!.isNotEmpty)
                  TextButton.icon(
                    onPressed: () => openWebLink(context, model.sourceUrl!),
                    icon: const Icon(Icons.link, size: DashIcon.md),
                    label: Text(l10n.gvOriginalSource),
                  ).tagged('gyroidvault.open_original_source'),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _FileRow extends StatelessWidget {
  const _FileRow({
    required this.file,
    required this.checkbox,
    required this.checked,
    required this.busy,
    required this.canSlice,
    required this.error,
    required this.onToggle,
  });

  final GyroidVaultFile file;
  final bool checkbox;
  final bool checked;
  final bool busy;
  final bool canSlice;
  final String? error;
  final VoidCallback onToggle;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final pickable = file.importable && !file.isImported;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: DashSpace.sm),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (checkbox)
            SizedBox.square(
              dimension: kMinInteractiveDimension,
              child: pickable
                  ? Checkbox(
                      value: checked,
                      semanticLabel: l10n.mfSelectFile(file.filename),
                      onChanged: busy ? null : (_) => onToggle(),
                    ).tagged('gyroidvault.pick_file', selected: checked)
                  : null,
            ),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    if (file.fileType.isNotEmpty) ...[
                      DashPill(
                        label: file.fileType.toUpperCase(),
                        accent: t.textTertiary,
                        dense: true,
                      ),
                      const SizedBox(width: DashSpace.sm),
                    ],
                    Expanded(
                      child: Text(
                        file.filename,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: file.importable ? t.body : t.bodySoft,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: DashSpace.xs),
                if (file.fileSize > 0)
                  Text(formatBytes(file.fileSize), style: t.monoMicro),
                if (!file.importable)
                  Text(l10n.gvFileNotImportable, style: t.bodySoft)
                else if (file.importedLibraryFileId case final libId?)
                  Wrap(
                    spacing: DashSpace.sm,
                    runSpacing: DashSpace.xs,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      DashPill(
                        label: l10n.gvFileAlreadyImported,
                        accent: t.accentGreen,
                        accentInk: t.accentGreenInk,
                        icon: Icons.check_circle,
                        dense: true,
                      ),
                      TextButton(
                        onPressed: () => context.push('/files'),
                        child: Text(l10n.mfShowInLibrary),
                      ).tagged('gyroidvault.show_in_library'),
                      if (canSlice && !isSlicedFilename(file.filename))
                        TextButton(
                          onPressed: () => showSliceScreen(
                            context,
                            SliceTarget.libraryFile(libId, file.filename),
                          ),
                          child: Text(l10n.sliceAction),
                        ).tagged('gyroidvault.slice'),
                    ],
                  ),
                if (error != null) ...[
                  const SizedBox(height: DashSpace.xs),
                  Text(error!, style: t.bodySoft.copyWith(color: t.dangerInk)),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}
