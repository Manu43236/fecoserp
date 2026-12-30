import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

class ArTanksView extends StatefulWidget {
  const ArTanksView({super.key});

  @override
  State<ArTanksView> createState() => _ArTanksViewState();
}

class _ArTanksViewState extends State<ArTanksView> {
  late Future<List<Map<String, dynamic>>> _future;
  String _filter = 'ALL';
  String _search = '';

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
    final res = await dio.get<Map<String, dynamic>>('/tanks', queryParameters: {'size': 500});
    final content = res.data!['data']['content'] as List? ?? [];
    return content.cast<Map<String, dynamic>>();
  }

  List<Map<String, dynamic>> _applyFilters(List<Map<String, dynamic>> tanks) {
    return tanks.where((t) {
      final levelPct = (t['calculatedLevelPct'] as num?)?.toDouble() ?? 0.0;
      final matchesFilter = switch (_filter) {
        'CRITICAL' => levelPct <= 25,
        'LOW'      => levelPct > 25 && levelPct <= 50,
        'OK'       => levelPct > 50,
        _          => true,
      };
      final serial = (t['serialNumber'] as String? ?? '').toLowerCase();
      final client = (t['clientName'] as String? ?? '').toLowerCase();
      final matchesSearch = _search.isEmpty ||
          serial.contains(_search.toLowerCase()) ||
          client.contains(_search.toLowerCase());
      return matchesFilter && matchesSearch;
    }).toList();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.surface,
      body: FutureBuilder<List<Map<String, dynamic>>>(
        future: _future,
        builder: (context, snap) {
          final allTanks = snap.data ?? [];
          final tanks = _applyFilters(allTanks);

          return NestedScrollView(
            headerSliverBuilder: (_, __) => [
              SliverAppBar(
                pinned: true,
                backgroundColor: AppColors.dark,
                leading: IconButton(
                  icon: Icon(Icons.menu, color: AppColors.onDark),
                  onPressed: () => Get.find<ArShellController>().openDrawer(),
                ),
                title: const Text(
                  'Tanks',
                  style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
                ),
                bottom: PreferredSize(
                  preferredSize: const Size.fromHeight(102),
                  child: Container(
                    color: AppColors.primary,
                    padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
                    child: Column(
                      children: [
                        // Search bar
                        Container(
                          height: 36,
                          decoration: BoxDecoration(
                            color: AppColors.onPrimary.withValues(alpha: 0.12),
                            borderRadius: BorderRadius.circular(10),
                          ),
                          child: TextField(
                            style: TextStyle(color: AppColors.onPrimary, fontSize: 13),
                            decoration: InputDecoration(
                              hintText: 'Search serial or client…',
                              hintStyle: TextStyle(color: AppColors.onPrimary.withValues(alpha: 0.5), fontSize: 13),
                              prefixIcon: Icon(Icons.search, color: AppColors.onPrimary.withValues(alpha: 0.6), size: 18),
                              border: InputBorder.none,
                              contentPadding: const EdgeInsets.symmetric(vertical: 8),
                            ),
                            onChanged: (v) => setState(() => _search = v),
                          ),
                        ),
                        const SizedBox(height: 8),
                        // Filter chips
                        Row(
                          children: ['ALL', 'CRITICAL', 'LOW', 'OK'].map((f) {
                            final active = f == _filter;
                            final chipColor = switch (f) {
                              'CRITICAL' => AppColors.danger,
                              'LOW'      => AppColors.warning,
                              'OK'       => AppColors.success,
                              _          => Colors.white,
                            };
                            return Padding(
                              padding: const EdgeInsets.only(right: 8),
                              child: GestureDetector(
                                onTap: () => setState(() => _filter = f),
                                child: AnimatedContainer(
                                  duration: const Duration(milliseconds: 160),
                                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
                                  decoration: BoxDecoration(
                                    color: active
                                        ? (f == 'ALL' ? Colors.white : chipColor)
                                        : Colors.white.withValues(alpha: 0.12),
                                    borderRadius: BorderRadius.circular(20),
                                  ),
                                  child: Text(
                                    f == 'ALL' ? 'All' : f[0] + f.substring(1).toLowerCase(),
                                    style: TextStyle(
                                      fontSize: 12,
                                      fontWeight: FontWeight.w600,
                                      color: active
                                          ? (f == 'ALL' ? AppColors.dark : Colors.white)
                                          : Colors.white,
                                    ),
                                  ),
                                ),
                              ),
                            );
                          }).toList(),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ],
            body: Builder(builder: (context) {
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
                      Text('Failed to load tanks', style: TextStyle(color: AppColors.textSecondary)),
                      const SizedBox(height: 16),
                      OutlinedButton(
                        onPressed: () => setState(_load),
                        child: const Text('Retry'),
                      ),
                    ],
                  ),
                );
              }
              if (tanks.isEmpty) {
                return Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(Icons.propane_tank_outlined, size: 56, color: AppColors.textHint),
                      const SizedBox(height: 12),
                      Text(
                        allTanks.isEmpty ? 'No tanks found' : 'No tanks match filter',
                        style: TextStyle(color: AppColors.textSecondary),
                      ),
                    ],
                  ),
                );
              }
              return RefreshIndicator(
                color: AppColors.primary,
                onRefresh: () async => setState(_load),
                child: ListView.builder(
                  padding: const EdgeInsets.all(16),
                  itemCount: tanks.length,
                  itemBuilder: (_, i) => _TankCard(tank: tanks[i]),
                ),
              );
            }),
          );
        },
      ),
    );
  }
}

