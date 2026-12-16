import 'package:app_util/app_util.dart';

import 'json_utils.dart';
import 'value_equality.dart';

/// GyroidVault integration settings (`GET` / `PUT /api/v1/gyroidvault/settings`).
class GyroidVaultSettings with ValueEquality {
  const GyroidVaultSettings({
    this.enabled = false,
    this.url = '',
    this.hasApiKey = false,
    this.reportPrints = false,
  });

  final bool enabled;
  final String url;
  final bool hasApiKey;
  final bool reportPrints;

  factory GyroidVaultSettings.fromJson(Map<String, dynamic> json) =>
      GyroidVaultSettings(
        enabled: json['enabled'] == true,
        url: toStringOrNull(json['url']) ?? '',
        hasApiKey: json['has_api_key'] == true,
        reportPrints: json['report_prints'] == true,
      );

  @override
  List<Object?> get props => [enabled, url, hasApiKey, reportPrints];
}

/// Answer of `POST /api/v1/gyroidvault/test`.
class GyroidVaultTestResult with ValueEquality {
  const GyroidVaultTestResult({
    required this.ok,
    this.version,
    this.username,
    this.role,
    this.supportedVersion = true,
    this.warning,
    this.error,
  });

  final bool ok;
  final String? version;
  final String? username;
  final String? role;
  final bool supportedVersion;
  final String? warning;
  final String? error;

  factory GyroidVaultTestResult.fromJson(Map<String, dynamic> json) =>
      GyroidVaultTestResult(
        ok: json['ok'] == true,
        version: toStringOrNull(json['version']),
        username: toStringOrNull(json['username']),
        role: toStringOrNull(json['role']),
        supportedVersion: json['supported_version'] != false,
        warning: toStringOrNull(json['warning']),
        error: toStringOrNull(json['error']),
      );

  @override
  List<Object?> get props => [
    ok,
    version,
    username,
    role,
    supportedVersion,
    warning,
    error,
  ];
}

/// Answer of `GET /api/v1/gyroidvault/status`.
class GyroidVaultStatus with ValueEquality {
  const GyroidVaultStatus({
    this.enabled = false,
    this.configured = false,
    this.connected = false,
    this.version,
    this.supportedVersion = true,
    this.error,
  });

  final bool enabled;
  final bool configured;
  final bool connected;
  final String? version;
  final bool supportedVersion;
  final String? error;

  factory GyroidVaultStatus.fromJson(Map<String, dynamic> json) =>
      GyroidVaultStatus(
        enabled: json['enabled'] == true,
        configured: json['configured'] == true,
        connected: json['connected'] == true,
        version: toStringOrNull(json['version']),
        supportedVersion: json['supported_version'] != false,
        error: toStringOrNull(json['error']),
      );

  @override
  List<Object?> get props => [
    enabled,
    configured,
    connected,
    version,
    supportedVersion,
    error,
  ];
}

class GyroidVaultTag with ValueEquality {
  const GyroidVaultTag({required this.id, required this.name});

  final int id;
  final String name;

  factory GyroidVaultTag.fromJson(Map<String, dynamic> json) => GyroidVaultTag(
    id: toInt(json['id']),
    name: toStringOrNull(json['name']) ?? '',
  );

  @override
  List<Object?> get props => [id, name];
}

class GyroidVaultCategory with ValueEquality {
  const GyroidVaultCategory({
    required this.id,
    required this.name,
    this.color,
    this.modelCount = 0,
  });

  final int id;
  final String name;
  final String? color;
  final int modelCount;

  factory GyroidVaultCategory.fromJson(Map<String, dynamic> json) =>
      GyroidVaultCategory(
        id: toInt(json['id']),
        name: toStringOrNull(json['name']) ?? '',
        color: toStringOrNull(json['color']),
        modelCount: toInt(json['model_count']),
      );

  @override
  List<Object?> get props => [id, name, color, modelCount];
}

class GyroidVaultModelSummary with ValueEquality {
  const GyroidVaultModelSummary({
    required this.id,
    required this.name,
    this.description = '',
    this.categoryId,
    this.categoryName,
    this.categoryColor,
    this.thumbnailPath,
    this.fileCount = 0,
    this.fileTypes = const [],
    this.printCount = 0,
    this.tags = const [],
    this.updatedAt,
  });

  final int id;
  final String name;
  final String description;
  final int? categoryId;
  final String? categoryName;
  final String? categoryColor;
  final String? thumbnailPath;
  final int fileCount;
  final List<String> fileTypes;
  final int printCount;
  final List<GyroidVaultTag> tags;
  final DateTime? updatedAt;

  /// Mirrors the web's card subtitle filter (`GyroidVaultPage.tsx`): omits
  /// non-3D helper file types (`document`, `image`).
  List<String> get visibleFileTypes => [
    for (final t in fileTypes)
      if (t != 'document' && t != 'image') t,
  ];

