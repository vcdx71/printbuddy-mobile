import 'package:app_util/app_util.dart';

import 'demo_result.dart';

/// In-memory GyroidVault library for the Printbuddy demo server.
class DemoGyroidVault {
  DemoGyroidVault({required this.libraryFileFor});

  final Map<String, dynamic>? Function(String key) libraryFileFor;

  bool _enabled = true;
  String _url = 'http://192.168.1.50:3457';
  bool _hasApiKey = true;
  bool _reportPrints = false;

  static const _categories = <Map<String, dynamic>>[
    {'id': 1, 'name': 'Functional', 'color': '#00d8ec', 'model_count': 2},
    {'id': 2, 'name': 'Calibration', 'color': '#f59e0b', 'model_count': 1},
  ];

  static const _tags = <Map<String, dynamic>>[
    {'id': 1, 'name': 'gridfinity'},
    {'id': 2, 'name': 'calibration'},
    {'id': 3, 'name': 'tools'},
  ];

  static const _models = <Map<String, dynamic>>[
    {
      'id': 101,
      'name': 'Gridfinity Nozzle Organizer',
      'description': 'Modular 2x1 bin holding six hotend nozzles and hex keys.',
      'print_tips': 'Print at 0.2 mm layer height, 3 walls, no supports.',
      'category_id': 1,
      'category_name': 'Functional',
      'category_color': '#00d8ec',
      'thumbnail_path': '/uploads/demo-gv-nozzle.webp',
      'file_count': 3,
      'file_types': ['3mf', 'stl', 'document'],
      'print_count': 4,
      'tags': [
        {'id': 1, 'name': 'gridfinity'},
        {'id': 3, 'name': 'tools'},
      ],
      'updated_at': '2026-12-08T14:30:00Z',
      'source_url': 'https://github.com/TeeCodeDev/GyroidVault',
      'files': [
        {
          'id': 1001,
          'filename': 'nozzle_tray_2x1.3mf',
          'file_type': '3mf',
          'file_size': 642810,
          'importable': true,
        },
        {
          'id': 1002,
          'filename': 'nozzle_tray_2x1.stl',
          'file_type': 'stl',
          'file_size': 318400,
          'importable': true,
        },
        {
          'id': 1003,
          'filename': 'assembly_notes.pdf',
          'file_type': 'document',
          'file_size': 91200,
          'importable': false,
        },
      ],
    },
    {
      'id': 102,
      'name': 'Voron Calibration Cube',
      'description': '30 mm dimensional accuracy and input-shaper test cube.',
      'print_tips':
          'Use your standard ABS/PETG profile with 40% gyroid infill.',
      'category_id': 2,
      'category_name': 'Calibration',
      'category_color': '#f59e0b',
      'thumbnail_path': '/uploads/demo-gv-cube.webp',
      'file_count': 1,
      'file_types': ['stl'],
      'print_count': 9,
      'tags': [
        {'id': 2, 'name': 'calibration'},
      ],
      'updated_at': '2026-12-05T09:15:00Z',
      'source_url': null,
      'files': [
        {
          'id': 1004,
          'filename': 'voron_cube_v7.stl',
          'file_type': 'stl',
          'file_size': 124500,
          'importable': true,
        },
      ],
    },
    {
      'id': 103,
      'name': 'Spool Desiccant Core',
      'description':
          'Threaded silica gel canister that drops into a spool hub.',
      'print_tips': 'Print upright with 0.2 mm layers; PETG recommended.',
      'category_id': 1,
      'category_name': 'Functional',
      'category_color': '#00d8ec',
      'thumbnail_path': '/uploads/demo-gv-spool.webp',
      'file_count': 2,
      'file_types': ['3mf', 'step'],
      'print_count': 2,
      'tags': [
        {'id': 3, 'name': 'tools'},
      ],
      'updated_at': '2026-12-01T18:00:00Z',
      'source_url': null,
      'files': [
        {
          'id': 1005,
          'filename': 'desiccant_core.3mf',
          'file_type': '3mf',
          'file_size': 488200,
          'importable': true,
        },
        {
          'id': 1006,
          'filename': 'desiccant_core.step',
          'file_type': 'step',
          'file_size': 731000,
          'importable': true,
        },
      ],
    },
  ];

