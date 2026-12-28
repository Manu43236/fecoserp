import 'dart:convert';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/data/services/db_service.dart';

/// Regression: a service tech caches their schedule online, then the app is
/// killed and reopened offline on a NEW day. The cache is keyed by date
/// (`my-visits-YYYY-MM-DD`), so the new day's key misses — the schedule used
/// to vanish behind "No data available offline". The fix falls back to the
/// most recent cached my-visits entry, which all offline paths share.
void main() {
  const prefix = 'my-visits-';
  // Mirrors ServiceVisitController._effectiveCacheKey — the contract under test.
  Future<String> effectiveKey(DbService db, String exactKey) async {
    if (await db.getCachedResponse(exactKey) != null) return exactKey;
    return await db.mostRecentCacheKey(prefix) ?? exactKey;
  }

  late DbService db;

  setUp(() {
    db = DbService();
    db.db = AppDatabase.forTesting(NativeDatabase.memory());
  });

  tearDown(() => db.db.close());

  test('cached schedule still loads after reopening offline on a new day',
      () async {
    // Day D: online, schedule cached under that day's key.
    const dayD = '${prefix}2026-12-27';
    final visits = [
      {'id': 'v1', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
    ];
    await db.cacheResponse(dayD, jsonEncode(visits));

    // Day D+1: reopened offline. selectedDate defaults to today, so the
    // controller asks for a key that was never cached.
    const dayDplus1 = '${prefix}2026-12-28';
    expect(await db.getCachedResponse(dayDplus1), isNull,
        reason: 'exact new-day key must miss — this is what broke');

    // The fix: resolve to the most recent cached entry and load it.
    final key = await effectiveKey(db, dayDplus1);
    expect(key, dayD);
    final cached = await db.getCachedResponse(key);
    expect(cached, isNotNull);
    expect(jsonDecode(cached!), visits);
  });

  test('mostRecentCacheKey returns the latest cached entry by write time',
      () async {
    await db.cacheResponse('${prefix}2026-12-20', '[]');
    await db.cacheResponse('${prefix}2026-12-27', '[{"id":"v1"}]');

    expect(await db.mostRecentCacheKey(prefix), '${prefix}2026-12-27');
  });

  test('exact key wins when present (no spurious fallback)', () async {
    await db.cacheResponse('${prefix}2026-12-27', '[{"id":"old"}]');
    await db.cacheResponse('${prefix}2026-12-28', '[{"id":"today"}]');

    final key = await effectiveKey(db, '${prefix}2026-12-28');
    expect(key, '${prefix}2026-12-28');
  });

  test('mostRecentCacheKey returns null when nothing is cached', () async {
    expect(await db.mostRecentCacheKey(prefix), isNull);
  });
}
