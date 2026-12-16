import 'package:app_util/app_util.dart';

import 'value_equality.dart';

/// Models for Printbuddy's Open Filament Database proxy (`/api/v1/open-filament-database/*`).
const ofdbDataOrigin = 'openfilamentdatabase';

class OfdbBrand with ValueEquality {
  const OfdbBrand({
    required this.id,
    required this.name,
    required this.slug,
    this.origin,
    this.materialCount = 0,
  });

  final String id;
  final String name;
  final String slug;
  final String? origin;
  final int materialCount;

  factory OfdbBrand.fromJson(Map<String, dynamic> json) => OfdbBrand(
    id: toStringOrNull(json['id']) ?? '',
    name: toStringOrNull(json['name']) ?? '',
    slug: toStringOrNull(json['slug']) ?? '',
    origin: toStringOrNull(json['origin']),
    materialCount: toInt(json['material_count']),
  );

  @override
  List<Object?> get props => [id, name, slug, origin, materialCount];
}

class OfdbMaterial with ValueEquality {
  const OfdbMaterial({
    required this.id,
    required this.material,
    required this.slug,
    this.filamentCount = 0,
  });

  final String id;
  final String material;
  final String slug;
  final int filamentCount;

  factory OfdbMaterial.fromJson(Map<String, dynamic> json) => OfdbMaterial(
    id: toStringOrNull(json['id']) ?? '',
    material: toStringOrNull(json['material']) ?? '',
    slug: toStringOrNull(json['slug']) ?? '',
    filamentCount: toInt(json['filament_count']),
  );

  @override
  List<Object?> get props => [id, material, slug, filamentCount];
}

class OfdbBrandDetail with ValueEquality {
  const OfdbBrandDetail({
    this.id,
    this.name,
    required this.slug,
    this.origin,
    this.website,
    this.materials = const [],
  });

  final String? id;
  final String? name;
  final String slug;
  final String? origin;
  final String? website;
  final List<OfdbMaterial> materials;

  factory OfdbBrandDetail.fromJson(Map<String, dynamic> json) =>
      OfdbBrandDetail(
        id: toStringOrNull(json['id']),
        name: toStringOrNull(json['name']),
        slug: toStringOrNull(json['slug']) ?? '',
        origin: toStringOrNull(json['origin']),
        website: toStringOrNull(json['website']),
        materials: parseJsonList(json['materials'], OfdbMaterial.fromJson),
      );

  @override
  List<Object?> get props => [id, name, slug, origin, website, materials];
}

class OfdbFilamentSummary with ValueEquality {
  const OfdbFilamentSummary({
    required this.id,
    required this.name,
    required this.slug,
    this.variantCount = 0,
  });

  final String id;
  final String name;
  final String slug;
  final int variantCount;

  factory OfdbFilamentSummary.fromJson(Map<String, dynamic> json) =>
      OfdbFilamentSummary(
        id: toStringOrNull(json['id']) ?? '',
        name: toStringOrNull(json['name']) ?? '',
        slug: toStringOrNull(json['slug']) ?? '',
        variantCount: toInt(json['variant_count']),
      );

  @override
  List<Object?> get props => [id, name, slug, variantCount];
}

class OfdbVariantSummary with ValueEquality {
  const OfdbVariantSummary({
    required this.id,
    required this.name,
    required this.slug,
    this.colorHex,
    this.sizeCount = 0,
  });

  final String id;
  final String name;
  final String slug;
  final String? colorHex;
  final int sizeCount;

  /// 8-char RGBA hex suitable for `SpoolSwatch`, or `null` if unparseable.
  String? get rgba {
    final raw = colorHex?.trim();
    if (raw == null || raw.isEmpty) return null;
    final clean = raw.startsWith('#') ? raw.substring(1) : raw;
    if (clean.length == 6) return '${clean.toUpperCase()}FF';
    if (clean.length == 8) return clean.toUpperCase();
    return null;
  }

  factory OfdbVariantSummary.fromJson(Map<String, dynamic> json) =>
      OfdbVariantSummary(
        id: toStringOrNull(json['id']) ?? '',
        name: toStringOrNull(json['name']) ?? '',
        slug: toStringOrNull(json['slug']) ?? '',
        colorHex: toStringOrNull(json['color_hex']),
        sizeCount: toInt(json['size_count']),
      );

  @override
  List<Object?> get props => [id, name, slug, colorHex, sizeCount];
}

