package com.fecos.tenant;

import com.fecos.auth.AuthRequest;
import com.fecos.auth.AuthService;
import com.fecos.auth.SignInLogRepository;
import com.fecos.auth.SubscriptionInactiveException;
import com.fecos.config.JwtService;
import com.fecos.users.Role;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

class TenantSubscriptionTest {

    private static TenantEntity tenant(SubscriptionType type, LocalDate start, LocalDate end, boolean disabled) {
        TenantEntity t = new TenantEntity();
        t.setTimezone("America/Chicago");
        t.setSubscriptionType(type);
        t.setSubscriptionStart(start);
        t.setSubscriptionEnd(end);
        t.setSubscriptionDisabled(disabled);
        return t;
    }

    // ── Status derivation ─────────────────────────────────────────────────────
    @Nested
    @DisplayName("Status derivation (Trial/Active/Expired/Disabled)")
    class Derivation {
        final LocalDate today = LocalDate.of(2027, 1, 20);

        @Test
        @DisplayName("unconfigured (legacy) tenant is ACTIVE and never expires")
        void legacyIsActive() {
            assertThat(SubscriptionStatus.of(tenant(null, null, null, false), today))
                    .isEqualTo(SubscriptionStatus.ACTIVE);
        }

        @Test
        @DisplayName("live trial within window is TRIAL")
        void liveTrial() {
            var t = tenant(SubscriptionType.TRIAL, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 18), false);
            assertThat(SubscriptionStatus.of(t, today)).isEqualTo(SubscriptionStatus.TRIAL);
        }

