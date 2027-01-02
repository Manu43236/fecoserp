package com.fecos.tenant;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TenantConfigResponse {
    private String companyName;
    private String subdomain;
    private String logoUrl;
    private String faviconUrl;
    private String primaryColor;
    private String darkColor;
    private String accentColor;
    private String backgroundColor;
    private String plan;
    private String timezone;
    private String subscriptionStatus;   // TRIAL | ACTIVE | EXPIRED | DISABLED (read-only for tenants)
    private Integer trialDaysRemaining;   // shown unobtrusively to tenant users; null unless a live trial
}
