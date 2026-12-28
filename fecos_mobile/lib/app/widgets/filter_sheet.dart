import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/widgets/filter_status_grid.dart';

/// Standard filter bottom sheet shared by Visits and Routes (batch 6).
///
/// Layout is the conventional modal pattern: drag handle, title + close X, a
/// scrollable body (status single-select + date range), and a sticky Clear /
/// Apply footer pinned above the safe area — never inside the drag/scroll zone.
///
/// Semantics: status chips are [ChoiceChip]s (expose `selected`). Dates validate
/// From <= To; Apply is disabled while invalid.
///
/// Commit model: **Clear** resets the sheet's selections to defaults in place
/// (it does not commit or close). **Apply** commits the current selections via
/// [onApply] and closes. Dismissing (scrim / back / drag) discards any unapplied
/// change — nothing is committed until Apply.
class FilterSheet extends StatefulWidget {
  const FilterSheet({
    super.key,
    required this.title,
    required this.statusOptions,
    required this.initialStatus,
    required this.initialFrom,
    required this.initialTo,
    required this.onApply,
    this.statusLabel = 'Status',
    this.firstDate,
    this.lastDate,
  });

  final String title;

  /// Single-select options. Include the `null` key (default, e.g. "Any").
  final Map<String?, String> statusOptions;
  final String statusLabel;

  final String? initialStatus;
  final DateTime? initialFrom;
  final DateTime? initialTo;

  /// Commits the chosen filter. The caller closes nothing — the sheet pops itself.
  final void Function(String? status, DateTime? from, DateTime? to) onApply;

  final DateTime? firstDate;
  final DateTime? lastDate;

  @override
  State<FilterSheet> createState() => _FilterSheetState();
}

class _FilterSheetState extends State<FilterSheet> {
  String? _status;
  DateTime? _from;
  DateTime? _to;

  @override
  void initState() {
    super.initState();
    _status = widget.initialStatus;
    _from = widget.initialFrom;
    _to = widget.initialTo;
  }

  bool get _dateInvalid =>
      _from != null && _to != null && _dateOnly(_from!).isAfter(_dateOnly(_to!));

  static DateTime _dateOnly(DateTime d) => DateTime(d.year, d.month, d.day);

  Future<void> _pick(bool isFrom) async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: (isFrom ? _from : _to) ?? now,
      firstDate: widget.firstDate ?? DateTime(now.year - 2),
      lastDate: widget.lastDate ?? DateTime(now.year + 2),
    );
    if (picked == null) return;
    setState(() => isFrom ? _from = picked : _to = picked);
  }

  void _clear() => setState(() {
        _status = null;
        _from = null;
        _to = null;
      });

  void _apply() {
    if (_dateInvalid) return;
    widget.onApply(_status, _from, _to);
    Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    final maxH = MediaQuery.of(context).size.height * 0.85;
    return Container(
      decoration: const BoxDecoration(
        color: AppColors.surfaceCard,
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: SafeArea(
        top: false,
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: maxH),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              // Drag handle
              Container(
                width: 40,
                height: 4,
                margin: const EdgeInsets.only(top: 10, bottom: 10),
                decoration: BoxDecoration(
                    color: AppColors.border,
                    borderRadius: BorderRadius.circular(2)),
              ),
              // Title + close
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 0, 8, 8),
                child: Row(
                  children: [
                    Expanded(
                      child: Text(widget.title,
                          style: const TextStyle(
                              fontSize: 16,
                              fontWeight: FontWeight.w700,
                              color: AppColors.textPrimary)),
                    ),
                    IconButton(
                      icon: const Icon(Icons.close_rounded, size: 22),
                      tooltip: 'Close',
                      color: AppColors.textSecondary,
                      onPressed: () => Navigator.of(context).pop(),
                    ),
                  ],
                ),
              ),
              const Divider(height: 1, color: AppColors.border),
              // Scrollable body
              Flexible(
                child: SingleChildScrollView(
                  padding: const EdgeInsets.fromLTRB(20, 16, 20, 16),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      _sectionLabel(widget.statusLabel),
                      const SizedBox(height: 8),
                      FilterStatusGrid(
                        options: widget.statusOptions,
                        selected: _status,
                        onSelected: (k) => setState(() => _status = k),
                      ),
                      const SizedBox(height: 16),
                      _sectionLabel('Date range'),
                      const SizedBox(height: 8),
                      Row(
                        children: [
                          Expanded(
                            child: _dateBox(
                              'From',
                              _from,
                              () => _pick(true),
                              () => setState(() => _from = null),
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: _dateBox(
                              'To',
                              _to,
                              () => _pick(false),
                              () => setState(() => _to = null),
                            ),
                          ),
                        ],
                      ),
                      if (_dateInvalid) ...[
                        const SizedBox(height: 8),
                        Row(
                          children: [
                            const Icon(Icons.error_outline_rounded,
                                size: 15, color: AppColors.danger),
                            const SizedBox(width: 6),
                            Expanded(
                              child: Text(
                                'From date must be on or before To date',
                                style: const TextStyle(
                                    fontSize: 12, color: AppColors.danger),
                              ),
                            ),
                          ],
                        ),
                      ],
                    ],
                  ),
                ),
              ),
              // Sticky footer — above the safe area, outside the scroll zone.
              Container(
                decoration: const BoxDecoration(
                  border: Border(top: BorderSide(color: AppColors.border)),
                ),
                padding: const EdgeInsets.fromLTRB(20, 12, 20, 12),
                child: Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        onPressed: _clear,
                        style: OutlinedButton.styleFrom(
                          minimumSize: const Size(0, 48),
                          side: const BorderSide(color: AppColors.border),
                        ),
                        child: const Text('Clear',
                            style: TextStyle(color: AppColors.textSecondary)),
                      ),
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: ElevatedButton(
                        onPressed: _dateInvalid ? null : _apply,
                        style: ElevatedButton.styleFrom(
                          backgroundColor: AppColors.primary,
                          foregroundColor: Colors.white,
                          disabledBackgroundColor:
                              AppColors.primary.withValues(alpha: 0.4),
                          disabledForegroundColor: Colors.white70,
                          minimumSize: const Size(0, 48),
                        ),
                        child: const Text('Apply'),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _sectionLabel(String text) => Text(text,
      style: const TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w700,
          color: AppColors.textSecondary));

  Widget _dateBox(
    String label,
    DateTime? value,
    VoidCallback onTap,
    VoidCallback onClearDate,
  ) {
    final set = value != null;
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(10),
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 8, 10),
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: AppColors.border),
        ),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(label,
                      style: const TextStyle(
                          fontSize: 11, color: AppColors.textHint)),
                  const SizedBox(height: 2),
                  Text(set ? _fmt(value) : 'Any',
                      style: TextStyle(
                          fontSize: 13,
                          fontWeight: FontWeight.w600,
                          color:
                              set ? AppColors.textPrimary : AppColors.textHint)),
                ],
              ),
            ),
            // Clear-date affordance, only when a date is set.
            if (set)
              GestureDetector(
                onTap: onClearDate,
                behavior: HitTestBehavior.opaque,
                child: Semantics(
                  button: true,
                  label: 'Clear $label date',
                  child: const Padding(
                    padding: EdgeInsets.all(4),
                    child: Icon(Icons.close_rounded,
                        size: 16, color: AppColors.textHint),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }

  static const _months = [
    'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
    'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
  ];
  String _fmt(DateTime d) => '${_months[d.month - 1]} ${d.day}, ${d.year}';
}
