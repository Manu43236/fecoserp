import 'dart:convert';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/data/services/db_service.dart';

/// Regression: a dual-role user sees Visits + Routes online; the app is killed,
/// airplane mode is enabled, and it is reopened offline the SAME day. Routes
/// rendered from their own cache, but Home visits read zero.
///
/// Root cause: HomeController wrote the three service-tech caches
/// (st-dashboard, st-upcoming, st-today-visits) as an all-or-nothing batch and
/// gated the offline read of the visit list behind the st-dashboard cache. The
/// driver-routes path, by contrast, fetches/caches/reads its own key
/// independently — which is why routes survived while visits vanished. The fix
/// makes the visit schedule independent too: cached on its own key and read on
/// its own key, regardless of the dashboard cache.
///
/// These cache keys are NOT tenant-scoped (static strings shared across
/// tenants), so one case covers every tenant — which is why the bug reproduced
/// for all of them on the same day.
void main() {
  late DbService db;

  setUp(() {
    db = DbService();
    db.db = AppDatabase.forTesting(NativeDatabase.memory());
  });

  tearDown(() => db.db.close());

  // Mirrors HomeController's offline reads after the fix: the visit schedule is
  // decoded from its own cache key, independent of the dashboard cache.
  Future<List<dynamic>> offlineTodayVisits(DbService d) async {
    final cached = await d.getCachedResponse('st-today-visits');
    return cached == null ? const [] : jsonDecode(cached) as List;
  }

  Future<List<dynamic>> offlineRoutes(DbService d) async {
    final cached = await d.getCachedResponse('driver-home-routes');
    return cached == null ? const [] : jsonDecode(cached) as List;
  }

  // Mirrors HomeController._cachedOverdueVisits + _overdueFromRaw: read the
  // overdue cache, re-apply queued offline state, keep only still-open visits.
  Future<List<dynamic>> offlineOverdueVisits(DbService d) async {
    final cached = await d.getCachedResponse('st-overdue-visits');
    if (cached == null) return const [];
    final raw = (jsonDecode(cached) as List).cast<Map<String, dynamic>>();
    final merged = await d.mergeQueuedState(raw);
    return merged
        .where((v) =>
            v['status'] == 'SCHEDULED' || v['status'] == 'IN_PROGRESS')
        .toList();
  }

  test('Home visits + routes both survive kill, airplane mode and reopen',
      () async {
    // Online: each stream cached independently under its own key.
    await db.cacheResponse('st-dashboard', jsonEncode({'visitsTotal': 2}));
    await db.cacheResponse(
        'st-today-visits',
        jsonEncode([
          {'id': 'v1', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
          {'id': 'v2', 'status': 'IN_PROGRESS', 'stops': <dynamic>[]},
        ]));
    await db.cacheResponse(
        'driver-home-routes',
        jsonEncode([
          {'id': 'r1', 'status': 'PLANNED'},
        ]));

    // Reopened offline (fresh process): read straight from cache.
    expect((await offlineTodayVisits(db)).length, 2,
        reason: 'Home visits must come back from cache, not read zero');
    expect((await offlineRoutes(db)).length, 1,
        reason: 'routes must still load offline');
  });

  test('visit schedule still loads when the dashboard cache is missing',
      () async {
    // The dashboard endpoint failed online while /my-visits succeeded; with
    // independent caching the schedule is persisted on its own key. The old
    // code gated the visit list behind st-dashboard and read zero here.
    await db.cacheResponse(
        'st-today-visits',
        jsonEncode([
          {'id': 'v1', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
        ]));
    await db.cacheResponse(
        'driver-home-routes',
        jsonEncode([
          {'id': 'r1', 'status': 'PLANNED'},
        ]));

    expect(await db.getCachedResponse('st-dashboard'), isNull);
    expect((await offlineTodayVisits(db)).length, 1,
        reason: 'visits must not be gated behind the dashboard cache');
    expect((await offlineRoutes(db)).length, 1);
  });

  test('overdue visits survive kill, airplane mode and reopen', () async {
    // The Home "Visits" count is overdue + today; overdue came from an
    // online-only /my-visits/history call with no cache, so it read zero
    // offline while overdue routes (cached with /routes) held. Now cached too.
    await db.cacheResponse(
        'st-overdue-visits',
        jsonEncode([
          {'id': 'ov1', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
          {'id': 'ov2', 'status': 'IN_PROGRESS', 'stops': <dynamic>[]},
        ]));

    expect((await offlineOverdueVisits(db)).length, 2,
        reason: 'overdue visits must come back from cache, not read zero');
  });

  test('an overdue visit completed offline drops off the list', () async {
    await db.cacheResponse(
        'st-overdue-visits',
        jsonEncode([
          {'id': 'ov1', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
          {'id': 'ov2', 'status': 'SCHEDULED', 'stops': <dynamic>[]},
        ]));
    // Tech finished ov1 while offline — queued completion re-applied on read.
    await db.db.into(db.db.syncQueue).insert(SyncQueueCompanion.insert(
          entityType: 'complete-visit',
          entityId: 'ov1',
          operation: 'UPDATE',
          payload: '{}',
        ));

    final open = await offlineOverdueVisits(db);
    expect(open.map((v) => v['id']), ['ov2'],
        reason: 'offline-completed overdue visit must drop off');
  });

  test('nothing cached yields empty lists, not a crash', () async {
    expect(await offlineTodayVisits(db), isEmpty);
    expect(await offlineRoutes(db), isEmpty);
    expect(await offlineOverdueVisits(db), isEmpty);
  });
}
