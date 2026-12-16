import 'package:app_util/app_util.dart';

import 'demo_result.dart';

/// In-memory Open Filament Database proxy for the Printbuddy demo server.
class DemoOfdb {
  static const _brands = <Map<String, dynamic>>[
    {
      'id': 'brand-elegoo',
      'name': 'ELEGOO',
      'slug': 'elegoo',
      'origin': 'CN',
      'material_count': 2,
      'materials': [
        {
          'id': 'mat-elegoo-pla',
          'material': 'PLA',
          'slug': 'PLA',
          'filament_count': 2,
          'filaments': [
            {
              'id': 'fil-elegoo-pla-matte',
              'name': 'PLA Matte',
              'slug': 'pla_matte',
              'subtype': 'Matte',
              'min_print_temperature': 190,
              'max_print_temperature': 230,
              'slicer_filament': 'OGFE04',
              'slicer_filament_name': 'Elegoo PLA Matte',
              'variants': [
                {
                  'id': 'var-black',
                  'name': 'Matte Black',
                  'slug': 'matte_black',
                  'color_hex': '#1E1E1E',
                  'size_count': 2,
                },
                {
                  'id': 'var-ice-blue',
                  'name': 'Ice Blue',
                  'slug': 'ice_blue',
                  'color_hex': '#67C6E3',
                  'size_count': 1,
                },
              ],
            },
            {
              'id': 'fil-elegoo-rapid-pla',
              'name': 'Rapid PLA+',
              'slug': 'rapid_pla_plus',
              'subtype': 'PLA+',
              'min_print_temperature': 200,
              'max_print_temperature': 230,
              'slicer_filament': 'GFL99',
              'slicer_filament_name': 'Generic PLA',
              'variants': [
                {
                  'id': 'var-white',
                  'name': 'White',
                  'slug': 'white',
                  'color_hex': '#F5F5F5',
                  'size_count': 1,
                },
              ],
            },
          ],
        },
        {
          'id': 'mat-elegoo-petg',
          'material': 'PETG',
          'slug': 'PETG',
          'filament_count': 1,
          'filaments': [
            {
              'id': 'fil-elegoo-rapid-petg',
              'name': 'Rapid PETG',
              'slug': 'rapid_petg',
              'subtype': 'Rapid',
              'min_print_temperature': 230,
              'max_print_temperature': 260,
              'slicer_filament': 'GFG99',
              'slicer_filament_name': 'Generic PETG',
              'variants': [
                {
                  'id': 'var-grey',
                  'name': 'Space Grey',
                  'slug': 'space_grey',
                  'color_hex': '#6E747B',
                  'size_count': 1,
                },
              ],
            },
          ],
        },
      ],
    },
    {
      'id': 'brand-polymaker',
      'name': 'Polymaker',
      'slug': 'polymaker',
      'origin': 'US',
      'material_count': 1,
      'materials': [
        {
          'id': 'mat-poly-pla',
          'material': 'PLA',
          'slug': 'PLA',
          'filament_count': 1,
          'filaments': [
            {
              'id': 'fil-polyterra',
              'name': 'PolyTerra PLA',
              'slug': 'polyterra_pla',
              'subtype': 'Matte',
              'min_print_temperature': 190,
              'max_print_temperature': 230,
              'slicer_filament': 'GFL00',
              'slicer_filament_name': 'PolyTerra PLA',
              'variants': [
                {
                  'id': 'var-charcoal',
                  'name': 'Charcoal Black',
                  'slug': 'charcoal_black',
                  'color_hex': '#232629',
                  'size_count': 2,
                },
                {
                  'id': 'var-arctic-teal',
                  'name': 'Arctic Teal',
                  'slug': 'arctic_teal',
                  'color_hex': '#00A9B5',
                  'size_count': 1,
                },
              ],
            },
          ],
        },
      ],
    },
  ];

