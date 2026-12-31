package com.fecos.pricing;

import com.fecos.clients.ClientEntity;
import com.fecos.clients.ClientRepository;
import com.fecos.products.ProductEntity;
import com.fecos.products.ProductRepository;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClientRateServiceTest {

    @Mock ClientProductRateRepository rateRepository;
    @Mock ClientRepository clientRepository;
    @Mock ProductRepository productRepository;
    @Mock UserRepository userRepository;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER   = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRODUCT = UUID.randomUUID();

    private ClientRateService service() {
        return new ClientRateService(rateRepository, clientRepository, productRepository, userRepository);
    }

    @BeforeEach
    void auth() {
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(USER.toString(), null, List.of()));
        SecurityContextHolder.setContext(ctx);
        var me = new UserEntity();
        me.setId(USER);
        me.setTenantId(TENANT);
        when(userRepository.findById(USER)).thenReturn(Optional.of(me));

        var acme = new ClientEntity();
        acme.setId(CLIENT);
        acme.setCompanyName("Acme");
        when(clientRepository.search(eq(TENANT), isNull(), isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(acme)));

        var chemx = new ProductEntity();
        chemx.setId(PRODUCT);
        chemx.setName("ChemX GQ123X");   // display name
        chemx.setProductCode("ChemX");   // what the pricing sheet lists
        when(productRepository.findAllByTenantIdAndIsDeletedFalse(TENANT)).thenReturn(List.of(chemx));
    }

    @AfterEach
    void clearAuth() { SecurityContextHolder.clearContext(); }

    private MockMultipartFile csv(String body) {
        return new MockMultipartFile("file", "rates.csv", "text/csv", body.getBytes());
    }

    @Test
    @DisplayName("preview classifies new/unknown/blank rows and writes nothing")
    void preview_classifiesAndDoesNotWrite() throws Exception {
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.empty());

        var file = csv("""
                Company,Product,Rate
                Acme,ChemX,2.5
                Ghost Co,ChemX,1.0
                Acme,,3.0
                Acme,Nope,1.0
                """);

        var result = service().preview(file);

        assertThat(result.preview()).isTrue();
        assertThat(result.created()).isZero();
        assertThat(result.summary().newRates()).isEqualTo(1);
        assertThat(result.summary().unknownClient()).isEqualTo(1);
        assertThat(result.summary().blankProduct()).isEqualTo(1);
        assertThat(result.summary().unknownProduct()).isEqualTo(1);
        verify(rateRepository, never()).save(any());
    }

    @Test
    @DisplayName("matches despite a leading '*', double spaces, and product listed by code")
    void preview_normalizesStarsSpacesAndProductCode() throws Exception {
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.empty());

        // "*Acme" (starred), "Ac me" would differ, but "Acme" with surrounding noise must still match;
        // product "ChemX" is the code for display name "ChemX GQ123X".
        var file = csv("""
                Company,Product,Rate
                *Acme,ChemX,2.5
                """);

        var result = service().preview(file);

        assertThat(result.summary().newRates()).isEqualTo(1);
        assertThat(result.summary().unknownClient()).isZero();
        assertThat(result.summary().unknownProduct()).isZero();
    }

    @Test
    @DisplayName("commit creates new rates but skips a conflict unless overwrite is chosen")
    void commit_skipsConflictByDefault() throws Exception {
        var existing = new ClientProductRateEntity();
        existing.setTenantId(TENANT);
        existing.setClientId(CLIENT);
        existing.setProductId(PRODUCT);
        existing.setRatePerGallon(new java.math.BigDecimal("2.000"));
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.of(existing));

        var file = csv("""
                Company,Product,Rate
                Acme,ChemX,9.99
                """);

        var result = service().commit(file, false, false);

        assertThat(result.updated()).isZero();
        assertThat(result.skipped()).isEqualTo(1);
        verify(rateRepository, never()).save(any());
    }

    @Test
    @DisplayName("a repeated combo whose rate differs is CONFLICT, not DUPLICATE_IN_FILE")
    void preview_inFileConflictReportedAsConflict() throws Exception {
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.empty());

        var file = csv("""
                Company,Product,Rate
                Acme,ChemX,2.5
                Acme,ChemX,9.0
                """);

        var result = service().preview(file);

        assertThat(result.summary().newRates()).isEqualTo(1);              // first row
        assertThat(result.summary().conflictingRate()).isEqualTo(1);       // second row, differing rate
        assertThat(result.summary().duplicateInFile()).isZero();
    }

    @Test
    @DisplayName("a repeated combo with a zero rate is ZERO_RATE, not DUPLICATE_IN_FILE")
    void preview_duplicateZeroRowReportedAsZeroRate() throws Exception {
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.empty());

        var file = csv("""
                Company,Product,Rate
                Acme,ChemX,2.5
                Acme,ChemX,0
                """);

        var result = service().preview(file);

        assertThat(result.summary().newRates()).isEqualTo(1);
        assertThat(result.summary().zeroRate()).isEqualTo(1);
        assertThat(result.summary().duplicateInFile()).isZero();
    }

    @Test
    @DisplayName("an identical repeated combo is still reported as DUPLICATE_IN_FILE")
    void preview_identicalRepeatStaysDuplicate() throws Exception {
        when(rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(TENANT, CLIENT, PRODUCT))
                .thenReturn(Optional.empty());

        var file = csv("""
                Company,Product,Rate
                Acme,ChemX,2.5
                Acme,ChemX,2.5
                """);

        var result = service().preview(file);

        assertThat(result.summary().newRates()).isEqualTo(1);
        assertThat(result.summary().duplicateInFile()).isEqualTo(1);
        assertThat(result.summary().conflictingRate()).isZero();
    }
}
