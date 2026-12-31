package com.fecos.pricing;

import com.fecos.clients.ClientEntity;
import com.fecos.clients.ClientRepository;
import com.fecos.products.ProductEntity;
import com.fecos.products.ProductRepository;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/** The suffix/punctuation fallback: matches a stray variant, but never two distinct companies. */
@ExtendWith(MockitoExtension.class)
class ClientRateFallbackMatchTest {

    @Mock ClientProductRateRepository rateRepository;
    @Mock ClientRepository clientRepository;
    @Mock ProductRepository productRepository;
    @Mock UserRepository userRepository;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    private void auth(List<ClientEntity> clients) {
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(USER.toString(), null, List.of()));
        SecurityContextHolder.setContext(ctx);
        var me = new UserEntity();
        me.setId(USER);
        me.setTenantId(TENANT);
        when(userRepository.findById(USER)).thenReturn(Optional.of(me));
        when(clientRepository.search(eq(TENANT), isNull(), isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(clients));
        var chemx = new ProductEntity();
        chemx.setId(UUID.randomUUID());
        chemx.setName("ChemX");
        when(productRepository.findAllByTenantIdAndIsDeletedFalse(TENANT)).thenReturn(List.of(chemx));
    }

    @AfterEach
    void clearAuth() { SecurityContextHolder.clearContext(); }

    private ClientRateService service() {
        return new ClientRateService(rateRepository, clientRepository, productRepository, userRepository);
    }

    private ClientEntity client(String name) {
        var c = new ClientEntity();
        c.setId(UUID.randomUUID());
        c.setCompanyName(name);
        return c;
    }

    private MockMultipartFile csv(String body) {
        return new MockMultipartFile("file", "rates.csv", "text/csv", body.getBytes());
    }

    @Test
    @DisplayName("sheet without the ', LLC' suffix still matches the master that has it")
    void matchesSuffixVariant() throws Exception {
        auth(List.of(client("W.B. Rusk Oil & Gas, LLC")));

        var result = service().preview(csv("""
                Company,Product,Rate
                W.B. Rusk Oil & Gas,ChemX,2.5
                """));

        assertThat(result.summary().unknownClient()).isZero();
        assertThat(result.summary().newRates()).isEqualTo(1);
    }

    @Test
    @DisplayName("an ambiguous suffix collapse (two distinct companies) stays UNKNOWN_CLIENT")
    void ambiguousStaysUnknown() throws Exception {
        auth(List.of(client("Cardinal Oil, LLC"), client("Cardinal Oil, Inc.")));

        var result = service().preview(csv("""
                Company,Product,Rate
                Cardinal Oil,ChemX,2.5
                """));

        assertThat(result.summary().unknownClient()).isEqualTo(1);
        assertThat(result.summary().newRates()).isZero();
    }
}
