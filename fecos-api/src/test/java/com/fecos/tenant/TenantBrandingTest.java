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

    // ── Settings-update DTO validation ────────────────────────────────────────
    @Nested
    @DisplayName("Settings update validation")
    class SettingsUpdateValidation {
        static ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        Validator validator = factory.getValidator();

        @AfterAll
        static void close() {
            factory.close();
        }

        @Test
        @DisplayName("company name and owner name are both required")
        void requiresCompanyAndOwner() throws Exception {
            UpdateBrandingRequest req = base();
            set(req, "companyName", "   ");
            set(req, "ownerName", "");
            var v = validator.validate(req);
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("companyName"));
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("ownerName"));
        }

        @Test
        @DisplayName("invalid email, phone, logo URL and hex colours are rejected")
        void rejectsBadValues() throws Exception {
            UpdateBrandingRequest req = base();
            set(req, "contactEmail", "not-an-email");
            set(req, "contactPhone", "phone!!");
            set(req, "logoUrl", "ftp://nope");
            set(req, "primaryColor", "red");
            var v = validator.validate(req);
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("contactEmail"));
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("contactPhone"));
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("logoUrl"));
            assertThat(v).anyMatch(x -> x.getPropertyPath().toString().equals("primaryColor"));
        }

        @Test
        @DisplayName("blank optional fields are valid (they clear the field) and full valid payload passes")
        void acceptsGoodAndBlankOptionals() throws Exception {
            UpdateBrandingRequest req = base();
            // optional fields left blank must NOT be validation errors
            set(req, "contactPhone", "");
            set(req, "contactEmail", "");
            set(req, "logoUrl", "");
            assertThat(validator.validate(req)).isEmpty();

            UpdateBrandingRequest full = base();
            set(full, "contactPhone", "(555) 123-4567");
            set(full, "contactEmail", "ops@acme.com");
            set(full, "logoUrl", "https://cdn.x.com/logo.png");
            assertThat(validator.validate(full)).isEmpty();
        }

        @Test
        @DisplayName("DTO carries no tenant-identity fields — domain/subdomain/plan/tenant are not editable here")
        void noIdentityFields() {
            var names = java.util.Arrays.stream(UpdateBrandingRequest.class.getDeclaredFields())
                    .map(java.lang.reflect.Field::getName).toList();
            assertThat(names).doesNotContain(
                    "subdomain", "domain", "tenantId", "id", "plan", "backgroundColor");
            assertThat(names).contains(
                    "companyName", "ownerName", "contactPhone", "contactEmail", "logoUrl",
                    "primaryColor", "darkColor", "accentColor");
        }

        // Minimal valid payload (required fields set, valid colours).
        private static UpdateBrandingRequest base() throws Exception {
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            set(req, "companyName", "Acme Oilfield");
            set(req, "ownerName", "Jane Doe");
            set(req, "primaryColor", "#1E3A8A");
            set(req, "darkColor", "#0A1F4D");
            set(req, "accentColor", "#60A5FA");
            return req;
        }

        private static void set(Object target, String field, String value) throws Exception {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        }
    }

    // ── Server-side authorization guard ───────────────────────────────────────
    @Nested
    @DisplayName("Settings/branding/logo authorization")
    class AuthzGuard {

        @Test
        @DisplayName("updateBranding, getSettings and uploadLogo are all ADMIN-only (server-side @PreAuthorize)")
        void adminOnly() throws Exception {
            for (String name : new String[] {"updateBranding", "getSettings", "uploadLogo"}) {
                var method = java.util.Arrays.stream(TenantController.class.getMethods())
                        .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
                var pre = method.getAnnotation(
                        org.springframework.security.access.prepost.PreAuthorize.class);
                assertThat(pre).as("@PreAuthorize on " + name).isNotNull();
                assertThat(pre.value()).isEqualTo("hasRole('ADMIN')");
            }
        }

        @Test
        @DisplayName("settings/branding/logo endpoints take no tenant id — tenant comes from the JWT, never the client")
        void noClientTenantParam() {
            var update = java.util.Arrays.stream(TenantController.class.getMethods())
                    .filter(m -> m.getName().equals("updateBranding")).findFirst().orElseThrow();
            assertThat(update.getParameterTypes()).containsExactly(UpdateBrandingRequest.class);

            var settings = java.util.Arrays.stream(TenantController.class.getMethods())
                    .filter(m -> m.getName().equals("getSettings")).findFirst().orElseThrow();
            assertThat(settings.getParameterTypes()).isEmpty();

            // uploadLogo only takes the multipart file — no tenant id/path variable.
            var logo = java.util.Arrays.stream(TenantController.class.getMethods())
                    .filter(m -> m.getName().equals("uploadLogo")).findFirst().orElseThrow();
            assertThat(logo.getParameterTypes())
                    .containsExactly(org.springframework.web.multipart.MultipartFile.class);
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
        @DisplayName("updateBranding sets company/owner/contacts/colours; subdomain and plan are untouched")
        void updateBrandingMutatesOnlyEditableFields() {
            TenantEntity a = new TenantEntity();
            a.setCompanyName("Old Name");
            a.setSubdomain("tenant-a");
            a.setPlan(TenantPlan.PILOT);
            a.setPrimaryColor("#111111");
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            UpdateBrandingRequest req = buildReq(m -> {
                m.put("companyName", "  New Name  ");
                m.put("ownerName", "  Jane Doe  ");
                m.put("contactPhone", "(555) 123-4567");
                m.put("contactEmail", "ops@acme.com");
                m.put("logoUrl", "https://cdn.x.com/logo.png");
                m.put("primaryColor", "#1E3A8A");
                m.put("darkColor", "#0A1F4D");
                m.put("accentColor", "#60A5FA");
            });
            TenantEntity saved = service.updateBranding(tenantA, req);

            assertThat(saved.getCompanyName()).isEqualTo("New Name"); // trimmed
            assertThat(saved.getOwnerName()).isEqualTo("Jane Doe");   // trimmed
            assertThat(saved.getContactPhone()).isEqualTo("(555) 123-4567");
            assertThat(saved.getContactEmail()).isEqualTo("ops@acme.com");
            assertThat(saved.getLogoUrl()).isEqualTo("https://cdn.x.com/logo.png");
            assertThat(saved.getPrimaryColor()).isEqualTo("#1E3A8A");
            assertThat(saved.getDarkColor()).isEqualTo("#0A1F4D");
            assertThat(saved.getAccentColor()).isEqualTo("#60A5FA");
            // identity + commercial fields are never changed by a settings save
            assertThat(saved.getSubdomain()).isEqualTo("tenant-a");
            assertThat(saved.getPlan()).isEqualTo(TenantPlan.PILOT);
        }

        @Test
        @DisplayName("blank optional fields clear them; required name/owner are kept")
        void updateBrandingClearsBlankOptionals() {
            TenantEntity a = new TenantEntity();
            a.setContactPhone("old-phone");
            a.setContactEmail("old@x.com");
            a.setLogoUrl("https://old/logo.png");
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            UpdateBrandingRequest req = buildReq(m -> {
                m.put("companyName", "Acme");
                m.put("ownerName", "Jane");
                m.put("contactPhone", "   ");
                m.put("contactEmail", "");
                m.put("logoUrl", "");
            });
            TenantEntity saved = service.updateBranding(tenantA, req);

            assertThat(saved.getContactPhone()).isNull();
            assertThat(saved.getContactEmail()).isNull();
            assertThat(saved.getLogoUrl()).isNull();
            assertThat(saved.getCompanyName()).isEqualTo("Acme");
            assertThat(saved.getOwnerName()).isEqualTo("Jane");
        }

        @Test
        @DisplayName("updateBranding targets exactly the resolved tenant id (no cross-tenant write)")
        void updateBrandingIsScopedToTenant() {
            TenantEntity a = new TenantEntity();
            a.setSubdomain("tenant-a");
            a.setPlan(TenantPlan.PILOT);
            when(tenantRepository.findByIdAndIsDeletedFalse(tenantA)).thenReturn(Optional.of(a));
            when(tenantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            service.updateBranding(tenantA, buildReq(m -> {
                m.put("companyName", "Acme");
                m.put("ownerName", "Jane");
            }));

            verify(tenantRepository).findByIdAndIsDeletedFalse(tenantA);
            verify(tenantRepository, never()).findByIdAndIsDeletedFalse(tenantB);
        }

        private UpdateBrandingRequest buildReq(java.util.function.Consumer<java.util.Map<String, String>> fill) {
            var values = new java.util.HashMap<String, String>();
            fill.accept(values);
            UpdateBrandingRequest req = new UpdateBrandingRequest();
            try {
                for (var e : values.entrySet()) {
                    var f = UpdateBrandingRequest.class.getDeclaredField(e.getKey());
                    f.setAccessible(true);
                    f.set(req, e.getValue());
                }
            } catch (ReflectiveOperationException ex) {
                throw new RuntimeException(ex);
            }
            return req;
        }
    }
}