        @Test
        @DisplayName("live subscription within window is ACTIVE")
        void liveSubscription() {
            var t = tenant(SubscriptionType.SUBSCRIPTION, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), false);
            assertThat(SubscriptionStatus.of(t, today)).isEqualTo(SubscriptionStatus.ACTIVE);
        }

        @Test
        @DisplayName("past end date is EXPIRED (allowed through end date, blocked the day after)")
        void expiry() {
            var t = tenant(SubscriptionType.TRIAL, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 19), false);
            assertThat(SubscriptionStatus.of(t, today)).isEqualTo(SubscriptionStatus.EXPIRED);
            // on the end date itself it is still a live trial
            assertThat(SubscriptionStatus.of(
                    tenant(SubscriptionType.TRIAL, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 20), false), today))
                    .isEqualTo(SubscriptionStatus.TRIAL);
        }

        @Test
        @DisplayName("disabled flag wins over everything, even a valid window")
        void disabledWins() {
            var t = tenant(SubscriptionType.SUBSCRIPTION, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), true);
            assertThat(SubscriptionStatus.of(t, today)).isEqualTo(SubscriptionStatus.DISABLED);
        }

        @Test
        @DisplayName("only EXPIRED and DISABLED block login")
        void blocksLogin() {
            assertThat(SubscriptionStatus.EXPIRED.blocksLogin()).isTrue();
            assertThat(SubscriptionStatus.DISABLED.blocksLogin()).isTrue();
            assertThat(SubscriptionStatus.TRIAL.blocksLogin()).isFalse();
            assertThat(SubscriptionStatus.ACTIVE.blocksLogin()).isFalse();
        }

        @Test
        @DisplayName("trial days remaining counts inclusive of today; null when not a live trial")
        void daysRemaining() {
            // Endura window: 2027-01-04 → 2027-02-17 inclusive = 45 days.
            var trial = tenant(SubscriptionType.TRIAL, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 17), false);
            assertThat(SubscriptionStatus.trialDaysRemaining(trial, LocalDate.of(2027, 1, 4))).isEqualTo(45);
            assertThat(SubscriptionStatus.trialDaysRemaining(trial, LocalDate.of(2027, 2, 17))).isEqualTo(1); // last day
            // day after the end date => expired, no countdown
            assertThat(SubscriptionStatus.trialDaysRemaining(trial, LocalDate.of(2027, 2, 18))).isNull();
            // active-subscription / legacy => null (no trial countdown shown)
            assertThat(SubscriptionStatus.trialDaysRemaining(
                    tenant(SubscriptionType.SUBSCRIPTION, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), false),
                    LocalDate.of(2027, 1, 20))).isNull();
            assertThat(SubscriptionStatus.trialDaysRemaining(tenant(null, null, null, false), today)).isNull();
        }
    }

    // ── Full FieldOps lifecycle: enable → extend → expire → disable ─────────────
    @Nested
    @ExtendWith(MockitoExtension.class)
    @MockitoSettings(strictness = Strictness.LENIENT)
    @DisplayName("FieldOps lifecycle via Super Admin updateSubscription")
    class Lifecycle {
        @Mock TenantRepository tenantRepository;
        @Mock UserRepository userRepository;
        @Mock PasswordEncoder passwordEncoder;

        TenantService service;
        final UUID id = UUID.randomUUID();
        TenantEntity fieldOps;

        @BeforeEach
        void setUp() {
            service = new TenantService(tenantRepository, userRepository, passwordEncoder);
            fieldOps = new TenantEntity();
            fieldOps.setCompanyName("FieldOps");
            fieldOps.setTimezone("America/Chicago");
            fieldOps.setPlan(TenantPlan.PILOT);
            when(tenantRepository.findByIdAndIsDeletedFalse(id)).thenReturn(Optional.of(fieldOps));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        }

        private UpdateSubscriptionRequest req(String type, LocalDate start, LocalDate end, boolean disabled) {
            var r = new UpdateSubscriptionRequest();
            setField(r, "type", type);
            setField(r, "startDate", start);
            setField(r, "endDate", end);
            setField(r, "disabled", disabled);
            return r;
        }

        @Test
        @DisplayName("enable trial → extend → expire window → disable, each reflected in derived status")
        void fullCycle() {
            LocalDate now = LocalDate.of(2027, 1, 10);

            // 1. ENABLE a 45-day trial
            service.updateSubscription(id, req("TRIAL", LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 18), false));
            assertThat(SubscriptionStatus.of(fieldOps, now)).isEqualTo(SubscriptionStatus.TRIAL);

            // 2. EXPIRE: simulate a clock past the end date
            assertThat(SubscriptionStatus.of(fieldOps, LocalDate.of(2027, 2, 19))).isEqualTo(SubscriptionStatus.EXPIRED);

            // 3. EXTEND the end date — access reopens immediately (no cache)
            service.updateSubscription(id, req("TRIAL", LocalDate.of(2027, 1, 4), LocalDate.of(2027, 3, 31), false));
            assertThat(SubscriptionStatus.of(fieldOps, LocalDate.of(2027, 2, 19))).isEqualTo(SubscriptionStatus.TRIAL);

            // 4. DISABLE — blocks regardless of dates
            service.updateSubscription(id, req("TRIAL", LocalDate.of(2027, 1, 4), LocalDate.of(2027, 3, 31), true));
            assertThat(SubscriptionStatus.of(fieldOps, now)).isEqualTo(SubscriptionStatus.DISABLED);

            // 5. REACTIVATE (disabled=false) — reopens immediately
            service.updateSubscription(id, req("TRIAL", LocalDate.of(2027, 1, 4), LocalDate.of(2027, 3, 31), false));
            assertThat(SubscriptionStatus.of(fieldOps, now)).isEqualTo(SubscriptionStatus.TRIAL);
        }

        @Test
        @DisplayName("a subscription with no dates is rejected")
        void datesRequired() {
            assertThatThrownBy(() -> service.updateSubscription(id, req("SUBSCRIPTION", null, null, false)))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("end before start is rejected")
        void endBeforeStart() {
            assertThatThrownBy(() -> service.updateSubscription(id,
                    req("TRIAL", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 1), false)))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("clearing the type (null) wipes the window")
        void clearType() {
            service.updateSubscription(id, req("TRIAL", LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 18), false));
            service.updateSubscription(id, req(null, null, null, false));
            assertThat(fieldOps.getSubscriptionType()).isNull();
            assertThat(fieldOps.getSubscriptionStart()).isNull();
            assertThat(fieldOps.getSubscriptionEnd()).isNull();
            assertThat(SubscriptionStatus.of(fieldOps, LocalDate.of(2027, 1, 10))).isEqualTo(SubscriptionStatus.ACTIVE);
        }
    }

    // ── Login gate ──────────────────────────────────────────────────────────────
    @Nested
    @ExtendWith(MockitoExtension.class)
    @MockitoSettings(strictness = Strictness.LENIENT)
    @DisplayName("Login/session gate")
    class LoginGate {
        @Mock UserRepository userRepository;
        @Mock TenantRepository tenantRepository;
        @Mock PasswordEncoder passwordEncoder;
        @Mock JwtService jwtService;
        @Mock SignInLogRepository signInLogRepository;

        AuthService authService;
        final UUID tenantId = UUID.randomUUID();
        UserEntity user;

        @BeforeEach
        void setUp() {
            authService = new AuthService(userRepository, tenantRepository, passwordEncoder, jwtService, signInLogRepository);
            user = new UserEntity();
            user.setId(UUID.randomUUID());
            user.setTenantId(tenantId);
            user.setMobileNumber("2005551234");
            user.setPinHash("hash");
            user.setActive(true);
            user.setRoles(new java.util.HashSet<>(Set.of(Role.SERVICE_TECH)));
            lenient().when(userRepository.findByMobileNumberAndIsDeletedFalse("2005551234")).thenReturn(Optional.of(user));
            lenient().when(passwordEncoder.matches(any(), any())).thenReturn(true);
            lenient().when(jwtService.generate(any(), any())).thenReturn("token");
        }

        private AuthRequest login() {
            var r = new AuthRequest();
            setField(r, "mobileNumber", "2005551234");
            setField(r, "pin", "1234");
            return r;
        }

        private void tenantWith(SubscriptionType type, LocalDate end, boolean disabled) {
            var t = tenant(type, LocalDate.of(2027, 1, 1), end, disabled);
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantId)).thenReturn(Optional.of(t));
        }

        @Test
        @DisplayName("expired trial blocks login")
        void expiredBlocks() {
            tenantWith(SubscriptionType.TRIAL, LocalDate.of(2000, 1, 1), false);
            assertThatThrownBy(() -> authService.login(login(), "WEB"))
                    .isInstanceOf(SubscriptionInactiveException.class)
                    .hasMessageContaining("expired");
        }

        @Test
        @DisplayName("disabled tenant blocks login")
        void disabledBlocks() {
            tenantWith(SubscriptionType.SUBSCRIPTION, LocalDate.of(2999, 1, 1), true);
            assertThatThrownBy(() -> authService.login(login(), "WEB"))
                    .isInstanceOf(SubscriptionInactiveException.class)
                    .hasMessageContaining("disabled");
        }

        @Test
        @DisplayName("live trial allows login")
        void liveTrialAllows() {
            tenantWith(SubscriptionType.TRIAL, LocalDate.of(2999, 1, 1), false);
            assertThat(authService.login(login(), "WEB").getToken()).isEqualTo("token");
        }

        @Test
        @DisplayName("super admin (no tenant) is never blocked")
        void superAdminNeverBlocked() {
            user.setTenantId(null);
            assertThat(authService.login(login(), "WEB").getToken()).isEqualTo("token");
        }
    }

    // ── Authorization: only Super Admin controls it ───────────────────────────────
    @Nested
    @DisplayName("Authorization")
    class Authz {
        @Test
        @DisplayName("SAController.updateSubscription lives under the class-level SUPER_ADMIN guard")
        void superAdminOnly() {
            var clazz = com.fecos.sa.SAController.class;
            var pre = clazz.getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class);
            assertThat(pre).isNotNull();
            assertThat(pre.value()).isEqualTo("hasRole('SUPER_ADMIN')");
            assertThat(java.util.Arrays.stream(clazz.getMethods()).anyMatch(m -> m.getName().equals("updateSubscription")))
                    .isTrue();
        }

        @Test
        @DisplayName("no tenant-facing DTO exposes subscription fields — tenants cannot change it")
        void tenantDtosHaveNoSubscriptionFields() {
            for (Class<?> dto : new Class<?>[] {UpdateBrandingRequest.class, UpdateTenantRequest.class}) {
                var names = java.util.Arrays.stream(dto.getDeclaredFields())
                        .map(java.lang.reflect.Field::getName).toList();
                assertThat(names).noneMatch(n -> n.toLowerCase().contains("subscription"));
                assertThat(names).doesNotContain("startDate", "endDate", "disabled");
            }
        }
    }

    private static void setField(Object target, String field, Object value) {
        try {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