  factory GyroidVaultModelSummary.fromJson(Map<String, dynamic> json) =>
      GyroidVaultModelSummary(
        id: toInt(json['id']),
        name: toStringOrNull(json['name']) ?? '',
        description: toStringOrNull(json['description']) ?? '',
        categoryId: toIntOrNull(json['category_id']),
        categoryName: toStringOrNull(json['category_name']),
        categoryColor: toStringOrNull(json['category_color']),
        thumbnailPath: toStringOrNull(json['thumbnail_path']),
        fileCount: toInt(json['file_count']),
        fileTypes: toStringList(json['file_types']),
        printCount: toInt(json['print_count']),
        tags: parseJsonList(json['tags'], GyroidVaultTag.fromJson),
        updatedAt: dateTimeFromJson(json['updated_at']),
      );

  @override
  List<Object?> get props => [
    id,
    name,
    description,
    categoryId,
    categoryName,
    categoryColor,
    thumbnailPath,
    fileCount,
    fileTypes,
    printCount,
    tags,
    updatedAt,
  ];
}

class GyroidVaultModelPage with ValueEquality {
  const GyroidVaultModelPage({
    required this.models,
    required this.totalItems,
    required this.totalPages,
    required this.page,
    required this.limit,
  });

  final List<GyroidVaultModelSummary> models;
  final int totalItems;
  final int totalPages;
  final int page;
  final int limit;

  bool get hasPrevious => page > 1;
  bool get hasNext => page < totalPages;

  factory GyroidVaultModelPage.fromJson(Map<String, dynamic> json) =>
      GyroidVaultModelPage(
        models: parseJsonList(json['models'], GyroidVaultModelSummary.fromJson),
        totalItems: toInt(json['total_items']),
        totalPages: toIntOrNull(json['total_pages']) ?? 1,
        page: toIntOrNull(json['page']) ?? 1,
        limit: toIntOrNull(json['limit']) ?? 24,
      );

  @override
  List<Object?> get props => [models, totalItems, totalPages, page, limit];
}

class GyroidVaultFile with ValueEquality {
  const GyroidVaultFile({
    required this.id,
    required this.filename,
    this.fileType = '',
    this.fileSize = 0,
    this.importable = false,
    this.importedLibraryFileId,
  });

  final int id;
  final String filename;
  final String fileType;
  final int fileSize;
  final bool importable;
  final int? importedLibraryFileId;

  bool get isImported => importedLibraryFileId != null;

  factory GyroidVaultFile.fromJson(Map<String, dynamic> json) =>
      GyroidVaultFile(
        id: toInt(json['id']),
        filename: toStringOrNull(json['filename']) ?? '',
        fileType: toStringOrNull(json['file_type']) ?? '',
        fileSize: toInt(json['file_size']),
        importable: json['importable'] == true,
        importedLibraryFileId: toIntOrNull(json['imported_library_file_id']),
      );

  @override
  List<Object?> get props => [
    id,
    filename,
    fileType,
    fileSize,
    importable,
    importedLibraryFileId,
  ];
}

class GyroidVaultModelDetail with ValueEquality {
  const GyroidVaultModelDetail({
    required this.id,
    required this.name,
    this.description = '',
    this.printTips = '',
    this.categoryId,
    this.categoryName,
    this.categoryColor,
    this.thumbnailPath,
    this.fileCount = 0,
    this.fileTypes = const [],
    this.printCount = 0,
    this.tags = const [],
    this.updatedAt,
    this.sourceUrl,
    this.webUrl,
    this.files = const [],
  });

  final int id;
  final String name;
  final String description;
  final String printTips;
  final int? categoryId;
  final String? categoryName;
  final String? categoryColor;
  final String? thumbnailPath;
  final int fileCount;
  final List<String> fileTypes;
  final int printCount;
  final List<GyroidVaultTag> tags;
  final DateTime? updatedAt;
  final String? sourceUrl;
  final String? webUrl;
  final List<GyroidVaultFile> files;

  List<GyroidVaultFile> get importCandidates => [
    for (final f in files)
      if (f.importable && !f.isImported) f,
  ];

  factory GyroidVaultModelDetail.fromJson(Map<String, dynamic> json) =>
      GyroidVaultModelDetail(
        id: toInt(json['id']),
        name: toStringOrNull(json['name']) ?? '',
        description: toStringOrNull(json['description']) ?? '',
        printTips: toStringOrNull(json['print_tips']) ?? '',
        categoryId: toIntOrNull(json['category_id']),
        categoryName: toStringOrNull(json['category_name']),
        categoryColor: toStringOrNull(json['category_color']),
        thumbnailPath: toStringOrNull(json['thumbnail_path']),
        fileCount: toInt(json['file_count']),
        fileTypes: toStringList(json['file_types']),
        printCount: toInt(json['print_count']),
        tags: parseJsonList(json['tags'], GyroidVaultTag.fromJson),
        updatedAt: dateTimeFromJson(json['updated_at']),
        sourceUrl: toStringOrNull(json['source_url']),
        webUrl: toStringOrNull(json['web_url']),
        files: parseJsonList(json['files'], GyroidVaultFile.fromJson),
      );

