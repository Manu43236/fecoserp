import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Icon-led status chip for the always-visible filter bar under the app bar.
/// Shared by Visits and Routes so both screens read identically (point 2).
class InlineFilterChip extends StatelessWidget {
  const InlineFilterChip({
    super.key,
    required this.label,
    required this.icon,
    required this.selected,
    required this.onTap,
    this.accent,
  });

  final String label;
  final IconData icon;
  final bool selected;
  final VoidCallback onTap;

  /// Overrides the selected tint (e.g. amber for "Overdue").
  final Color? accent;

  @override
  Widget build(BuildContext context) {
    final color = accent ?? AppColors.primary;
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: Semantics(
        button: true,
        selected: selected,
        label: label,
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(20),
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
            decoration: BoxDecoration(
              color: selected ? color : AppColors.surfaceCard,
              borderRadius: BorderRadius.circular(20),
              border: Border.all(
                  color: selected ? color : AppColors.border),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(icon,
                    size: 14,
                    color: selected ? Colors.white : color),
                const SizedBox(width: 5),
                Text(label,
                    style: TextStyle(
                      fontSize: 12.5,
                      fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                      color: selected ? Colors.white : AppColors.textSecondary,
                    )),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