  /// Maps demo thumbnail paths onto bundled `assets/demo/thumbs/` keys.
  static String? pictureForAssetPath(String? path) => switch (path) {
    '/uploads/demo-gv-nozzle.webp' => 'thumbs/gridfinity-bin',
    '/uploads/demo-gv-cube.webp' => 'thumbs/box',
    '/uploads/demo-gv-spool.webp' => 'thumbs/crimper',
    _ => null,
  };

  String get baseUrl => _url;

  DemoResult route(
    String method,
    List<String> seg,
    Map<String, String> query,
    Map<String, dynamic> body,
  ) {
    if (seg.length == 2 && seg[1] == 'settings') {
      if (method == 'GET') return demoOk(_settingsJson());
      if (method == 'PUT') return _updateSettings(body);
    }
    if (seg.length == 2 && seg[1] == 'test' && method == 'POST') {
      return _testConnection(body);
    }
    if (seg.length == 2 && seg[1] == 'status' && method == 'GET') {
      final configured = _url.isNotEmpty && _hasApiKey;
      final connected = _enabled && configured;
      return demoOk({
        'enabled': _enabled,
        'configured': configured,
        'connected': connected,
        'version': connected ? '2.3.1' : null,
        'supported_version': true,
        'error': connected
            ? null
            : (_enabled ? 'GyroidVault URL or API key not set' : null),
      });
    }
    if (!_enabled || _url.isEmpty || !_hasApiKey) {
      return demoRefuse(409, 'GyroidVault integration is not configured');
    }
    if (seg.length == 2 && seg[1] == 'categories' && method == 'GET') {
      return demoOk(_categories);
    }
    if (seg.length == 2 && seg[1] == 'tags' && method == 'GET') {
      return demoOk(_tags);
    }
    if (seg.length == 2 && seg[1] == 'models' && method == 'GET') {
      return _listModels(query);
    }
    if (seg.length == 3 && seg[1] == 'models' && method == 'GET') {
      final id = int.tryParse(seg[2]);
      final model = _findModel(id);
      if (model == null) return demoRefuse(404, 'Model not found');
      return demoOk(_detailJson(model));
    }
    return demoNotFound();
  }

  Map<String, dynamic>? findFile(int modelId, int fileId) {
    final model = _findModel(modelId);
    if (model == null) return null;
    for (final raw in model['files'] as List) {
      final f = raw as Map<String, dynamic>;
      if (f['id'] == fileId) return f;
    }
    return null;
  }

  String sourceUrlFor(int modelId, int fileId) =>
      '${_url.replaceFirst(RegExp(r'/+$'), '')}/#/models/$modelId?file=$fileId';

  Map<String, dynamic>? _findModel(int? id) {
    if (id == null) return null;
    for (final m in _models) {
      if (m['id'] == id) return m;
    }
    return null;
  }

  Map<String, dynamic> _settingsJson() => {
    'enabled': _enabled,
    'url': _url,
    'has_api_key': _hasApiKey,
    'report_prints': _reportPrints,
  };

  DemoResult _updateSettings(Map<String, dynamic> body) {
    if (body['enabled'] is bool) _enabled = body['enabled'] as bool;
    if (body['report_prints'] is bool) {
      _reportPrints = body['report_prints'] as bool;
    }
    if (body.containsKey('url') && body['url'] is String) {
      _url = (body['url'] as String).trim().replaceFirst(RegExp(r'/+$'), '');
    }
    if (body.containsKey('api_key') && body['api_key'] is String) {
      _hasApiKey = (body['api_key'] as String).trim().isNotEmpty;
    }
    return demoOk(_settingsJson());
  }

  DemoResult _testConnection(Map<String, dynamic> body) {
    final url = (toStringOrNull(body['url']) ?? _url).trim();
    final hasKey =
        (toStringOrNull(body['api_key'])?.trim().isNotEmpty ?? false) ||
        _hasApiKey;
    final report = body['report_prints'] is bool
        ? body['report_prints'] as bool
        : _reportPrints;
    if (url.isEmpty || !url.startsWith('http')) {
      return demoOk({'ok': false, 'error': 'Invalid GyroidVault URL'});
    }
    if (!hasKey) {
      return demoOk({'ok': false, 'error': 'API key is required'});
    }
    return demoOk({
      'ok': true,
      'version': '2.3.1',
      'username': report ? 'printbuddy' : 'viewer',
      'role': report ? 'uploader' : 'viewer',
      'supported_version': true,
      'warning': null,
      'error': null,
    });
  }

