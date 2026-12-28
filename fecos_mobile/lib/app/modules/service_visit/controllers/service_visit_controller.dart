import 'dart:convert';

import 'package:get/get.dart';
import 'package:fecos_mobile/app/core/state/async_state.dart';
import 'package:fecos_mobile/app/data/services/connectivity_service.dart';
import 'package:fecos_mobile/app/data/services/db_service.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/services/storage_service.dart';
import 'package:fecos_mobile/app/data/services/sync_service.dart';
import 'package:fecos_mobile/app/modules/home/controllers/home_controller.dart';
import 'package:fecos_mobile/app/widgets/fecos_snackbar.dart';

class MyVisitStop {
  final String id;
  final String wellId;
  final String wellName;
  final String leaseName;
  final String clientName;
  final int sequence;
  final String status;
  final bool hasSoar;
  final bool soarAcknowledged;
  final bool hasReport;

  const MyVisitStop({
    required this.id,
    required this.wellId,
    required this.wellName,
    required this.leaseName,
    required this.clientName,
    required this.sequence,
    required this.status,
    required this.hasSoar,
    required this.soarAcknowledged,
    required this.hasReport,
  });

  factory MyVisitStop.fromJson(Map<String, dynamic> j) => MyVisitStop(
    id: j['id'],
    wellId: j['wellId'],
    wellName: j['wellName'],
    leaseName: j['leaseName'],
    clientName: j['clientName'] ?? '',
    sequence: j['sequence'],
    status: j['status'],
    hasSoar: j['hasSoar'] ?? false,
    soarAcknowledged: j['soarAcknowledged'] ?? false,
    hasReport: j['hasReport'] ?? false,
  );
}

class MyVisit {
  final String id;
  final String? refNumber;
  final String? name;
  final String visitDate;
  final String status;
  final List<MyVisitStop> stops;

  const MyVisit({
    required this.id,
    this.refNumber,
    this.name,
    required this.visitDate,
    required this.status,
    required this.stops,
  });

  factory MyVisit.fromJson(Map<String, dynamic> j) => MyVisit(
    id: j['id'],
    // API emits camelCase refNumber; accept snake_case defensively.
    refNumber: (j['refNumber'] ?? j['ref_number']) as String?,
    name: j['name'] as String?,
    visitDate: j['visitDate'],
    status: j['status'],
    stops: (j['stops'] as List)
        .map((s) => MyVisitStop.fromJson(s as Map<String, dynamic>))
        .toList(),
  );
}

class WellOption {
  final String id;
  final String wellName;
  final String leaseId;
  final String leaseName;
  final String clientName;

  const WellOption({
    required this.id,
    required this.wellName,
    required this.leaseId,
    required this.leaseName,
    required this.clientName,
  });

  factory WellOption.fromJson(Map<String, dynamic> j) => WellOption(
    id: j['id'],
    wellName: j['wellName'] ?? '',
    leaseId: j['leaseId'] ?? '',
    leaseName: j['leaseName'] ?? '',
    clientName: j['clientName'] ?? '',
  );
}

class ServiceVisitController extends GetxController {
  final _dio = Get.find<DioService>().dio;
  final _connectivity = Get.find<ConnectivityService>();
  final _dbService = Get.find<DbService>();

  AppDatabase get _db => _dbService.db;

  // ── Today tab ─────────────────────────────────────────────────────────
  final state = Rx<AsyncState<List<MyVisit>>>(const AsyncLoading());
  final selectedDate = Rx<DateTime>(DateTime.now());
  final queuedVisitIds = <String>{}.obs;

  // ── Overdue (P0-5) — visits before today still SCHEDULED/IN_PROGRESS.
  // Surfaced as a banner on Today so prior pending work is never hidden.
  final overdueVisits = <MyVisit>[].obs;

  static const _cachePrefix = 'my-visits-';
  String get _cacheKey => '$_cachePrefix${_fmt(selectedDate.value)}';

