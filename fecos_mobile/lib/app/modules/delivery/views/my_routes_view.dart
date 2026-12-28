import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:dio/dio.dart';
import 'package:fecos_mobile/app/data/models/route_model.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/services/db_service.dart';
import 'package:fecos_mobile/app/data/services/connectivity_service.dart';
import 'package:fecos_mobile/app/data/services/sync_service.dart';
import 'package:fecos_mobile/app/modules/auth/controllers/auth_controller.dart';
import 'package:fecos_mobile/app/widgets/assignment_chip.dart';
import 'package:fecos_mobile/app/modules/main/controllers/main_controller.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/routes/app_pages.dart';
import 'package:fecos_mobile/app/widgets/fecos_shimmer.dart';
import 'package:fecos_mobile/app/widgets/filter_status_grid.dart';
import 'package:fecos_mobile/app/widgets/inline_filter_chip.dart';
import 'available_routes_view.dart';

class MyRoutesView extends StatefulWidget {
  const MyRoutesView({super.key});

  @override
  State<MyRoutesView> createState() => _MyRoutesViewState();
}

class _MyRoutesViewState extends State<MyRoutesView> {
  static const _cacheKey = 'driver-my-routes';
  final _dio = Get.find<DioService>().dio;
  final _db = Get.find<DbService>();
  List<RouteModel> _routes = [];
  bool _loading = true;
  bool _error = false;
  Worker? _tabWorker;

  // P0-6 — global filter (over the already-loaded routes). When active, the
  // grouped sections are hidden and a single filtered list is shown.
  String? _filterStatus;
  DateTime? _filterFrom;
  DateTime? _filterTo;
  // point 2 — "Overdue" quick-filter (past-dated PLANNED/DISPATCHED), driven by
  // the inline status chip bar.
  bool _overdueOnly = false;
  // P1-4 — Done section starts collapsed so completed routes stay reachable
  // without burying in-progress / overdue work.
  bool _doneExpanded = false;
  bool get _filterActive =>
      _filterStatus != null ||
      _filterFrom != null ||
      _filterTo != null ||
      _overdueOnly;

  bool _isOverdueRoute(RouteModel r) {
    if (r.status != 'PLANNED' && r.status != 'DISPATCHED') return false;
    final startOfToday =
        DateTime(DateTime.now().year, DateTime.now().month, DateTime.now().day);
    final d = DateTime.tryParse(r.routeDate);
    return d != null && d.isBefore(startOfToday);
  }

  List<RouteModel> _filteredRoutes() {
    if (_overdueOnly) return _routes.where(_isOverdueRoute).toList();
    final startOfFrom = _filterFrom == null
        ? null
        : DateTime(_filterFrom!.year, _filterFrom!.month, _filterFrom!.day);
    final endOfTo = _filterTo == null
        ? null
        : DateTime(_filterTo!.year, _filterTo!.month, _filterTo!.day,
            23, 59, 59);
    return _routes.where((r) {
      if (_filterStatus != null && r.status != _filterStatus) return false;
      final d = DateTime.tryParse(r.routeDate);
      if (startOfFrom != null && (d == null || d.isBefore(startOfFrom))) {
        return false;
      }
      if (endOfTo != null && (d == null || d.isAfter(endOfTo))) return false;
      return true;
    }).toList();
  }

  int get _overdueCount => _routes.where(_isOverdueRoute).length;

  void _clearFilter() => setState(() {
        _filterStatus = null;
        _filterFrom = null;
        _filterTo = null;
        _overdueOnly = false;
      });

  // Inline status chip tap — single-select, clears date + overdue modes.
  void _selectStatus(String? status) => setState(() {
        _filterStatus = status;
        _filterFrom = null;
        _filterTo = null;
        _overdueOnly = false;
      });

  void _selectOverdue() => setState(() {
        _overdueOnly = true;
        _filterStatus = null;
        _filterFrom = null;
        _filterTo = null;
      });

