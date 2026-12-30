package com.fecos.tenant;

import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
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

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantBrandingTest {

    // ── Read-time defaults + sanitisation ─────────────────────────────────────
    @Nested
    @DisplayName("Branding defaults/sanitise")
    class Defaults {

        @Test
        @DisplayName("null/invalid colour falls back to the FECOS default")
        void colourDefaults() {
            assertThat(Branding.color(null, Branding.FECOS_PRIMARY)).isEqualTo(Branding.FECOS_PRIMARY);
            assertThat(Branding.color("", Branding.FECOS_PRIMARY)).isEqualTo(Branding.FECOS_PRIMARY);
            assertThat(Branding.color("blue", Branding.FECOS_PRIMARY)).isEqualTo(Branding.FECOS_PRIMARY);
            assertThat(Branding.color("#12345", Branding.FECOS_PRIMARY)).isEqualTo(Branding.FECOS_PRIMARY);
            assertThat(Branding.color("#GGGGGG", Branding.FECOS_PRIMARY)).isEqualTo(Branding.FECOS_PRIMARY);
        }

        @Test
        @DisplayName("valid colour is kept as-is")
        void colourKept() {
            assertThat(Branding.color("#1E3A8A", Branding.FECOS_PRIMARY)).isEqualTo("#1E3A8A");
        }

        @Test
        @DisplayName("invalid/non-http logo URL becomes null (clients fall back to display name)")
        void logoDefaults() {
            assertThat(Branding.logoUrl(null)).isNull();
            assertThat(Branding.logoUrl("notaurl")).isNull();
            assertThat(Branding.logoUrl("ftp://x/y.png")).isNull();
            assertThat(Branding.logoUrl("javascript:alert(1)")).isNull();
            assertThat(Branding.logoUrl("http://a".repeat(200))).isNull(); // over length
        }

        @Test
        @DisplayName("valid http/https logo URL is kept")
        void logoKept() {
            assertThat(Branding.logoUrl("https://cdn.x.com/logo.png")).isEqualTo("https://cdn.x.com/logo.png");
        }
    }

    // ── Save-side validation (bean validation on the DTO) ─────────────────────
    @Nested
    @DisplayName("Save-side validation")
    class SaveValidation {
        static ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        Validator validator = factory.getValidator();

        @AfterAll
        static void close() {
            factory.close();
        }

        @Test
        @DisplayName("bad hex colour and non-http logo are rejected on save")
        void rejectsBadValues() throws Exception {
            UpdateTenantRequest req = new UpdateTenantRequest();
            set(req, "companyName", "Acme");
            set(req, "primaryColor", "red");
            set(req, "logoUrl", "ftp://nope");

            var violations = validator.validate(req);
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("primaryColor"));
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("logoUrl"));
        }

        @Test
        @DisplayName("valid branding passes validation")
        void acceptsGoodValues() throws Exception {
            UpdateTenantRequest req = new UpdateTenantRequest();
            set(req, "companyName", "Acme");
            set(req, "primaryColor", "#1E3A8A");
            set(req, "backgroundColor", "#FFFFFF");
            set(req, "logoUrl", "https://cdn.x.com/logo.png");

            assertThat(validator.validate(req)).isEmpty();
        }

        private static void set(Object target, String field, String value) throws Exception {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        }
    }

    // ── Branding-update DTO validation ────────────────────────────────────────
    @Nested
    @DisplayName("Branding update validation")
    class BrandingUpdateValidation {
        static ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        Validator validator = factory.getValidator();

        @AfterAll
        static void close() {
            factory.close();
        }

        @Test
        @DisplayName("blank company name is rejected")
        void rejectsBlankName() throws Exception {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            set(req, "companyName", "   ");
            assertThat(validator.validate(req))
                    .anyMatch(v -> v.getPropertyPath().toString().equals("companyName"));
        }

        @Test
        @DisplayName("over-long company name is rejected")
        void rejectsLongName() throws Exception {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            set(req, "companyName", "x".repeat(81));
            assertThat(validator.validate(req))
                    .anyMatch(v -> v.getPropertyPath().toString().equals("companyName"));
        }

        @Test
        @DisplayName("invalid hex colours are rejected on save")
        void rejectsBadHex() throws Exception {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            set(req, "companyName", "Acme");
            set(req, "primaryColor", "red");
            set(req, "darkColor", "#12");
            set(req, "accentColor", "123456"); // missing leading #
            var violations = validator.validate(req);
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("primaryColor"));
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("darkColor"));
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("accentColor"));
        }

        @Test
        @DisplayName("valid name + colours pass")
        void acceptsGood() throws Exception {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            set(req, "companyName", "Acme Oilfield");
            set(req, "primaryColor", "#1E3A8A");
            set(req, "darkColor", "#0A1F4D");
            set(req, "accentColor", "#60A5FA");
            set(req, "backgroundColor", "#FFFFFF");
            assertThat(validator.validate(req)).isEmpty();
        }

        @Test
        @DisplayName("DTO carries no tenant-identity fields — domain/subdomain/tenant changes are impossible")
        void noIdentityFields() {
            var names = java.util.Arrays.stream(UpdateBrandingRequest.class.getDeclaredFields())
                    .map(java.lang.reflect.Field::getName).toList();
            assertThat(names).doesNotContain("subdomain", "domain", "tenantId", "id", "plan", "logoUrl");
            assertThat(names).containsExactlyInAnyOrder(
                    "HEX", "HEX_MSG", "companyName", "primaryColor", "darkColor", "accentColor", "backgroundColor");
        }

        private static void set(Object target, String field, String value) throws Exception {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        }
    }

    // ── Server-side authorization guard ───────────────────────────────────────
    @Nested
    @DisplayName("Branding update authorization")
    class AuthzGuard {

        @Test
        @DisplayName("updateBranding is ADMIN-only (server-side @PreAuthorize), not UI-only")
        void adminOnly() throws Exception {
            var method = TenantController.class.getMethod("updateBranding", UpdateBrandingRequest.class);
            var pre = method.getAnnotation(
                    org.springframework.security.access.prepost.PreAuthorize.class);
            assertThat(pre).as("@PreAuthorize must be present").isNotNull();
            assertThat(pre.value()).isEqualTo("hasRole('ADMIN')");
        }

        @Test
        @DisplayName("endpoint takes no tenant id — the tenant is resolved from the JWT, never the client")
        void noClientTenantParam() {
            var method = java.util.Arrays.stream(TenantController.class.getMethods())
                    .filter(m -> m.getName().equals("updateBranding")).findFirst().orElseThrow();
            assertThat(method.getParameterTypes()).containsExactly(UpdateBrandingRequest.class);
        }
    }

    // ── Tenant isolation of the config endpoint resolver + branding save ──────
    @Nested
    @ExtendWith(MockitoExtension.class)
    @MockitoSettings(strictness = Strictness.LENIENT)
    @DisplayName("Config tenant isolation")
    class Isolation {

        @Mock TenantRepository tenantRepository;
        @Mock UserRepository userRepository;
        @Mock PasswordEncoder passwordEncoder;

        TenantService service;

        final UUID userA = UUID.randomUUID();
        final UUID tenantA = UUID.randomUUID();
        final UUID tenantB = UUID.randomUUID();

        @BeforeEach
        void setUp() {
            service = new TenantService(tenantRepository, userRepository, passwordEncoder);
        }

        @Test
        @DisplayName("authenticated user always gets their OWN tenant, ignoring a spoofed subdomain")
        void authenticatedUserGetsOwnTenant() {
            UserEntity u = new UserEntity();
            u.setTenantId(tenantA);
            when(userRepository.findById(userA)).thenReturn(Optional.of(u));
            TenantEntity a = new TenantEntity();
            a.setCompanyName("Tenant A");
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));

            // subdomain points at a DIFFERENT tenant — must be ignored for an authed user
            TenantEntity resolved = service.resolveForConfig(userA, "tenant-b");

            assertThat(resolved).isSameAs(a);
            verify(tenantRepository, never()).findBySubdomainAndIsDeletedFalse(any());
        }

        @Test
        @DisplayName("unauthenticated request falls back to subdomain (pre-login web)")
        void unauthenticatedUsesSubdomain() {
            TenantEntity b = new TenantEntity();
            when(tenantRepository.findBySubdomainAndIsDeletedFalse("tenant-b")).thenReturn(Optional.of(b));

            assertThat(service.resolveForConfig(null, "tenant-b")).isSameAs(b);
            verify(userRepository, never()).findById(any());
        }

        @Test
        @DisplayName("updateBranding mutates only name + colours; subdomain and plan are untouched")
        void updateBrandingMutatesOnlyBranding() {
            TenantEntity a = new TenantEntity();
            a.setCompanyName("Old Name");
            a.setSubdomain("tenant-a");
            a.setPlan(TenantPlan.PILOT);
            a.setPrimaryColor("#111111");
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            UpdateBrandingRequest req = buildReq("  New Name  ", "#1E3A8A", "#0A1F4D", "#60A5FA", "#FFFFFF");
            TenantEntity saved = service.updateBranding(tenantA, req);

            assertThat(saved.getCompanyName()).isEqualTo("New Name"); // trimmed
            assertThat(saved.getPrimaryColor()).isEqualTo("#1E3A8A");
            assertThat(saved.getDarkColor()).isEqualTo("#0A1F4D");
            assertThat(saved.getAccentColor()).isEqualTo("#60A5FA");
            assertThat(saved.getBackgroundColor()).isEqualTo("#FFFFFF");
            // identity + commercial fields are never changed by a branding save
            assertThat(saved.getSubdomain()).isEqualTo("tenant-a");
            assertThat(saved.getPlan()).isEqualTo(TenantPlan.PILOT);
        }

        @Test
        @DisplayName("updateBranding targets exactly the resolved tenant id (no cross-tenant write)")
        void updateBrandingIsScopedToTenant() {
            TenantEntity a = new TenantEntity();
            a.setSubdomain("tenant-a");
            a.setPlan(TenantPlan.PILOT);
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            service.updateBranding(tenantA, buildReq("Acme", null, null, null, null));

            verify(tenantRepository).findByIdAndIsDeletedFalse(tenantA);
            verify(tenantRepository, never()).findByIdAndIsDeletedFalse(tenantB);
        }

        private UpdateBrandingRequest buildReq(String name, String p, String d, String a, String bg) {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            try {
                for (var e : new String[][] {
                        {"companyName", name}, {"primaryColor", p}, {"darkColor", d},
                        {"accentColor", a}, {"backgroundColor", bg}}) {
                    if (e[1] == null) continue;
                    var f = UpdateBrandingRequest.class.getDeclaredField(e[0]);
                    f.setAccessible(true);
                    f.set(req, e[1]);
                }
            } catch (ReflectiveOperationException ex) {
                throw new RuntimeException(ex);
            }
            return req;
        }
    }
}
