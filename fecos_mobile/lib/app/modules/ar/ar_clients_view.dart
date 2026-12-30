import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/models/client_model.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

class ArClientsView extends StatefulWidget {
  const ArClientsView({super.key});

  @override
  State<ArClientsView> createState() => _ArClientsViewState();
}

class _ArClientsViewState extends State<ArClientsView> {
  late Future<List<ClientModel>> _future;
  String _search = '';

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    _future = _fetch();
  }

  Future<List<ClientModel>> _fetch() async {
    final dio = Get.find<DioService>().dio;
    final res = await dio.get<Map<String, dynamic>>('/clients', queryParameters: {'size': 500});
    final content = res.data!['data']['content'] as List? ?? [];
    return content
        .map((e) => ClientModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  List<ClientModel> _applySearch(List<ClientModel> clients) {
    if (_search.isEmpty) return clients;
    final q = _search.toLowerCase();
    return clients.where((c) {
      return c.companyName.toLowerCase().contains(q) ||
          (c.contactName?.toLowerCase().contains(q) ?? false) ||
          (c.accountRepName?.toLowerCase().contains(q) ?? false);
    }).toList();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.surface,
      body: FutureBuilder<List<ClientModel>>(
        future: _future,
        builder: (context, snap) {
          final allClients = snap.data ?? [];
          final clients = _applySearch(allClients);

          return NestedScrollView(
            headerSliverBuilder: (_, _) => [
              SliverAppBar(
                pinned: true,
                backgroundColor: AppColors.dark,
                leading: IconButton(
                  icon: Icon(Icons.menu, color: AppColors.onDark),
                  onPressed: () => Get.find<ArShellController>().openDrawer(),
                ),
                title: const Text(
                  'Clients',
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
                          hintText: 'Search by name, contact, or rep…',
                          hintStyle: TextStyle(
                              color: AppColors.onPrimary.withValues(alpha: 0.5), fontSize: 13),
                          prefixIcon: Icon(Icons.search,
                              color: AppColors.onPrimary.withValues(alpha: 0.6), size: 18),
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
                      Text('Failed to load clients',
                          style: TextStyle(color: AppColors.textSecondary)),
                      const SizedBox(height: 16),
                      OutlinedButton(
                        onPressed: () => setState(_load),
                        child: const Text('Retry'),
                      ),
                    ],
                  ),
                );
              }
              if (clients.isEmpty) {
                return Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(Icons.business_outlined, size: 56, color: AppColors.textHint),
                      const SizedBox(height: 12),
                      Text(
                        allClients.isEmpty ? 'No clients found' : 'No clients match search',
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
                  itemCount: clients.length,
                  itemBuilder: (_, i) => _ClientCard(client: clients[i]),
                ),
              );
            }),
          );
        },
      ),
    );
  }
}

class _ClientCard extends StatelessWidget {
  const _ClientCard({required this.client});
  final ClientModel client;

  @override
  Widget build(BuildContext context) {
    final initials = client.companyName
        .split(' ')
        .take(2)
        .map((w) => w.isNotEmpty ? w[0].toUpperCase() : '')
        .join();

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
            Container(
              width: 42,
              height: 42,
              decoration: BoxDecoration(
                color: AppColors.primary.withValues(alpha: 0.1),
                borderRadius: BorderRadius.circular(10),
              ),
              child: Center(
                child: Text(
                  initials,
                  style: TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w700,
                    color: AppColors.primary,
                  ),
                ),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          client.companyName,
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                      ),
                      Container(
                        width: 8,
                        height: 8,
                        decoration: BoxDecoration(
                          color: client.isActive ? AppColors.success : AppColors.textHint,
                          shape: BoxShape.circle,
                        ),
                      ),
                    ],
                  ),
                  if (client.contactName != null) ...[
                    const SizedBox(height: 2),
                    Text(
                      client.contactName!,
                      style: const TextStyle(fontSize: 13, color: AppColors.textSecondary),
                    ),
                  ],
                  if (client.contactPhone != null) ...[
                    const SizedBox(height: 2),
                    Text(
                      client.contactPhone!,
                      style: const TextStyle(fontSize: 12, color: AppColors.textHint),
                    ),
                  ],
                  if (client.accountRepName != null) ...[
                    const SizedBox(height: 4),
                    Row(
                      children: [
                        Icon(Icons.person_outline, size: 12, color: AppColors.textHint),
                        const SizedBox(width: 3),
                        Text(
                          client.accountRepName!,
                          style: const TextStyle(fontSize: 11, color: AppColors.textHint),
                        ),
                      ],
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