  @override
  List<Object?> get props => [
    id,
    name,
    description,
    printTips,
    categoryId,
    categoryName,
    categoryColor,
    thumbnailPath,
    fileCount,
    fileTypes,
    printCount,
    tags,
    updatedAt,
    sourceUrl,
    webUrl,
    files,
  ];
}

class GyroidVaultImportedFile with ValueEquality {
  const GyroidVaultImportedFile({
    required this.gyroidvaultFileId,
    this.libraryFileId,
    required this.filename,
    this.wasExisting = false,
    this.error,
  });

  final int gyroidvaultFileId;
  final int? libraryFileId;
  final String filename;
  final bool wasExisting;
  final String? error;

  bool get ok => error == null && libraryFileId != null;

  factory GyroidVaultImportedFile.fromJson(Map<String, dynamic> json) =>
      GyroidVaultImportedFile(
        gyroidvaultFileId: toInt(json['gyroidvault_file_id']),
        libraryFileId: toIntOrNull(json['library_file_id']),
        filename: toStringOrNull(json['filename']) ?? '',
        wasExisting: json['was_existing'] == true,
        error: toStringOrNull(json['error']),
      );

  @override
  List<Object?> get props => [
    gyroidvaultFileId,
    libraryFileId,
    filename,
    wasExisting,
    error,
  ];
}

class GyroidVaultImportResponse with ValueEquality {
  const GyroidVaultImportResponse({
    required this.folderId,
    required this.files,
  });

  final int folderId;
  final List<GyroidVaultImportedFile> files;

  int get importedCount => files.where((f) => f.ok && !f.wasExisting).length;
  int get existingCount => files.where((f) => f.ok && f.wasExisting).length;
  int get failedCount => files.where((f) => f.error != null).length;

  factory GyroidVaultImportResponse.fromJson(Map<String, dynamic> json) =>
      GyroidVaultImportResponse(
        folderId: toInt(json['folder_id']),
        files: parseJsonList(json['files'], GyroidVaultImportedFile.fromJson),
      );

  @override
  List<Object?> get props => [folderId, files];
}

class GyroidVaultRecentImport with ValueEquality {
  const GyroidVaultRecentImport({
    required this.libraryFileId,
    required this.filename,
    this.folderId,
    this.thumbnailPath,
    this.sourceUrl,
    this.createdAt,
  });

  final int libraryFileId;
  final String filename;
  final int? folderId;
  final String? thumbnailPath;
  final String? sourceUrl;
  final DateTime? createdAt;

  bool get hasThumbnail => thumbnailPath != null && thumbnailPath!.isNotEmpty;

  factory GyroidVaultRecentImport.fromJson(Map<String, dynamic> json) =>
      GyroidVaultRecentImport(
        libraryFileId: toInt(json['library_file_id']),
        filename: toStringOrNull(json['filename']) ?? '',
        folderId: toIntOrNull(json['folder_id']),
        thumbnailPath: toStringOrNull(json['thumbnail_path']),
        sourceUrl: toStringOrNull(json['source_url']),
        createdAt: dateTimeFromJson(json['created_at']),
      );

  @override
  List<Object?> get props => [
    libraryFileId,
    filename,
    folderId,
    thumbnailPath,
    sourceUrl,
    createdAt,
  ];
}

/// Filter & pagination key for `gyroidvaultModelsProvider`.
class GyroidVaultModelQuery with ValueEquality {
  const GyroidVaultModelQuery({
    this.search = '',
    this.category = '',
    this.tag = '',
    this.format = '',
    this.sort = 'updated',
    this.order,
    this.page = 1,
    this.limit = 24,
  });

  final String search;
  final String category;
  final String tag;
  final String format;
  final String sort;
  final String? order;
  final int page;
  final int limit;

  Map<String, dynamic> toQueryParameters() => {
    if (search.trim().isNotEmpty) 'search': search.trim(),
    if (category.isNotEmpty) 'category': category,
    if (tag.isNotEmpty) 'tag': tag,
    if (format.isNotEmpty) 'format': format,
    'sort': sort,
    if (order != null && order!.isNotEmpty) 'order': order,
    'page': page,
    'limit': limit,
  };

  @override
  List<Object?> get props => [
    search,
    category,
    tag,
    format,
    sort,
    order,
    page,
    limit,
  ];
}
