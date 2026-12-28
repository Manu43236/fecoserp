import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Two-column grid of single-select status chips, shared by the Visits and
/// Routes filter sheets so both read identically (P1-3) and the Date range +
/// Clear/Apply controls stay visible without the sheet growing tall (P2-3).
class FilterStatusGrid extends StatelessWidget {
  const FilterStatusGrid({
    super.key,
    required this.options,
    required this.selected,
    required this.onSelected,
  });

  final Map<String?, String> options;
  final String? selected;
  final ValueChanged<String?> onSelected;

  @override
  Widget build(BuildContext context) {
    final entries = options.entries.toList();
    final rows = <Widget>[];
    for (var i = 0; i < entries.length; i += 2) {
      final hasSecond = i + 1 < entries.length;
      rows.add(Padding(
        padding: EdgeInsets.only(bottom: i + 2 < entries.length ? 8 : 0),
        child: Row(
          children: [
            Expanded(child: _chip(entries[i])),
            const SizedBox(width: 8),
            Expanded(
              child: hasSecond
                  ? _chip(entries[i + 1])
                  : const SizedBox.shrink(),
            ),
          ],
        ),
      ));
    }
    return Column(mainAxisSize: MainAxisSize.min, children: rows);
  }

  Widget _chip(MapEntry<String?, String> e) {
    final isSelected = selected == e.key;
    return ChoiceChip(
      label: Text(e.value),
      selected: isSelected,
      onSelected: (_) => onSelected(e.key),
      selectedColor: AppColors.primary,
      backgroundColor: AppColors.surface,
      labelStyle: TextStyle(
        fontSize: 12,
        color: isSelected ? Colors.white : AppColors.textSecondary,
        fontWeight: isSelected ? FontWeight.w700 : FontWeight.normal,
      ),
      showCheckmark: false,
    );
  }
}
