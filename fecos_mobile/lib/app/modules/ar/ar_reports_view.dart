import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:printing/printing.dart';
import 'package:dio/dio.dart' as dio_opts;
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/data/services/dio_service.dart';
import 'package:fecos_mobile/app/data/models/client_model.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';

// ── Constants ─────────────────────────────────────────────────────────────────

const _reportTypes = [
  _ReportTypeMeta(value: 'MONTHLY_COST',       label: 'Monthly Cost Summary',    needsClient: true,  hasPeriod: true),
  _ReportTypeMeta(value: 'SERVICE_VISIT_COPY', label: 'Service Report Copy',     needsClient: true,  hasPeriod: true),
  _ReportTypeMeta(value: 'LAB_ANALYSIS',       label: 'Lab Analysis Report',     needsClient: true,  hasPeriod: true),
  _ReportTypeMeta(value: 'PIPELINE_TREATING',  label: 'Pipeline Treating Report',needsClient: true,  hasPeriod: true),
  _ReportTypeMeta(value: 'DOT_AUDIT',          label: 'DOT Audit Report',        needsClient: false, hasPeriod: false),
];

const _months = [
  'January','February','March','April','May','June',
  'July','August','September','October','November','December',
];

class _ReportTypeMeta {
  const _ReportTypeMeta({
    required this.value,
    required this.label,
    required this.needsClient,
    required this.hasPeriod,
  });
  final String value;
  final String label;
  final bool needsClient;
  final bool hasPeriod;
}

// ── Main view ─────────────────────────────────────────────────────────────────

class ArReportsView extends StatefulWidget {
  const ArReportsView({super.key});

  @override
  State<ArReportsView> createState() => _ArReportsViewState();
}

class _ArReportsViewState extends State<ArReportsView>
    with SingleTickerProviderStateMixin {
  late final TabController _tab;

  @override
  void initState() {
    super.initState();
    _tab = TabController(length: 2, vsync: this);
  }

  @override
  void dispose() {
    _tab.dispose();
    super.dispose();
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
              'Reports',
              style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700),
            ),
            bottom: TabBar(
              controller: _tab,
              indicatorColor: Colors.white,
              indicatorWeight: 2,
              labelColor: Colors.white,
              unselectedLabelColor: Colors.white60,
              labelStyle: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600),
              unselectedLabelStyle: const TextStyle(fontSize: 13),
              tabs: const [
                Tab(text: 'General'),
                Tab(text: 'Business'),
              ],
            ),
          ),
        ],
        body: TabBarView(
          controller: _tab,
          children: const [
            _GeneralTab(),
            _BusinessTab(),
          ],
        ),
      ),
    );
  }
}

// ── General tab ───────────────────────────────────────────────────────────────

class _GeneralTab extends StatelessWidget {
  const _GeneralTab();

  static const _categories = [
    _Category(
      label: 'Service Visits',
      icon: Icons.engineering_outlined,
      path: '/reports/general/service-visits',
      filename: 'service-visits.pdf',
    ),
    _Category(
      label: 'Deliveries',
      icon: Icons.local_shipping_outlined,
      path: '/reports/general/deliveries',
      filename: 'deliveries.pdf',
    ),
    _Category(
      label: 'Lab Results',
      icon: Icons.science_outlined,
      path: '/reports/general/lab-results',
      filename: 'lab-results.pdf',
    ),
    _Category(
      label: 'Field Activity',
      icon: Icons.map_outlined,
      path: '/reports/general/field-activity',
      filename: 'field-activity.pdf',
    ),
  ];

  @override
  Widget build(BuildContext context) {
    return ListView.separated(
      padding: const EdgeInsets.all(16),
      itemCount: _categories.length,
      separatorBuilder: (_, __) => const SizedBox(height: 10),
      itemBuilder: (_, i) => _CategoryCard(cat: _categories[i]),
    );
  }
}

class _Category {
  const _Category({
    required this.label,
    required this.icon,
    required this.path,
    required this.filename,
  });
  final String label;
  final IconData icon;
  final String path;
  final String filename;
}

class _CategoryCard extends StatefulWidget {
  const _CategoryCard({required this.cat});
  final _Category cat;

  @override
  State<_CategoryCard> createState() => _CategoryCardState();
}

class _CategoryCardState extends State<_CategoryCard> {
  DateTime? _from;
  DateTime? _to;
  bool _downloading = false;

