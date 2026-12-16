part of 'inventory_screen.dart';

/// Spool-form lookup row for Printbuddy's Open Filament Database proxy.
class _OfdbRow extends ConsumerWidget {
  const _OfdbRow({required this.onApply});

  final ValueChanged<OfdbSpoolPrefill> onApply;

  Future<void> _pick(BuildContext context) async {
    final picked = await showOfdbPicker(context);
    if (picked != null && context.mounted) onApply(picked);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final supported = ref.watch(ofdbSupportedProvider).orFalse;
    if (!supported) return const SizedBox.shrink();
    final l10n = AppLocalizations.of(context);
    final enabled = ref.watch(ofdbEnabledProvider);
    final canUpdate =
        ref.watch(serverProfileProvider)?.authMode != AuthMode.apiKey &&
        ref.watch(permissionProvider(Permissions.settingsUpdate));

    if (!enabled) {
      if (!canUpdate) return const SizedBox.shrink();
      return Padding(
        padding: const EdgeInsets.only(top: DashSpace.sm),
        child: dashPickerField(
          context,
          id: 'spool_form.ofdb_enable',
          label: l10n.ofdbTitle,
          placeholder: l10n.ofdbEnableHint,
          prefixIcon: Icons.palette_outlined,
          trailingIcon: Icons.chevron_right,
          onTap: () async {
            await context.push('/settings/ofdb');
            ref.invalidate(serverSettingsProvider);
          },
        ),
      );
    }

    return Padding(
      padding: const EdgeInsets.only(top: DashSpace.sm),
      child: dashPickerField(
        context,
        id: 'spool_form.ofdb',
        label: l10n.ofdbTitle,
        placeholder: l10n.ofdbFill,
        prefixIcon: Icons.palette_outlined,
        trailingIcon: Icons.chevron_right,
        onTap: () => _pick(context),
      ),
    );
  }
}
