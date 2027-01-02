import 'dart:async';
import 'dart:convert';
import 'package:dio/dio.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/services/storage_service.dart';
import 'package:fecos_mobile/app/data/services/branding_service.dart';
import 'package:fecos_mobile/app/data/models/user_model.dart';
import 'package:fecos_mobile/app/routes/app_pages.dart';
import 'package:fecos_mobile/app/widgets/fecos_snackbar.dart';

class AuthController extends GetxController {
  final _dio = Get.find<DioService>().dio;
  final _storage = Get.find<StorageService>();
  final _branding = Get.find<BrandingController>();

  final user = Rxn<UserModel>();
  final isLoading = false.obs;

  bool get isLoggedIn => user.value != null;

  final _sessionCompleter = Completer<void>();
  Future<void> get sessionRestored => _sessionCompleter.future;

  @override
  void onInit() {
    super.onInit();
    _restoreSession();
  }

  Future<void> _restoreSession() async {
    final token = await _storage.getToken();
    if (token == null) {
      _sessionCompleter.complete();
      return;
    }
    try {
      final res = await _dio.get<Map<String, dynamic>>('/auth/me');
      final data = res.data!['data'] as Map<String, dynamic>;
      final u = UserModel.fromJson(data);
      if (u.mobileRoles.isEmpty) {
        await _storage.clearAll();
      } else {
        await _storage.setUser(jsonEncode(data));
        user.value = u;
      }
    } on DioException catch (e) {
      final status = e.response?.statusCode;
      // 401 = token invalid; 403 = tenant trial/subscription expired or disabled.
      // Both are a *successful sync* that says "this session is no longer valid", so we
      // clear it and land the user on login (where the backend shows the clear reason).
      // Any other DioException means offline/unreachable — keep the cached session so a
      // field user mid-work is never interrupted by a stale status.
      if (status == 401 || status == 403) {
        await _storage.clearAll();
      } else {
        // Offline or server unreachable — restore from cached user profile
        final cached = await _storage.getUser();
        if (cached != null) {
          user.value = UserModel.fromJson(jsonDecode(cached) as Map<String, dynamic>);
        }
      }
    } finally {
      _sessionCompleter.complete();
    }
  }

  void _showError(String message) =>
      FecosSnackbar.error('Sign In Failed', message);

  Future<void> login(String mobileNumber, String pin) async {
    isLoading.value = true;
    try {
      final res = await _dio.post<Map<String, dynamic>>(
        '/auth/login',
        data: {'mobileNumber': mobileNumber, 'pin': pin},
      );
      final data = res.data!['data'] as Map<String, dynamic>;
      final token = data['token'] as String;
      final u = UserModel.fromJson(data);
      if (u.mobileRoles.isEmpty) {
        _showError('This account is not authorized for mobile access.');
        return;
      }
      await _storage.setToken(token);
      await _storage.setUser(jsonEncode(data));
      user.value = u;
      // Apply tenant branding now that the session is confirmed (cache-first, then server).
      await _branding.applyForSession(u.tenantId);
      Get.offAllNamed(Routes.main);
    } on DioException catch (e) {
      final msg = switch (e.response?.statusCode) {
        401 => 'Invalid mobile number or PIN.',
        // Trial expired / account disabled — show the server's clear message.
        403 => (e.response?.data is Map
                ? (e.response?.data as Map)['message'] as String?
                : null) ??
            'Access to this account is not available. Please contact your administrator.',
        _ => switch (e.type) {
            DioExceptionType.connectionTimeout ||
            DioExceptionType.receiveTimeout ||
            DioExceptionType.sendTimeout =>
              'Connection timed out. Check your network.',
            DioExceptionType.connectionError =>
              'Cannot reach the server. Check your connection.',
            _ => 'Something went wrong. Please try again.',
          },
      };
      _showError(msg);
    } finally {
      isLoading.value = false;
    }
  }

  Future<void> logout() async {
    // Revert to FECOS immediately, then wipe storage (clears the branding cache too).
    _branding.resetToFecos();
    await _storage.clearAll();
    Get.offAllNamed(Routes.login);
  }
}
