import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

class ArScheduleView extends StatefulWidget {
  const ArScheduleView({super.key});

  @override
  State<ArScheduleView> createState() => _ArScheduleViewState();
}

class _ArScheduleViewState extends State<ArScheduleView> {
  late Future<List<Map<String, dynamic>>> _future;
  String _filter = 'UPCOMING';

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    _future = _fetch();
  }

  Future<List<Map<String, dynamic>>> _fetch() async {
    final dio = Get.find<DioService>().dio;
    final now = DateTime.now();
    final params = <String, dynamic>{'size': 200};

    if (_filter == 'UPCOMING') {
      final today = '${now.year}-${now.month.toString().padLeft(2, '0')}-${now.day.toString().padLeft(2, '0')}';
      params['startDate'] = today;
    }

    final res = await dio.get<Map<String, dynamic>>('/service-visits', queryParameters: params);
    final content = res.data!['data']['content'] as List? ?? [];
    return content.cast<Map<String, dynamic>>();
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
        headerSliverBuilder: (_, _) => [
          SliverAppBar(
            pinned: true,
            backgroundColor: AppColors.dark,
            leading: IconButton(
              icon: Icon(Icons.menu, color: AppColors.onDark),
              onPressed: () => Get.find<ArShellController>().openDrawer(),
            ),
            title: const Text(
              'Schedule',
              style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
            ),
            bottom: PreferredSize(
              preferredSize: const Size.fromHeight(52),
              child: Container(
                color: AppColors.primary,
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
                child: Row(
                  children: ['UPCOMING', 'ALL'].map((f) {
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
                            f == 'UPCOMING' ? 'Upcoming' : 'All',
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
        body: FutureBuilder<List<Map<String, dynamic>>>(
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
                    Text('Failed to load schedule', style: TextStyle(color: AppColors.textSecondary)),
                    const SizedBox(height: 16),
                    OutlinedButton(
                      onPressed: () => setState(_load),
                      child: const Text('Retry'),
                    ),
                  ],
                ),
              );
            }
            final visits = snap.data ?? [];
            if (visits.isEmpty) {
              return Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.calendar_today_outlined, size: 56, color: AppColors.textHint),
                    const SizedBox(height: 12),
                    Text('No visits scheduled', style: TextStyle(color: AppColors.textSecondary)),
                  ],
                ),
              );
            }
            return RefreshIndicator(
              color: AppColors.primary,
              onRefresh: () async => setState(_load),
              child: ListView.builder(
                padding: const EdgeInsets.all(16),
                itemCount: visits.length,
                itemBuilder: (_, i) => _VisitCard(visit: visits[i]),
              ),
            );
          },
        ),
      ),
    );
  }
}

class _VisitCard extends StatelessWidget {
  const _VisitCard({required this.visit});
  final Map<String, dynamic> visit;

  Color get _statusColor {
    final s = visit['status'] as String? ?? '';
    return switch (s) {
      'COMPLETED'   => AppColors.success,
      'IN_PROGRESS' => AppColors.primary,
      'SCHEDULED'   => AppColors.info,
      'CANCELLED'   => AppColors.danger,
      _             => AppColors.textHint,
    };
  }

  String get _statusLabel {
    final s = visit['status'] as String? ?? '';
    return switch (s) {
      'COMPLETED'   => 'Completed',
      'IN_PROGRESS' => 'In Progress',
      'SCHEDULED'   => 'Scheduled',
      'CANCELLED'   => 'Cancelled',
      _             => s,
    };
  }

  @override
  Widget build(BuildContext context) {
    final visitDate = visit['visitDate'] as String? ?? '';
    final techName = visit['techName'] as String? ?? visit['technicianName'] as String? ?? 'Unassigned';
    final clientName = visit['clientName'] as String? ?? '';
    final stopCount = visit['stopCount'] as int? ?? 0;
    final completedStops = visit['completedStops'] as int? ?? 0;
    final refNumber = visit['refNumber'] as String?;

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
                      if (refNumber != null)
                        Text(
                          refNumber,
                          style: TextStyle(
                            fontSize: 11,
                            color: AppColors.primary,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      if (clientName.isNotEmpty)
                        Text(
                          clientName,
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                      Text(
                        techName,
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
                if (visitDate.isNotEmpty) ...[
                  Icon(Icons.calendar_today, size: 13, color: AppColors.textHint),
                  const SizedBox(width: 4),
                  Text(visitDate, style: const TextStyle(fontSize: 12, color: AppColors.textSecondary)),
                  const SizedBox(width: 16),
                ],
                if (stopCount > 0) ...[
                  Icon(Icons.location_on_outlined, size: 13, color: AppColors.textHint),
                  const SizedBox(width: 4),
                  Text(
                    '$completedStops/$stopCount stops',
                    style: const TextStyle(fontSize: 12, color: AppColors.textSecondary),
                  ),
                ],
              ],
            ),
          ],
        ),
      ),
    );
  }
}
