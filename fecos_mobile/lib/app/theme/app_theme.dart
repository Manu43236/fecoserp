import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// The four brandable colours. Everything else (neutrals, status colours) is
/// brand-agnostic so a tenant can never make the app unreadable.
class BrandColors {
  const BrandColors({
    required this.primary,
    required this.dark,
    required this.accent,
    required this.surface,
  });

  final Color primary;
  final Color dark;
  final Color accent;
  final Color surface;

  /// FECOS dark-blue brand — shown pre-login and used as the fallback.
  /// Must match the backend Branding.FECOS_* defaults.
  static const fecos = BrandColors(
    primary: Color(0xFF15356B),
    dark: Color(0xFF0C2347),
    accent: Color(0xFF3B82F6),
    surface: Color(0xFFF4F7FC),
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
  static Color get surface => _brand.surface;

  // Readable foreground for content sitting ON the brand app bar / primary fill.
  static Color get onPrimary => onColor(primary);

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
        // One branded app bar for every post-login screen: tenant primary with a
        // luminance-picked foreground so title/back/action icons stay readable even
        // if a tenant chooses a light primary. Status-bar icons flip to match.
        appBarTheme: AppBarTheme(
          backgroundColor: AppColors.primary,
          foregroundColor: AppColors.onPrimary,
          iconTheme: IconThemeData(color: AppColors.onPrimary),
          actionsIconTheme: IconThemeData(color: AppColors.onPrimary),
          elevation: 0,
          centerTitle: false,
          systemOverlayStyle: AppColors.primary.computeLuminance() > 0.5
              ? SystemUiOverlayStyle.dark
              : SystemUiOverlayStyle.light,
          titleTextStyle: TextStyle(
            color: AppColors.onPrimary,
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
      );
}
