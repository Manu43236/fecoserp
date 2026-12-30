package com.fecos.tenant;

import lombok.Builder;
import lombok.Getter;

/**
 * Full editable tenant-settings view for the tenant Admin screen (ADMIN-only
 * GET /tenant/settings). Unlike the public TenantConfigResponse, this carries the
 * tenant's contact details, so it must never be exposed on the unauthenticated
 * config endpoint. Colours are read-time defaulted to the FECOS brand; subdomain
 * (domain) and plan are included for read-only display.
 */
@Getter
@Builder
public class TenantSettingsResponse {
    private String companyName;
    private String ownerName;
    private String contactPhone;
    private String contactEmail;
    private String logoUrl;
    private String primaryColor;
    private String darkColor;
    private String accentColor;
    private String subdomain; // domain, read-only
    private String plan;      // read-only

    public static TenantSettingsResponse from(TenantEntity t) {
        return TenantSettingsResponse.builder()
                .companyName(t.getCompanyName())
                .ownerName(t.getOwnerName())
                .contactPhone(t.getContactPhone())
                .contactEmail(t.getContactEmail())
                .logoUrl(Branding.logoUrl(t.getLogoUrl()))
                .primaryColor(Branding.color(t.getPrimaryColor(), Branding.FECOS_PRIMARY))
                .darkColor(Branding.color(t.getDarkColor(), Branding.FECOS_DARK))
                .accentColor(Branding.color(t.getAccentColor(), Branding.FECOS_ACCENT))
                .subdomain(t.getSubdomain())
                .plan(t.getPlan() != null ? t.getPlan().name() : null)
                .build();
    }
}