  DemoResult route(String method, List<String> seg, Map<String, String> query) {
    if (method != 'GET') return demoNotFound();
    if (seg.length == 2 && seg[1] == 'brands') {
      return demoOk({
        'source': 'openfilamentdatabase',
        'count': _brands.length,
        'brands': [
          for (final b in _brands)
            {
              'id': b['id'],
              'name': b['name'],
              'slug': b['slug'],
              'origin': b['origin'],
              'material_count': b['material_count'],
            },
        ],
      });
    }
    if (seg.length == 2 && seg[1] == 'search') {
      final brandSlug = (query['brand'] ?? '').trim().toLowerCase();
      final mat = (query['material'] ?? '').trim().toUpperCase();
      final q = (query['q'] ?? '').trim().toLowerCase();
      final brand = _findBrand(brandSlug);
      final material = brand == null ? null : _findMaterial(brand, mat);
      if (material == null) return demoNotFound();
      final filaments =
          [
            for (final raw in material['filaments'] as List)
              raw as Map<String, dynamic>,
          ].where((f) {
            if (q.isEmpty) return true;
            return (f['name'] as String).toLowerCase().contains(q) ||
                (f['slug'] as String).toLowerCase().contains(q);
          });
      final items = [
        for (final f in filaments)
          {
            'id': f['id'],
            'name': f['name'],
            'slug': f['slug'],
            'variant_count': (f['variants'] as List).length,
          },
      ];
      return demoOk({
        'source': 'openfilamentdatabase',
        'brand_slug': brandSlug,
        'material': mat,
        'query': q,
        'count': items.length,
        'filaments': items,
      });
    }
    if (seg.length == 3 && seg[1] == 'brands') {
      final brand = _findBrand(seg[2]);
      if (brand == null) return demoNotFound();
      return demoOk({
        'source': 'openfilamentdatabase',
        'id': brand['id'],
        'name': brand['name'],
        'slug': brand['slug'],
        'origin': brand['origin'],
        'materials': [
          for (final raw in brand['materials'] as List)
            () {
              final m = raw as Map<String, dynamic>;
              return {
                'id': m['id'],
                'material': m['material'],
                'slug': m['slug'],
                'filament_count': m['filament_count'],
              };
            }(),
        ],
      });
    }
    if (seg.length == 6 &&
        seg[1] == 'brands' &&
        seg[3] == 'materials' &&
        seg[5] == 'filaments') {
      final brand = _findBrand(seg[2]);
      final mat = brand == null ? null : _findMaterial(brand, seg[4]);
      if (mat == null) return demoNotFound();
      return demoOk({
        'source': 'openfilamentdatabase',
        'brand_slug': brand!['slug'],
        'material': mat['material'],
        'filaments': [
          for (final raw in mat['filaments'] as List)
            () {
              final f = raw as Map<String, dynamic>;
              return {
                'id': f['id'],
                'name': f['name'],
                'slug': f['slug'],
                'variant_count': (f['variants'] as List).length,
              };
            }(),
        ],
      });
    }
    if (seg.length == 7 &&
        seg[1] == 'brands' &&
        seg[3] == 'materials' &&
        seg[5] == 'filaments') {
      final brand = _findBrand(seg[2]);
      final mat = brand == null ? null : _findMaterial(brand, seg[4]);
      final fil = mat == null ? null : _findFilament(mat, seg[6]);
      if (fil == null) return demoNotFound();
      return demoOk({
        'source': 'openfilamentdatabase',
        'brand_slug': brand!['slug'],
        'material': mat!['material'],
        'id': fil['id'],
        'name': fil['name'],
        'slug': fil['slug'],
        'min_print_temperature': fil['min_print_temperature'],
        'max_print_temperature': fil['max_print_temperature'],
        'variants': fil['variants'],
        'spool_prefill': {
          'material': mat['material'],
          'subtype': fil['subtype'],
          'nozzle_temp_min': fil['min_print_temperature'],
          'nozzle_temp_max': fil['max_print_temperature'],
          'slicer_filament': fil['slicer_filament'],
          'slicer_filament_name': fil['slicer_filament_name'],
          'data_origin': 'openfilamentdatabase',
        },
      });
    }
    if (seg.length == 9 &&
        seg[1] == 'brands' &&
        seg[3] == 'materials' &&
        seg[5] == 'filaments' &&
        seg[7] == 'variants') {
      final brand = _findBrand(seg[2]);
      final mat = brand == null ? null : _findMaterial(brand, seg[4]);
      final fil = mat == null ? null : _findFilament(mat, seg[6]);
      final variant = fil == null ? null : _findVariant(fil, seg[8]);
      if (variant == null) return demoNotFound();
      final hex = (variant['color_hex'] as String).replaceFirst('#', '');
      return demoOk({
        'source': 'openfilamentdatabase',
        'brand': {
          'id': brand!['id'],
          'slug': brand['slug'],
          'name': brand['name'],
        },
        'material': mat!['material'],
        'filament': {
          'id': fil!['id'],
          'name': fil['name'],
          'slug': fil['slug'],
        },
        'variant': variant,
        'sizes': const [
          {'id': 'size-1kg', 'filament_weight': 1000, 'diameter': 1.75},
        ],
        'selected_size': const {
          'id': 'size-1kg',
          'filament_weight': 1000,
          'diameter': 1.75,
        },
        'spool_prefill': {
          'brand': brand['name'],
          'material': mat['material'],
          'subtype': fil['subtype'],
          'color_name': variant['name'],
          'rgba': '${hex.toUpperCase()}FF',
          'label_weight': 1000,
          'nozzle_temp_min': fil['min_print_temperature'],
          'nozzle_temp_max': fil['max_print_temperature'],
          'slicer_filament': fil['slicer_filament'],
          'slicer_filament_name': fil['slicer_filament_name'],
          'data_origin': 'openfilamentdatabase',
        },
      });
    }
    return demoNotFound();
  }

  Map<String, dynamic>? _findBrand(String slug) {
    final s = slug.toLowerCase();
    for (final b in _brands) {
      if ((b['slug'] as String).toLowerCase() == s) return b;
    }
    return null;
  }

  Map<String, dynamic>? _findMaterial(Map<String, dynamic> brand, String mat) {
    final m = mat.toUpperCase();
    for (final raw in brand['materials'] as List) {
      final item = raw as Map<String, dynamic>;
      if ((item['material'] as String).toUpperCase() == m) return item;
    }
    return null;
  }

  Map<String, dynamic>? _findFilament(Map<String, dynamic> mat, String slug) {
    final s = slug.toLowerCase();
    for (final raw in mat['filaments'] as List) {
      final item = raw as Map<String, dynamic>;
      if ((item['slug'] as String).toLowerCase() == s) return item;
    }
    return null;
  }

  Map<String, dynamic>? _findVariant(Map<String, dynamic> fil, String slug) {
    final s = slug.toLowerCase();
    for (final raw in fil['variants'] as List) {
      final item = raw as Map<String, dynamic>;
      if ((item['slug'] as String).toLowerCase() == s) return item;
    }
    return null;
  }
}