  Future<void> _pick(bool isFrom) async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: isFrom ? (_from ?? now) : (_to ?? now),
      firstDate: DateTime(2020),
      lastDate: now,
      builder: (ctx, child) => Theme(
        data: Theme.of(ctx).copyWith(
          colorScheme: ColorScheme.light(primary: AppColors.primary),
        ),
        child: child!,
      ),
    );
    if (picked == null) return;
    setState(() {
      if (isFrom) _from = picked;
      else _to = picked;
    });
  }

  Future<void> _download() async {
    setState(() => _downloading = true);
    try {
      final dio = Get.find<DioService>().dio;
      final params = <String, dynamic>{'format': 'pdf'};
      if (_from != null) params['from'] = _fmt(_from!);
      if (_to != null) params['to'] = _fmt(_to!);

      final res = await dio.get<List<int>>(
        widget.cat.path,
        queryParameters: params,
        options: dio_opts.Options(responseType: dio_opts.ResponseType.bytes),
      );
      if (res.data == null) throw Exception('Empty response');
      await Printing.sharePdf(
        bytes: Uint8List.fromList(res.data!),
        filename: widget.cat.filename,
      );
    } on Exception {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Download failed')),
        );
      }
    } finally {
      if (mounted) setState(() => _downloading = false);
    }
  }

  String _fmt(DateTime d) =>
      '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  String _fmtDisplay(DateTime d) =>
      '${_months[d.month - 1].substring(0, 3)} ${d.day}, ${d.year}';

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 38,
                height: 38,
                decoration: BoxDecoration(
                  color: AppColors.primary.withValues(alpha: 0.1),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Icon(widget.cat.icon, size: 20, color: AppColors.primary),
              ),
              const SizedBox(width: 10),
              Text(
                widget.cat.label,
                style: const TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.w700,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: _DateChip(
                  label: _from != null ? _fmtDisplay(_from!) : 'From date',
                  hasValue: _from != null,
                  onTap: () => _pick(true),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: _DateChip(
                  label: _to != null ? _fmtDisplay(_to!) : 'To date',
                  hasValue: _to != null,
                  onTap: () => _pick(false),
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: ElevatedButton.icon(
              onPressed: _downloading ? null : _download,
              style: ElevatedButton.styleFrom(
                backgroundColor: AppColors.primary,
                foregroundColor: AppColors.onPrimary,
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(8),
                ),
                padding: const EdgeInsets.symmetric(vertical: 10),
              ),
              icon: _downloading
                  ? const SizedBox(
                      width: 16, height: 16,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        valueColor: AlwaysStoppedAnimation(Colors.white),
                      ),
                    )
                  : const Icon(Icons.picture_as_pdf_outlined, size: 18),
              label: Text(_downloading ? 'Downloading…' : 'Download PDF'),
            ),
          ),
        ],
      ),
    );
  }
}

class _DateChip extends StatelessWidget {
  const _DateChip({
    required this.label,
    required this.hasValue,
    required this.onTap,
  });
  final String label;
  final bool hasValue;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          decoration: BoxDecoration(
            color: hasValue
                ? AppColors.primary.withValues(alpha: 0.08)
                : AppColors.surface,
            borderRadius: BorderRadius.circular(8),
            border: Border.all(
              color: hasValue ? AppColors.primary.withValues(alpha: 0.3) : AppColors.border,
            ),
          ),
          child: Row(
            children: [
              Icon(
                Icons.calendar_today,
                size: 13,
                color: hasValue ? AppColors.primary : AppColors.textHint,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  label,
                  style: TextStyle(
                    fontSize: 12,
                    color: hasValue ? AppColors.primary : AppColors.textHint,
                    fontWeight: hasValue ? FontWeight.w600 : FontWeight.normal,
                  ),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ],
          ),
        ),
      );
}

// ── Business tab ──────────────────────────────────────────────────────────────

class _BusinessTab extends StatefulWidget {
  const _BusinessTab();

  @override
  State<_BusinessTab> createState() => _BusinessTabState();
}

