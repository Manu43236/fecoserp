import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/widgets/brand_mark.dart';
import 'package:fecos_mobile/app/modules/auth/controllers/auth_controller.dart';
import 'package:fecos_mobile/app/modules/home/controllers/home_controller.dart';
import 'package:fecos_mobile/app/modules/home/views/home_view.dart';
import 'package:fecos_mobile/app/modules/ar_portfolio/views/ar_portfolio_view.dart';
import 'package:fecos_mobile/app/modules/ar_lab/views/ar_lab_view.dart';
import 'package:fecos_mobile/app/modules/ar_plans/views/ar_plans_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_clients_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_reports_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_routes_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_schedule_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_tanks_view.dart';
import 'package:fecos_mobile/app/modules/ar/ar_wells_view.dart';
import 'package:fecos_mobile/app/modules/profile/views/profile_view.dart';

/// Exposes scaffoldKey so nested views can open the drawer via
///   Get.find<ArShellController>().openDrawer()
class ArShellController extends GetxController {
  final scaffoldKey = GlobalKey<ScaffoldState>();
  void openDrawer() => scaffoldKey.currentState?.openDrawer();
}

class ArShell extends StatefulWidget {
  const ArShell({super.key});

  @override
  State<ArShell> createState() => _ArShellState();
}

class _ArShellState extends State<ArShell> {
  late final ArShellController _ctrl;
  int _index = 0;

  static const _sections = <_NavSection>[
    _NavSection(label: 'Dashboard', icon: Icons.home_outlined, activeIcon: Icons.home_rounded, group: null),
    _NavSection(label: 'Portfolio', icon: Icons.business_outlined, activeIcon: Icons.business_rounded, group: 'MY CLIENTS'),
    _NavSection(label: 'Clients', icon: Icons.people_outline_rounded, activeIcon: Icons.people_rounded, group: null),
    _NavSection(label: 'Lab & Approvals', icon: Icons.science_outlined, activeIcon: Icons.science_rounded, group: 'CHEMISTRY'),
    _NavSection(label: 'Treatment Plans', icon: Icons.assignment_outlined, activeIcon: Icons.assignment_rounded, group: null),
    _NavSection(label: 'Routes', icon: Icons.local_shipping_outlined, activeIcon: Icons.local_shipping_rounded, group: 'OPERATIONS'),
    _NavSection(label: 'Schedule', icon: Icons.calendar_today_outlined, activeIcon: Icons.calendar_today_rounded, group: null),
    _NavSection(label: 'Tanks', icon: Icons.propane_tank_outlined, activeIcon: Icons.propane_tank_outlined, group: null),
    _NavSection(label: 'Wells', icon: Icons.oil_barrel_outlined, activeIcon: Icons.oil_barrel_outlined, group: null),
    _NavSection(label: 'Reports', icon: Icons.bar_chart_outlined, activeIcon: Icons.bar_chart_rounded, group: null),
    _NavSection(label: 'Profile', icon: Icons.person_outline_rounded, activeIcon: Icons.person_rounded, group: null),
  ];

  @override
  void initState() {
    super.initState();
    _ctrl = Get.put(ArShellController());
  }

  @override
  void dispose() {
    Get.delete<ArShellController>();
    super.dispose();
  }

  void _goto(int i) {
    setState(() => _index = i);
    _ctrl.scaffoldKey.currentState?.closeDrawer();
  }

  @override
  Widget build(BuildContext context) {
    const views = <Widget>[
      HomeView(),
      ArPortfolioView(),
      ArClientsView(),
      ArLabView(),
      ArPlansView(),
      ArRoutesView(),
      ArScheduleView(),
      ArTanksView(),
      ArWellsView(),
      ArReportsView(),
      ProfileView(),
    ];

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        if (_index != 0) {
          setState(() => _index = 0);
        } else {
          SystemNavigator.pop();
        }
      },
      child: Scaffold(
        key: _ctrl.scaffoldKey,
        backgroundColor: AppColors.surface,
        drawer: _ArDrawer(
          sections: _sections,
          selectedIndex: _index,
          onSelect: _goto,
        ),
        body: IndexedStack(
          index: _index,
          children: views,
        ),
      ),
    );
  }
}

// ── Nav section descriptor ────────────────────────────────────────────────────

class _NavSection {
  const _NavSection({
    required this.label,
    required this.icon,
    required this.activeIcon,
    required this.group,
  });

  final String label;
  final IconData icon;
  final IconData activeIcon;
  final String? group;
}

