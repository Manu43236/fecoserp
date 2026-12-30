import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Right slide-over filter drawer shared by Visits and Routes (batch 7).
///
/// Myntra-style: an 85%-width panel that slides in from the right over a scrim,
/// with a sticky header (title + close X), a scrollable body (multi-select
/// status checkboxes + a From/To date range) and a sticky Clear / Apply footer.
///
/// Status is **multi-select**. The committed set excludes the "Any" sentinel —
/// an empty set means "Any" (no status constraint). Selecting any concrete
/// status unchecks "Any"; checking "Any" clears the set. [onApply] receives the
/// set of selected keys (never containing `ANY`).
///
/// Commit model: **Clear** resets the draft to defaults in place (no commit,
/// no close). **Apply** commits via [onApply] and closes. Dismissing discards
/// the draft. The scrim is intentionally non-dismissible — only the X (or system
/// back) closes the drawer (global drawer rule).
class FilterSheet extends StatefulWidget {
  const FilterSheet({
    super.key,
    required this.statusOptions,
    required this.initialStatuses,
    required this.initialFrom,
    required this.initialTo,
    required this.onApply,
    this.title = 'Filters',
    this.statusLabel = 'Status',
    this.firstDate,
    this.lastDate,
  });

  /// Selectable keys in display order (e.g. `OVERDUE`, `SCHEDULED`, …). The
  /// "Any" row is rendered by the sheet itself and is not part of this map.
  final Map<String, String> statusOptions;
  final String statusLabel;
  final String title;

  final Set<String> initialStatuses;
  final DateTime? initialFrom;
  final DateTime? initialTo;

  /// Commits the chosen filter. The sheet pops itself after calling this.
  final void Function(Set<String> statuses, DateTime? from, DateTime? to)
  onApply;

  final DateTime? firstDate;
  final DateTime? lastDate;

  @override
  State<FilterSheet> createState() => _FilterSheetState();

  /// Presents the drawer as a right slide-over with a scrim. Non-dismissible on
  /// scrim tap — only the X or system back closes it.
  static Future<void> show(
    BuildContext context, {
    required Map<String, String> statusOptions,
    required Set<String> initialStatuses,
    required DateTime? initialFrom,
    required DateTime? initialTo,
    required void Function(Set<String> statuses, DateTime? from, DateTime? to)
    onApply,
    String title = 'Filters',
    String statusLabel = 'Status',
    DateTime? firstDate,
    DateTime? lastDate,
  }) {
    return showGeneralDialog<void>(
      context: context,
      barrierDismissible: false,
      barrierLabel: 'Filters',
      barrierColor: Colors.black54,
      transitionDuration: const Duration(milliseconds: 240),
      pageBuilder: (_, _, _) => Align(
        alignment: Alignment.centerRight,
        child: FractionallySizedBox(
          widthFactor: 0.85,
          heightFactor: 1,
          child: Material(
            color: AppColors.surfaceCard,
            child: FilterSheet(
              statusOptions: statusOptions,
              initialStatuses: initialStatuses,
              initialFrom: initialFrom,
              initialTo: initialTo,
              onApply: onApply,
              title: title,
              statusLabel: statusLabel,
              firstDate: firstDate,
              lastDate: lastDate,
            ),
          ),
        ),
      ),
      transitionBuilder: (_, anim, _, child) => SlideTransition(
        position: Tween<Offset>(
          begin: const Offset(1, 0),
          end: Offset.zero,
        ).animate(CurvedAnimation(parent: anim, curve: Curves.easeOutCubic)),
        child: child,
      ),
    );
  }
}

class _FilterSheetState extends State<FilterSheet> {
  late Set<String> _statuses;
  DateTime? _from;
  DateTime? _to;

  @override
  void initState() {
    super.initState();
    _statuses = {...widget.initialStatuses};
    _from = widget.initialFrom;
    _to = widget.initialTo;
  }

  bool get _dateInvalid =>
      _from != null &&
      _to != null &&
      _dateOnly(_from!).isAfter(_dateOnly(_to!));

  static DateTime _dateOnly(DateTime d) => DateTime(d.year, d.month, d.day);

