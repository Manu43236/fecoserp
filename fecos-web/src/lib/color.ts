// Branding colour helpers — shared contrast logic for the web app.
//
// The brand has three editable colours (primary / dark / accent). `accent` is
// used ONLY for text + icons sitting on the dark chrome (sidebar, app bar,
// headers). These helpers keep that foreground readable regardless of the
// tenant's choices — mirroring the mobile app's AppColors.onDarkFor.

const HEX = /^#[0-9a-fA-F]{6}$/

/** Relative luminance (WCAG) of a #RRGGBB colour, 0 (black) .. 1 (white). */
export function luminance(hex: string): number {
  const r = parseInt(hex.slice(1, 3), 16) / 255
  const g = parseInt(hex.slice(3, 5), 16) / 255
  const b = parseInt(hex.slice(5, 7), 16) / 255
  const lin = (c: number) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
}

/** WCAG contrast ratio between two #RRGGBB colours (1 .. 21). */
export function contrastRatio(a: string, b: string): number {
  const la = luminance(a)
  const lb = luminance(b)
  const [hi, lo] = la > lb ? [la, lb] : [lb, la]
  return (hi + 0.05) / (lo + 0.05)
}

/** Black or white — whichever reads better on the given background. */
export function readableOn(hex: string): string {
  if (!HEX.test(hex)) return '#000000'
  return luminance(hex) > 0.5 ? '#000000' : '#ffffff'
}

/**
 * The on-dark foreground (sidebar / app bar text + icons): the tenant [accent]
 * when it clears WCAG AA (4.5:1) against [dark], otherwise the readable
 * black/white for [dark]. So a light Dark suggests black, a dark Dark suggests
 * white, and a low-contrast accent falls back to that same rule.
 */
export function onDark(accent: string, dark: string, threshold = 4.5): string {
  if (!HEX.test(accent) || !HEX.test(dark)) return readableOn(HEX.test(dark) ? dark : '#0C2347')
  return contrastRatio(accent, dark) >= threshold ? accent : readableOn(dark)
}
