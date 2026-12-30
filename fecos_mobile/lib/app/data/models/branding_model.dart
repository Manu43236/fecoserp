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
    required this.background,
  });

  final String displayName;
  final String? logoUrl;
  final Color primary;
  final Color dark;
  final Color accent;
  final Color background;

  static const _fecosName = 'FECOS';

  /// The FECOS dark-blue brand — the pre-login default and ultimate fallback.
  static const fecos = BrandingModel(
    displayName: _fecosName,
    logoUrl: null,
    primary: Color(0xFF15356B),
    dark: Color(0xFF0C2347),
    accent: Color(0xFF3B82F6),
    background: Color(0xFFF4F7FC),
  );

  BrandColors toBrandColors() => BrandColors(
        primary: primary,
        dark: dark,
        accent: accent,
        surface: background,
      );

  factory BrandingModel.fromJson(Map<String, dynamic> json) {
    final name = (json['companyName'] as String?)?.trim();
    return BrandingModel(
      displayName: (name == null || name.isEmpty) ? _fecosName : name,
      logoUrl: _sanitizeUrl(json['logoUrl'] as String?),
      // primary/dark are "ink": they fill the app bar (white/black text sits on
      // them) AND they colour icons/text on white cards. A too-light value breaks
      // both, so anything lighter than mid-grey falls back to the FECOS default.
      primary: _ink(json['primaryColor'] as String?, fecos.primary),
      dark: _ink(json['darkColor'] as String?, fecos.dark),
      // accent/background are allowed to be light.
      accent: _parseColor(json['accentColor'] as String?, fecos.accent),
      background: _parseColor(json['backgroundColor'] as String?, fecos.background),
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
        'backgroundColor': _hex(background),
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
