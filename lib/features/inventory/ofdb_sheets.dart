import 'dart:async';

import 'package:app_diagnostics/app_diagnostics.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/api_exceptions.dart';
import '../../core/models/open_filament_database.dart';
import '../../core/theme/dash_theme.dart';
import '../../l10n/app_localizations.dart';
import '../../providers.dart';
import '../common/api_failure_snack.dart';
import '../common/search_debouncer.dart';
import 'inventory_screen.dart' show SpoolSwatch;

/// Four-step Open Filament Database picker (Brand → Material → Filament →
/// Color variant), returning the server's `spool_prefill` or `null`.
Future<OfdbSpoolPrefill?> showOfdbPicker(BuildContext context) =>
    dashSurfaceSheet<OfdbSpoolPrefill>(
      context,
      builder: (_) => DraggableSheetSurface(
        builder: (context, controller) => _OfdbSheet(controller: controller),
      ),
    );

enum _Step { brand, material, filament, variant }

class _OfdbSheet extends ConsumerStatefulWidget {
  const _OfdbSheet({required this.controller});

  final ScrollController controller;

  @override
  ConsumerState<_OfdbSheet> createState() => _OfdbSheetState();
}

class _OfdbSheetState extends ConsumerState<_OfdbSheet> {
  final _brandQuery = TextEditingController();
  final _filamentQuery = TextEditingController();
  final _debounce = SearchDebouncer(const Duration(milliseconds: 300));

  _Step _step = _Step.brand;
  bool _busy = false;
  String? _error;

  List<OfdbBrand>? _brands;
  OfdbBrand? _brand;
  OfdbBrandDetail? _brandDetail;
  OfdbMaterial? _material;
  List<OfdbFilamentSummary> _filaments = const [];
  OfdbFilamentDetail? _filamentDetail;