  /// Cache key to read/write offline: the exact date key when present,
  /// otherwise the most recent cached my-visits entry. Keeps the schedule
  /// visible after a kill-and-reopen offline on a new day, where the exact
  /// date key would miss. All offline read/write paths share this so the
  /// displayed state and the cache they patch stay on the same entry.
  Future<String> _effectiveCacheKey() async {
    if (await _dbService.getCachedResponse(_cacheKey) != null) return _cacheKey;
    return await _dbService.mostRecentCacheKey(_cachePrefix) ?? _cacheKey;
  }

  // ── Upcoming tab ──────────────────────────────────────────────────────
  final upcomingState = Rx<AsyncState<List<MyVisit>>>(const AsyncLoading());
  final upcomingHasNext = false.obs;
  bool _upcomingLoading = false;
  int _upcomingPage = 0;

  // ── History tab ───────────────────────────────────────────────────────
  final historyState = Rx<AsyncState<List<MyVisit>>>(const AsyncLoading());
  final historyHasNext = false.obs;
  bool _historyLoading = false;
  int _historyPage = 0;

  final historySearch = ''.obs;
  final historyDateChip = 'This Week'.obs;
  // P1 — History shows finished visits only (open ones live in Today/Upcoming/
  // Overdue), so default to COMPLETED instead of "all statuses".
  final historyStatus = Rx<String?>('COMPLETED');

  // ── Global filter (P0-6, batch 7) — when active, the Today/Upcoming/History
  // tabs are hidden and a single cross-status, date-ranged list is shown. Status
  // is multi-select: an empty set means "Any". The `OVERDUE` sentinel matches
  // prior-day open (SCHEDULED / IN_PROGRESS) visits. Status is applied
  // client-side (the backend filters a single status only); the date range is
  // applied server-side via from/to.
  static const overdueKey = 'OVERDUE';
  final filterStatuses = Rx<Set<String>>({}); // empty = any status
  final filterFrom = Rx<DateTime?>(null);
  final filterTo = Rx<DateTime?>(null);
  final filterState = Rx<AsyncState<List<MyVisit>>>(const AsyncLoading());
  final filterHasNext = false.obs;
  bool _filterLoading = false;
  int _filterPage = 0;

  bool get filterActive {
    // Read all three so an enclosing Obx tracks every observable (no `||`
    // short-circuit that would skip registering one of them).
    final s = filterStatuses.value;
    final f = filterFrom.value;
    final t = filterTo.value;
    return s.isNotEmpty || f != null || t != null;
  }

  /// How many filter chips are active — drives the Filter badge: one per
  /// selected status plus one for the date range. The History tab's free-text
  /// search is a separate per-tab control, intentionally excluded. (batch 7)
  int get filterCount {
    final s = filterStatuses.value;
    final f = filterFrom.value;
    final t = filterTo.value;
    return s.length + (f != null || t != null ? 1 : 0);
  }

  static bool isOverdueVisit(MyVisit v) {
    if (v.status != 'SCHEDULED' && v.status != 'IN_PROGRESS') return false;
    final d = DateTime.tryParse(v.visitDate);
    if (d == null) return false;
    final now = DateTime.now();
    return d.isBefore(DateTime(now.year, now.month, now.day));
  }

  bool _matchesStatusFilter(MyVisit v) {
    final s = filterStatuses.value;
    if (s.isEmpty) return true; // Any
    if (s.contains(v.status)) return true;
    if (s.contains(overdueKey) && isOverdueVisit(v)) return true;
    return false;
  }

  void applyFilter({
    required Set<String> statuses,
    DateTime? from,
    DateTime? to,
  }) {
    filterStatuses.value = {...statuses};
    filterFrom.value = from;
    filterTo.value = to;
    loadFiltered(reset: true);
  }

  void clearFilter() {
    filterStatuses.value = {};
    filterFrom.value = null;
    filterTo.value = null;
  }

