import 'package:flutter/material.dart';
import 'package:fecos_mobile/app/theme/app_theme.dart';

/// Tenant branding from GET /api/v1/tenant/config.
///
/// Every value is sanitised on parse (defence in depth — the server already
/// defaults, but a stale cache or bad payload must never crash or unbrand the
/// app). Invalid colours fall back to the FECOS dark-blue brand; a non-http(s)
/// logo URL becomes null so the UI shows the display name instead.
@immutable
class BrandingModel {
  const BrandingModel({
    required this.displayName,
    required this.logoUrl,
    required this.primary,
    required this.dark,
    required this.accent,
  });

  final String displayName;
  final String? logoUrl;
  final Color primary;
  final Color dark;
  final Color accent;

  static const _fecosName = 'FECOS';

  /// The FECOS dark-blue brand — the pre-login default and ultimate fallback.
  static const fecos = BrandingModel(
    displayName: _fecosName,
    logoUrl: null,
    primary: Color(0xFF15356B),
    dark: Color(0xFF0C2347),
    accent: Color(0xFF3B82F6),
  );

  BrandColors toBrandColors() => BrandColors(
        primary: primary,
        dark: dark,
        accent: accent,
      );

  factory BrandingModel.fromJson(Map<String, dynamic> json) {
    final name = (json['companyName'] as String?)?.trim();
    // `backgroundColor`, if present in the payload, is deliberately ignored:
    // the page background is a fixed neutral (AppColors.surface), not brandable.
    return BrandingModel(
      displayName: (name == null || name.isEmpty) ? _fecosName : name,
      logoUrl: _sanitizeUrl(json['logoUrl'] as String?),
      // primary is applied AS-IS (identical to the web app) — it is a fill for
      // buttons / selections / list headers whose foreground is the contrast-safe
      // AppColors.onPrimary, so a light primary stays readable and must NOT be
      // forced dark. Only `dark` is "ink": it fills the app bar / drawer header
      // that accent text sits on, so a too-light value (luminance > mid-grey)
      // falls back to the FECOS default.
      primary: _parseColor(json['primaryColor'] as String?, fecos.primary),
      dark: _ink(json['darkColor'] as String?, fecos.dark),
      // accent is allowed to be light (it sits on the dark chrome).
      accent: _parseColor(json['accentColor'] as String?, fecos.accent),
    );
  }

  /// An "ink" brand colour, guaranteed dark enough to stay readable as both a
  /// fill (under white text) and as content on a white card.
  static Color _ink(String? hex, Color fallback) {
    final c = _parseColor(hex, fallback);
    return c.computeLuminance() > 0.5 ? fallback : c;
  }

  /// Round-trips through the same sanitising parse used for the live response,
  /// so a tampered/corrupt cache can never inject unsafe values.
  Map<String, dynamic> toCacheJson() => {
        'companyName': displayName,
        'logoUrl': logoUrl,
        'primaryColor': _hex(primary),
        'darkColor': _hex(dark),
        'accentColor': _hex(accent),
      };

  static Color _parseColor(String? hex, Color fallback) {
    if (hex == null) return fallback;
    final m = RegExp(r'^#([0-9a-fA-F]{6})$').firstMatch(hex.trim());
    if (m == null) return fallback;
    return Color(0xFF000000 | int.parse(m.group(1)!, radix: 16));
  }

  static String? _sanitizeUrl(String? url) {
    if (url == null) return null;
    final u = url.trim();
    if (u.length > 512) return null;
    final uri = Uri.tryParse(u);
    if (uri == null || !(uri.scheme == 'http' || uri.scheme == 'https')) return null;
    return u;
  }

  static String _hex(Color c) {
    final v = (c.toARGB32() & 0xFFFFFF).toRadixString(16).padLeft(6, '0');
    return '#$v';
  }
}
