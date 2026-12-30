import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// The three brandable colours. Everything else (page background, neutrals,
/// status colours) is brand-agnostic so a tenant can never make the app
/// unreadable. There is deliberately NO brandable background — the page
/// background is a fixed neutral (see [AppColors.surface]).
///
/// Semantics (identical to the web app):
///   • primary — selections / active states, list headers, buttons, focused borders
///   • dark    — chrome: app bar, drawer header (sidebar equivalent)
///   • accent  — text + icons ON the dark chrome only (see [AppColors.onDark])
class BrandColors {
  const BrandColors({
    required this.primary,
    required this.dark,
    required this.accent,
  });

  final Color primary;
  final Color dark;
  final Color accent;

  /// FECOS dark-blue brand — shown pre-login and used as the fallback.
  /// Must match the backend Branding.FECOS_* defaults.
  static const fecos = BrandColors(
    primary: Color(0xFF15356B),
    dark: Color(0xFF0C2347),
    accent: Color(0xFF3B82F6),
  );
}

abstract final class AppColors {
  // Current brand — mutable so every `AppColors.primary` reference re-themes at
  // once. Starts as FECOS and only changes after login (see BrandingController).
  static BrandColors _brand = BrandColors.fecos;

  static void applyBrand(BrandColors brand) => _brand = brand;
  static void resetBrand() => _brand = BrandColors.fecos;

  // Brandable (dynamic)
  static Color get primary => _brand.primary;
  static Color get dark => _brand.dark;
  static Color get accent => _brand.accent;

  // Readable foreground for content sitting ON the primary fill (buttons, etc.).
  static Color get onPrimary => onColor(primary);

  /// Foreground (text + icons) for content on the dark chrome — app bar, drawer
  /// header. Uses the tenant [accent] when it reads well on [dark], otherwise
  /// falls back to the readable black/white for that surface.
  static Color get onDark => onDarkFor(accent, dark);

  // Page background — a FIXED neutral (never brandable). Matches the web app's
  // content background (#F8FAFC): off-white page, white cards/fields on top.
  static const surface = Color(0xFFF8FAFC);

  // Neutral / semantic (fixed — kept readable regardless of tenant brand)
  static const surfaceCard = Color(0xFFFFFFFF);
  static const border = Color(0xFFE2E8F0);
  static const textPrimary = Color(0xFF0F172A);
  static const textSecondary = Color(0xFF475569);
  static const textHint = Color(0xFF94A3B8);
  static const success = Color(0xFF16A34A);
  static const warning = Color(0xFFCA8A04);
  static const danger = Color(0xFFDC2626);
  static const info = Color(0xFF2563EB);

  /// Readable black/white for text/icons sitting ON [background], by luminance.
  static Color onColor(Color background) =>
      background.computeLuminance() > 0.5 ? Colors.black : Colors.white;

  /// WCAG contrast ratio between two colours (1:1 .. 21:1).
  static double contrastRatio(Color a, Color b) {
    final la = a.computeLuminance();
    final lb = b.computeLuminance();
    final hi = la > lb ? la : lb;
    final lo = la > lb ? lb : la;
    return (hi + 0.05) / (lo + 0.05);
  }

  /// On-dark foreground: the tenant [accent] when it clears WCAG AA (4.5:1)
  /// against [dark], else the readable black/white for [dark]. Guarantees
  /// accent text/icons on a dark app bar/sidebar never become unreadable.
  static Color onDarkFor(Color accent, Color dark) =>
      contrastRatio(accent, dark) >= 4.5 ? accent : onColor(dark);

  /// True when [fg] clears WCAG AA (4.5:1) on BOTH [a] and [b] — used to decide
  /// whether the accent can safely sit on a two-stop gradient (e.g. the home
  /// header dark→primary gradient). If not, the caller should fall back to a
  /// solid dark surface with [onDark].
  static bool readsOnBoth(Color fg, Color a, Color b) =>
      contrastRatio(fg, a) >= 4.5 && contrastRatio(fg, b) >= 4.5;
}

abstract final class AppTheme {
  static ThemeData get light => ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme(
          brightness: Brightness.light,
          primary: AppColors.primary,
          onPrimary: AppColors.onColor(AppColors.primary),
          secondary: AppColors.dark,
          onSecondary: AppColors.onColor(AppColors.dark),
          surface: AppColors.surface,
          onSurface: AppColors.onColor(AppColors.surface),
          error: AppColors.danger,
          onError: Colors.white,
        ),
        scaffoldBackgroundColor: AppColors.surface,
        // One branded app bar for every post-login screen: the dark brand colour
        // (chrome) with an accent foreground (title/back/action icons). The accent
        // falls back to readable black/white if it reads poorly on dark. Status-bar
        // icons flip to match. `dark` is guaranteed dark enough by BrandingModel._ink.
        appBarTheme: AppBarTheme(
          backgroundColor: AppColors.dark,
          foregroundColor: AppColors.onDark,
          iconTheme: IconThemeData(color: AppColors.onDark),
          actionsIconTheme: IconThemeData(color: AppColors.onDark),
          elevation: 0,
          centerTitle: false,
          systemOverlayStyle: AppColors.dark.computeLuminance() > 0.5
              ? SystemUiOverlayStyle.dark
              : SystemUiOverlayStyle.light,
          titleTextStyle: TextStyle(
            color: AppColors.onDark,
            fontSize: 18,
            fontWeight: FontWeight.w600,
          ),
        ),
        elevatedButtonTheme: ElevatedButtonThemeData(
          style: ElevatedButton.styleFrom(
            backgroundColor: AppColors.primary,
            foregroundColor: AppColors.onColor(AppColors.primary),
            minimumSize: const Size(double.infinity, 52),
            shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
            textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
          ),
        ),
        inputDecorationTheme: InputDecorationTheme(
          filled: true,
          fillColor: AppColors.surfaceCard,
          contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(10),
            borderSide: const BorderSide(color: AppColors.border),
          ),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(10),
            borderSide: BorderSide(color: AppColors.primary, width: 2),
          ),
          labelStyle: const TextStyle(color: AppColors.textSecondary),
        ),
        cardTheme: CardThemeData(
          color: AppColors.surfaceCard,
          elevation: 0,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
            side: const BorderSide(color: AppColors.border),
          ),
          margin: EdgeInsets.zero,
        ),
        dividerTheme: const DividerThemeData(color: AppColors.border, thickness: 1),
        // Readable date picker: white surface, dark text, the selected day filled
        // with primary and a contrast-safe foreground on it.
        datePickerTheme: DatePickerThemeData(
          backgroundColor: AppColors.surfaceCard,
          headerBackgroundColor: AppColors.primary,
          headerForegroundColor: AppColors.onColor(AppColors.primary),
          dayStyle: const TextStyle(color: AppColors.textPrimary),
          dayForegroundColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected)
                ? AppColors.onColor(AppColors.primary)
                : AppColors.textPrimary,
          ),
          dayBackgroundColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.selected)
                ? AppColors.primary
                : null,
          ),
          todayForegroundColor:
              WidgetStateProperty.all(AppColors.primary),
        ),
      );
}
