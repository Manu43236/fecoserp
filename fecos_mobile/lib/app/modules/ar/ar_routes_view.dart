import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/models/route_model.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

class ArRoutesView extends StatefulWidget {
  const ArRoutesView({super.key});

  @override
  State<ArRoutesView> createState() => _ArRoutesViewState();
}

class _ArRoutesViewState extends State<ArRoutesView> {
  late Future<List<RouteModel>> _future;
  String _filter = 'TODAY';

  static const _filters = ['TODAY', 'WEEK', 'ALL'];

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    _future = _fetch();
  }

  Future<List<RouteModel>> _fetch() async {
    final dio = Get.find<DioService>().dio;
    final now = DateTime.now();

    final params = <String, dynamic>{'size': 200};
    if (_filter == 'TODAY') {
      final today = '${now.year}-${now.month.toString().padLeft(2, '0')}-${now.day.toString().padLeft(2, '0')}';
      params['routeDate'] = today;
    } else if (_filter == 'WEEK') {
      final start = now.subtract(Duration(days: now.weekday - 1));
      params['startDate'] =
          '${start.year}-${start.month.toString().padLeft(2, '0')}-${start.day.toString().padLeft(2, '0')}';
    }

    final res = await dio.get<Map<String, dynamic>>('/routes', queryParameters: params);
    final content = res.data!['data']['content'] as List? ?? [];
    return content
        .map((e) => RouteModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  void _setFilter(String f) {
    setState(() {
      _filter = f;
      _load();
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.surface,
      body: NestedScrollView(
        headerSliverBuilder: (_, __) => [
          SliverAppBar(
            pinned: true,
            backgroundColor: AppColors.dark,
            leading: IconButton(
              icon: Icon(Icons.menu, color: AppColors.onDark),
              onPressed: () => Get.find<ArShellController>().openDrawer(),
            ),
            title: const Text(
              'Routes',
              style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
            ),
            bottom: PreferredSize(
              preferredSize: const Size.fromHeight(52),
              child: Container(
                color: AppColors.primary,
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
                child: Row(
                  children: _filters.map((f) {
                    final active = f == _filter;
                    return Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: GestureDetector(
                        onTap: () => _setFilter(f),
                        child: AnimatedContainer(
                          duration: const Duration(milliseconds: 160),
                          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                          decoration: BoxDecoration(
                            color: active ? Colors.white : AppColors.onPrimary.withValues(alpha: 0.12),
                            borderRadius: BorderRadius.circular(20),
                          ),
                          child: Text(
                            f == 'TODAY' ? 'Today' : f == 'WEEK' ? 'This Week' : 'All',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                              color: active ? AppColors.dark : AppColors.onPrimary,
                            ),
                          ),
                        ),
                      ),
                    );
                  }).toList(),
                ),
              ),
            ),
          ),
        ],
        body: FutureBuilder<List<RouteModel>>(
          future: _future,
          builder: (context, snap) {
            if (snap.connectionState == ConnectionState.waiting) {
              return const Center(child: CircularProgressIndicator());
            }
            if (snap.hasError) {
              return Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.error_outline, size: 48, color: AppColors.textHint),
                    const SizedBox(height: 12),
                    Text('Failed to load routes', style: TextStyle(color: AppColors.textSecondary)),
                    const SizedBox(height: 16),
                    OutlinedButton(
                      onPressed: () => setState(_load),
                      child: const Text('Retry'),
                    ),
                  ],
                ),
              );
            }
            final routes = snap.data ?? [];
            if (routes.isEmpty) {
              return Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.local_shipping_outlined, size: 56, color: AppColors.textHint),
                    const SizedBox(height: 12),
                    Text('No routes found', style: TextStyle(color: AppColors.textSecondary)),
                  ],
                ),
              );
            }
            return RefreshIndicator(
              color: AppColors.primary,
              onRefresh: () async => setState(_load),
              child: ListView.builder(
                padding: const EdgeInsets.all(16),
                itemCount: routes.length,
                itemBuilder: (_, i) => _RouteCard(route: routes[i]),
              ),
            );
          },
        ),
      ),
    );
  }
}

class _RouteCard extends StatelessWidget {
  const _RouteCard({required this.route});
  final RouteModel route;

  Color get _statusColor => switch (route.status) {
        'COMPLETED'   => AppColors.success,
        'IN_PROGRESS' => AppColors.primary,
        'DISPATCHED'  => AppColors.info,
        'PLANNED'     => AppColors.warning,
        _             => AppColors.textHint,
      };

  String get _statusLabel => switch (route.status) {
        'COMPLETED'   => 'Completed',
        'IN_PROGRESS' => 'In Progress',
        'DISPATCHED'  => 'Dispatched',
        'PLANNED'     => 'Planned',
        _             => route.status,
      };

  @override
  Widget build(BuildContext context) {
    final progress = route.stopCount > 0
        ? route.completedStops / route.stopCount
        : 0.0;

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      if (route.refNumber != null)
                        Text(
                          route.refNumber!,
                          style: TextStyle(
                            fontSize: 11,
                            color: AppColors.primary,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      Text(
                        route.truckNumber ?? 'No truck assigned',
                        style: const TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      if (route.driverName != null)
                        Text(
                          route.driverName!,
                          style: const TextStyle(fontSize: 13, color: AppColors.textSecondary),
                        ),
                    ],
                  ),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                  decoration: BoxDecoration(
                    color: _statusColor.withValues(alpha: 0.1),
                    borderRadius: BorderRadius.circular(20),
                    border: Border.all(color: _statusColor.withValues(alpha: 0.3)),
                  ),
                  child: Text(
                    _statusLabel,
                    style: TextStyle(
                      fontSize: 11,
                      fontWeight: FontWeight.w700,
                      color: _statusColor,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 10),
            Row(
              children: [
                Icon(Icons.calendar_today, size: 13, color: AppColors.textHint),
                const SizedBox(width: 4),
                Text(route.routeDate, style: const TextStyle(fontSize: 12, color: AppColors.textSecondary)),
                const SizedBox(width: 16),
                Icon(Icons.location_on_outlined, size: 13, color: AppColors.textHint),
                const SizedBox(width: 4),
                Text(
                  '${route.completedStops}/${route.stopCount} stops',
                  style: const TextStyle(fontSize: 12, color: AppColors.textSecondary),
                ),
              ],
            ),
            if (route.stopCount > 0) ...[
              const SizedBox(height: 8),
              ClipRRect(
                borderRadius: BorderRadius.circular(4),
                child: LinearProgressIndicator(
                  value: progress,
                  minHeight: 4,
                  backgroundColor: AppColors.border,
                  valueColor: AlwaysStoppedAnimation(_statusColor),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
