import 'dart:convert';
import 'package:dio/dio.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/data/models/dashboard_data.dart';
import 'package:fecos_mobile/app/data/models/route_model.dart';
import 'package:fecos_mobile/app/data/models/user_model.dart';
import 'package:fecos_mobile/app/data/services/connectivity_service.dart';
import 'package:fecos_mobile/app/data/services/db_service.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/services/sync_service.dart';
import 'package:fecos_mobile/app/modules/auth/controllers/auth_controller.dart';
import 'package:fecos_mobile/app/modules/main/controllers/main_controller.dart';
import 'package:fecos_mobile/app/modules/service_visit/controllers/service_visit_controller.dart';

class HomeController extends GetxController {
  final connectivity  = Get.find<ConnectivityService>();
  final auth          = Get.find<AuthController>();
  final syncService   = Get.find<SyncService>();
  final _dio          = Get.find<DioService>().dio;
  final _dbService    = Get.find<DbService>();

  // Service tech state
  final dashboard = Rxn<DashboardData>();
  final todayVisits = <MyVisit>[].obs;
  final upcoming = <MyVisit>[].obs;
  final todayVisitsVersion = 0.obs;

  // Truck driver state
  final todayRoutes = <RouteModel>[].obs;

  // Overdue (P0-1) — prior-day open work, surfaced on the dual-role Home so it
  // is never hidden behind a "Nothing scheduled today" message.
  final overdueVisits = <MyVisit>[].obs;   // past open service visits
  final overdueRoutes = <RouteModel>[].obs; // past PLANNED/DISPATCHED routes

  // Account rep state
  final arPendingCount = 0.obs;
  final arClientCount = 0.obs;
  final arCriticalCount = 0.obs;

  final isLoading = true.obs;
  final hasError = false.obs;

  bool get hasDriver => auth.user.value?.hasRole(UserRole.truckDriver) ?? false;
  bool get hasTech => auth.user.value?.hasRole(UserRole.serviceTech) ?? false;
  bool get isAccountRep =>
      auth.user.value?.hasRole(UserRole.accountRep) ?? false;
  bool get isDualRole => hasDriver && hasTech;

  /// "Pure" single-role helpers so the existing single-role Home branches
  /// still mean exactly what they used to.
  bool get isTruckDriver => hasDriver && !hasTech;

  bool _hadPending = false;

  @override
  void onInit() {
    super.onInit();
    load();
    ever(connectivity.isOnline, (online) { if (online) load(); });
    // Re-open the Home tab → silently refresh so route state stays current
    // after starting/delivering on another screen (works online and from cache).
    if (Get.isRegistered<MainController>()) {
      ever<int>(Get.find<MainController>().tabIndex, (i) {
        if (i == 0) load(silent: true);
      });
    }
    // Only reload home after a sync actually drained the queue — not on every empty cycle
    ever(syncService.pendingCount, (count) {
      if (count > 0) {
        _hadPending = true;
      } else if (_hadPending) {
        _hadPending = false;
        load();
      }
    });
  }

  Future<void> load({bool silent = false}) async {
    if (!silent) isLoading.value = true;
    hasError.value = false;
    try {
      if (isAccountRep) {
        await _loadArData();
        return;
      }
      // A dual-role user loads both streams; isolate them so a failure in one
      // never blocks the other (each flow caches independently).
      await Future.wait([
        if (hasDriver) _runSafe(_loadDriverData),
        if (hasTech) _runSafe(_loadServiceTechData),
      ]);
      // Only surface the hard error state when nothing at all is available.
      if (isDualRole) {
        hasError.value = dashboard.value == null && todayRoutes.isEmpty;
      } else if (hasTech) {
        hasError.value = dashboard.value == null;
      }
      // Pure driver shows an empty state rather than a hard error.
    } on DioException {
      if (isAccountRep) hasError.value = true;
    } finally {
      if (!silent) isLoading.value = false;
    }
  }

  // ponytail: driver online fetch has no cache fallback, so a failed fetch in
  // dual mode leaves routes empty rather than stale — acceptable, tech still loads.
  Future<void> _runSafe(Future<void> Function() task) async {
    try {
      await task();
    } on DioException {
      // isolated — the other flow and the cached section still render
    }
  }

  String get _todayStr => _fmt(DateTime.now());

  String _fmt(DateTime d) =>
      '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  // Prior-day service visits still open. Cached on its own key — mirroring the
  // overdue-routes path, which survives offline because it rides the cached
  // /routes fetch. Without this the Home "Visits" count (overdue + today) dropped
  // to zero on a kill + airplane + reopen while routes held. Assigned-only by
  // definition (/my-visits/history is scoped to the logged-in tech), so this
  // never surfaces another tech's work offline. (P0-1)
  Future<void> _loadOverdueVisits() async {
    const cacheKey = 'st-overdue-visits';
    if (connectivity.isOnline.value) {
      try {
        final yesterday = DateTime.now().subtract(const Duration(days: 1));
        final res = await _dio.get<Map<String, dynamic>>(
          '/my-visits/history',
          queryParameters: {
            'from': '2000-01-01',
            'to': _fmt(yesterday),
            'size': 100,
          },
        );
        final content = ((res.data!['data'] as Map<String, dynamic>)['content']
                as List)
            .cast<Map<String, dynamic>>();
        // Cache the raw server list; queued completions are re-applied on read
        // so an overdue visit finished offline drops off the list.
        await _dbService.cacheResponse(cacheKey, jsonEncode(content));
        overdueVisits.value = await _overdueFromRaw(content);
        return;
      } on DioException {
        // fall through to the cached copy below
      }
    }
    overdueVisits.value = await _cachedOverdueVisits();
  }