  Future<void> loadFiltered({bool reset = false}) async {
    if (_filterLoading) return;
    if (reset) {
      _filterPage = 0;
      filterState.value = const AsyncLoading();
    }
    _filterLoading = true;
    final params = <String, dynamic>{
      'page': _filterPage,
      'size': 20,
      'from': _fmt(filterFrom.value ?? DateTime(2000, 1, 1)),
      'to': _fmt(filterTo.value ?? DateTime(2999, 12, 31)),
    };
    // Status is filtered client-side (multi-select + OVERDUE); the endpoint
    // only supports a single status, so we fetch the date range and narrow here.
    try {
      final res = await _dio.get<Map<String, dynamic>>(
        '/my-visits/history',
        queryParameters: params,
      );
      final d = res.data!['data'] as Map<String, dynamic>;
      final items = (d['content'] as List)
          .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
          .where(_matchesStatusFilter)
          .toList();
      filterHasNext.value = d['hasNext'] as bool;
      if (_filterPage == 0) {
        filterState.value = AsyncSuccess(items);
      } else {
        final prev = (filterState.value as AsyncSuccess<List<MyVisit>>).data;
        filterState.value = AsyncSuccess([...prev, ...items]);
      }
      _filterPage++;
    } on Exception {
      if (filterState.value is AsyncLoading) {
        filterState.value = const AsyncError('Failed to load filtered visits');
      }
    } finally {
      _filterLoading = false;
    }
  }

  @override
  void onInit() {
    super.onInit();
    loadVisits();
    loadOverdue();
    ever(_connectivity.isOnline, (online) {
      if (online) {
        loadVisits();
        loadOverdue();
      }
    });
  }

