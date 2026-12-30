import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:get/get.dart';

class StorageService extends GetxService {
  static const tokenKey = 'fecos_auth_token';
  static const userKey  = 'fecos_user_json';

  final _storage = const FlutterSecureStorage(
    aOptions: AndroidOptions(encryptedSharedPreferences: true),
  );

  Future<String?> getToken() => _storage.read(key: tokenKey);
  Future<void> setToken(String token) => _storage.write(key: tokenKey, value: token);

  Future<String?> getUser() => _storage.read(key: userKey);
  Future<void> setUser(String json) => _storage.write(key: userKey, value: json);

  // Branding is cached per tenant so a restored session can theme offline, and
  // one tenant's brand can never be read for another. clearAll() on logout wipes it.
  static String _brandingKey(String tenantId) => 'fecos_branding_$tenantId';

  Future<String?> getBranding(String tenantId) =>
      _storage.read(key: _brandingKey(tenantId));

  Future<void> setBranding(String tenantId, String json) =>
      _storage.write(key: _brandingKey(tenantId), value: json);

  Future<void> clearAll() => _storage.deleteAll();
}