  void _openFilterSheet() {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => _RouteFilterSheet(
        status: _filterStatus,
        from: _filterFrom,
        to: _filterTo,
        onApply: (s, f, t) => setState(() {
          _filterStatus = s;
          _filterFrom = f;
          _filterTo = t;
          _overdueOnly = false;
        }),
        onClear: _clearFilter,
      ),
    );
  }

  @override
  void initState() {
    super.initState();
    _load();
    // Re-open the Routes tab → refresh so status/progress stays current
    // after starting/delivering elsewhere. Index varies by role layout.
    if (Get.isRegistered<MainController>()) {
      final mainController = Get.find<MainController>();
      _tabWorker = ever<int>(mainController.tabIndex, (i) {
        if (i == mainController.indexOf(AppTab.routes) && mounted) _load();
      });
    }
  }

  @override
  void dispose() {
    _tabWorker?.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    if (_routes.isEmpty) setState(() => _loading = true);
    setState(() => _error = false);
    final online = Get.find<ConnectivityService>().isOnline.value;
    try {
      if (online) {
        final driverId = Get.find<AuthController>().user.value?.id;
        final res = await _dio.get<Map<String, dynamic>>(
          '/routes',
          queryParameters: {
            'size': 50,
            'withStops': true, // so cards can lead with client · lease
            if (driverId != null) 'driverId': driverId,
          },
        );
        final content = res.data!['data']['content'] as List;
        await _db.cacheResponse(_cacheKey, jsonEncode(content));
        _applyRoutes(content);
      } else {
        await _loadFromCache();
      }
    } on DioException {
      await _loadFromCache(); // offline / server error → last-known routes
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _loadFromCache() async {
    final cached = await _db.getCachedResponse(_cacheKey);
    if (cached != null) {
      _applyRoutes(jsonDecode(cached) as List);
    } else if (mounted) {
      setState(() => _error = true);
    }
  }

  void _applyRoutes(List content) {
    if (!mounted) return;
    setState(() {
      _routes = content
          .map((e) => RouteModel.fromJson(e as Map<String, dynamic>))
          .toList();
    });
  }

  // P1-1 — visible label + semantics on the top-right filter control (not a
  // bare unlabelled icon).
  Widget _filterAction() => Semantics(
        button: true,
        label: 'Filter routes',
        child: TextButton.icon(
          onPressed: _openFilterSheet,
          icon: Icon(
              _filterActive ? Icons.filter_alt : Icons.filter_alt_outlined,
              size: 18),
          label: const Text('Filter'),
          style: TextButton.styleFrom(foregroundColor: Colors.white),
        ),
      );

  Widget _refreshAction() => IconButton(
        icon: const Icon(Icons.refresh_rounded),
        tooltip: 'Refresh',
        onPressed: _load,
      );

  // point 2 — always-visible status chip bar; the primary filter path, so the
  // bottom sheet is only needed for an advanced date range.
  Widget _statusChipBar() {
    final hasDate = _filterFrom != null || _filterTo != null;
    return Container(
      color: AppColors.surfaceCard,
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: Row(
          children: [
            InlineFilterChip(
              label: 'All',
              icon: Icons.apps_rounded,
              selected: !_filterActive,
              onTap: _clearFilter,
            ),
            // Explicit Clear chip while a filter is active. (batch 3 residual)
            if (_filterActive)
              InlineFilterChip(
                label: 'Clear',
                icon: Icons.close_rounded,
                accent: AppColors.textSecondary,
                selected: false,
                onTap: _clearFilter,
              ),
            InlineFilterChip(
              label: 'Overdue',
              icon: Icons.warning_amber_rounded,
              accent: AppColors.warning,
              selected: _overdueOnly,
              onTap: _selectOverdue,
            ),
            InlineFilterChip(
              label: 'Planned',
              icon: Icons.schedule_rounded,
              selected: _filterStatus == 'PLANNED',
              onTap: () => _selectStatus('PLANNED'),
            ),
            InlineFilterChip(
              label: 'Dispatched',
              icon: Icons.outbox_rounded,
              selected: _filterStatus == 'DISPATCHED',
              onTap: () => _selectStatus('DISPATCHED'),
            ),
            InlineFilterChip(
              label: 'In Progress',
              icon: Icons.local_shipping_rounded,
              selected: _filterStatus == 'IN_PROGRESS',
              onTap: () => _selectStatus('IN_PROGRESS'),
            ),
            InlineFilterChip(
              label: 'Completed',
              icon: Icons.check_circle_rounded,
              selected: _filterStatus == 'COMPLETED',
              onTap: () => _selectStatus('COMPLETED'),
            ),
            if (hasDate)
              InlineFilterChip(
                label:
                    '${_filterFrom != null ? _shortDate(_filterFrom!) : 'Any'}–${_filterTo != null ? _shortDate(_filterTo!) : 'Any'}',
                icon: Icons.event_busy_rounded,
                selected: true,
                onTap: _clearFilter,
              ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    // P1-3 — mirror the Visits screen: while a filter is active, hide the tabs,
    // rename the title to "Filtered Routes", and show the flat filtered list.
    // (Title, tabs, chip+Clear position now identical across Visits/Routes.)
    if (_filterActive) {
      return Scaffold(
        backgroundColor: AppColors.surface,
        appBar: AppBar(
          backgroundColor: AppColors.dark,
          foregroundColor: Colors.white,
          title: const Text('Filtered Routes',
              style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
          actions: [_filterAction(), _refreshAction()],
        ),
        body: Column(
          children: [
            const _OfflineStrip(),
            _statusChipBar(),
            const Divider(height: 1, color: AppColors.border),
            Expanded(child: _filteredBody()),
          ],
        ),
      );
    }

    return DefaultTabController(
      length: 2,
      child: Scaffold(
        backgroundColor: AppColors.surface,
        appBar: AppBar(
          backgroundColor: AppColors.dark,
          foregroundColor: Colors.white,
          title: const Text('Routes',
              style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
          actions: [_filterAction(), _refreshAction()],
          bottom: const TabBar(
            indicatorColor: AppColors.primary,
            labelColor: Colors.white,
            unselectedLabelColor: Colors.white70,
            tabs: [
              Tab(text: 'My Routes'),
              Tab(text: 'Available'),
            ],
          ),
        ),
        body: Column(
          children: [
            const _OfflineStrip(),
            _statusChipBar(),
            const Divider(height: 1, color: AppColors.border),
            Expanded(
              child: TabBarView(
                children: [
                  _myRoutesBody(),
                  AvailableRoutesView(onClaimed: _load),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _myRoutesBody() {
    if (_loading) return const FecosListShimmer(itemCount: 5, itemHeight: 110);
    if (_error) {
      return Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(Icons.error_outline_rounded,
                size: 40, color: AppColors.textHint),
            const SizedBox(height: 12),
            const Text('Could not load routes'),
            const SizedBox(height: 8),
            TextButton(onPressed: _load, child: const Text('Retry')),
          ],
        ),
      );
    }

    final groups = _grouped();
    final overdue = _overdueCount;

    return RefreshIndicator(
      onRefresh: _load,
      child: groups.isEmpty
          ? const SingleChildScrollView(
              physics: AlwaysScrollableScrollPhysics(),
              child: SizedBox(
                height: 320,
                child: Center(
                  child: Padding(
                    padding: EdgeInsets.symmetric(horizontal: 32),
                    child: Text(
                      'No routes yet — check the Available tab to pick one up',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: AppColors.textHint),
                    ),
                  ),
                ),
              ),
            )
          : ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
              children: [
                // P0-6 — overdue routes banner
                if (overdue > 0) _OverdueRoutesBanner(count: overdue),
                for (final g in groups) ...[
                  // P1-4 — the Done group can be large and buries active work;
                  // make it a tap-to-expand section so it's reachable on demand.
                  if (g.label == 'Done') ...[
                    _CollapsibleSectionHeader(
                      label: g.label,
                      color: g.color,
                      count: g.routes.length,
                      expanded: _doneExpanded,
                      onTap: () =>
                          setState(() => _doneExpanded = !_doneExpanded),
                    ),
                    if (_doneExpanded)
                      ...g.routes.map((r) => _RouteCard(
                          route: r, overdue: false, onReturn: _load)),
                  ] else ...[
                    _SectionHeader(
                        label: g.label,
                        color: g.color,
                        count: g.routes.length),
                    ...g.routes.map((r) => _RouteCard(
                        route: r, overdue: g.isOverdue, onReturn: _load)),
                  ],
                  const SizedBox(height: 8),
                ],
              ],
            ),
    );
  }

  // point 2 — flat filtered list. Active filter + Clear now live in the always
  // visible status chip bar, so this is just the list.
  Widget _filteredBody() {
    final filtered = _filteredRoutes();
    return RefreshIndicator(
      onRefresh: _load,
      child: filtered.isEmpty
          ? const SingleChildScrollView(
              physics: AlwaysScrollableScrollPhysics(),
              child: SizedBox(
                height: 320,
                child: Center(
                  child: Text('No routes match this filter',
                      style: TextStyle(color: AppColors.textHint)),
                ),
              ),
            )
          : ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
              children: filtered
                  .map((r) => _RouteCard(
                      route: r, overdue: _overdueOnly, onReturn: _load))
                  .toList(),
            ),
    );
  }

  // ── Grouping: In Progress → Today → Overdue → Upcoming → Done ─────────────────
  List<_Group> _grouped() {
    bool startable(String s) => s == 'PLANNED' || s == 'DISPATCHED';
    final today = DateTime.now();
    final startOfToday = DateTime(today.year, today.month, today.day);
    bool isToday(String d) {
      final dt = DateTime.tryParse(d);
      return dt != null &&
          dt.year == today.year &&
          dt.month == today.month &&
          dt.day == today.day;
    }
    bool isPast(String d) {
      final dt = DateTime.tryParse(d);
      return dt != null && dt.isBefore(startOfToday);
    }

    final inProgress = _routes.where((r) => r.status == 'IN_PROGRESS').toList();
    final todo = _routes
        .where((r) => startable(r.status) && isToday(r.routeDate))
        .toList();
    final overdue = _routes
        .where((r) => startable(r.status) && isPast(r.routeDate))
        .toList();
    final upcoming = _routes
        .where((r) =>
            startable(r.status) && !isToday(r.routeDate) && !isPast(r.routeDate))
        .toList();
    final done = _routes
        .where((r) => r.status == 'COMPLETED' || r.status == 'CANCELLED')
        .toList();

    return <_Group>[
      _Group('In Progress', AppColors.warning, inProgress),
      _Group('To do · Today', AppColors.info, todo),
      _Group('Overdue', AppColors.danger, overdue, isOverdue: true),
      _Group('Upcoming', AppColors.textHint, upcoming),
      _Group('Done', AppColors.success, done),
    ].where((g) => g.routes.isNotEmpty).toList();
  }
}

class _Group {
  _Group(this.label, this.color, this.routes, {this.isOverdue = false});
  final String label;
  final Color color;
  final List<RouteModel> routes;
  final bool isOverdue;
}

// ── Offline / sync status strip (read-only) ──────────────────────────────────
class _OfflineStrip extends StatelessWidget {
  const _OfflineStrip();

  @override
  Widget build(BuildContext context) {
    final connectivity = Get.find<ConnectivityService>();
    final sync = Get.find<SyncService>();

    return Obx(() {
      final online = connectivity.isOnline.value;
      final pending = sync.pendingCount.value;
      final syncing = sync.isSyncing.value;

      final (Color bg, Color fg, IconData icon, String text)? state = !online
          ? (
              AppColors.warning.withValues(alpha: 0.12),
              AppColors.warning,
              Icons.cloud_off_rounded,
              'Offline · your work is saved and will sync automatically'
            )
          : syncing
              ? (
                  AppColors.info.withValues(alpha: 0.12),
                  AppColors.info,
                  Icons.sync_rounded,
                  'Syncing $pending item${pending == 1 ? '' : 's'}…'
                )
              : pending > 0
                  ? (
                      AppColors.info.withValues(alpha: 0.12),
                      AppColors.info,
                      Icons.cloud_upload_rounded,
                      '$pending item${pending == 1 ? '' : 's'} waiting to sync'
                    )
                  : null;

      if (state == null) return const SizedBox.shrink();
      final (bg, fg, icon, text) = state;
      return Container(
        width: double.infinity,
        color: bg,
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
        child: Row(
          children: [
            Icon(icon, size: 16, color: fg),
            const SizedBox(width: 8),
            Expanded(
              child: Text(text,
                  style: TextStyle(
                      fontSize: 12, fontWeight: FontWeight.w500, color: fg)),
            ),
          ],
        ),
      );
    });
  }
}

// ── Section header ───────────────────────────────────────────────────────────
class _SectionHeader extends StatelessWidget {
  const _SectionHeader(
      {required this.label, required this.color, required this.count});
  final String label;
  final Color color;
  final int count;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(2, 10, 2, 8),
        child: Row(
          children: [
            Container(width: 3, height: 14, color: color),
            const SizedBox(width: 8),
            Text(label.toUpperCase(),
                style: const TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    letterSpacing: 0.3,
                    color: AppColors.textSecondary)),
            const SizedBox(width: 6),
            Text('$count',
                style: const TextStyle(fontSize: 12, color: AppColors.textHint)),
          ],
        ),
      );
}

// ── Collapsible section header (P1-4, used for Done) ──────────────────────────
class _CollapsibleSectionHeader extends StatelessWidget {
  const _CollapsibleSectionHeader({
    required this.label,
    required this.color,
    required this.count,
    required this.expanded,
    required this.onTap,
  });
  final String label;
  final Color color;
  final int count;
  final bool expanded;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Semantics(
        button: true,
        label: '$label, $count route${count == 1 ? '' : 's'}, '
            '${expanded ? 'tap to collapse' : 'tap to show all'}',
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(8),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(2, 10, 2, 8),
            child: Row(
              children: [
                Container(width: 3, height: 14, color: color),
                const SizedBox(width: 8),
                Text(label.toUpperCase(),
                    style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                        letterSpacing: 0.3,
                        color: AppColors.textSecondary)),
                const SizedBox(width: 6),
                Text('$count',
                    style: const TextStyle(
                        fontSize: 12, color: AppColors.textHint)),
                const Spacer(),
                Text(expanded ? 'Hide' : 'Show all',
                    style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: AppColors.primary)),
                Icon(expanded ? Icons.expand_less_rounded : Icons.expand_more_rounded,
                    size: 18, color: AppColors.primary),
              ],
            ),
          ),
        ),
      );
}

// ── Route card ───────────────────────────────────────────────────────────────
class _RouteCard extends StatelessWidget {
  const _RouteCard({required this.route, required this.overdue, this.onReturn});
  final RouteModel route;
  final bool overdue;
  // P1 refresh/stale — reload the list when returning from the detail screen
  // (push/pop doesn't fire the tab-change reload, so counts went stale).
  final VoidCallback? onReturn;

  Color get _color => route.isPartiallyCompleted
      ? AppColors.warning
      : switch (route.status) {
          'IN_PROGRESS' => AppColors.warning,
          'DISPATCHED' => AppColors.info,
          'COMPLETED' => AppColors.success,
          'CANCELLED' => AppColors.danger,
          _ => AppColors.textHint,
        };

  String get _statusLabel => route.isPartiallyCompleted
      ? 'Partially Completed'
      : switch (route.status) {
          'PLANNED' => 'Planned',
          'DISPATCHED' => 'Dispatched',
          'IN_PROGRESS' => 'In Progress',
          'COMPLETED' => 'Completed',
          'CANCELLED' => 'Cancelled',
          _ => route.status,
        };

  // Distinct client · lease labels across the route's stops (where the run goes).
  String? get _location {
    if (route.stops.isEmpty) return null;
    final labels = <String>{};
    for (final s in route.stops) {
      final label = s.clientName ?? s.leaseName ?? s.wellName;
      if (label != null && label.isNotEmpty) labels.add(label);
    }
    if (labels.isEmpty) return null;
    final list = labels.toList();
    final first = list.first;
    final more = list.length - 1;
    return more > 0 ? '$first  +$more more' : first;
  }

  @override
  Widget build(BuildContext context) {
    final total = route.stopCount;
    final done = route.completedStops;
    final progress = total > 0 ? done / total : 0.0;
    final location = _location;
    final title = route.refNumber ?? route.truckNumber ?? 'Route';
    // ONE status chip — amber "Overdue" in the overdue group, otherwise the
    // plain status (no OVERDUE+Planned dual). (point 3)
    final chipColor = overdue ? AppColors.warning : _color;
    final chipLabel = overdue ? 'Overdue' : _statusLabel;

    return GestureDetector(
      onTap: () async {
        await Get.toNamed(Routes.deliveryDetail.replaceFirst(':id', route.id));
        onReturn?.call();
      },
      child: Container(
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(
          color: AppColors.surfaceCard,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(
              color: overdue
                  ? AppColors.warning.withValues(alpha: 0.5)
                  : AppColors.border),
          boxShadow: [
            BoxShadow(
              color: Colors.black.withValues(alpha: 0.04),
              blurRadius: 8,
              offset: const Offset(0, 2),
            ),
          ],
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Header: truck icon + route id (bold) + customer · date chip
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(
                    color: chipColor.withValues(alpha: 0.1),
                    borderRadius: BorderRadius.circular(10),
                  ),
                  child: Icon(Icons.local_shipping_rounded,
                      size: 20, color: chipColor),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                              fontSize: 16,
                              fontWeight: FontWeight.w700,
                              color: AppColors.textPrimary)),
                      if (location != null) ...[
                        const SizedBox(height: 2),
                        Text(location,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                                fontSize: 13,
                                color: AppColors.textSecondary)),
                      ],
                      const SizedBox(height: 4),
                      routeAssignmentChip(route), // point 2
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                _DateChip(label: route.routeDateLabel),
              ],
            ),
            const SizedBox(height: 12),
            // Status chip + stops count
            Row(
              children: [
                Container(
                  padding:
                      const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                  decoration: BoxDecoration(
                    color: chipColor.withValues(alpha: 0.12),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(chipLabel,
                      style: TextStyle(
                          fontSize: 11,
                          fontWeight: FontWeight.w700,
                          color: chipColor)),
                ),
                const Spacer(),
                const Icon(Icons.pin_drop_rounded,
                    size: 14, color: AppColors.textHint),
                const SizedBox(width: 4),
                Text('$done/$total',
                    style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: AppColors.textSecondary)),
              ],
            ),
            const SizedBox(height: 10),
            // Progress bar with % to the right
            Row(
              children: [
                Expanded(
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(4),
                    child: LinearProgressIndicator(
                      value: progress,
                      minHeight: 6,
                      backgroundColor: AppColors.border,
                      valueColor:
                          AlwaysStoppedAnimation<Color>(chipColor),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Text('${route.progressPct}%',
                    style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                        color: chipColor)),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

// Compact date chip — short friendly date, never a raw/truncated ISO. (point 3)
class _DateChip extends StatelessWidget {
  const _DateChip({required this.label});
  final String label;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(color: AppColors.border),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(Icons.event_rounded,
                size: 12, color: AppColors.textSecondary),
            const SizedBox(width: 4),
            Text(label,
                style: const TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w600,
                    color: AppColors.textSecondary)),
          ],
        ),
      );
}

// ── Overdue routes banner (P0-6) ──────────────────────────────────────────────
class _OverdueRoutesBanner extends StatelessWidget {
  const _OverdueRoutesBanner({required this.count});
  final int count;

  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: AppColors.danger.withValues(alpha: 0.1),
          borderRadius: BorderRadius.circular(12),
          border: Border.all(color: AppColors.danger.withValues(alpha: 0.4)),
        ),
        child: Row(
          children: [
            const Icon(Icons.warning_amber_rounded,
                size: 18, color: AppColors.danger),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                '$count overdue route${count == 1 ? '' : 's'} not yet started',
                style: const TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w700,
                    color: AppColors.danger),
              ),
            ),
          ],
        ),
      );
}

