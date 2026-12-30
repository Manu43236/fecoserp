package com.fecos.tenant;

import java.util.regex.Pattern;

/**
 * FECOS white-label branding defaults + read-time sanitisation.
 *
 * Invalid or missing values are defaulted (never rejected) on read so a tenant can
 * never make the app unbranded or unreadable. The FECOS defaults are the dark-blue
 * brand shown pre-login and used as the fallback everywhere.
 */
public final class Branding {

    private Branding() {}

    // FECOS dark-blue brand (must match the mobile BrandColors.fecos defaults).
    public static final String FECOS_PRIMARY = "#15356B";
    public static final String FECOS_DARK = "#0C2347";
    public static final String FECOS_ACCENT = "#3B82F6";
    public static final String FECOS_BACKGROUND = "#F4F7FC";

    public static final int URL_MAX = 512;
    public static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");
    public static final Pattern HTTP_URL = Pattern.compile("^https?://.+");

    public static boolean isValidColor(String value) {
        return value != null && HEX.matcher(value).matches();
    }

    public static boolean isValidLogoUrl(String value) {
        return value != null && value.length() <= URL_MAX && HTTP_URL.matcher(value).matches();
    }

    /** Valid stored colour, else the FECOS default. */
    public static String color(String stored, String fallback) {
        return isValidColor(stored) ? stored : fallback;
    }

    /** Valid http/https logo URL, else null (clients fall back to the display name). */
    public static String logoUrl(String stored) {
        return isValidLogoUrl(stored) ? stored : null;
    }
}
