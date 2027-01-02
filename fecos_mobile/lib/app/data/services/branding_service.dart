import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/data/models/branding_model.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/services/storage_service.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Owns the live tenant branding. Pre-login and on logout it is ALWAYS the FECOS
/// dark-blue brand; tenant branding is applied only for a confirmed logged-in
/// session (and may come from the per-tenant cache for offline restores).
class BrandingController extends GetxService {
  BrandingController({DioService? dioService, StorageService? storage})
      : _dio = (dioService ?? Get.find<DioService>()).dio,
        _storage = storage ?? Get.find<StorageService>();

  final Dio _dio;
  final StorageService _storage;

  /// Reactive display name + logo for the app header. Defaults to FECOS.
  final displayName = BrandingModel.fecos.displayName.obs;
  final logoUrl = Rxn<String>();

  /// Read-only trial/subscription state for the logged-in tenant. Populated ONLY
  /// from a successful /tenant/config fetch — never from cache — so an offline
  /// field user is never blocked by a stale status, and the value only refreshes
  /// "after a successful sync". Tenant users can never change these.
  final subscriptionStatus = Rxn<String>(); // TRIAL | ACTIVE | EXPIRED | DISABLED
  final trialDaysRemaining = Rxn<int>();

  void _apply(BrandingModel b) {
    AppColors.applyBrand(b.toBrandColors());
    displayName.value = b.displayName;
    logoUrl.value = b.logoUrl;
    Get.changeTheme(AppTheme.light);
  }

  /// Revert to FECOS immediately (logout / pre-login).
  void resetToFecos() {
    _apply(BrandingModel.fecos);
    subscriptionStatus.value = null;
    trialDaysRemaining.value = null;
  }

  /// For a confirmed logged-in session: apply the cached brand first (instant,
  /// offline-safe) then refresh from the server. Never called pre-login.
  Future<void> applyForSession(String? tenantId) async {
    if (tenantId == null) {
      resetToFecos();
      return;
    }
    final cached = await _loadCached(tenantId);
    if (cached != null) _apply(cached);
    await _refresh(tenantId);
  }

  /// Fetch from the server and apply + cache. Used right after login.
  Future<void> refreshFromServer(String? tenantId) => _refresh(tenantId);

  Future<BrandingModel?> _loadCached(String tenantId) async {
    final raw = await _storage.getBranding(tenantId);
    if (raw == null) return null;
    try {
      return BrandingModel.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } on FormatException {
      return null; // corrupt cache — ignore, server refresh will fix it
    }
  }

  Future<void> _refresh(String? tenantId) async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/tenant/config');
      final data = res.data?['data'] as Map<String, dynamic>?;
      if (data == null) return;
      final brand = BrandingModel.fromJson(data);
      _apply(brand);
      // Time-sensitive, so read straight from the live response (not cached).
      subscriptionStatus.value = data['subscriptionStatus'] as String?;
      trialDaysRemaining.value = (data['trialDaysRemaining'] as num?)?.toInt();
      if (tenantId != null) {
        await _storage.setBranding(tenantId, jsonEncode(brand.toCacheJson()));
      }
    } on DioException {
      // Offline or server error — keep whatever is applied (cache or FECOS).
    }
  }
}
