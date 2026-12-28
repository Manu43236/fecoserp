import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// App-bar "Filter" action with an active-count badge (batch 6).
///
/// One clean semantics node ("Filter" or "Filter, N active") — [excludeSemantics]
/// collapses the inner icon/label so screen readers don't read duplicates. Meets
/// the 48dp minimum target and carries its own horizontal padding so sibling
/// actions aren't visually glued together.
class FilterBarButton extends StatelessWidget {
  const FilterBarButton({
    super.key,
    required this.activeCount,
    required this.onTap,
    this.label = 'Filter',
    this.foreground = Colors.white,
  });

  final int activeCount;
  final VoidCallback onTap;
  final String label;
  final Color foreground;

  @override
  Widget build(BuildContext context) {
    final active = activeCount > 0;
    return Semantics(
      button: true,
      label: active ? '$label, $activeCount active' : label,
      excludeSemantics: true,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 4),
        child: TextButton.icon(
          onPressed: onTap,
          icon: Icon(active ? Icons.filter_alt : Icons.filter_alt_outlined,
              size: 18),
          label: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(label),
              if (active) ...[
                const SizedBox(width: 6),
                Container(
                  constraints:
                      const BoxConstraints(minWidth: 18, minHeight: 18),
                  padding: const EdgeInsets.symmetric(horizontal: 5),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: Colors.white,
                    borderRadius: BorderRadius.circular(9),
                  ),
                  child: Text('$activeCount',
                      style: const TextStyle(
                          fontSize: 11,
                          fontWeight: FontWeight.w800,
                          color: AppColors.primary)),
                ),
              ],
            ],
          ),
          style: TextButton.styleFrom(
            foregroundColor: foreground,
            minimumSize: const Size(48, 48),
            padding: const EdgeInsets.symmetric(horizontal: 10),
          ),
        ),
      ),
    );
  }
}
