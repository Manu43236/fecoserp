package com.fecos.tenant;

import com.fecos.users.Role;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TenantService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public boolean subdomainExists(String subdomain) {
        return tenantRepository.existsBySubdomainAndIsDeletedFalse(subdomain);
    }

    public TenantEntity findBySubdomain(String subdomain) {
        return tenantRepository.findBySubdomainAndIsDeletedFalse(subdomain)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found: " + subdomain));
    }

    /**
     * Resolve the tenant whose branding a client may read. An authenticated user always
     * gets their OWN tenant (from the JWT identity) — never a subdomain another client
     * could spoof — which keeps branding tenant-isolated. The subdomain is used only
     * pre-login (web host/header), where there is no authenticated user.
     */
    public TenantEntity resolveForConfig(UUID authUserId, String subdomain) {
        if (authUserId != null) {
            UUID tenantId = userRepository.findById(authUserId)
                    .map(UserEntity::getTenantId).orElse(null);
            if (tenantId != null) {
                return tenantRepository.findByIdAndIsDeletedFalse(tenantId).orElse(null);
            }
        }
        if (subdomain != null) {
            return tenantRepository.findBySubdomainAndIsDeletedFalse(subdomain).orElse(null);
        }
        return null;
    }

    public List<TenantResponse> findAll() {
        return tenantRepository.findAllByIsDeletedFalseOrderByCompanyNameAsc()
                .stream().map(TenantResponse::from).toList();
    }

    @Transactional
    public TenantResponse create(CreateTenantRequest req) {
        if (tenantRepository.existsBySubdomainAndIsDeletedFalse(req.getSubdomain()))
            throw new IllegalArgumentException("Subdomain already in use: " + req.getSubdomain());

        TenantEntity tenant = new TenantEntity();
        tenant.setCompanyName(req.getCompanyName());
        tenant.setSubdomain(req.getSubdomain());
        tenant.setOwnerName(req.getOwnerName());
        tenant.setContactPhone(req.getContactPhone());
        tenant.setContactEmail(req.getContactEmail());
        tenant.setPrimaryColor(req.getPrimaryColor() != null ? req.getPrimaryColor() : "#751903");
        tenant.setDarkColor(req.getDarkColor() != null ? req.getDarkColor() : "#3F0C00");
        tenant.setAccentColor(req.getAccentColor() != null ? req.getAccentColor() : "#E5D4CF");
        if (req.getBackgroundColor() != null) tenant.setBackgroundColor(req.getBackgroundColor());
        tenant.setPlan(req.getPlan() != null ? TenantPlan.valueOf(req.getPlan()) : TenantPlan.PILOT);
        tenant.setActive(true);
        tenant = tenantRepository.save(tenant);

        // Seed initial ADMIN user
        if (userRepository.existsByMobileNumberAndTenantIdAndIsDeletedFalse(req.getAdminMobileNumber(), tenant.getId()))
            throw new IllegalArgumentException("Mobile number already registered for this tenant");

        UserEntity admin = new UserEntity();
        admin.setTenantId(tenant.getId());
        admin.setFullName(req.getAdminFullName());
        admin.setMobileNumber(req.getAdminMobileNumber());
        admin.setPinHash(passwordEncoder.encode(req.getAdminPin()));
        admin.setRoles(new java.util.HashSet<>(java.util.Set.of(Role.ADMIN)));
        admin.setActive(true);
        userRepository.save(admin);

        return TenantResponse.from(tenant);
    }

    @Transactional
    public TenantResponse update(UUID id, UpdateTenantRequest req) {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        tenant.setCompanyName(req.getCompanyName());
        tenant.setOwnerName(req.getOwnerName());
        tenant.setContactPhone(req.getContactPhone());
        tenant.setContactEmail(req.getContactEmail());
        if (req.getPrimaryColor() != null) tenant.setPrimaryColor(req.getPrimaryColor());
        if (req.getDarkColor() != null) tenant.setDarkColor(req.getDarkColor());
        if (req.getAccentColor() != null) tenant.setAccentColor(req.getAccentColor());
        if (req.getBackgroundColor() != null) tenant.setBackgroundColor(req.getBackgroundColor());
        if (req.getPlan() != null) tenant.setPlan(TenantPlan.valueOf(req.getPlan()));
        if (req.getLogoUrl() != null) tenant.setLogoUrl(req.getLogoUrl());

        return TenantResponse.from(tenantRepository.save(tenant));
    }

    /**
     * Tenant-admin self-service branding update. The tenant id MUST come from the
     * authenticated caller's identity (never from the request body) — callers can
     * only ever edit their own tenant, so cross-tenant edits are impossible here.
     * Only the company name and the four brand colours are mutated; subdomain,
     * plan and ownership are untouched.
     */
    @Transactional
    public TenantEntity updateBranding(UUID tenantId, UpdateBrandingRequest req) {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        // Required identity-of-company fields: always trimmed-and-set (never cleared).
        tenant.setCompanyName(req.getCompanyName().trim());
        tenant.setOwnerName(req.getOwnerName().trim());

        // Optional fields (full-resource PUT): blank clears, non-blank updates.
        tenant.setContactPhone(blankToNull(req.getContactPhone()));
        tenant.setContactEmail(blankToNull(req.getContactEmail()));
        tenant.setLogoUrl(blankToNull(req.getLogoUrl()));

        // Colours are always sent by the form; set when present (null = leave as-is).
        if (req.getPrimaryColor() != null) tenant.setPrimaryColor(req.getPrimaryColor());
        if (req.getDarkColor() != null) tenant.setDarkColor(req.getDarkColor());
        if (req.getAccentColor() != null) tenant.setAccentColor(req.getAccentColor());

        return tenantRepository.save(tenant);
    }

    @Transactional
    public void updateLogoUrl(UUID tenantId, String url) {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(tenantId)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        tenant.setLogoUrl(url);
        tenantRepository.save(tenant);
    }

    /** Trim a value; a null or blank input clears the field (returns null). */
    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Super-Admin-only: enable/extend/disable a tenant's trial or subscription. Setting a later
     * endDate is an "extend"; toggling {@code disabled} is disable/reactivate. Because status is
     * derived from these dates at read time, reactivating or extending reopens access immediately.
     */
    @Transactional
    public TenantResponse updateSubscription(UUID id, UpdateSubscriptionRequest req) {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

        SubscriptionType type = (req.getType() == null || req.getType().isBlank())
                ? null
                : SubscriptionType.valueOf(req.getType().trim().toUpperCase());

        if (type != null) {
            if (req.getStartDate() == null || req.getEndDate() == null)
                throw new IllegalArgumentException("Start and end dates are required for a trial or subscription");
            if (req.getEndDate().isBefore(req.getStartDate()))
                throw new IllegalArgumentException("End date must be on or after the start date");
        }

        tenant.setSubscriptionType(type);
        tenant.setSubscriptionStart(type == null ? null : req.getStartDate());
        tenant.setSubscriptionEnd(type == null ? null : req.getEndDate());
        tenant.setSubscriptionDisabled(req.isDisabled());

        return TenantResponse.from(tenantRepository.save(tenant));
    }

    @Transactional
    public void deactivate(UUID id) {
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
        tenant.setDeleted(true);
        tenantRepository.save(tenant);
    }
}