class _BusinessTabState extends State<_BusinessTab> {
  late Future<List<Map<String, dynamic>>> _future;
  final _downloading = <String>{};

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
    final res = await dio.get<Map<String, dynamic>>(
      '/reports/business',
      queryParameters: {'size': 50},
    );
    final content = res.data!['data']['content'] as List? ?? [];
    return content.cast<Map<String, dynamic>>();
  }

  Future<void> _downloadPdf(Map<String, dynamic> report) async {
    final id = report['id'] as String;
    final label = (report['reportTypeLabel'] as String? ?? 'report')
        .replaceAll(' ', '-')
        .toLowerCase();
    setState(() => _downloading.add(id));
    try {
      final dio = Get.find<DioService>().dio;
      final res = await dio.get<List<int>>(
        '/reports/business/$id/download',
        options: dio_opts.Options(responseType: dio_opts.ResponseType.bytes),
      );
      if (res.data == null) throw Exception('Empty');
      await Printing.sharePdf(
        bytes: Uint8List.fromList(res.data!),
        filename: '$label.pdf',
      );
    } on Exception {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Download failed')),
        );
      }
    } finally {
      if (mounted) setState(() => _downloading.remove(id));
    }
  }

  Future<void> _markSent(String id) async {
    try {
      final dio = Get.find<DioService>().dio;
      await dio.put<Map<String, dynamic>>('/reports/business/$id/mark-sent');
      setState(_load);
    } on Exception {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Failed to mark as sent')),
        );
      }
    }
  }

  void _openGenerateSheet() {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => _GenerateSheet(onGenerated: () => setState(_load)),
    );
  }

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<Map<String, dynamic>>>(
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
                Text('Failed to load reports',
                    style: TextStyle(color: AppColors.textSecondary)),
                const SizedBox(height: 16),
                OutlinedButton(
                    onPressed: () => setState(_load),
                    child: const Text('Retry')),
              ],
            ),
          );
        }

        final reports = snap.data ?? [];

        return Stack(
          children: [
            reports.isEmpty
                ? Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(Icons.bar_chart_outlined,
                            size: 56, color: AppColors.textHint),
                        const SizedBox(height: 12),
                        const Text(
                          'No reports yet',
                          style: TextStyle(
                              fontWeight: FontWeight.w700,
                              color: AppColors.textPrimary),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          'Generate your first client-facing report.',
                          style: TextStyle(color: AppColors.textSecondary),
                        ),
                        const SizedBox(height: 20),
                        ElevatedButton.icon(
                          onPressed: _openGenerateSheet,
                          style: ElevatedButton.styleFrom(
                            backgroundColor: AppColors.primary,
                            foregroundColor: AppColors.onPrimary,
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(8),
                            ),
                          ),
                          icon: const Icon(Icons.add, size: 18),
                          label: const Text('Generate Report'),
                        ),
                      ],
                    ),
                  )
                : RefreshIndicator(
                    color: AppColors.primary,
                    onRefresh: () async => setState(_load),
                    child: ListView.builder(
                      padding: const EdgeInsets.fromLTRB(16, 16, 16, 90),
                      itemCount: reports.length,
                      itemBuilder: (_, i) => _BusinessReportCard(
                        report: reports[i],
                        isDownloading: _downloading.contains(reports[i]['id']),
                        onDownload: () => _downloadPdf(reports[i]),
                        onMarkSent: reports[i]['status'] == 'READY'
                            ? () => _markSent(reports[i]['id'] as String)
                            : null,
                      ),
                    ),
                  ),

            // FAB
            Positioned(
              right: 16,
              bottom: 16,
              child: FloatingActionButton.extended(
                onPressed: _openGenerateSheet,
                backgroundColor: AppColors.primary,
                foregroundColor: AppColors.onPrimary,
                icon: const Icon(Icons.add),
                label: const Text(
                  'Generate',
                  style: TextStyle(fontWeight: FontWeight.w700),
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

class _BusinessReportCard extends StatelessWidget {
  const _BusinessReportCard({
    required this.report,
    required this.isDownloading,
    required this.onDownload,
    required this.onMarkSent,
  });

  final Map<String, dynamic> report;
  final bool isDownloading;
  final VoidCallback onDownload;
  final VoidCallback? onMarkSent;

  @override
  Widget build(BuildContext context) {
    final label = report['reportTypeLabel'] as String? ?? '';
    final clientName = report['clientName'] as String?;
    final period = report['period'] as String?;
    final status = report['status'] as String? ?? '';
    final generatedBy = report['generatedByName'] as String? ?? '';
    final createdAt = report['createdAt'] as String? ?? '';
    final dateDisplay = createdAt.isNotEmpty
        ? createdAt.split('T').first
        : '';

    final isReady = status == 'READY';

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      decoration: BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  label,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w700,
                    color: AppColors.textPrimary,
                  ),
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                decoration: BoxDecoration(
                  color: isReady
                      ? AppColors.info.withValues(alpha: 0.1)
                      : AppColors.success.withValues(alpha: 0.1),
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(
                    color: isReady
                        ? AppColors.info.withValues(alpha: 0.3)
                        : AppColors.success.withValues(alpha: 0.3),
                  ),
                ),
                child: Text(
                  status,
                  style: TextStyle(
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                    color: isReady ? AppColors.info : AppColors.success,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Wrap(
            spacing: 12,
            runSpacing: 2,
            children: [
              if (clientName != null)
                _Meta(icon: Icons.business_outlined, text: clientName),
              if (period != null)
                _Meta(icon: Icons.calendar_today, text: period),
              _Meta(icon: Icons.person_outline, text: generatedBy),
              if (dateDisplay.isNotEmpty)
                _Meta(icon: Icons.access_time, text: dateDisplay),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: isDownloading ? null : onDownload,
                  style: OutlinedButton.styleFrom(
                    foregroundColor: AppColors.primary,
                    side: BorderSide(color: AppColors.primary.withValues(alpha: 0.4)),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(8),
                    ),
                    padding: const EdgeInsets.symmetric(vertical: 8),
                  ),
                  icon: isDownloading
                      ? SizedBox(
                          width: 14, height: 14,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: AppColors.primary,
                          ),
                        )
                      : const Icon(Icons.picture_as_pdf_outlined, size: 16),
                  label: Text(isDownloading ? 'Downloading…' : 'PDF'),
                ),
              ),
              if (onMarkSent != null) ...[
                const SizedBox(width: 8),
                Expanded(
                  child: ElevatedButton.icon(
                    onPressed: onMarkSent,
                    style: ElevatedButton.styleFrom(
                      backgroundColor: AppColors.success,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(8),
                      ),
                      padding: const EdgeInsets.symmetric(vertical: 8),
                    ),
                    icon: const Icon(Icons.send_outlined, size: 16),
                    label: const Text('Mark Sent'),
                  ),
                ),
              ],
            ],
          ),
        ],
      ),
    );
  }
}

