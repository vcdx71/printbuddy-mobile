import 'dart:async';
import 'dart:io';

import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter/services.dart' show PlatformException;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image_picker/image_picker.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/api/endpoints.dart';
import '../../core/models/printer.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../l10n/server_refusal.dart';
import '../../providers.dart';
import '../common/api_failure_snack.dart';
import '../common/device_files.dart';
import '../common/media_image.dart';
import 'providers.dart';

/// Upload, replace or remove a printer's custom image (`POST`/`DELETE
/// /api/v1/printers/{id}/image`, Printbuddy).
///
/// Writes immediately without waiting for the form's Save button, and refreshes
/// [dashboardProvider] so the dashboard card updates right away.
class PrinterImageSection extends ConsumerStatefulWidget {
  const PrinterImageSection({
    super.key,
    required this.printer,
    this.disabled = false,
    @visibleForTesting this.pickImageOverride,
  });

  final Printer printer;
  final bool disabled;

  /// Test hook replacing the platform camera/gallery/file picker.
  final Future<({String path, String name})?> Function()? pickImageOverride;

  @override
  ConsumerState<PrinterImageSection> createState() =>
      _PrinterImageSectionState();
}

enum _ImageSource { camera, gallery, files }

class _PrinterImageSectionState extends ConsumerState<PrinterImageSection> {
  static const _maxBytes = 10 * 1024 * 1024;
  static const _allowedExtensions = ['jpg', 'jpeg', 'png', 'gif', 'webp'];

