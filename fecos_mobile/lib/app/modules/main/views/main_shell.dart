import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';
import 'package:fecos_mobile/app/modules/main/controllers/main_controller.dart';
import 'package:fecos_mobile/app/modules/main/views/ar_shell.dart';
import 'package:fecos_mobile/app/modules/auth/controllers/auth_controller.dart';
import 'package:fecos_mobile/app/data/models/user_model.dart';
import 'package:fecos_mobile/app/modules/home/views/home_view.dart';
import 'package:fecos_mobile/app/modules/home/controllers/home_controller.dart';
import 'package:fecos_mobile/app/modules/service_visit/views/service_visit_view.dart';
import 'package:fecos_mobile/app/modules/delivery/views/my_routes_view.dart';
import 'package:fecos_mobile/app/modules/profile/views/profile_view.dart';
import 'package:fecos_mobile/app/modules/ar_portfolio/views/ar_portfolio_view.dart';
import 'package:fecos_mobile/app/modules/ar_plans/views/ar_plans_view.dart';
import 'package:fecos_mobile/app/modules/ar_lab/views/ar_lab_view.dart';

class MainShell extends GetView<MainController> {
  const MainShell({super.key});

  Widget _viewFor(AppTab tab) => switch (tab) {
        AppTab.home => const HomeView(),
        AppTab.visits => const ServiceVisitView(),
        AppTab.routes => const MyRoutesView(),
        AppTab.portfolio => const ArPortfolioView(),
        AppTab.plans => const ArPlansView(),
        AppTab.lab => const ArLabView(),
        AppTab.profile => const ProfileView(),
      };

  // Amber overdue count badge on the Visits/Routes tabs. (point 5)
  Widget _badged(Widget icon, int count) => count > 0
      ? Badge(
          label: Text('$count'),
          backgroundColor: AppColors.warning,
          textColor: Colors.white,
          child: icon,
        )
      : icon;

  BottomNavigationBarItem _itemFor(
    AppTab tab,
    int overdueVisits,
    int overdueRoutes,
  ) =>
      switch (tab) {
        AppTab.home => const BottomNavigationBarItem(
            icon: Icon(Icons.home_outlined),
            activeIcon: Icon(Icons.home_rounded),
            label: 'Home',
          ),
        AppTab.visits => BottomNavigationBarItem(
            icon: _badged(const Icon(Icons.science_outlined), overdueVisits),
            activeIcon:
                _badged(const Icon(Icons.science_rounded), overdueVisits),
            label: 'Visits',
          ),
        AppTab.routes => BottomNavigationBarItem(
            icon:
                _badged(const Icon(Icons.local_shipping_outlined), overdueRoutes),
            activeIcon:
                _badged(const Icon(Icons.local_shipping_rounded), overdueRoutes),
            label: 'Routes',
          ),
        AppTab.portfolio => const BottomNavigationBarItem(
            icon: Icon(Icons.business_outlined),
            activeIcon: Icon(Icons.business_rounded),
            label: 'Portfolio',
          ),
        AppTab.plans => const BottomNavigationBarItem(
            icon: Icon(Icons.assignment_outlined),
            activeIcon: Icon(Icons.assignment_rounded),
            label: 'Plans',
          ),
        AppTab.lab => const BottomNavigationBarItem(
            icon: Icon(Icons.science_outlined),
            activeIcon: Icon(Icons.science_rounded),
            label: 'Lab',
          ),
        AppTab.profile => const BottomNavigationBarItem(
            icon: Icon(Icons.person_outline_rounded),
            activeIcon: Icon(Icons.person_rounded),
            label: 'Profile',
          ),
      };

  @override
  Widget build(BuildContext context) {
    final user = Get.find<AuthController>().user.value;
    if (user?.hasRole(UserRole.accountRep) == true) {
      return const ArShell();
    }

    final tabs = controller.tabs;
    final home = Get.find<HomeController>();
    return Obx(
      () {
        final overdueVisits = home.overdueVisits.length;
        final overdueRoutes = home.overdueRoutes.length;
        return PopScope(
          canPop: false,
          onPopInvokedWithResult: (didPop, _) {
            if (didPop) return;
            if (controller.tabIndex.value != 0) {
              controller.changeTab(0);
            } else {
              SystemNavigator.pop();
            }
          },
          child: Scaffold(
            body: IndexedStack(
              index: controller.tabIndex.value,
              children: tabs.map(_viewFor).toList(),
            ),
            bottomNavigationBar: _NavBar(
              currentIndex: controller.tabIndex.value,
              items: tabs
                  .map((t) => _itemFor(t, overdueVisits, overdueRoutes))
                  .toList(),
              onTap: controller.changeTab,
            ),
          ),
        );
      },
    );
  }
}

class _NavBar extends StatelessWidget {
  const _NavBar({required this.currentIndex, required this.items, required this.onTap});

  final int currentIndex;
  final List<BottomNavigationBarItem> items;
  final ValueChanged<int> onTap;

  @override
  Widget build(BuildContext context) => Container(
        decoration: BoxDecoration(
          color: Colors.white,
          boxShadow: [
            BoxShadow(
              color: AppColors.border.withValues(alpha: 0.8),
              blurRadius: 16,
              offset: const Offset(0, -2),
            ),
          ],
        ),
        child: BottomNavigationBar(
          currentIndex: currentIndex,
          onTap: onTap,
          selectedItemColor: AppColors.primary,
          unselectedItemColor: AppColors.textHint,
          backgroundColor: Colors.transparent,
          elevation: 0,
          type: BottomNavigationBarType.fixed,
          selectedLabelStyle: const TextStyle(
            fontWeight: FontWeight.w600,
            fontSize: 11,
          ),
          unselectedLabelStyle: const TextStyle(fontSize: 11),
          items: items,
        ),
      );
}