String _shortDate(DateTime d) {
  const months = [
    'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
    'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'
  ];
  return '${months[d.month - 1]} ${d.day}';
}

// ── Route filter sheet (P0-6) ─────────────────────────────────────────────────
class _RouteFilterSheet extends StatefulWidget {
  const _RouteFilterSheet({
    required this.status,
    required this.from,
    required this.to,
    required this.onApply,
    required this.onClear,
  });
  final String? status;
  final DateTime? from;
  final DateTime? to;
  final void Function(String?, DateTime?, DateTime?) onApply;
  final VoidCallback onClear;

  @override
  State<_RouteFilterSheet> createState() => _RouteFilterSheetState();
}

class _RouteFilterSheetState extends State<_RouteFilterSheet> {
  String? _status;
  DateTime? _from;
  DateTime? _to;

  static const _statuses = <String?, String>{
    null: 'Any',
    'PLANNED': 'Planned',
    'DISPATCHED': 'Dispatched',
    'IN_PROGRESS': 'In Progress',
    'COMPLETED': 'Completed',
    'CANCELLED': 'Cancelled',
  };

  @override
  void initState() {
    super.initState();
    _status = widget.status;
    _from = widget.from;
    _to = widget.to;
  }

  Future<void> _pick(bool isFrom) async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: (isFrom ? _from : _to) ?? now,
      firstDate: DateTime(now.year - 2),
      lastDate: DateTime(now.year + 2),
    );
    if (picked == null) return;
    setState(() => isFrom ? _from = picked : _to = picked);
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      margin: const EdgeInsets.fromLTRB(12, 0, 12, 12),
      padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Center(
            child: Container(
              width: 40,
              height: 4,
              margin: const EdgeInsets.only(bottom: 16),
              decoration: BoxDecoration(
                  color: AppColors.border,
                  borderRadius: BorderRadius.circular(2)),
            ),
          ),
          const Text('Filter Routes',
              style: TextStyle(
                  fontSize: 16,
                  fontWeight: FontWeight.w700,
                  color: AppColors.textPrimary)),
          const SizedBox(height: 16),
          const Text('Status',
              style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: AppColors.textSecondary)),
          const SizedBox(height: 8),
          FilterStatusGrid(
            options: _statuses,
            selected: _status,
            onSelected: (k) => setState(() => _status = k),
          ),
          const SizedBox(height: 16),
          const Text('Date range',
              style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: AppColors.textSecondary)),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(child: _dateBox('From', _from, () => _pick(true))),
              const SizedBox(width: 10),
              Expanded(child: _dateBox('To', _to, () => _pick(false))),
            ],
          ),
          const SizedBox(height: 20),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: () {
                    widget.onClear();
                    Navigator.of(context).pop();
                  },
                  style: OutlinedButton.styleFrom(
                    minimumSize: const Size(0, 46),
                    side: const BorderSide(color: AppColors.border),
                  ),
                  child: const Text('Clear',
                      style: TextStyle(color: AppColors.textSecondary)),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: ElevatedButton(
                  onPressed: () {
                    widget.onApply(_status, _from, _to);
                    Navigator.of(context).pop();
                  },
                  style: ElevatedButton.styleFrom(
                    backgroundColor: AppColors.primary,
                    foregroundColor: Colors.white,
                    minimumSize: const Size(0, 46),
                  ),
                  child: const Text('Apply'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _dateBox(String label, DateTime? value, VoidCallback onTap) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(10),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: AppColors.border),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(label,
                style:
                    const TextStyle(fontSize: 11, color: AppColors.textHint)),
            const SizedBox(height: 2),
            Text(value != null ? _shortDate(value) : 'Any',
                style: const TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w600,
                    color: AppColors.textPrimary)),
          ],
        ),
      ),
    );
  }
}