  void _toggle(String key, bool on) => setState(() {
    _statuses = on ? {..._statuses, key} : ({..._statuses}..remove(key));
  });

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
    _statuses = {};
    _from = null;
    _to = null;
  });

  void _apply() {
    if (_dateInvalid) return;
    widget.onApply(_statuses, _from, _to);
    Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Column(
        children: [
          // Sticky header — title + close X.
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 8, 8, 8),
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    widget.title,
                    style: const TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.w700,
                      color: AppColors.textPrimary,
                    ),
                  ),
                ),
                IconButton(
                  icon: const Icon(Icons.close_rounded, size: 24),
                  tooltip: 'Close',
                  color: AppColors.textSecondary,
                  onPressed: () => Navigator.of(context).pop(),
                ),
              ],
            ),
          ),
          const Divider(height: 1, color: AppColors.border),
          // Scrollable body.
          Expanded(
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(20, 16, 20, 16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  _sectionLabel(widget.statusLabel),
                  const SizedBox(height: 4),
                  // "Any" = empty set; checked when nothing is selected.
                  _checkRow('Any', _statuses.isEmpty, (on) {
                    if (on) setState(() => _statuses = {});
                  }),
                  for (final e in widget.statusOptions.entries)
                    _checkRow(
                      e.value,
                      _statuses.contains(e.key),
                      (on) => _toggle(e.key, on),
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
                        const Icon(
                          Icons.error_outline_rounded,
                          size: 15,
                          color: AppColors.danger,
                        ),
                        const SizedBox(width: 6),
                        const Expanded(
                          child: Text(
                            'From date must be on or before To date',
                            style: TextStyle(
                              fontSize: 12,
                              color: AppColors.danger,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ],
                ],
              ),
            ),
          ),
          // Sticky footer — Clear / Apply.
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
                    child: const Text(
                      'Clear',
                      style: TextStyle(color: AppColors.textSecondary),
                    ),
                  ),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: ElevatedButton(
                    onPressed: _dateInvalid ? null : _apply,
                    style: ElevatedButton.styleFrom(
                      backgroundColor: AppColors.primary,
                      foregroundColor: AppColors.onPrimary,
                      disabledBackgroundColor: AppColors.primary.withValues(
                        alpha: 0.4,
                      ),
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
    );
  }

  Widget _sectionLabel(String text) => Text(
    text,
    style: const TextStyle(
      fontSize: 12,
      fontWeight: FontWeight.w700,
      color: AppColors.textSecondary,
    ),
  );

  Widget _checkRow(String label, bool checked, ValueChanged<bool> onChanged) {
    return CheckboxListTile(
      value: checked,
      onChanged: (v) => onChanged(v ?? false),
      title: Text(
        label,
        style: const TextStyle(
          fontSize: 14,
          fontWeight: FontWeight.w600,
          color: AppColors.textPrimary,
        ),
      ),
      activeColor: AppColors.primary,
      controlAffinity: ListTileControlAffinity.leading,
      dense: true,
      contentPadding: EdgeInsets.zero,
      visualDensity: VisualDensity.compact,
    );
  }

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
                  Text(
                    label,
                    style: const TextStyle(
                      fontSize: 11,
                      color: AppColors.textHint,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    set ? _fmt(value) : 'Any date',
                    style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: set ? AppColors.textPrimary : AppColors.textHint,
                    ),
                  ),
                ],
              ),
            ),
            if (set)
              GestureDetector(
                onTap: onClearDate,
                behavior: HitTestBehavior.opaque,
                child: Semantics(
                  button: true,
                  label: 'Clear $label date',
                  child: const Padding(
                    padding: EdgeInsets.all(4),
                    child: Icon(
                      Icons.close_rounded,
                      size: 16,
                      color: AppColors.textHint,
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }

  static const _months = [
    'Jan',
    'Feb',
    'Mar',
    'Apr',
    'May',
    'Jun',
    'Jul',
    'Aug',
    'Sep',
    'Oct',
    'Nov',
    'Dec',
  ];
  String _fmt(DateTime d) => '${_months[d.month - 1]} ${d.day}, ${d.year}';
}