/// Fields returned in `spool_prefill` by both filament and variant endpoints.
class OfdbSpoolPrefill with ValueEquality {
  const OfdbSpoolPrefill({
    this.brand,
    this.material,
    this.subtype,
    this.colorName,
    this.rgba,
    this.labelWeight,
    this.nozzleTempMin,
    this.nozzleTempMax,
    this.slicerFilament,
    this.slicerFilamentName,
    this.dataOrigin = ofdbDataOrigin,
  });

  final String? brand;
  final String? material;
  final String? subtype;
  final String? colorName;
  final String? rgba;
  final int? labelWeight;
  final int? nozzleTempMin;
  final int? nozzleTempMax;
  final String? slicerFilament;
  final String? slicerFilamentName;
  final String dataOrigin;

  OfdbSpoolPrefill withBrand(String? fallbackBrand) => OfdbSpoolPrefill(
    brand: brand ?? fallbackBrand,
    material: material,
    subtype: subtype,
    colorName: colorName,
    rgba: rgba,
    labelWeight: labelWeight,
    nozzleTempMin: nozzleTempMin,
    nozzleTempMax: nozzleTempMax,
    slicerFilament: slicerFilament,
    slicerFilamentName: slicerFilamentName,
    dataOrigin: dataOrigin,
  );

  factory OfdbSpoolPrefill.fromJson(Map<String, dynamic> json) =>
      OfdbSpoolPrefill(
        brand: toStringOrNull(json['brand']),
        material: toStringOrNull(json['material']),
        subtype: toStringOrNull(json['subtype']),
        colorName: toStringOrNull(json['color_name']),
        rgba: toStringOrNull(json['rgba']),
        labelWeight: toIntOrNull(json['label_weight']),
        nozzleTempMin: toIntOrNull(json['nozzle_temp_min']),
        nozzleTempMax: toIntOrNull(json['nozzle_temp_max']),
        slicerFilament: toStringOrNull(json['slicer_filament']),
        slicerFilamentName: toStringOrNull(json['slicer_filament_name']),
        dataOrigin: toStringOrNull(json['data_origin']) ?? ofdbDataOrigin,
      );

  @override
  List<Object?> get props => [
    brand,
    material,
    subtype,
    colorName,
    rgba,
    labelWeight,
    nozzleTempMin,
    nozzleTempMax,
    slicerFilament,
    slicerFilamentName,
    dataOrigin,
  ];
}

class OfdbFilamentDetail with ValueEquality {
  const OfdbFilamentDetail({
    required this.brandSlug,
    required this.material,
    required this.name,
    required this.slug,
    this.minPrintTemp,
    this.maxPrintTemp,
    this.variants = const [],
    this.spoolPrefill,
  });

  final String brandSlug;
  final String material;
  final String name;
  final String slug;
  final int? minPrintTemp;
  final int? maxPrintTemp;
  final List<OfdbVariantSummary> variants;
  final OfdbSpoolPrefill? spoolPrefill;

  factory OfdbFilamentDetail.fromJson(Map<String, dynamic> json) {
    final prefill = json['spool_prefill'];
    return OfdbFilamentDetail(
      brandSlug: toStringOrNull(json['brand_slug']) ?? '',
      material: toStringOrNull(json['material']) ?? '',
      name: toStringOrNull(json['name']) ?? '',
      slug: toStringOrNull(json['slug']) ?? '',
      minPrintTemp: toIntOrNull(json['min_print_temperature']),
      maxPrintTemp: toIntOrNull(json['max_print_temperature']),
      variants: parseJsonList(json['variants'], OfdbVariantSummary.fromJson),
      spoolPrefill: prefill is Map<String, dynamic>
          ? OfdbSpoolPrefill.fromJson(prefill)
          : null,
    );
  }

  @override
  List<Object?> get props => [
    brandSlug,
    material,
    name,
    slug,
    minPrintTemp,
    maxPrintTemp,
    variants,
    spoolPrefill,
  ];
}

class OfdbVariantDetail with ValueEquality {
  const OfdbVariantDetail({required this.spoolPrefill});

  final OfdbSpoolPrefill spoolPrefill;

  factory OfdbVariantDetail.fromJson(Map<String, dynamic> json) {
    final prefill = json['spool_prefill'];
    return OfdbVariantDetail(
      spoolPrefill: prefill is Map<String, dynamic>
          ? OfdbSpoolPrefill.fromJson(prefill)
          : const OfdbSpoolPrefill(),
    );
  }

  @override
  List<Object?> get props => [spoolPrefill];
}
