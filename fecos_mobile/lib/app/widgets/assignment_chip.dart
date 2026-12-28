import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/data/models/route_model.dart';
import 'package:fecos_mobile/app/modules/auth/controllers/auth_controller.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Who a job belongs to — kept visually consistent across Home / Routes cards.
enum AssignmentKind { you, unassigned, other }

/// Compact "Assigned to you / Unassigned — available / <name>" line.
/// Shared so every card reads identically. (batch 3, point 2)
class AssignmentChip extends StatelessWidget {
  const AssignmentChip({super.key, required this.kind, required this.text});

  final AssignmentKind kind;
  final String text;

  Color get _color => switch (kind) {
        AssignmentKind.you => AppColors.primary,
        AssignmentKind.unassigned => AppColors.warning,
        AssignmentKind.other => AppColors.textSecondary,
      };

  IconData get _icon => switch (kind) {
        AssignmentKind.you => Icons.person_rounded,
        AssignmentKind.unassigned => Icons.person_add_alt_1_rounded,
        AssignmentKind.other => Icons.person_outline_rounded,
      };

  @override
  Widget build(BuildContext context) => Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(_icon, size: 13, color: _color),
          const SizedBox(width: 5),
          Flexible(
            child: Text(text,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w600,
                    color: _color)),
          ),
        ],
      );
}

/// Derives the assignment chip for a route from the only field the model
/// carries — [RouteModel.driverName] — compared to the signed-in user. No new
/// data is invented: null/empty driver ⇒ unassigned, name match ⇒ "you",
/// otherwise the actual assignee name.
AssignmentChip routeAssignmentChip(RouteModel r) {
  final me = Get.isRegistered<AuthController>()
      ? Get.find<AuthController>().user.value?.name.trim()
      : null;
  final driver = r.driverName?.trim();
  if (driver == null || driver.isEmpty) {
    return const AssignmentChip(
        kind: AssignmentKind.unassigned, text: 'Unassigned — available');
  }
  if (me != null && me.isNotEmpty && driver.toLowerCase() == me.toLowerCase()) {
    return const AssignmentChip(kind: AssignmentKind.you, text: 'Assigned to you');
  }
  return AssignmentChip(kind: AssignmentKind.other, text: driver);
}
