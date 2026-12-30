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

    // ── Tenant isolation of the config endpoint resolver ──────────────────────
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
    }
}
