import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// One applied filter: a label and the action that removes it. (batch 7)
class AppliedFilter {
  const AppliedFilter({required this.label, required this.onRemove});
  final String label;
  final VoidCallback onRemove;
}

/// Horizontal row of applied-filter chips (one per status + one for the date
/// range) with a per-chip remove X and a trailing "Clear all". Shared by the
/// Visits and Routes filtered lists so both read identically. Renders nothing
/// when there are no active filters.
class AppliedFilterChips extends StatelessWidget {
  const AppliedFilterChips({
    super.key,
    required this.filters,
    required this.onClearAll,
  });

  final List<AppliedFilter> filters;
  final VoidCallback onClearAll;

  @override
  Widget build(BuildContext context) {
    if (filters.isEmpty) return const SizedBox.shrink();
    return Container(
      width: double.infinity,
      color: AppColors.surface,
      padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(
          children: [
            for (final f in filters) ...[_chip(f), const SizedBox(width: 8)],
            TextButton(
              onPressed: onClearAll,
              style: TextButton.styleFrom(
                foregroundColor: AppColors.primary,
                padding: const EdgeInsets.symmetric(horizontal: 8),
                minimumSize: const Size(0, 32),
                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
              ),
              child: const Text(
                'Clear all',
                style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _chip(AppliedFilter f) {
    return Container(
      padding: const EdgeInsets.fromLTRB(12, 6, 6, 6),
      decoration: BoxDecoration(
        color: AppColors.primary.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.primary.withValues(alpha: 0.3)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            f.label,
            style: const TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w700,
              color: AppColors.primary,
            ),
          ),
          const SizedBox(width: 4),
          GestureDetector(
            onTap: f.onRemove,
            behavior: HitTestBehavior.opaque,
            child: Semantics(
              button: true,
              label: 'Remove ${f.label} filter',
              child: const Icon(
                Icons.close_rounded,
                size: 15,
                color: AppColors.primary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