class _TankCard extends StatelessWidget {
  const _TankCard({required this.tank});
  final Map<String, dynamic> tank;

  @override
  Widget build(BuildContext context) {
    final serial = tank['serialNumber'] as String? ?? 'Unknown';
    final levelPct = (tank['calculatedLevelPct'] as num?)?.toDouble() ?? 0.0;
    final levelGal = (tank['calculatedLevelGallons'] as num?)?.toDouble() ?? 0.0;
    final capacityGal = (tank['capacityGallons'] as num?)?.toDouble() ?? 0.0;
    final clientName = tank['clientName'] as String?;
    final lastRefilled = tank['lastRefilledAt'] as String?;
    final ownership = tank['ownership'] as String? ?? '';

    final levelColor = levelPct <= 25
        ? AppColors.danger
        : levelPct <= 50
            ? AppColors.warning
            : AppColors.success;

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: levelPct <= 25 ? AppColors.danger.withValues(alpha: 0.3) : AppColors.border,
        ),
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
                      Text(
                        serial,
                        style: const TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      if (clientName != null)
                        Text(
                          clientName,
                          style: const TextStyle(fontSize: 13, color: AppColors.textSecondary),
                        ),
                      if (ownership.isNotEmpty)
                        Text(
                          ownership.replaceAll('_', ' '),
                          style: const TextStyle(fontSize: 11, color: AppColors.textHint),
                        ),
                    ],
                  ),
                ),
                Column(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    Text(
                      '${levelPct.toStringAsFixed(2)}%',
                      style: TextStyle(
                        fontSize: 18,
                        fontWeight: FontWeight.w700,
                        color: levelColor,
                      ),
                    ),
                    Text(
                      '${levelGal.toStringAsFixed(0)} / ${capacityGal.toStringAsFixed(0)} gal',
                      style: const TextStyle(fontSize: 11, color: AppColors.textSecondary),
                    ),
                  ],
                ),
              ],
            ),
            const SizedBox(height: 10),
            ClipRRect(
              borderRadius: BorderRadius.circular(4),
              child: LinearProgressIndicator(
                value: (levelPct / 100).clamp(0.0, 1.0),
                minHeight: 6,
                backgroundColor: AppColors.border,
                valueColor: AlwaysStoppedAnimation(levelColor),
              ),
            ),
            if (lastRefilled != null) ...[
              const SizedBox(height: 8),
              Row(
                children: [
                  Icon(Icons.update, size: 12, color: AppColors.textHint),
                  const SizedBox(width: 4),
                  Text(
                    'Last refilled: ${lastRefilled.split('T').first}',
                    style: const TextStyle(fontSize: 11, color: AppColors.textHint),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}