  Future<List<MyVisit>> _cachedOverdueVisits() async {
    final cached = await _dbService.getCachedResponse('st-overdue-visits');
    if (cached == null) return [];
    return _overdueFromRaw(
        (jsonDecode(cached) as List).cast<Map<String, dynamic>>());
  }

  // Apply queued offline state, then keep only still-open overdue visits.
  Future<List<MyVisit>> _overdueFromRaw(List<Map<String, dynamic>> raw) async {
    final merged = await _dbService.mergeQueuedState(raw);
    return merged
        .map(MyVisit.fromJson)
        .where((v) => v.status == 'SCHEDULED' || v.status == 'IN_PROGRESS')
        .toList();
  }

  Future<void> _loadServiceTechData() async {
    await _loadOverdueVisits();

    // Each stream is fetched, cached and read on its OWN key — mirroring the
    // driver-routes path. The old code fetched all three in one batch and
    // cached/read them all-or-nothing, gating the visit list behind the
    // dashboard cache. So a single failing endpoint (or a dashboard cache miss)
    // discarded the schedule entirely, and Home visits read zero offline while
    // routes — always independent — survived. Independent caching fixes that.
    final dashData = await _fetchOrCache('st-dashboard', '/service-tech/dashboard');
    dashboard.value = dashData != null
        ? DashboardData.fromJson(dashData as Map<String, dynamic>)
        : null;

    final upcomingData = await _fetchOrCache('st-upcoming', '/my-upcoming-visits');
    upcoming.value = upcomingData != null
        ? (upcomingData as List)
            .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
            .toList()
        : [];

    // Today's schedule — the list the Home "Visits" count renders from.
    // Fetched/cached on its own so it survives kill + airplane + reopen even
    // when the dashboard/upcoming calls fail. Queued offline state is merged
    // before caching, so the cached copy is read back as-is.
    if (connectivity.isOnline.value) {
      try {
        final serverToday = ((await _dio.get<Map<String, dynamic>>(
          '/my-visits',
          queryParameters: {'date': _todayStr},
        )).data!['data'] as List).cast<Map<String, dynamic>>();
        final todayData = await _dbService.mergeQueuedState(serverToday);
        await _dbService.cacheResponse('st-today-visits', jsonEncode(todayData));
        todayVisits.value = todayData.map(MyVisit.fromJson).toList();
      } on DioException {
        todayVisits.value = await _cachedTodayVisits();
      }
    } else {
      todayVisits.value = await _cachedTodayVisits();
    }

    todayVisitsVersion.value++;
  }

  /// Fetch [path] online and cache its `data` under [key]; on a network failure
  /// (or when offline) fall back to the cached copy. Returns the decoded `data`
  /// (Map or List) or null when neither network nor cache has it.
  Future<Object?> _fetchOrCache(String key, String path) async {
    if (connectivity.isOnline.value) {
      try {
        final data = (await _dio.get<Map<String, dynamic>>(path)).data!['data'];
        await _dbService.cacheResponse(key, jsonEncode(data));
        return data;
      } on DioException {
        // fall through to the cached copy below
      }
    }
    final cached = await _dbService.getCachedResponse(key);
    return cached != null ? jsonDecode(cached) : null;
  }

  Future<List<MyVisit>> _cachedTodayVisits() async {
    final cached = await _dbService.getCachedResponse('st-today-visits');
    if (cached == null) return [];
    return (jsonDecode(cached) as List)
        .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
        .toList();
  }

  Future<void> _loadDriverData() async {
    final driverId = auth.user.value?.id;
    const cacheKey = 'driver-home-routes';

    if (connectivity.isOnline.value) {
      // Fetch the full set (not just today) so overdue routes can be surfaced
      // on Home; today's routes are split out in-memory. (P0-1)
      final res = await _dio.get<Map<String, dynamic>>(
        '/routes',
        queryParameters: {
          'size': 50,
          if (driverId != null) 'driverId': driverId,
        },
      );
      final content = res.data!['data']['content'] as List;
      await _dbService.cacheResponse(cacheKey, jsonEncode(content));
      _applyDriverRoutes(content);
      _prefetchRouteDetails(todayRoutes.toList());
    } else {
      final cached = await _dbService.getCachedResponse(cacheKey);
      if (cached != null) _applyDriverRoutes(jsonDecode(cached) as List);
      // No cache yet = empty lists, no error — driver can see they have no routes
    }
  }

