package com.fecos.tenant;

import com.fecos.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "tenants")
public class TenantEntity extends BaseEntity {

    @Column(name = "company_name", nullable = false)
    private String companyName;

    @Column(name = "subdomain", nullable = false, unique = true)
    private String subdomain;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(name = "favicon_url")
    private String faviconUrl;

    @Column(name = "primary_color", length = 7)
    private String primaryColor;

    @Column(name = "dark_color", length = 7)
    private String darkColor;

    @Column(name = "accent_color", length = 7)
    private String accentColor;

    @Column(name = "background_color", length = 7)
    private String backgroundColor;

    @Column(name = "email_from")
    private String emailFrom;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantPlan plan = TenantPlan.PILOT;

    @Column(name = "owner_name")
    private String ownerName;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "is_active", nullable = false)
    private boolean isActive = true;

    @Column(name = "tenant_number", length = 5)
    private String tenantNumber;

    @Column(name = "timezone", length = 64)
    private String timezone;

    // ── Trial / subscription (Super-Admin-controlled only) ───────────────────────
    // null = not configured (unrestricted, never blocks login). Status and remaining
    // days are derived at read time — see SubscriptionStatus.
    @Enumerated(EnumType.STRING)
    @Column(name = "subscription_type", length = 20)
    private SubscriptionType subscriptionType;

    @Column(name = "subscription_start")
    private java.time.LocalDate subscriptionStart;

    @Column(name = "subscription_end")
    private java.time.LocalDate subscriptionEnd;

    @Column(name = "subscription_disabled", nullable = false)
    private boolean subscriptionDisabled = false;
}
