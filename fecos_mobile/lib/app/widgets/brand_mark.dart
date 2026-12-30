import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:fecos_mobile/app/data/services/branding_service.dart';

/// Tenant logo for the app header, with the display name as the fallback when
/// there is no logo URL or the image fails to load. Reactive: updates the moment
/// branding is applied or reset (login / logout).
class BrandMark extends StatelessWidget {
  const BrandMark({
    super.key,
    required this.color,
    this.height = 26,
    this.fontSize = 17,
  });

  /// Colour for the display-name text (choose for contrast with the surface).
  final Color color;
  final double height;
  final double fontSize;

  @override
  Widget build(BuildContext context) {
    final branding = Get.find<BrandingController>();
    return Obx(() {
      final name = branding.displayName.value;
      final logo = branding.logoUrl.value;
      final nameText = Text(
        name,
        overflow: TextOverflow.ellipsis,
        style: TextStyle(
          color: color,
          fontSize: fontSize,
          fontWeight: FontWeight.w800,
          letterSpacing: 0.2,
        ),
      );
      if (logo == null) return nameText;
      return Image.network(
        logo,
        height: height,
        fit: BoxFit.contain,
        errorBuilder: (_, _, _) => nameText,
      );
    });
  }
}
