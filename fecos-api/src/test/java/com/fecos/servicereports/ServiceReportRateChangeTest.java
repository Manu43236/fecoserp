package com.fecos.servicereports;

import com.fecos.programs.RateChangeHistoryEntity;
import com.fecos.programs.RateChangeHistoryRepository;
import com.fecos.programs.TreatmentPlanLineEntity;
import com.fecos.programs.TreatmentPlanLineRepository;
import com.fecos.servicevisits.ServiceVisitEntity;
import com.fecos.servicevisits.ServiceVisitStopEntity;
import com.fecos.tanks.TankService;
import com.fecos.users.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Service-visit report — injection rate change")
class ServiceReportRateChangeTest {

    @Mock ServiceReportRepository reportRepo;
    @Mock ServiceReportChemicalRepository chemRepo;
    @Mock ServiceReportTreatmentLineRepository treatLineRepo;
    @Mock com.fecos.servicevisits.ServiceVisitStopRepository stopRepo;
    @Mock com.fecos.servicevisits.ServiceVisitRepository visitRepo;
    @Mock com.fecos.users.UserRepository userRepo;
    @Mock com.fecos.wells.WellRepository wellRepo;
    @Mock com.fecos.leases.LeaseRepository leaseRepo;
    @Mock com.fecos.clients.ClientRepository clientRepo;
    @Mock TreatmentPlanLineRepository planLineRepo;
    @Mock com.fecos.tanks.TankRepository tankRepo;
    @Mock TankService tankService;
    @Mock RateChangeHistoryRepository rateChangeRepo;
    @Mock com.fecos.lab.LabService labService;
    @Mock com.fecos.common.RefNumberService refNumberService;

    private static final UUID TENANT    = UUID.randomUUID();
    private static final UUID USER       = UUID.randomUUID();
    private static final UUID VISIT      = UUID.randomUUID();
    private static final UUID STOP       = UUID.randomUUID();
    private static final UUID WELL       = UUID.randomUUID();
    private static final UUID PLAN_LINE  = UUID.randomUUID();
    private static final UUID PROGRAM    = UUID.randomUUID();
    private static final UUID TANK       = UUID.randomUUID();

    private ServiceReportService service() {
        return new ServiceReportService(reportRepo, chemRepo, treatLineRepo, stopRepo, visitRepo,
                userRepo, wellRepo, leaseRepo, clientRepo, planLineRepo, tankRepo, tankService,
                rateChangeRepo, labService, refNumberService);
    }

