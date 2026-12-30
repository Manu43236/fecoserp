import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:fecos_mobile/app/data/models/branding_model.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

void main() {
  group('BrandingModel.fromJson', () {
    test('parses valid branding', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme Oil',
        'logoUrl': 'https://cdn.x.com/logo.png',
        'primaryColor': '#1E3A8A',
        'darkColor': '#0A1F4D',
        'accentColor': '#60A5FA',
        'backgroundColor': '#FFFFFF',
      });
      expect(b.displayName, 'Acme Oil');
      expect(b.logoUrl, 'https://cdn.x.com/logo.png');
      expect(b.primary, const Color(0xFF1E3A8A));
      expect(b.background, const Color(0xFFFFFFFF));
    });

    test('invalid/missing colours fall back to FECOS defaults', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme',
        'primaryColor': 'blue',
        'darkColor': '#12345', // too short
        'accentColor': null,
        // backgroundColor missing
      });
      expect(b.primary, BrandingModel.fecos.primary);
      expect(b.dark, BrandingModel.fecos.dark);
      expect(b.accent, BrandingModel.fecos.accent);
      expect(b.background, BrandingModel.fecos.background);
    });

    test('blank company name defaults to FECOS', () {
      final b = BrandingModel.fromJson({'companyName': '   '});
      expect(b.displayName, 'FECOS');
    });

    test('valid-but-too-light primary/dark fall back to FECOS (readability)', () {
      // A near-white primary/dark would make white app-bar text and on-white
      // content unreadable, so the "ink" channels revert to the FECOS default.
      final b = BrandingModel.fromJson({
        'companyName': 'Glarey Co',
        'primaryColor': '#FFFFFF',
        'darkColor': '#F2F2F2',
        'accentColor': '#FFEE00', // accent may stay light
        'backgroundColor': '#FFFFFF', // background may stay light
      });
      expect(b.primary, BrandingModel.fecos.primary);
      expect(b.dark, BrandingModel.fecos.dark);
      expect(b.accent, const Color(0xFFFFEE00));
      expect(b.background, const Color(0xFFFFFFFF));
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

    test('non-http(s) or oversized logo URL becomes null', () {
      expect(BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'ftp://a/b'}).logoUrl, isNull);
      expect(BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'notaurl'}).logoUrl, isNull);
      expect(
        BrandingModel.fromJson({'companyName': 'X', 'logoUrl': 'http://${'a' * 600}'}).logoUrl,
        isNull,
      );
    });

    test('cache round-trip is stable and re-sanitised', () {
      final b = BrandingModel.fromJson({
        'companyName': 'Acme',
        'primaryColor': '#1E3A8A',
        'logoUrl': 'https://x.com/l.png',
      });
      final again = BrandingModel.fromJson(b.toCacheJson());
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

    test('app bar is branded primary with a readable foreground', () {
      const tenant = BrandColors(
        primary: Color(0xFF771100),
        dark: Color(0xFF330700),
        accent: Color(0xFFEE8866),
        surface: Color(0xFFFFF8F5),
      );
      AppColors.applyBrand(tenant);
      final bar = AppTheme.light.appBarTheme;
      expect(bar.backgroundColor, AppColors.primary);
      expect(bar.foregroundColor, AppColors.onPrimary);
      expect(bar.foregroundColor, Colors.white); // dark primary → white text
      AppColors.resetBrand();
    });
  });

  group('AppColors brand holder', () {
    test('apply then reset restores FECOS primary', () {
      const tenant = BrandColors(
        primary: Color(0xFF771100),
        dark: Color(0xFF330700),
        accent: Color(0xFFEE8866),
        surface: Color(0xFFFFF8F5),
      );
      AppColors.applyBrand(tenant);
      expect(AppColors.primary, const Color(0xFF771100));
      AppColors.resetBrand();
      expect(AppColors.primary, BrandColors.fecos.primary);
    });
  });
}