// ── Drawer ────────────────────────────────────────────────────────────────────

class _ArDrawer extends StatelessWidget {
  const _ArDrawer({
    required this.sections,
    required this.selectedIndex,
    required this.onSelect,
  });

  final List<_NavSection> sections;
  final int selectedIndex;
  final ValueChanged<int> onSelect;

  @override
  Widget build(BuildContext context) {
    final user = Get.find<AuthController>().user.value;
    final fullName = user?.name ?? '';
    final initials = fullName.isNotEmpty ? fullName[0].toUpperCase() : '?';

    return Drawer(
      backgroundColor: AppColors.surfaceCard,
      child: SafeArea(
        child: Column(
          children: [
            // ── Header ──────────────────────────────────────────────
            Container(
              width: double.infinity,
              padding: const EdgeInsets.fromLTRB(20, 22, 20, 26),
              color: AppColors.dark,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  BrandMark(color: AppColors.onDark, height: 26),
                  const SizedBox(height: 16),
                  Container(
                    width: 50,
                    height: 50,
                    decoration: BoxDecoration(
                      color: AppColors.onDark.withValues(alpha: 0.15),
                      borderRadius: BorderRadius.circular(14),
                    ),
                    child: Center(
                      child: Text(
                        initials,
                        style: TextStyle(
                          color: AppColors.onDark,
                          fontSize: 22,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 12),
                  Text(
                    fullName,
                    style: TextStyle(
                      color: AppColors.onDark,
                      fontSize: 15,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 3),
                  Text(
                    'Account Representative',
                    style: TextStyle(
                      color: AppColors.onDark.withValues(alpha: 0.55),
                      fontSize: 12,
                    ),
                  ),
                ],
              ),
            ),

            // ── Nav items ────────────────────────────────────────────
            Expanded(
              child: ListView.builder(
                padding: const EdgeInsets.symmetric(vertical: 8),
                itemCount: sections.length,
                itemBuilder: (_, i) {
                  final item = sections[i];
                  final isSelected = i == selectedIndex;
                  final showGroupHeader = item.group != null &&
                      (i == 0 || sections[i - 1].group != item.group);

                  return Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      if (showGroupHeader) ...[
                        const SizedBox(height: 10),
                        Padding(
                          padding: const EdgeInsets.fromLTRB(20, 2, 20, 2),
                          child: Text(
                            item.group!,
                            style: const TextStyle(
                              fontSize: 10,
                              fontWeight: FontWeight.w700,
                              color: AppColors.textHint,
                              letterSpacing: 1.0,
                            ),
                          ),
                        ),
                      ],
                      // Lab badge uses pending count from HomeController
                      if (i == 3)
                        Obx(() {
                          final count = Get.find<HomeController>().arPendingCount.value;
                          return _NavTile(
                            item: item,
                            isSelected: isSelected,
                            badge: count > 0 ? count : 0,
                            onTap: () => onSelect(i),
                          );
                        })
                      else
                        _NavTile(
                          item: item,
                          isSelected: isSelected,
                          badge: 0,
                          onTap: () => onSelect(i),
                        ),
                    ],
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _NavTile extends StatelessWidget {
  const _NavTile({
    required this.item,
    required this.isSelected,
    required this.badge,
    required this.onTap,
  });

  final _NavSection item;
  final bool isSelected;
  final int badge;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(10),
        child: Container(
          margin: const EdgeInsets.symmetric(horizontal: 10, vertical: 2),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
          decoration: BoxDecoration(
            color: isSelected
                ? AppColors.primary.withValues(alpha: 0.1)
                : Colors.transparent,
            borderRadius: BorderRadius.circular(10),
          ),
          child: Row(
            children: [
              Icon(
                isSelected ? item.activeIcon : item.icon,
                size: 20,
                color: isSelected ? AppColors.primary : AppColors.textSecondary,
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Text(
                  item.label,
                  style: TextStyle(
                    fontSize: 14,
                    fontWeight: isSelected ? FontWeight.w700 : FontWeight.w500,
                    color: isSelected ? AppColors.primary : AppColors.textPrimary,
                  ),
                ),
              ),
              if (badge > 0)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                  decoration: BoxDecoration(
                    color: AppColors.warning,
                    borderRadius: BorderRadius.circular(20),
                  ),
                  child: Text(
                    '$badge',
                    style: const TextStyle(
                      fontSize: 11,
                      fontWeight: FontWeight.w700,
                      color: Colors.white,
                    ),
                  ),
                ),
            ],
          ),
        ),
      );
}