  void _applyDriverRoutes(List content) {
    final all = content
        .map((e) => RouteModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final now = DateTime.now();
    final startOfToday = DateTime(now.year, now.month, now.day);
    bool isToday(String d) {
      final dt = DateTime.tryParse(d);
      return dt != null &&
          dt.year == now.year &&
          dt.month == now.month &&
          dt.day == now.day;
    }
    bool isPast(String d) {
      final dt = DateTime.tryParse(d);
      return dt != null && dt.isBefore(startOfToday);
    }
    todayRoutes.value = all.where((r) => isToday(r.routeDate)).toList();
    overdueRoutes.value = all
        .where((r) =>
            (r.status == 'PLANNED' || r.status == 'DISPATCHED') &&
            isPast(r.routeDate))
        .toList();
  }

  // Prefetch each route detail in background so they're available offline.
  Future<void> _prefetchRouteDetails(List<RouteModel> routes) async {
    for (final route in routes) {
      try {
        final existing = await _dbService.getCachedResponse('route-${route.id}');
        if (existing != null) continue;
        final res = await _dio.get<Map<String, dynamic>>('/routes/${route.id}');
        await _dbService.cacheResponse(
            'route-${route.id}', jsonEncode(res.data!['data']));
      } catch (_) {
        // non-critical — skip on failure
      }
    }
  }

  void patchVisitStatus(String visitId, String newStatus) {
    final idx = todayVisits.indexWhere((v) => v.id == visitId);
    if (idx == -1) return;
    final v = todayVisits[idx];
    todayVisits[idx] = MyVisit(
      id: v.id,
      name: v.name,
      visitDate: v.visitDate,
      status: newStatus,
      stops: v.stops,
    );
    todayVisitsVersion.value++;
    _patchTodayStatusCache(visitId, newStatus);
  }

  Future<void> _patchTodayStatusCache(
      String visitId, String newStatus) async {
    final cached = await _dbService.getCachedResponse('st-today-visits');
    if (cached == null) return;
    final raw = (jsonDecode(cached) as List).cast<Map<String, dynamic>>();
    final idx = raw.indexWhere((v) => v['id'] == visitId);
    if (idx == -1) return;
    raw[idx] = {...raw[idx], 'status': newStatus};
    await _dbService.cacheResponse('st-today-visits', jsonEncode(raw));
  }

  Future<void> markStopReported(String visitId, String stopId) async {
    final vIdx = todayVisits.indexWhere((v) => v.id == visitId);
    if (vIdx != -1) {
      final v = todayVisits[vIdx];
      final updatedStops = v.stops.map((s) {
        if (s.id != stopId) return s;
        return MyVisitStop(
          id: s.id,
          wellId: s.wellId,
          wellName: s.wellName,
          leaseName: s.leaseName,
          clientName: s.clientName,
          sequence: s.sequence,
          status: s.status,
          hasSoar: s.hasSoar,
          soarAcknowledged: s.soarAcknowledged,
          hasReport: true,
        );
      }).toList();
      todayVisits[vIdx] = MyVisit(
        id: v.id,
        name: v.name,
        visitDate: v.visitDate,
        status: v.status,
        stops: updatedStops,
      );
    }

    todayVisitsVersion.value++;

    final cachedToday = await _dbService.getCachedResponse('st-today-visits');
    if (cachedToday == null) return;
    final raw = (jsonDecode(cachedToday) as List).cast<Map<String, dynamic>>();
    final rawVIdx = raw.indexWhere((v) => v['id'] == visitId);
    if (rawVIdx == -1) return;
    final stops =
        (raw[rawVIdx]['stops'] as List).cast<Map<String, dynamic>>();
    final sIdx = stops.indexWhere((s) => s['id'] == stopId);
    if (sIdx == -1) return;
    stops[sIdx] = {...stops[sIdx], 'hasReport': true};
    raw[rawVIdx] = {...raw[rawVIdx], 'stops': stops};
    await _dbService.cacheResponse('st-today-visits', jsonEncode(raw));
  }

  Future<void> _loadArData() async {
    final userId = auth.user.value?.id;
    final results = await Future.wait([
      _dio.get<Map<String, dynamic>>(
        '/lab/pending-approvals',
        queryParameters: {'size': 200},
      ),
      _dio.get<Map<String, dynamic>>(
        '/clients',
        queryParameters: {
          if (userId != null) 'accountRepId': userId,
          'isActive': true,
          'size': 200,
        },
      ),
    ]);

    final samples = (results[0].data!['data']['content'] as List);
    arPendingCount.value = samples.length;
    arCriticalCount.value = samples.where((s) {
      final result = (s as Map<String, dynamic>)['result'] as Map<String, dynamic>?;
      return result?['hasCriticalValues'] as bool? ?? false;
    }).length;

    final clients = results[1].data!['data']['content'] as List;
    arClientCount.value = clients.length;
  }
}
