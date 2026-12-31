package com.fecos.reports;

import com.fecos.clients.ClientRepository;
import com.fecos.leases.LeaseRepository;
import com.fecos.pdf.FecosPdfBuilder;
import com.fecos.products.ProductRepository;
import com.fecos.routes.RouteRepository;
import com.fecos.routes.RouteStopItemRepository;
import com.fecos.routes.RouteStopRepository;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import com.fecos.wells.WellRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingReportServiceTest {

    @Mock RouteRepository routeRepo;
    @Mock RouteStopRepository stopRepo;
    @Mock RouteStopItemRepository itemRepo;
    @Mock LeaseRepository leaseRepo;
    @Mock WellRepository wellRepo;
    @Mock ClientRepository clientRepo;
    @Mock ProductRepository productRepo;
    @Mock UserRepository userRepo;
    @Mock ExcelExportService excelExport;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER   = UUID.randomUUID();

    private BillingReportService service() {
        return new BillingReportService(routeRepo, stopRepo, itemRepo, leaseRepo, wellRepo,
                clientRepo, productRepo, userRepo, excelExport, new FecosPdfBuilder());
    }

    @BeforeEach
    void auth() {
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(USER.toString(), null, List.of()));
        SecurityContextHolder.setContext(ctx);
        var me = new UserEntity();
        me.setId(USER);
        me.setTenantId(TENANT);
        when(userRepo.findById(USER)).thenReturn(Optional.of(me));
    }

    @AfterEach
    void clearAuth() { SecurityContextHolder.clearContext(); }

    @Test
    @DisplayName("billing PDF export returns a real PDF (not a 0-byte body), even for an empty period")
    void pdf_returnsNonEmptyPdf() {
        when(routeRepo.search(eq(TENANT), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        byte[] bytes = service().pdf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), null);

        assertThat(bytes).isNotEmpty();
        assertThat(new String(bytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }
}
