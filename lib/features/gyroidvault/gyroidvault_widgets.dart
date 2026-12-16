import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/api/endpoints.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../l10n/error_messages.dart';
import '../common/media_image.dart';
import '../manyfold/manyfold_providers.dart';

/// User-facing error string for a GyroidVault API failure.
String gyroidVaultErrorText(Object error, AppLocalizations l10n) =>
    switch (error) {
      ApiException(:final detail?) when detail.trim().isNotEmpty =>
        detail.trim(),
      AppApiException e => e.localized(l10n),
      _ => l10n.gvErrFailed,
    };

/// Thumbnail proxied through Printbuddy's `/gyroidvault/asset` endpoint using
/// standard media authentication, or a placeholder when absent/unavailable.
class GyroidVaultThumbnail extends StatelessWidget {
  const GyroidVaultThumbnail({super.key, required this.path, this.size});

  final String? path;

  /// Square side; `null` expands to a 1:1 aspect box inside the parent width.
  final double? size;

  @override
  Widget build(BuildContext context) {
    final t = DashTokens.of(context);
    final rawPath = path?.trim();
    Widget placeholder([IconData icon = Icons.view_in_ar_outlined]) => Center(
      child: Icon(icon, size: DashIcon.xl, color: t.textTertiary),
    );

    final Widget content = rawPath == null || rawPath.isEmpty
        ? placeholder()
        : MediaImage(
            path: Endpoints.gyroidvaultAsset(rawPath),
            width: size,
            height: size,
            fit: BoxFit.cover,
            placeholder: (status) => status == MediaImageStatus.loading
                ? const Center(child: DashSpinner())
                : placeholder(
                    status == MediaImageStatus.unauthenticated
                        ? Icons.broken_image_outlined
                        : Icons.view_in_ar_outlined,
                  ),
          );

    return Container(
      width: size,
      height: size,
      color: t.subCard,
      child: size == null
          ? AspectRatio(aspectRatio: 1, child: content)
          : content,
    );
  }
}

/// Target folder combo for GyroidVault imports (`null` → automatic top-level
/// `"GyroidVault"` folder).
class GyroidVaultFolderCombo extends ConsumerWidget {
  const GyroidVaultFolderCombo({
    super.key,
    required this.value,
    required this.onChanged,
    this.enabled = true,
  });

  final int? value;
  final ValueChanged<int?> onChanged;
  final bool enabled;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final folders = ref.watch(manyfoldImportFoldersProvider).value ?? const [];
    return dashCombo<int?>(
      context,
      id: 'gyroidvault.import_folder',
      label: Text(l10n.mfImportTo),
      enabled: enabled,
      initialSelection: value,
      onSelected: onChanged,
      entries: [
        DropdownMenuEntry(
          value: null,
          label: l10n.gvFolderAuto,
          labelWidget: Text(
            l10n.gvFolderAuto,
          ).tagged('gyroidvault.folder_auto'),
        ),
        for (final (folder, depth) in folders)
          DropdownMenuEntry(
            value: folder.id,
            enabled: folder.canWrite,
            label: '${'— ' * depth}${folder.name}',
            labelWidget: Text(
              '${'— ' * depth}${folder.name}',
            ).tagged('gyroidvault.folder_option'),
          ),
      ],
    );
  }
}
