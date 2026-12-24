package com.fecos.tanks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TankService dead-reckoning with a mid-treatment rate change")
class TankServiceLevelTest {

    @Mock TankRepository tankRepository;
    @Mock TankEventRepository eventRepository;
    @Mock com.fecos.wells.WellRepository wellRepository;
    @Mock com.fecos.leases.LeaseRepository leaseRepository;
    @Mock com.fecos.clients.ClientRepository clientRepository;
    @Mock com.fecos.users.UserRepository userRepository;
    @Mock com.fecos.common.RefNumberService refNumberService;
    @Mock com.fecos.programs.TreatmentPlanLineRepository planLineRepository;
    @Mock com.fecos.inventory.InventoryService inventoryService;
    @Mock com.fecos.products.ProductRepository productRepository;

    private static final UUID TANK = UUID.randomUUID();

    private TankService service() {
        return new TankService(tankRepository, eventRepository, wellRepository,
                leaseRepository, clientRepository, userRepository, refNumberService,
                planLineRepository, inventoryService, productRepository);
    }

    private TankEventEntity event(TankEventType type, BigDecimal level, BigDecimal rate, Instant at) {
        TankEventEntity e = new TankEventEntity();
        e.setId(UUID.randomUUID());
        e.setTankId(TANK);
        e.setEventType(type);
        e.setLevelPct(level);
        e.setRecRate(rate);
        e.setEventAt(at);
        return e;
    }

    @Test
    @DisplayName("assignToPlan stamps the tank's well; releaseFromPlan clears it")
    void assignAndReleaseStampWell() {
        UUID userId = UUID.randomUUID();
        UUID tenant = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        userId.toString(), null));
        com.fecos.users.UserEntity user = new com.fecos.users.UserEntity();
        user.setId(userId);
        user.setTenantId(tenant);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UUID well = UUID.randomUUID();
        TankEntity t = new TankEntity();
        t.setId(TANK);
        t.setTenantId(tenant);
        t.setStatus(TankStatus.AVAILABLE);
        when(tankRepository.findByIdAndTenantIdAndIsDeletedFalse(eq(TANK), any()))
                .thenReturn(Optional.of(t));
        when(tankRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service().assignToPlan(TANK, well);
        assertThat(t.getWellId()).isEqualTo(well);
        assertThat(t.getStatus()).isEqualTo(TankStatus.ASSIGNED);

        service().releaseFromPlan(TANK);
        assertThat(t.getWellId()).isNull();
        assertThat(t.getStatus()).isEqualTo(TankStatus.AVAILABLE);

        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("a level-bearing RATE_CHANGED re-baselines the level and deplets at the new rate")
    void rateChangeSnapshotBecomesBaseline() {
        Instant now = Instant.now();
        Instant filled   = now.minus(2, ChronoUnit.DAYS);   // 100% two days ago
        Instant rateAt   = now.minus(1, ChronoUnit.DAYS);    // snapshot 60% one day ago, new rate 3/day

        TankEventEntity fill  = event(TankEventType.FILLED,       new BigDecimal("100.00"), null, filled);
        TankEventEntity snap  = event(TankEventType.RATE_CHANGED, new BigDecimal("60.00"),  new BigDecimal("3.0000"), rateAt);

        // baseline candidates (desc): snapshot first, then fill
        when(eventRepository.findAllByTankIdAndEventTypeInOrderByEventAtDesc(eq(TANK),
                eq(List.of(TankEventType.FILLED, TankEventType.REFILLED, TankEventType.PAUSED, TankEventType.RATE_CHANGED))))
                .thenReturn(List.of(snap, fill));
        when(eventRepository.findAllByTankIdAndEventTypeInOrderByEventAtDesc(eq(TANK),
                eq(List.of(TankEventType.REMOVED)))).thenReturn(List.of());
        lenient().when(eventRepository.findFirstByTankIdAndEventTypeInOrderByEventAtDesc(eq(TANK),
                eq(List.of(TankEventType.EMPTIED)))).thenReturn(Optional.empty());
        when(eventRepository.findAllByTankIdAndEventTypeInOrderByEventAtDesc(eq(TANK),
                eq(List.of(TankEventType.RATE_CHANGED)))).thenReturn(List.of(snap));

        BigDecimal level = service().calculateCurrentLevel(TANK, new BigDecimal("500.00"));

        // From 60% one day ago at 3 gal/day on a 500 gal tank: 3 gal = 0.6% consumed → 59.4%.
        // Crucially NOT ~99.4% (which is what reverting to the FILLED 100% baseline would give).
        assertThat(level).isEqualByComparingTo(new BigDecimal("59.40"));
    }
}
