package com.fecos.auth;

import com.fecos.config.JwtService;
import com.fecos.tenant.TenantContext;
import com.fecos.tenant.TenantEntity;
import com.fecos.tenant.TenantRepository;
import com.fecos.users.Role;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SignInLogRepository signInLogRepository;

    public AuthResponse login(AuthRequest request, String platform) {
        UUID tenantId = TenantContext.get();
        UserEntity user = findUser(request.getMobileNumber(), tenantId);

        if (!user.isActive()) throw new BadCredentialsException("Account is disabled");
        if (!passwordEncoder.matches(request.getPin(), user.getPinHash()))
            throw new BadCredentialsException("Invalid credentials");

        // Trial/subscription gate — only after valid credentials, so tenant status never leaks
        // to unauthenticated probing. Super admins (no tenant) are never blocked.
        assertTenantActive(user);

        try {
            signInLogRepository.save(SignInLogEntity.builder()
                    .userId(user.getId())
                    .tenantId(user.getTenantId())
                    .platform(platform)
                    .build());
        } catch (Exception e) {
            log.error("Failed to save sign-in log for user {}: {}", user.getId(), e.getMessage());
        }

        return buildResponse(user, generateToken(user));
    }

    public AuthResponse me(String userId) {
        UserEntity user = userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new BadCredentialsException("User not found"));
        // Re-check on every authenticated refresh/session-restore: this is the "after a
        // successful sync" point where an expired/disabled tenant is caught and the client
        // logs the user out. Offline clients never reach here, so work in progress is never
        // interrupted by a stale cached status.
        assertTenantActive(user);
        return buildResponse(user, null);
    }

    /**
     * Blocks access when the user's tenant trial/subscription is expired or disabled.
     * ponytail: enforced only at login and /me (session refresh), not as a global request
     * filter — a filter would interrupt an offline-then-reconnecting field user mid-task,
     * which the requirements explicitly forbid.
     */
    private void assertTenantActive(UserEntity user) {
        if (user.getTenantId() == null) return; // super admin — no tenant
        TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(user.getTenantId()).orElse(null);
        if (tenant == null) return;
        com.fecos.tenant.SubscriptionStatus status = com.fecos.tenant.SubscriptionStatus.of(tenant);
        if (status.blocksLogin()) {
            throw new SubscriptionInactiveException(
                    status == com.fecos.tenant.SubscriptionStatus.EXPIRED
                            ? "Your subscription has expired. Please contact your administrator to restore access."
                            : "Access to this account has been disabled. Please contact support.");
        }
    }

    // Called by SAController — generates a tenant-ADMIN token without password check
    public AuthResponse impersonateToken(UUID tenantId) {
        if (!tenantRepository.findByIdAndIsDeletedFalse(tenantId).isPresent())
            throw new BadCredentialsException("Tenant not found");

        UserEntity admin = userRepository.findByTenantIdAndRoleOrderByCreatedAt(tenantId, Role.ADMIN)
                .stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("No ADMIN user found for tenant"));

        return buildResponse(admin, generateToken(admin));
    }

    private String generateToken(UserEntity user) {
        Map<String, Object> claims = new HashMap<>();
        var roleNames = user.getRoles().stream().map(Role::name).toList();
        claims.put("roles", roleNames);
        Role primary = user.getPrimaryRole();
        if (primary != null) claims.put("role", primary.name()); // backward compat
        if (user.getMobileNumber() != null) claims.put("mobileNumber", user.getMobileNumber());
        if (user.getTenantId() != null) claims.put("tenantId", user.getTenantId().toString());
        return jwtService.generate(user.getId().toString(), claims);
    }

    private AuthResponse buildResponse(UserEntity user, String token) {
        String tenantName = null;
        String primaryColor = null, darkColor = null, accentColor = null;
        if (user.getTenantId() != null) {
            TenantEntity tenant = tenantRepository.findByIdAndIsDeletedFalse(user.getTenantId()).orElse(null);
            if (tenant != null) {
                tenantName    = tenant.getCompanyName();
                primaryColor  = tenant.getPrimaryColor();
                darkColor     = tenant.getDarkColor();
                accentColor   = tenant.getAccentColor();
            }
        }
        return AuthResponse.builder()
                .token(token)
                .id(user.getId().toString())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .role(user.getPrimaryRole())
                .roles(user.getRoles().stream().map(Role::name).toList())
                .tenantId(user.getTenantId() != null ? user.getTenantId().toString() : null)
                .tenantName(tenantName)
                .primaryColor(primaryColor)
                .darkColor(darkColor)
                .accentColor(accentColor)
                .build();
    }

    public void changePin(String userId, ChangePinRequest request) {
        UserEntity user = userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new BadCredentialsException("User not found"));
        if (!passwordEncoder.matches(request.getCurrentPin(), user.getPinHash()))
            throw new BadCredentialsException("Current PIN is incorrect");
        user.setPinHash(passwordEncoder.encode(request.getNewPin()));
        userRepository.save(user);
    }

    private UserEntity findUser(String mobileNumber, UUID tenantId) {
        if (tenantId != null) {
            return userRepository.findByMobileNumberAndTenantIdAndIsDeletedFalse(mobileNumber, tenantId)
                    .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        }
        // No subdomain context — production never reaches here (each client has its own subdomain).
        // On localhost, fall back to searching all tenants so dev login works without a subdomain field.
        return userRepository.findByMobileNumberAndIsDeletedFalse(mobileNumber)
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
    }
}
