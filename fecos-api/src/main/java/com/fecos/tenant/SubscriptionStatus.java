package com.fecos.tenant;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Derived access state shown to Super Admin and used to gate login. Never stored — computed
 * from the tenant's subscription columns plus its timezone, so extending or re-enabling a
 * tenant reopens access immediately with no cache to bust.
 */
public enum SubscriptionStatus {
    TRIAL,
    ACTIVE,
    EXPIRED,
    DISABLED;

    /** Expired trials/subscriptions and disabled tenants may not log in. */
    public boolean blocksLogin() {
        return this == EXPIRED || this == DISABLED;
    }

    /** "Today" in the tenant's own timezone — date-boundary math must not use the server zone. */
    public static LocalDate todayFor(TenantEntity t) {
        String tz = t.getTimezone() != null ? t.getTimezone() : "America/Chicago";
        try {
            return LocalDate.now(ZoneId.of(tz));
        } catch (Exception e) {
            return LocalDate.now(ZoneId.of("America/Chicago"));
        }
    }

    public static SubscriptionStatus of(TenantEntity t) {
        return of(t, todayFor(t));
    }

    public static SubscriptionStatus of(TenantEntity t, LocalDate today) {
        if (t.isSubscriptionDisabled()) return DISABLED;
        SubscriptionType type = t.getSubscriptionType();
        if (type == null) return ACTIVE; // legacy/unconfigured tenant — unrestricted, never expires
        LocalDate end = t.getSubscriptionEnd();
        if (end != null && today.isAfter(end)) return EXPIRED;
        return type == SubscriptionType.TRIAL ? TRIAL : ACTIVE;
    }

    /**
     * Days left on an active trial, inclusive of today (so a trial whose last day is the
     * end date reads "1 day left" on that day, and a 45-day trial reads "45 days left" on
     * its first day). Null when not a live trial.
     */
    public static Integer trialDaysRemaining(TenantEntity t) {
        return trialDaysRemaining(t, todayFor(t));
    }

    public static Integer trialDaysRemaining(TenantEntity t, LocalDate today) {
        if (of(t, today) != TRIAL || t.getSubscriptionEnd() == null) return null;
        return (int) Math.max(0, ChronoUnit.DAYS.between(today, t.getSubscriptionEnd()) + 1);
    }
}