  // Fetch prior-day visits still open. Online-only; non-fatal on failure so
  // the banner simply doesn't appear rather than breaking the Today tab.
  Future<void> loadOverdue() async {
    if (!_connectivity.isOnline.value) return;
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
      final d = res.data!['data'] as Map<String, dynamic>;
      overdueVisits.value = (d['content'] as List)
          .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
          .where((v) => v.status == 'SCHEDULED' || v.status == 'IN_PROGRESS')
          .toList();
    } on Exception {
      // non-fatal — overdue banner just won't render
    }
  }

  Future<void> loadVisits({DateTime? date}) async {
    final token = await Get.find<StorageService>().getToken();
    if (token == null) return;
    if (date != null) selectedDate.value = date;
    state.value = const AsyncLoading();

    if (_connectivity.isOnline.value) {
      try {
        final res = await _dio.get(
          '/my-visits',
          queryParameters: {'date': _fmt(selectedDate.value)},
        );
        final serverRaw = (res.data['data'] as List)
            .cast<Map<String, dynamic>>();
        final raw = await _dbService.mergeQueuedState(serverRaw);
        await _dbService.cacheResponse(_cacheKey, jsonEncode(raw));
        queuedVisitIds.clear();
        state.value = AsyncSuccess(raw.map(MyVisit.fromJson).toList());
      } on Exception {
        await _loadFromCache();
      }
    } else {
      await _loadFromCache();
    }
  }

  Future<void> loadUpcoming({bool reset = false}) async {
    if (_upcomingLoading) return;
    if (reset) {
      _upcomingPage = 0;
      upcomingState.value = const AsyncLoading();
    }
    _upcomingLoading = true;
    try {
      final res = await _dio.get<Map<String, dynamic>>(
        '/my-visits/upcoming',
        queryParameters: {'page': _upcomingPage, 'size': 20},
      );
      final d = res.data!['data'] as Map<String, dynamic>;
      final items = (d['content'] as List)
          .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
          .toList();
      upcomingHasNext.value = d['hasNext'] as bool;
      if (_upcomingPage == 0) {
        upcomingState.value = AsyncSuccess(items);
      } else {
        final prev = (upcomingState.value as AsyncSuccess<List<MyVisit>>).data;
        upcomingState.value = AsyncSuccess([...prev, ...items]);
      }
      _upcomingPage++;
    } on Exception {
      if (upcomingState.value is AsyncLoading) {
        upcomingState.value = const AsyncError(
          'Failed to load upcoming visits',
        );
      }
    } finally {
      _upcomingLoading = false;
    }
  }

  Future<void> loadHistory({bool reset = false}) async {
    if (_historyLoading) return;
    if (reset) {
      _historyPage = 0;
      historyState.value = const AsyncLoading();
    }
    _historyLoading = true;

    final now = DateTime.now();
    final params = <String, dynamic>{
      'page': _historyPage,
      'size': 20,
      'to': _fmt(now),
    };
    if (historySearch.value.isNotEmpty) params['search'] = historySearch.value;
    if (historyStatus.value != null) params['status'] = historyStatus.value;
    switch (historyDateChip.value) {
      case 'This Week':
        params['from'] = _fmt(now.subtract(const Duration(days: 7)));
      case 'This Month':
        params['from'] = _fmt(now.subtract(const Duration(days: 30)));
      case '3 Months':
        params['from'] = _fmt(now.subtract(const Duration(days: 90)));
      case 'All':
        params['from'] = '2000-01-01';
    }

    try {
      final res = await _dio.get<Map<String, dynamic>>(
        '/my-visits/history',
        queryParameters: params,
      );
      final d = res.data!['data'] as Map<String, dynamic>;
      final items = (d['content'] as List)
          .map((v) => MyVisit.fromJson(v as Map<String, dynamic>))
          .toList();
      historyHasNext.value = d['hasNext'] as bool;
      if (_historyPage == 0) {
        historyState.value = AsyncSuccess(items);
      } else {
        final prev = (historyState.value as AsyncSuccess<List<MyVisit>>).data;
        historyState.value = AsyncSuccess([...prev, ...items]);
      }
      _historyPage++;
    } on Exception {
      if (historyState.value is AsyncLoading) {
        historyState.value = const AsyncError('Failed to load visit history');
      }
    } finally {
      _historyLoading = false;
    }
  }

  Future<void> _loadFromCache() async {
    final cached = await _dbService.getCachedResponse(await _effectiveCacheKey());
    if (cached != null) {
      final raw = (jsonDecode(cached) as List).cast<Map<String, dynamic>>();
      state.value = AsyncSuccess(raw.map(MyVisit.fromJson).toList());
    } else {
      state.value = const AsyncError(
        'No data available offline. Connect to load your schedule.',
      );
    }
  }

  Future<MyVisit?> startVisit(String visitId) async {
    if (!_connectivity.isOnline.value) {
      await _db
          .into(_db.syncQueue)
          .insert(
            SyncQueueCompanion.insert(
              entityType: 'start-visit',
              entityId: visitId,
              operation: 'UPDATE',
              payload: jsonEncode({'visitId': visitId}),
            ),
          );
      Get.find<SyncService>().pendingCount.value++;
      queuedVisitIds.add(visitId);
      FecosSnackbar.info('Saved Offline', 'Visit will sync when connected');
      return _patchVisitInCache(visitId, 'IN_PROGRESS');
    }

    try {
      await _dio.patch(
        '/service-visits/$visitId',
        data: {'status': 'IN_PROGRESS'},
      );
      await loadVisits();
      await loadOverdue();
      final s = state.value;
      if (s is AsyncSuccess<List<MyVisit>>) {
        return s.data.firstWhereOrNull((v) => v.id == visitId);
      }
      return null;
    } on Exception {
      FecosSnackbar.error('Error', 'Failed to start visit');
      return null;
    }
  }

  Future<MyVisit?> completeVisit(String visitId) async {
    if (!_connectivity.isOnline.value) {
      await _db
          .into(_db.syncQueue)
          .insert(
            SyncQueueCompanion.insert(
              entityType: 'complete-visit',
              entityId: visitId,
              operation: 'UPDATE',
              payload: jsonEncode({'visitId': visitId}),
            ),
          );
      Get.find<SyncService>().pendingCount.value++;
      FecosSnackbar.info(
        'Saved Offline',
        'Completion will sync when connected',
      );
      return _patchVisitInCache(visitId, 'COMPLETED');
    }

    try {
      await _dio.patch(
        '/service-visits/$visitId',
        data: {'status': 'COMPLETED'},
      );
      await loadVisits();
      await loadOverdue();
      final s = state.value;
      if (s is AsyncSuccess<List<MyVisit>>) {
        return s.data.firstWhereOrNull((v) => v.id == visitId);
      }
      return null;
    } on Exception {
      FecosSnackbar.error('Error', 'Failed to complete visit');
      return null;
    }
  }

  // Updates the cached visit status and refreshes state — returns the updated visit
  Future<MyVisit?> _patchVisitInCache(String visitId, String newStatus) async {
    final key = await _effectiveCacheKey();
    final cached = await _dbService.getCachedResponse(key);
    if (cached == null) return null;
    final raw = (jsonDecode(cached) as List).cast<Map<String, dynamic>>();
    final idx = raw.indexWhere((v) => v['id'] == visitId);
    if (idx == -1) return null;
    raw[idx] = {...raw[idx], 'status': newStatus};
    await _dbService.cacheResponse(key, jsonEncode(raw));
    state.value = AsyncSuccess(raw.map(MyVisit.fromJson).toList());
    if (Get.isRegistered<HomeController>()) {
      Get.find<HomeController>().patchVisitStatus(visitId, newStatus);
    }
    return MyVisit.fromJson(raw[idx]);
  }

  // Called by WellStopController after an offline submit to keep the cache consistent
  Future<void> markStopReported(String visitId, String stopId) async {
    final key = await _effectiveCacheKey();
    final cached = await _dbService.getCachedResponse(key);
    if (cached == null) return;
    final raw = (jsonDecode(cached) as List).cast<Map<String, dynamic>>();
    final visitIdx = raw.indexWhere((v) => v['id'] == visitId);
    if (visitIdx == -1) return;
    final stops = (raw[visitIdx]['stops'] as List).cast<Map<String, dynamic>>();
    final stopIdx = stops.indexWhere((s) => s['id'] == stopId);
    if (stopIdx == -1) return;
    stops[stopIdx] = {...stops[stopIdx], 'hasReport': true};
    raw[visitIdx] = {...raw[visitIdx], 'stops': stops};
    await _dbService.cacheResponse(key, jsonEncode(raw));
    state.value = AsyncSuccess(raw.map(MyVisit.fromJson).toList());
    if (Get.isRegistered<HomeController>()) {
      await Get.find<HomeController>().markStopReported(visitId, stopId);
    }
  }

  bool get isOnline => _connectivity.isOnline.value;

  // Loads active wells for the self-scheduling picker. Online-only screen.
  Future<List<WellOption>> loadSchedulableWells() async {
    final res = await _dio.get('/wells', queryParameters: {'size': 500});
    final content = (res.data['data']['content'] as List)
        .cast<Map<String, dynamic>>();
    return content.map(WellOption.fromJson).toList();
  }

  // Creates a self-scheduled visit assigned to the current tech (backend forces
  // techId to self). Online-only — caller must check [isOnline] first.
  Future<bool> createSelfVisit({
    required String name,
    required DateTime date,
    String? notes,
    required List<String> wellIds,
  }) async {
    try {
      await _dio.post(
        '/service-visits',
        data: {
          'name': name,
          'visitDate': _fmt(date),
          if (notes != null && notes.trim().isNotEmpty) 'notes': notes.trim(),
          'wellIds': wellIds,
        },
      );
      await loadVisits();
      return true;
    } on Exception {
      FecosSnackbar.error('Error', 'Failed to create schedule');
      return false;
    }
  }

  String _fmt(DateTime d) =>
      '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  bool get isToday {
    final now = DateTime.now();
    final d = selectedDate.value;
    return d.year == now.year && d.month == now.month && d.day == now.day;
  }
}
