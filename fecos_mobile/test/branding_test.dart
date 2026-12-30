import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/data/models/branding_model.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

void main() {
  group('BrandingModel.fromJson', () {
    test('parses valid branding (background ignored)', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme Oil',
        'logoUrl': 'https://cdn.x.com/logo.png',
        'primaryColor': '#1E3A8A',
        'darkColor': '#0A1F4D',
        'accentColor': '#60A5FA',
        'backgroundColor': '#FFFFFF', // present but deliberately ignored
      });
      expect(b.displayName, 'Acme Oil');
      expect(b.logoUrl, 'https://cdn.x.com/logo.png');
      expect(b.primary, const Color(0xFF1E3A8A));
      expect(b.dark, const Color(0xFF0A1F4D));
      expect(b.accent, const Color(0xFF60A5FA));
    });

    test('invalid/missing colours fall back to FECOS defaults', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme',
        'primaryColor': 'blue',
        'darkColor': '#12345', // too short
        'accentColor': null,
      });
      expect(b.primary, BrandingModel.fecos.primary);
      expect(b.dark, BrandingModel.fecos.dark);
      expect(b.accent, BrandingModel.fecos.accent);
    });

    test('blank company name defaults to FECOS', () {
      final b = BrandingModel.fromJson({'companyName': '   '});
      expect(b.displayName, 'FECOS');
    });

    test('a light primary is KEPT as-is (parity with web); only dark is ink-guarded', () {
      // primary is a FILL whose foreground is the contrast-safe AppColors.onPrimary,
      // so it must NOT be forced dark — identical to the web app, which applies
      // primaryColor verbatim. dark is chrome that accent text sits on, so a
      // near-white dark still reverts to FECOS.
      final b = BrandingModel.fromJson({
        'companyName': 'Glarey Co',
        'primaryColor': '#FFFFFF',
        'darkColor': '#F2F2F2',
        'accentColor': '#FFEE00', // accent may stay light (it sits on dark)
      });
      expect(b.primary, const Color(0xFFFFFFFF)); // kept, not FECOS
      expect(b.dark, BrandingModel.fecos.dark); // ink-guarded → FECOS
      expect(b.accent, const Color(0xFFFFEE00));
    });

    test('a dark-enough tenant primary is kept', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme',
        'primaryColor': '#751903',
        'darkColor': '#3F0C00',
      });
      expect(b.primary, const Color(0xFF751903));
      expect(b.dark, const Color(0xFF3F0C00));
    });

    test('reported bug: a bright magenta primary reaches widgets (not FECOS navy)', () {
      // The 21:02 FieldOps evidence: a magenta/pink tenant brand whose primary is
      // light enough (luminance > 0.5) that the old _ink guard silently replaced
      // it with FECOS navy on every button / selected tab / bottom-nav item, while
      // the darker `dark` still applied (magenta header). Primary must now survive.
      const lightPink = Color(0xFFF9A8D4); // bright pink, luminance > 0.5
      expect(lightPink.computeLuminance() > 0.5, isTrue,
          reason: 'this is exactly the case the old _ink guard rejected');
      final b = BrandingModel.fromJson({
        'companyName': 'Magenta Co',
        'primaryColor': '#F9A8D4',
        'darkColor': '#9D174D', // darker magenta → passes ink → app-bar/header
        'accentColor': '#FBCFE8',
      });
      expect(b.primary, lightPink); // NOT FECOS navy anymore
      expect(b.primary, isNot(BrandingModel.fecos.primary));
      expect(b.dark, const Color(0xFF9D174D));
      // Contrast safeguard: onPrimary flips to BLACK on this light primary so the
      // white-free fills (Start button, selected tab) stay readable.
      AppColors.applyBrand(b.toBrandColors());
      expect(AppColors.onPrimary, Colors.black);
      AppColors.resetBrand();
    });

    test('non-http(s) or oversized logo URL becomes null', () {
      expect(BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'ftp://a/b'}).logoUrl, isNull);
      expect(BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'notaurl'}).logoUrl, isNull);
      expect(
        BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'http://${'a' * 600}'}).logoUrl,
        isNull,
      );
    });

    test('cache round-trip is stable and re-sanitised (no background key)', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme',
        'primaryColor': '#1E3A8A',
        'logoUrl': 'https://x.com/l.png',
      });
      final cache = b.toCacheJson();
      expect(cache.containsKey('backgroundColor'), isFalse);
      final again = BrandingModel.fromJson(cache);
      expect(again.primary, b.primary);
      expect(again.displayName, b.displayName);
      expect(again.logoUrl, b.logoUrl);
    });
  });

  group('contrast', () {
    test('onColor is white on dark brand and black on light background', () {
      expect(AppColors.onColor(const Color(0xFF0C2347)), Colors.white);
      expect(AppColors.onColor(const Color(0xFFF4F7FC)), Colors.black);
    });

    test('onDarkFor keeps a high-contrast accent', () {
      // White accent on dark navy reads well → kept.
      expect(
        AppColors.onDarkFor(const Color(0xFFFFFFFF), const Color(0xFF0C2347)),
        const Color(0xFFFFFFFF),
      );
    });

    test('onDarkFor: poor-contrast accent on a DARK dark falls back to white', () {
      // Near-black accent on dark navy → unreadable → white (dark surface rule).
      expect(
        AppColors.onDarkFor(const Color(0xFF0A0A0A), const Color(0xFF0C2347)),
        Colors.white,
      );
    });

    test('onDarkFor: poor-contrast accent on a LIGHT dark falls back to black', () {
      // White accent on a pale header → unreadable → black (light surface rule).
      expect(
        AppColors.onDarkFor(const Color(0xFFFFFFFF), const Color(0xFFEDEDED)),
        Colors.black,
      );
    });

    test('FECOS default accent is too low-contrast on navy → resolves to white', () {
      // #3B82F6 on #0C2347 is ~4.24:1 (< WCAG AA 4.5), so the on-dark foreground
      // for the default brand is white — matching the "dark Dark → white" rule.
      expect(
        AppColors.onDarkFor(BrandColors.fecos.accent, BrandColors.fecos.dark),
        Colors.white,
      );
    });

    test('readsOnBoth: foreground must clear AA on BOTH gradient ends', () {
      // White reads on both a dark navy and a mid primary → gradient allowed.
      expect(
        AppColors.readsOnBoth(
          const Color(0xFFFFFFFF), const Color(0xFF0C2347), const Color(0xFF15356B)),
        isTrue,
      );
      // A mid-tone accent that fails on the lighter end → gradient disallowed
      // (caller falls back to solid dark).
      expect(
        AppColors.readsOnBoth(
          const Color(0xFF888888), const Color(0xFF0C2347), const Color(0xFF777777)),
        isFalse,
      );
    });
  });

  group('theme', () {
    const tenant = BrandColors(
      primary: Color(0xFF771100),
      dark: Color(0xFF330700),
      accent: Color(0xFFEE8866),
    );

    test('app bar uses the dark brand colour with an on-dark foreground', () {
      AppColors.applyBrand(tenant);
      final bar = AppTheme.light.appBarTheme;
      expect(bar.backgroundColor, AppColors.dark);
      expect(bar.foregroundColor, AppColors.onDark);
      AppColors.resetBrand();
    });

    test('page background is a fixed neutral, never the brand', () {
      AppColors.applyBrand(tenant);
      expect(AppColors.surface, const Color(0xFFF8FAFC));
      expect(AppTheme.light.scaffoldBackgroundColor, const Color(0xFFF8FAFC));
      AppColors.resetBrand();
    });

    test('input fill is white (surfaceCard), not the page background', () {
      AppColors.applyBrand(tenant);
      final input = AppTheme.light.inputDecorationTheme;
      expect(input.fillColor, AppColors.surfaceCard);
      expect(input.fillColor, const Color(0xFFFFFFFF));
      expect(input.fillColor, isNot(AppColors.surface));
      AppColors.resetBrand();
    });
  });

  group('AppColors brand holder', () {
    test('apply then reset restores FECOS primary', () {
      const tenant = BrandColors(
        primary: Color(0xFF771100),
        dark: Color(0xFF330700),
        accent: Color(0xFFEE8866),
      );
      AppColors.applyBrand(tenant);
      expect(AppColors.primary, const Color(0xFF771100));
      AppColors.resetBrand();
      expect(AppColors.primary, BrandColors.fecos.primary);
    });
  });
}
