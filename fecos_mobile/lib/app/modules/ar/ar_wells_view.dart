import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

class ArWellsView extends StatefulWidget {
  const ArWellsView({super.key});

  @override
  State<ArWellsView> createState() => _ArWellsViewState();
}

class _ArWellsViewState extends State<ArWellsView> {
  late Future<List<Map<String, dynamic>>> _future;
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
    final res = await dio.get<Map<String, dynamic>>('/wells', queryParameters: {'size': 500});
    final content = res.data!['data']['content'] as List? ?? [];
    return content.cast<Map<String, dynamic>>();
  }

  List<Map<String, dynamic>> _applySearch(List<Map<String, dynamic>> wells) {
    if (_search.isEmpty) return wells;
    final q = _search.toLowerCase();
    return wells.where((w) {
      final name = (w['name'] as String? ?? '').toLowerCase();
      final lease = (w['leaseName'] as String? ?? '').toLowerCase();
      final client = (w['clientName'] as String? ?? '').toLowerCase();
      return name.contains(q) || lease.contains(q) || client.contains(q);
    }).toList();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.surface,
      body: FutureBuilder<List<Map<String, dynamic>>>(
        future: _future,
        builder: (context, snap) {
          final allWells = snap.data ?? [];
          final wells = _applySearch(allWells);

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
                  'Wells',
                  style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
                ),
                bottom: PreferredSize(
                  preferredSize: const Size.fromHeight(52),
                  child: Container(
                    color: AppColors.primary,
                    padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
                    child: Container(
                      height: 36,
                      decoration: BoxDecoration(
                        color: AppColors.onPrimary.withValues(alpha: 0.12),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: TextField(
                        style: TextStyle(color: AppColors.onPrimary, fontSize: 13),
                        decoration: InputDecoration(
                          hintText: 'Search wells, lease, or client…',
                          hintStyle: TextStyle(color: AppColors.onPrimary.withValues(alpha: 0.5), fontSize: 13),
                          prefixIcon: Icon(Icons.search, color: AppColors.onPrimary.withValues(alpha: 0.6), size: 18),
                          border: InputBorder.none,
                          contentPadding: const EdgeInsets.symmetric(vertical: 8),
                        ),
                        onChanged: (v) => setState(() => _search = v),
                      ),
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
                      Text('Failed to load wells', style: TextStyle(color: AppColors.textSecondary)),
                      const SizedBox(height: 16),
                      OutlinedButton(
                        onPressed: () => setState(_load),
                        child: const Text('Retry'),
                      ),
                    ],
                  ),
                );
              }
              if (wells.isEmpty) {
                return Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(Icons.oil_barrel_outlined, size: 56, color: AppColors.textHint),
                      const SizedBox(height: 12),
                      Text(
                        allWells.isEmpty ? 'No wells found' : 'No wells match search',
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
                  itemCount: wells.length,
                  itemBuilder: (_, i) => _WellCard(well: wells[i]),
                ),
              );
            }),
          );
        },
      ),
    );
  }
}

class _WellCard extends StatelessWidget {
  const _WellCard({required this.well});
  final Map<String, dynamic> well;

  @override
  Widget build(BuildContext context) {
    final name = well['name'] as String? ?? 'Unnamed Well';
    final leaseName = well['leaseName'] as String? ?? well['lease'] as String? ?? '';
    final clientName = well['clientName'] as String? ?? '';
    final status = well['status'] as String? ?? '';
    final apiNum = well['apiNumber'] as String? ?? well['apiNum'] as String?;

    final isActive = status == 'ACTIVE' || status == 'IN_SERVICE';
    final statusColor = isActive ? AppColors.success : AppColors.textHint;
    final statusLabel = isActive ? 'Active' : status.isEmpty ? 'Unknown' : status;

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Left — colored dot indicating status
            Padding(
              padding: const EdgeInsets.only(top: 4, right: 10),
              child: Container(
                width: 10,
                height: 10,
                decoration: BoxDecoration(
                  color: statusColor,
                  shape: BoxShape.circle,
                ),
              ),
            ),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          name,
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                      ),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                        decoration: BoxDecoration(
                          color: statusColor.withValues(alpha: 0.1),
                          borderRadius: BorderRadius.circular(20),
                          border: Border.all(color: statusColor.withValues(alpha: 0.3)),
                        ),
                        child: Text(
                          statusLabel,
                          style: TextStyle(
                            fontSize: 10,
                            fontWeight: FontWeight.w700,
                            color: statusColor,
                          ),
                        ),
                      ),
                    ],
                  ),
                  if (leaseName.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(
                      leaseName,
                      style: const TextStyle(fontSize: 13, color: AppColors.textSecondary),
                    ),
                  ],
                  if (clientName.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(
                      clientName,
                      style: const TextStyle(fontSize: 12, color: AppColors.textHint),
                    ),
                  ],
                  if (apiNum != null) ...[
                    const SizedBox(height: 4),
                    Text(
                      'API: $apiNum',
                      style: const TextStyle(
                        fontSize: 11,
                        color: AppColors.textHint,
                        fontFamily: 'monospace',
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