  @override
  void initState() {
    super.initState();
    _brandQuery.addListener(() => setState(() {}));
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) unawaited(_loadBrands());
    });
  }

  @override
  void dispose() {
    _debounce.dispose();
    _brandQuery.dispose();
    _filamentQuery.dispose();
    super.dispose();
  }

  Future<void> _run(String action, Future<void> Function() task) async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await task();
    } on AppApiException catch (e) {
      recordActionFailure(e, action: action, shown: mounted);
      if (!mounted) return;
      final status = e is ApiException ? e.statusCode : null;
      setState(() {
        _error = status == 503 ? l10n.ofdbErrUnavailable : l10n.ofdbErrFailed;
      });
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _loadBrands() => _run('ofdb.load_brands', () async {
    final list = await ref.read(ofdbRepositoryProvider).brands();
    if (mounted) setState(() => _brands = list);
  });

  Future<void> _pickBrand(OfdbBrand brand) => _run('ofdb.pick_brand', () async {
    final detail = await ref.read(ofdbRepositoryProvider).brand(brand.slug);
    if (!mounted) return;
    setState(() {
      _brand = brand;
      _brandDetail = detail;
      _material = null;
      _filaments = const [];
      _filamentDetail = null;
      _step = _Step.material;
    });
  });

  Future<void> _pickMaterial(OfdbMaterial material) =>
      _run('ofdb.pick_material', () async {
        final brand = _brand!;
        _filamentQuery.clear();
        final list = await ref
            .read(ofdbRepositoryProvider)
            .search(brandSlug: brand.slug, material: material.material);
        if (!mounted) return;
        setState(() {
          _material = material;
          _filaments = list;
          _filamentDetail = null;
          _step = _Step.filament;
        });
      });

  void _onFilamentSearchChanged(String raw) {
    _debounce.run(raw, (trimmed) {
      if (!mounted || _brand == null || _material == null) return;
      unawaited(
        _run('ofdb.search_filaments', () async {
          final list = await ref
              .read(ofdbRepositoryProvider)
              .search(
                brandSlug: _brand!.slug,
                material: _material!.material,
                query: trimmed,
              );
          if (mounted) setState(() => _filaments = list);
        }),
      );
    });
  }

  Future<void> _pickFilament(OfdbFilamentSummary fil) =>
      _run('ofdb.pick_filament', () async {
        final brand = _brand!;
        final mat = _material!;
        final detail = await ref
            .read(ofdbRepositoryProvider)
            .filament(
              brandSlug: brand.slug,
              material: mat.material,
              filamentSlug: fil.slug,
            );
        if (!mounted) return;
        if (detail.variants.isEmpty && detail.spoolPrefill != null) {
          Navigator.of(context).pop(detail.spoolPrefill!.withBrand(brand.name));
          return;
        }
        setState(() {
          _filamentDetail = detail;
          _step = _Step.variant;
        });
      });

  Future<void> _pickVariant(OfdbVariantSummary variant) =>
      _run('ofdb.pick_variant', () async {
        final brand = _brand!;
        final mat = _material!;
        final fil = _filamentDetail!;
        final detail = await ref
            .read(ofdbRepositoryProvider)
            .variant(
              brandSlug: brand.slug,
              material: mat.material,
              filamentSlug: fil.slug,
              variantSlug: variant.slug,
            );
        if (mounted) {
          Navigator.of(context).pop(detail.spoolPrefill.withBrand(brand.name));
        }
      });

  void _stepBack() {
    setState(() {
      _error = null;
      _step = switch (_step) {
        _Step.brand => _Step.brand,
        _Step.material => _Step.brand,
        _Step.filament => _Step.material,
        _Step.variant => _Step.filament,
      };
    });
  }

  List<OfdbBrand> _filteredBrands() {
    final all = _brands ?? const <OfdbBrand>[];
    final q = _brandQuery.text.trim().toLowerCase();
    if (q.isEmpty) return all.take(40).toList();
    final exact = <OfdbBrand>[];
    final rest = <OfdbBrand>[];
    for (final b in all) {
      final n = b.name.toLowerCase();
      final s = b.slug.toLowerCase();
      if (n == q || s == q) {
        exact.add(b);
      } else if (n.contains(q) || s.contains(q)) {
        rest.add(b);
      }
    }
    return [...exact, ...rest].take(40).toList();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = DashTokens.of(context);
    final breadcrumb = [
      if (_brand != null && _step.index >= _Step.material.index) _brand!.name,
      if (_material != null && _step.index >= _Step.filament.index)
        _material!.material,
      if (_filamentDetail != null && _step.index >= _Step.variant.index)
        _filamentDetail!.name,
    ].join(' · ');

    return ListView(
      controller: widget.controller,
      padding: EdgeInsets.fromLTRB(
        DashSpace.gutter,
        0,
        DashSpace.gutter,
        DashSpace.xl + MediaQuery.of(context).viewInsets.bottom,
      ),
      children: [
        Row(
          children: [
            if (_step != _Step.brand)
              IconButton(
                tooltip: MaterialLocalizations.of(context).backButtonTooltip,
                onPressed: _busy ? null : _stepBack,
                icon: const Icon(Icons.arrow_back),
              ).tagged('ofdb.back'),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.ofdbTitle, style: t.titleLg),
                  if (breadcrumb.isNotEmpty)
                    Text(breadcrumb, style: t.monoLabel),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: DashSpace.md),
        if (_error != null) ...[
          Container(
            padding: const EdgeInsets.all(DashSpace.md),
            decoration: t.tintBox(t.danger),
            child: Text(_error!, style: t.body.copyWith(color: t.dangerInk)),
          ),
          const SizedBox(height: DashSpace.md),
        ],
        if (_busy)
          const Padding(
            padding: EdgeInsets.symmetric(vertical: DashSpace.xl),
            child: DashLoading(),
          )
        else
          ...switch (_step) {
            _Step.brand => _brandStep(l10n, t),
            _Step.material => _materialStep(l10n, t),
            _Step.filament => _filamentStep(l10n, t),
            _Step.variant => _variantStep(l10n, t),
          },
      ],
    );
  }

  List<Widget> _brandStep(AppLocalizations l10n, DashTokens t) {
    final brands = _filteredBrands();
    return [
      logTag(
        'ofdb.search_brands',
        TextField(
          controller: _brandQuery,
          style: t.body,
          decoration: dashDecoration(
            t,
            labelText: l10n.ofdbSearchBrands,
            prefixIcon: const Icon(Icons.search),
          ),
        ),
      ),
      const SizedBox(height: DashSpace.md),
      if (_brands == null)
        TextButton(
          onPressed: _loadBrands,
          child: Text(l10n.retry),
        ).tagged('ofdb.load_brands')
      else if (brands.isEmpty)
        Padding(
          padding: const EdgeInsets.symmetric(vertical: DashSpace.lg),
          child: Text(l10n.ofdbNoResults, style: t.bodySoft),
        )
      else
        for (final brand in brands)
          logTag(
            'ofdb.pick_brand',
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(brand.name, style: t.bodyStrong),
              subtitle: brand.origin == null
                  ? null
                  : Text(brand.origin!, style: t.microSoft),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => _pickBrand(brand),
            ),
          ),
    ];
  }

  List<Widget> _materialStep(AppLocalizations l10n, DashTokens t) {
    final materials = _brandDetail?.materials ?? const <OfdbMaterial>[];
    if (materials.isEmpty) {
      return [Text(l10n.ofdbNoResults, style: t.bodySoft)];
    }
    return [
      Text(l10n.ofdbSelectMaterial, style: t.bodySoft),
      const SizedBox(height: DashSpace.sm),
      for (final m in materials)
        logTag(
          'ofdb.pick_material',
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text(m.material, style: t.bodyStrong),
            subtitle: Text(
              l10n.ofdbFilamentCount(m.filamentCount),
              style: t.microSoft,
            ),
            trailing: const Icon(Icons.chevron_right),
            onTap: () => _pickMaterial(m),
          ),
        ),
    ];
  }

  List<Widget> _filamentStep(AppLocalizations l10n, DashTokens t) => [
    logTag(
      'ofdb.search_filaments',
      TextField(
        controller: _filamentQuery,
        style: t.body,
        onChanged: _onFilamentSearchChanged,
        decoration: dashDecoration(
          t,
          labelText: l10n.ofdbSearchFilaments,
          prefixIcon: const Icon(Icons.search),
        ),
      ),
    ),
    const SizedBox(height: DashSpace.md),
    if (_filaments.isEmpty)
      Padding(
        padding: const EdgeInsets.symmetric(vertical: DashSpace.lg),
        child: Text(l10n.ofdbNoResults, style: t.bodySoft),
      )
    else
      for (final fil in _filaments)
        logTag(
          'ofdb.pick_filament',
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text(fil.name, style: t.bodyStrong),
            subtitle: Text(
              l10n.ofdbVariantCount(fil.variantCount),
              style: t.microSoft,
            ),
            trailing: const Icon(Icons.chevron_right),
            onTap: () => _pickFilament(fil),
          ),
        ),
  ];

  List<Widget> _variantStep(AppLocalizations l10n, DashTokens t) {
    final detail = _filamentDetail!;
    return [
      if (detail.spoolPrefill != null) ...[
        Align(
          alignment: Alignment.centerLeft,
          child: OutlinedButton(
            onPressed: () => Navigator.of(
              context,
            ).pop(detail.spoolPrefill!.withBrand(_brand?.name)),
            child: Text(l10n.ofdbUseFilament),
          ).tagged('ofdb.use_filament'),
        ),
        const SizedBox(height: DashSpace.md),
      ],
      Text(l10n.ofdbSelectVariant, style: t.bodySoft),
      const SizedBox(height: DashSpace.sm),
      for (final v in detail.variants)
        logTag(
          'ofdb.pick_variant',
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: SpoolSwatch(
              rgba: v.rgba,
              size: DashSize.d32,
              radius: DashRadius.sm,
            ),
            title: Text(v.name, style: t.bodyStrong),
            trailing: const Icon(Icons.chevron_right),
            onTap: () => _pickVariant(v),
          ),
        ),
    ];
  }
}