  String? _filename;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _filename = widget.printer.customImageFilename;
  }

  @override
  void didUpdateWidget(covariant PrinterImageSection oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.printer.id != widget.printer.id) {
      _filename = widget.printer.customImageFilename;
    }
  }

  bool get _hasImage => _filename != null && _filename!.trim().isNotEmpty;

  Future<_ImageSource?> _pickSource() => dashSheet<_ImageSource>(
    context,
    scrollControlled: false,
    builder: (ctx) {
      final l10n = AppLocalizations.of(ctx);
      return logTag(
        'sheet.printer_image_source',
        SafeArea(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              ListTile(
                leading: const Icon(Icons.photo_camera_outlined),
                title: Text(l10n.fmPhotoFromCamera),
                onTap: () => Navigator.pop(ctx, _ImageSource.camera),
              ).tagged('add_printer.image_source_camera'),
              ListTile(
                leading: const Icon(Icons.photo_library_outlined),
                title: Text(l10n.fmPhotoFromGallery),
                onTap: () => Navigator.pop(ctx, _ImageSource.gallery),
              ).tagged('add_printer.image_source_gallery'),
              ListTile(
                leading: const Icon(Icons.folder_open_outlined),
                title: Text(l10n.fmPhotoFromFiles),
                onTap: () => Navigator.pop(ctx, _ImageSource.files),
              ).tagged('add_printer.image_source_files'),
            ],
          ),
        ),
      );
    },
  );

  Future<({String path, String name})?> _pickFromDevice() async {
    final override = widget.pickImageOverride;
    if (override != null) return override();
    final source = await _pickSource();
    if (source == null || !mounted) return null;
    if (source == _ImageSource.files) {
      final picked = await pickFileFromDevice(
        allowedExtensions: _allowedExtensions,
      );
      final file = picked.file;
      if (picked.outcome == DeviceFileOutcome.failed ||
          (file != null && file.path.isEmpty)) {
        throw PlatformException(code: 'pick_failed');
      }
      return file == null ? null : (path: file.path, name: file.name);
    }
    final shot = await ImagePicker().pickImage(
      source: source == _ImageSource.camera
          ? ImageSource.camera
          : ImageSource.gallery,
    );
    return shot == null ? null : (path: shot.path, name: shot.name);
  }

  Future<void> _upload() async {
    if (_busy || widget.disabled) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final ({String path, String name})? picked;
    try {
      picked = await _pickFromDevice();
    } on PlatformException {
      if (mounted) messenger.snack(l10n.editPrinterImagePickFailed);
      return;
    }
    if (picked == null || !mounted) return;

    final file = File(picked.path);
    if (file.existsSync() && file.lengthSync() > _maxBytes) {
      messenger.snack(l10n.editPrinterImageTooLarge);
      return;
    }

    setState(() => _busy = true);
    try {
      final updated = await ref
          .read(printersRepositoryProvider)
          .uploadPrinterImage(
            widget.printer.id,
            filePath: picked.path,
            filename: picked.name,
          );
      if (!mounted) return;
      setState(() => _filename = updated.customImageFilename);
      unawaited(ref.read(dashboardProvider.notifier).refresh());
      messenger.snack(l10n.editPrinterImageUploaded);
    } on AppApiException catch (e) {
      showApiFailure(
        mounted ? messenger : null,
        e,
        l10n,
        action: 'add_printer.image_upload',
        message: _printerImageError(l10n, e),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _remove() async {
    if (_busy || widget.disabled || !_hasImage) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final confirmed = await confirmDialog(
      context,
      id: 'add_printer.image_remove_confirm',
      title: l10n.editPrinterImageRemoveConfirmTitle,
      message: l10n.editPrinterImageRemoveConfirmBody,
      confirmLabel: l10n.editPrinterImageRemove,
      destructive: true,
    );
    if (!confirmed || !mounted) return;

    setState(() => _busy = true);
    try {
      final updated = await ref
          .read(printersRepositoryProvider)
          .deletePrinterImage(widget.printer.id);
      if (!mounted) return;
      setState(() => _filename = updated.customImageFilename);
      unawaited(ref.read(dashboardProvider.notifier).refresh());
      messenger.snack(l10n.editPrinterImageRemoved);
    } on AppApiException catch (e) {
      showApiFailure(
        mounted ? messenger : null,
        e,
        l10n,
        action: 'add_printer.image_remove',
        message: _printerImageError(l10n, e),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final canEdit = !widget.disabled && ref.watch(canUpdatePrintersProvider);
    final fallback = DashIconTile(
      icon: Icons.print_outlined,
      size: DashSize.d72,
      radius: DashRadius.md,
      iconSize: DashIcon.xl,
      ink: t.accentGreenInk,
      fill: t.accentGreen.withValues(alpha: DashAlpha.wash),
    );
    final preview = _hasImage
        ? MediaImage(
            path: Endpoints.printerImage(
              widget.printer.id,
              version: _filename!.trim(),
            ),
            width: DashSize.d72,
            height: DashSize.d72,
            borderRadius: BorderRadius.circular(DashRadius.md),
            placeholder: (_) => fallback,
          )
        : fallback;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(l10n.editPrinterImageSection, style: t.bodyBold),
        const SizedBox(height: DashSpace.sm),
        Container(
          padding: const EdgeInsets.all(DashSpace.md),
          decoration: t.cardBox,
          child: Row(
            children: [
              preview,
              const SizedBox(width: DashSpace.md),
              Expanded(
                child: Wrap(
                  spacing: DashSpace.sm,
                  runSpacing: DashSpace.sm,
                  children: [
                    OutlinedButton.icon(
                      onPressed: canEdit && !_busy ? _upload : null,
                      icon: _busy
                          ? const DashSpinner(size: DashSize.d16)
                          : const Icon(Icons.photo_camera_outlined),
                      label: Text(
                        _hasImage
                            ? l10n.editPrinterImageReplace
                            : l10n.editPrinterImageUpload,
                      ),
                    ).tagged('add_printer.image_upload'),
                    if (_hasImage)
                      TextButton.icon(
                        style: TextButton.styleFrom(
                          foregroundColor: t.dangerInk,
                        ),
                        onPressed: canEdit && !_busy ? _remove : null,
                        icon: const Icon(Icons.delete_outline),
                        label: Text(l10n.editPrinterImageRemove),
                      ).tagged('add_printer.image_remove'),
                  ],
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

String _printerImageError(AppLocalizations l10n, AppApiException e) =>
    e is ApiException && e.statusCode == 413
    ? l10n.editPrinterImageTooLarge
    : serverRefusal(l10n, e, _printerImageRefusals);

final _printerImageRefusals = <RefusalRule>[
  (['too large', '10mb', '10 mb'], (l10n) => l10n.editPrinterImageTooLarge),
  (
    ['unsupported', 'invalid image', 'file type', 'allowed'],
    (l10n) => l10n.editPrinterImageErrType,
  ),
];
