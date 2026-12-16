import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/models/gyroidvault.dart';
import '../../providers.dart';

/// `null` when this server does not expose GyroidVault routes (e.g. Bambuddy)
/// or this session cannot browse them (`library:read`).
final gyroidvaultStatusProvider =
    FutureProvider.autoDispose<GyroidVaultStatus?>((ref) async {
      final supported = ref.watch(gyroidvaultSupportedProvider);
      if (supported.value == false) return null;
      return ref.watch(gyroidvaultRepositoryProvider).status();
    });

/// Mirrors the web's Model Sources tab visibility: shown whenever the server
/// supports GyroidVault and the status route answered, and either GyroidVault
/// is enabled or the current session can configure it.
final gyroidvaultTabShownProvider = Provider.autoDispose<bool>((ref) {
  final status = ref.watch(gyroidvaultStatusProvider).value;
  if (status == null) return false;
  return status.enabled || ref.watch(canConfigureGyroidVaultProvider);
});

final gyroidvaultSettingsProvider =
    FutureProvider.autoDispose<GyroidVaultSettings>(
      (ref) => ref.watch(gyroidvaultRepositoryProvider).settings(),
    );

final gyroidvaultModelsProvider = FutureProvider.autoDispose
    .family<GyroidVaultModelPage, GyroidVaultModelQuery>(
      (ref, query) => ref.watch(gyroidvaultRepositoryProvider).models(query),
    );

final gyroidvaultModelProvider = FutureProvider.autoDispose
    .family<GyroidVaultModelDetail, int>(
      (ref, id) => ref.watch(gyroidvaultRepositoryProvider).model(id),
    );

final gyroidvaultCategoriesProvider =
    FutureProvider.autoDispose<List<GyroidVaultCategory>>(
      (ref) => ref.watch(gyroidvaultRepositoryProvider).categories(),
    );

final gyroidvaultTagsProvider =
    FutureProvider.autoDispose<List<GyroidVaultTag>>(
      (ref) => ref.watch(gyroidvaultRepositoryProvider).tags(),
    );

final gyroidvaultRecentImportsProvider =
    FutureProvider.autoDispose<List<GyroidVaultRecentImport>>(
      (ref) => ref.watch(gyroidvaultRepositoryProvider).recentImports(),
    );
