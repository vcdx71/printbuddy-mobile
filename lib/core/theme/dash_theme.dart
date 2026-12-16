import 'package:dash_kit/dash_kit.dart';
import 'package:material_ui/material_ui.dart';
export 'package:dash_kit/dash_kit.dart';

/// Printbuddy's accent in the shared design system. `brand_contrast_test.dart`
/// holds it to `dashContrastAudit`.
const bambuddyBrand = DashBrand(
  dark: DashAccent(fill: Color(0xFF00D8EC), ink: Color(0xFF3BE6F7)),
  light: DashAccent(fill: Color(0xFF0097A7), ink: Color(0xFF005B68)),
  onAccent: Color(0xFF061217),
);

/// The accent under the name the screens were written with.
extension BambuddyAccent on DashTokens {
  Color get accentGreen => accent;
  Color get accentGreenInk => accentInk;

  /// A box washed in [accent] and outlined in it: the banners and notices that
  /// stand out from a card, the card's accent rows and the accent chips.
  /// Decoration only, like [cardBox]; the layout stays with the caller.
  ///
  /// [radius] is `lg` for a banner. A row that is itself the tap target takes
  /// its own, and so must the `Material` that clips its ripple.
  BoxDecoration tintBox(Color accent, {double radius = DashRadius.lg}) =>
      BoxDecoration(
        color: accent.withValues(alpha: DashAlpha.faint),
        borderRadius: BorderRadius.circular(radius),
        border: Border.all(color: accent.withValues(alpha: DashAlpha.outline)),
      );

  /// [bodyBold] in the primary ink: a section heading inside a sheet, or a
  /// row's main line.
  TextStyle get bodyBoldPrimary => bodyBold.copyWith(color: textPrimary);

  // The small tracked texts of a role that is not a heading. A section's heading
  // is the `SectionLabel` widget, which owns that style; the case of these two
  // stays with the caller, because case mapping depends on the locale.

  /// The caption of a temperature tile: `micro` in the secondary ink, written in
  /// capitals and kept tight because it shares a line with the setpoint. A
  /// heading is not a caption: use `SectionLabel`.
  TextStyle get caption =>
      micro.copyWith(color: textSecondary, letterSpacing: DashTracking.label);

  /// The text inside a pill, in the pill's [tone].
  TextStyle pillText(Color tone) =>
      micro.copyWith(color: tone, letterSpacing: DashTracking.label);
}