    @BeforeEach
    void auth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(USER.toString(), null));

        UserEntity user = new UserEntity();
        user.setId(USER);
        user.setTenantId(TENANT);
        user.setFullName("De'Shawn");
        lenient().when(userRepo.findById(USER)).thenReturn(Optional.of(user));

        ServiceVisitStopEntity stop = new ServiceVisitStopEntity();
        stop.setId(STOP);
        stop.setTenantId(TENANT);
        stop.setServiceVisitId(VISIT);
        stop.setWellId(WELL);
        lenient().when(stopRepo.findByIdAndTenantIdAndIsDeletedFalse(STOP, TENANT))
                .thenReturn(Optional.of(stop));

        ServiceVisitEntity visit = new ServiceVisitEntity();
        visit.setId(VISIT);
        visit.setTenantId(TENANT);
        visit.setRefNumber("SV-02-2");
        lenient().when(visitRepo.findById(VISIT)).thenReturn(Optional.of(visit));

        lenient().when(reportRepo.findByServiceVisitStopIdAndIsDeletedFalse(STOP)).thenReturn(Optional.empty());
        lenient().when(reportRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(treatLineRepo.findAllByServiceReportIdAndIsDeletedFalseOrderBySortOrderAsc(any()))
                .thenReturn(List.of());
        lenient().when(treatLineRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(planLineRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(rateChangeRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    private TreatmentPlanLineEntity planLine(String rate) {
        TreatmentPlanLineEntity pl = new TreatmentPlanLineEntity();
        pl.setId(PLAN_LINE);
        pl.setTenantId(TENANT);
        pl.setProgramId(PROGRAM);
        pl.setRecRate(new BigDecimal(rate));
        return pl;
    }

    private TreatmentReportRequest requestWithRate(String rateSetTo, String reason) {
        var line = new TreatmentReportRequest.TreatmentLineRequest(
                PLAN_LINE, "FC-3000", TANK, "CONTINUOUS",
                true, null,
                new BigDecimal("2.5"), new BigDecimal(rateSetTo), false,
                reason, null, null, new BigDecimal("59.74"),
                null, Instant.now(), 1);
        return new TreatmentReportRequest(
                Instant.now(), null, null, null, null, null,
                false, null, null, null, null, false, null,
                null, null, null, null, null, List.of(line));
    }

    @Test
    @DisplayName("mobile method CONTINUOUS updates the plan rate and records history + tank re-baseline")
    void continuousRateChangeUpdatesPlanAndHistory() {
        when(planLineRepo.findById(PLAN_LINE)).thenReturn(Optional.of(planLine("2.5")));

        service().submitTreatmentReport(VISIT, STOP, requestWithRate("3.00", "testing"));

        // plan line updated to 3.00
        ArgumentCaptor<TreatmentPlanLineEntity> plCap = ArgumentCaptor.forClass(TreatmentPlanLineEntity.class);
        verify(planLineRepo).save(plCap.capture());
        assertThat(plCap.getValue().getRecRate()).isEqualByComparingTo("3.00");
        assertThat(plCap.getValue().getRecRatePrevious()).isEqualByComparingTo("2.5");

        // history row captured
        ArgumentCaptor<RateChangeHistoryEntity> hCap = ArgumentCaptor.forClass(RateChangeHistoryEntity.class);
        verify(rateChangeRepo).save(hCap.capture());
        RateChangeHistoryEntity h = hCap.getValue();
        assertThat(h.getOldRate()).isEqualByComparingTo("2.5");
        assertThat(h.getNewRate()).isEqualByComparingTo("3.00");
        assertThat(h.getReason()).isEqualTo("testing");
        assertThat(h.getChangedByName()).isEqualTo("De'Shawn");
        assertThat(h.getVisitRef()).isEqualTo("SV-02-2");
        assertThat(h.getPlanLineId()).isEqualTo(PLAN_LINE);
        assertThat(h.getProgramId()).isEqualTo(PROGRAM);
        assertThat(h.getWellId()).isEqualTo(WELL);

        // tank re-baselined at new rate so days-left recalculates
        verify(tankService).logRateChangeWithLevel(TANK, new BigDecimal("3.00"));
    }

    @Test
    @DisplayName("submitting the same rate records no history and no tank event (AC6)")
    void sameRateNoHistory() {
        when(planLineRepo.findById(PLAN_LINE)).thenReturn(Optional.of(planLine("2.5")));

        service().submitTreatmentReport(VISIT, STOP, requestWithRate("2.5", null));

        verify(planLineRepo, never()).save(any());
        verify(rateChangeRepo, never()).save(any());
        verify(tankService, never()).logRateChangeWithLevel(any(), any());
    }

    @Test
    @DisplayName("replaying a report after the plan already holds the new rate is a no-op (AC5)")
    void idempotentReplay() {
        // plan already at 3.00 (first submit applied it); replay sends 3.00 again
        when(planLineRepo.findById(PLAN_LINE)).thenReturn(Optional.of(planLine("3.00")));

        service().submitTreatmentReport(VISIT, STOP, requestWithRate("3.00", "testing"));

        verify(planLineRepo, never()).save(any());
        verify(rateChangeRepo, never()).save(any());
        verify(tankService, never()).logRateChangeWithLevel(any(), any());
    }
}
