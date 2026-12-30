package com.fecos.tenant;

import com.fecos.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenant")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<TenantConfigResponse>> getConfig(HttpServletRequest request) {
        String subdomain = request.getHeader("X-Tenant-Subdomain");
        if (subdomain == null) subdomain = extractSubdomain(request.getServerName());

        // Authenticated callers (mobile) always get their own tenant from the JWT identity;
        // the subdomain is only a pre-login fallback. Keeps branding tenant-isolated.
        TenantEntity tenant = tenantService.resolveForConfig(authenticatedUserId(), subdomain);
        if (tenant == null) tenant = tenantService.findBySubdomain("endura");

        return ResponseEntity.ok(ApiResponse.ok(toConfig(tenant)));
    }

    /**
     * Tenant-admin self-service branding update. ADMIN-only (enforced server-side,
     * not just in the UI). The tenant is resolved from the authenticated JWT identity
     * — the client never supplies a tenant/subdomain/domain, so cross-tenant edits and
     * identity changes are impossible; any such keys in the body are ignored. Returns
     * the refreshed config so web/mobile can re-theme immediately.
     */
    @PutMapping("/branding")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<TenantConfigResponse>> updateBranding(
            @Valid @RequestBody UpdateBrandingRequest req) {
        UUID userId = authenticatedUserId();
        TenantEntity tenant = tenantService.resolveForConfig(userId, null);
        if (tenant == null) {
            throw new InsufficientAuthenticationException("No tenant for authenticated user");
        }
        TenantEntity saved = tenantService.updateBranding(tenant.getId(), req);
        return ResponseEntity.ok(ApiResponse.ok(toConfig(saved)));
    }

    private TenantConfigResponse toConfig(TenantEntity tenant) {
        return TenantConfigResponse.builder()
                .companyName(tenant.getCompanyName())
                .subdomain(tenant.getSubdomain())
                .logoUrl(Branding.logoUrl(tenant.getLogoUrl()))
                .faviconUrl(tenant.getFaviconUrl())
                .primaryColor(Branding.color(tenant.getPrimaryColor(), Branding.FECOS_PRIMARY))
                .darkColor(Branding.color(tenant.getDarkColor(), Branding.FECOS_DARK))
                .accentColor(Branding.color(tenant.getAccentColor(), Branding.FECOS_ACCENT))
                .backgroundColor(Branding.color(tenant.getBackgroundColor(), Branding.FECOS_BACKGROUND))
                .plan(tenant.getPlan().name())
                .timezone(tenant.getTimezone() != null ? tenant.getTimezone() : "America/Chicago")
                .build();
    }

    /** User id from the JWT (SecurityContext subject), or null when unauthenticated. */
    private UUID authenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        try {
            return UUID.fromString(auth.getName());
        } catch (IllegalArgumentException e) {
            return null; // anonymous / non-UUID principal
        }
    }

    @GetMapping("/check-subdomain")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> checkSubdomain(@RequestParam String value) {
        boolean available = !tenantService.subdomainExists(value);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("available", available)));
    }

    private String extractSubdomain(String host) {
        if (host == null || host.startsWith("localhost") || host.startsWith("127.")) {
            return null;
        }
        String[] parts = host.split("\\.");
        return parts.length >= 3 ? parts[0] : null;
    }
}