  DemoResult _listModels(Map<String, String> query) {
    final search = (query['search'] ?? '').trim().toLowerCase();
    final cat = (query['category'] ?? '').trim();
    final tag = (query['tag'] ?? '').trim();
    final fmt = (query['format'] ?? '').trim().toLowerCase();
    final sort = (query['sort'] ?? 'updated').trim();
    final page = (int.tryParse(query['page'] ?? '1') ?? 1).clamp(1, 10000);
    final limit = (int.tryParse(query['limit'] ?? '24') ?? 24).clamp(1, 100);

    var filtered = _models.where((m) {
      if (search.isNotEmpty) {
        final name = (m['name'] as String).toLowerCase();
        final desc = (m['description'] as String).toLowerCase();
        final tagNames = [
          for (final t in m['tags'] as List)
            ((t as Map)['name'] as String).toLowerCase(),
        ];
        final hit =
            name.contains(search) ||
            desc.contains(search) ||
            tagNames.any((t) => t.contains(search));
        if (!hit) return false;
      }
      if (cat.isNotEmpty) {
        if (cat == 'uncategorized') {
          if (m['category_id'] != null) return false;
        } else if ('${m['category_id']}' != cat) {
          return false;
        }
      }
      if (tag.isNotEmpty) {
        final tags = m['tags'] as List;
        if (tag == 'untagged') {
          if (tags.isNotEmpty) return false;
        } else if (!tags.any((t) => '${(t as Map)['id']}' == tag)) {
          return false;
        }
      }
      if (fmt.isNotEmpty) {
        final types = (m['file_types'] as List).cast<String>();
        if (!types.contains(fmt)) return false;
      }
      return true;
    }).toList();

    filtered.sort(
      (a, b) => switch (sort) {
        'name' => (a['name'] as String).compareTo(b['name'] as String),
        'prints' => (b['print_count'] as int).compareTo(
          a['print_count'] as int,
        ),
        'files' => (b['file_count'] as int).compareTo(a['file_count'] as int),
        _ => (b['updated_at'] as String).compareTo(a['updated_at'] as String),
      },
    );

    final total = filtered.length;
    final totalPages = total == 0 ? 1 : (total + limit - 1) ~/ limit;
    final start = (page - 1) * limit;
    final slice = start >= total
        ? const <Map<String, dynamic>>[]
        : filtered.sublist(start, (start + limit).clamp(0, total));

    return demoOk({
      'models': [for (final m in slice) _summaryJson(m)],
      'total_items': total,
      'total_pages': totalPages,
      'page': page,
      'limit': limit,
    });
  }

  Map<String, dynamic> _summaryJson(Map<String, dynamic> m) => {
    'id': m['id'],
    'name': m['name'],
    'description': m['description'],
    'category_id': m['category_id'],
    'category_name': m['category_name'],
    'category_color': m['category_color'],
    'thumbnail_path': m['thumbnail_path'],
    'file_count': m['file_count'],
    'file_types': m['file_types'],
    'print_count': m['print_count'],
    'tags': m['tags'],
    'updated_at': m['updated_at'],
  };

  Map<String, dynamic> _detailJson(Map<String, dynamic> m) {
    final modelId = m['id'] as int;
    return {
      ..._summaryJson(m),
      'print_tips': m['print_tips'],
      'source_url': m['source_url'],
      'web_url': '${_url.replaceFirst(RegExp(r'/+$'), '')}/#/models/$modelId',
      'files': [
        for (final raw in m['files'] as List)
          () {
            final f = raw as Map<String, dynamic>;
            final key = '$modelId/${f['id']}';
            final imported = libraryFileFor(key);
            return {...f, 'imported_library_file_id': imported?['id']};
          }(),
      ],
    };
  }
}