class _Meta extends StatelessWidget {
  const _Meta({required this.icon, required this.text});
  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) => Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 12, color: AppColors.textHint),
          const SizedBox(width: 3),
          Text(text, style: const TextStyle(fontSize: 12, color: AppColors.textSecondary)),
        ],
      );
}

// ── Generate Report bottom sheet ──────────────────────────────────────────────

class _GenerateSheet extends StatefulWidget {
  const _GenerateSheet({required this.onGenerated});
  final VoidCallback onGenerated;

  @override
  State<_GenerateSheet> createState() => _GenerateSheetState();
}

class _GenerateSheetState extends State<_GenerateSheet> {
  String? _reportType;
  String? _clientId;
  int _month = DateTime.now().month;
  int _year = DateTime.now().year;
  bool _loading = false;

  late Future<List<ClientModel>> _clientsFuture;

  @override
  void initState() {
    super.initState();
    _clientsFuture = _fetchClients();
  }

  Future<List<ClientModel>> _fetchClients() async {
    final dio = Get.find<DioService>().dio;
    final res = await dio.get<Map<String, dynamic>>(
        '/clients', queryParameters: {'size': 500});
    final content = res.data!['data']['content'] as List? ?? [];
    return content
        .map((e) => ClientModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  _ReportTypeMeta? get _selectedMeta =>
      _reportTypes.where((t) => t.value == _reportType).firstOrNull;

  bool get _canSubmit {
    if (_reportType == null) return false;
    final meta = _selectedMeta;
    if (meta == null) return false;
    if (meta.needsClient && _clientId == null) return false;
    return true;
  }

  Future<void> _submit() async {
    setState(() => _loading = true);
    try {
      final dio = Get.find<DioService>().dio;
      final body = <String, dynamic>{
        'reportType': _reportType,
        if (_selectedMeta?.needsClient == true) 'clientId': _clientId,
        if (_selectedMeta?.hasPeriod == true) ...{
          'periodMonth': _month,
          'periodYear': _year,
        },
      };
      await dio.post<Map<String, dynamic>>('/reports/business/generate', data: body);
      if (mounted) {
        Navigator.of(context).pop();
        widget.onGenerated();
      }
    } on Exception {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Failed to generate report')),
        );
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final meta = _selectedMeta;
    final years = [_year, _year - 1, _year - 2];

    return DraggableScrollableSheet(
      initialChildSize: 0.7,
      minChildSize: 0.5,
      maxChildSize: 0.95,
      builder: (_, scrollCtrl) => Container(
        decoration: const BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
        ),
        child: Column(
          children: [
            // Drag handle
            Container(
              margin: const EdgeInsets.only(top: 10),
              width: 36,
              height: 4,
              decoration: BoxDecoration(
                color: AppColors.border,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
            // Header
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 14, 20, 10),
              child: Row(
                children: [
                  const Expanded(
                    child: Text(
                      'Generate Business Report',
                      style: TextStyle(
                        fontSize: 16,
                        fontWeight: FontWeight.w700,
                        color: AppColors.textPrimary,
                      ),
                    ),
                  ),
                  IconButton(
                    icon: const Icon(Icons.close, size: 20),
                    onPressed: () => Navigator.of(context).pop(),
                    padding: EdgeInsets.zero,
                    color: AppColors.textSecondary,
                  ),
                ],
              ),
            ),
            const Divider(height: 1),
            // Form
            Expanded(
              child: ListView(
                controller: scrollCtrl,
                padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
                children: [
                  // Report type
                  _Label('Report Type'),
                  const SizedBox(height: 6),
                  DropdownButtonFormField<String>(
                    value: _reportType,
                    hint: const Text('Select report type…'),
                    decoration: _inputDeco(),
                    items: _reportTypes.map((t) => DropdownMenuItem(
                      value: t.value,
                      child: Text(t.label, style: const TextStyle(fontSize: 14)),
                    )).toList(),
                    onChanged: (v) => setState(() {
                      _reportType = v;
                      _clientId = null;
                    }),
                  ),

                  if (meta != null) ...[
                    // Client
                    if (meta.needsClient) ...[
                      const SizedBox(height: 16),
                      _Label('Client'),
                      const SizedBox(height: 6),
                      FutureBuilder<List<ClientModel>>(
                        future: _clientsFuture,
                        builder: (_, snap) {
                          final clients = snap.data ?? [];
                          return DropdownButtonFormField<String>(
                            value: _clientId,
                            hint: const Text('Select client…'),
                            decoration: _inputDeco(),
                            items: clients.map((c) => DropdownMenuItem(
                              value: c.id,
                              child: Text(c.companyName,
                                  style: const TextStyle(fontSize: 14)),
                            )).toList(),
                            onChanged: (v) => setState(() => _clientId = v),
                          );
                        },
                      ),
                    ],

                    // Period
                    if (meta.hasPeriod) ...[
                      const SizedBox(height: 16),
                      _Label('Period'),
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          Expanded(
                            flex: 3,
                            child: DropdownButtonFormField<int>(
                              value: _month,
                              decoration: _inputDeco(),
                              items: List.generate(12, (i) => DropdownMenuItem(
                                value: i + 1,
                                child: Text(_months[i],
                                    style: const TextStyle(fontSize: 14)),
                              )),
                              onChanged: (v) => setState(() => _month = v!),
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            flex: 2,
                            child: DropdownButtonFormField<int>(
                              value: _year,
                              decoration: _inputDeco(),
                              items: years.map((y) => DropdownMenuItem(
                                value: y,
                                child: Text('$y',
                                    style: const TextStyle(fontSize: 14)),
                              )).toList(),
                              onChanged: (v) => setState(() => _year = v!),
                            ),
                          ),
                        ],
                      ),
                    ],

                    // Info
                    const SizedBox(height: 16),
                    Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: AppColors.info.withValues(alpha: 0.08),
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(
                            color: AppColors.info.withValues(alpha: 0.2)),
                      ),
                      child: Text(
                        meta.needsClient
                            ? 'Pulls all data for the selected client and period. Download the PDF anytime from the list.'
                            : 'Pulls compliance data for all routes. Download the PDF anytime from the list.',
                        style: TextStyle(
                            fontSize: 12, color: AppColors.info),
                      ),
                    ),
                  ],

                  const SizedBox(height: 24),
                  SizedBox(
                    width: double.infinity,
                    child: ElevatedButton(
                      onPressed: (_canSubmit && !_loading) ? _submit : null,
                      style: ElevatedButton.styleFrom(
                        backgroundColor: AppColors.primary,
                        foregroundColor: AppColors.onPrimary,
                        disabledBackgroundColor: AppColors.border,
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(10),
                        ),
                        padding: const EdgeInsets.symmetric(vertical: 14),
                      ),
                      child: _loading
                          ? const SizedBox(
                              width: 20, height: 20,
                              child: CircularProgressIndicator(
                                strokeWidth: 2,
                                valueColor:
                                    AlwaysStoppedAnimation(Colors.white),
                              ),
                            )
                          : const Text(
                              'Generate Report',
                              style: TextStyle(
                                fontWeight: FontWeight.w700,
                                fontSize: 15,
                              ),
                            ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

InputDecoration _inputDeco() => InputDecoration(
      filled: true,
      fillColor: AppColors.surface,
      contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: BorderSide(color: AppColors.border),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: BorderSide(color: AppColors.border),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: BorderSide(color: AppColors.primary),
      ),
    );

class _Label extends StatelessWidget {
  const _Label(this.text);
  final String text;

  @override
  Widget build(BuildContext context) => Text(
        text,
        style: const TextStyle(
          fontSize: 13,
          fontWeight: FontWeight.w600,
          color: AppColors.textPrimary,
        ),
      );
}
