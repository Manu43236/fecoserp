package com.fecos.routes;

import com.fecos.common.RefNumberService;
import com.fecos.inventory.InventoryService;
import com.fecos.inventory.WarehouseRepository;
import com.fecos.leases.LeaseRepository;
import com.fecos.products.ProductRepository;
import com.fecos.programs.TreatmentPlanLineRepository;
import com.fecos.tanks.TankService;
import com.fecos.users.UserEntity;
import com.fecos.users.UserRepository;
import com.fecos.vehicles.VehicleRepository;
import com.fecos.wells.WellRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.fecos.tanks.TankEventRequest;
import com.fecos.tanks.TankEventType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RouteServiceTest {

    @Mock RouteRepository routeRepository;
    @Mock RouteStopRepository stopRepository;
    @Mock RouteStopItemRepository itemRepository;
    @Mock UserRepository userRepository;
    @Mock VehicleRepository vehicleRepository;
    @Mock WarehouseRepository warehouseRepository;
    @Mock LeaseRepository leaseRepository;
    @Mock WellRepository wellRepository;
    @Mock ProductRepository productRepository;
    @Mock InventoryService inventoryService;
    @Mock TreatmentPlanLineRepository planLineRepository;
    @Mock TankService tankService;
    @Mock com.fecos.clients.ClientRepository clientRepository;
    @Mock RefNumberService refNumberService;
    @Mock com.fecos.pricing.ClientProductRateRepository rateRepository;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER   = UUID.randomUUID();
    private static final UUID ROUTE  = UUID.randomUUID();

    private RouteService service() {
        return new RouteService(routeRepository, stopRepository, itemRepository, userRepository,
                vehicleRepository, warehouseRepository, leaseRepository, wellRepository,
                productRepository, inventoryService, planLineRepository, tankService, clientRepository,
                refNumberService, rateRepository);
    }

    @BeforeEach
    void auth() {
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(USER.toString(), null, List.of()));
        SecurityContextHolder.setContext(ctx);
        var me = new UserEntity();
        me.setId(USER);
        me.setTenantId(TENANT);
        lenient().when(userRepository.findById(USER)).thenReturn(Optional.of(me));
    }

    @AfterEach
    void clearAuth() { SecurityContextHolder.clearContext(); }

    private RouteEntity route(UUID warehouseId, UUID driverId, RouteStatus status) {
        var r = new RouteEntity();
        r.setId(ROUTE);
        r.setTenantId(TENANT);
        r.setWarehouseId(warehouseId);
        r.setDriverId(driverId);
        r.setStatus(status);
        return r;
    }

    @Test
    @DisplayName("claim loses the race → 409 naming who holds it")
    void claim_lost_conflicts() {
        UUID other = UUID.randomUUID();
        var holder = new UserEntity();
        holder.setId(other);
        holder.setFullName("Bob");
        when(routeRepository.claim(ROUTE, TENANT, USER)).thenReturn(0);
        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(null, other, RouteStatus.PLANNED)));
        when(userRepository.findById(other)).thenReturn(Optional.of(holder));

        assertThatThrownBy(() -> service().claim(ROUTE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Bob");
    }

    @Test
    @DisplayName("start blocked when the route has no pickup warehouse")
    void start_noWarehouse_rejected() {
        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(null, UUID.randomUUID(), RouteStatus.DISPATCHED)));

        assertThatThrownBy(() -> service().updateStatus(ROUTE, RouteStatus.IN_PROGRESS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("warehouse");
    }

    @Test
    @DisplayName("start blocked when the driver already has another active route")
    void start_oneActive_rejected() {
        UUID driver = UUID.randomUUID();
        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), driver, RouteStatus.DISPATCHED)));
        when(routeRepository.existsByTenantIdAndDriverIdAndStatusAndIsDeletedFalseAndIdNot(
                TENANT, driver, RouteStatus.IN_PROGRESS, ROUTE)).thenReturn(true);

        assertThatThrownBy(() -> service().updateStatus(ROUTE, RouteStatus.IN_PROGRESS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("current route");
    }

    // ── P0-1: mobile delivery parity + idempotency ────────────────────────────────

    private static final UUID STOP    = UUID.randomUUID();
    private static final UUID ITEM    = UUID.randomUUID();
    private static final UUID WELL    = UUID.randomUUID();
    private static final UUID PRODUCT = UUID.randomUUID();
    private static final UUID TANK    = UUID.randomUUID();

    private RouteStopEntity stop(RouteStopStatus status) {
        var s = new RouteStopEntity();
        s.setId(STOP);
        s.setTenantId(TENANT);
        s.setRouteId(ROUTE);
        s.setWellId(WELL);
        s.setStatus(status);
        return s;
    }

    private RouteStopItemEntity item() {
        var i = new RouteStopItemEntity();
        i.setId(ITEM);
        i.setTenantId(TENANT);
        i.setStopId(STOP);
        i.setProductId(PRODUCT);
        i.setQuantity(new BigDecimal("100"));
        i.setUnit("GAL");
        return i;
    }

    private DeliverStopRequest deliverReq(BigDecimal actualQty) {
        var req = new DeliverStopRequest();
        var d = new DeliverStopRequest.ItemDelivery();
        d.setItemId(ITEM);
        d.setActualQty(actualQty);
        req.setItems(List.of(d));
        return req;
    }

    // Keeps toResponse() cheap: no stops/driver/warehouse to expand.
    private void stubEmptyToResponse() {
        lenient().when(stopRepository.findAllByRouteIdAndIsDeletedFalseOrderBySequenceOrderAsc(ROUTE))
                .thenReturn(List.of());
    }

    @Test
    @DisplayName("deliver on a pending stop refills the linked tank by the delivered qty exactly once")
    void deliver_pendingStop_refillsTankOnce() {
        var line = new com.fecos.programs.TreatmentPlanLineEntity();
        line.setTankId(TANK);

        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.IN_PROGRESS)));
        when(stopRepository.findByIdAndRouteIdAndIsDeletedFalse(STOP, ROUTE))
                .thenReturn(Optional.of(stop(RouteStopStatus.PENDING)));
        when(itemRepository.findByIdAndStopIdAndIsDeletedFalse(ITEM, STOP))
                .thenReturn(Optional.of(item()));
        when(planLineRepository.findActiveLineForWellAndProduct(
                eq(TENANT), eq(WELL), eq(PRODUCT), eq(com.fecos.programs.TreatmentPlanStatus.ACTIVE)))
                .thenReturn(Optional.of(line));
        when(tankService.remainingCapacityGallons(TANK)).thenReturn(new BigDecimal("500"));
        stubEmptyToResponse();

        service().deliverStop(ROUTE, STOP, deliverReq(new BigDecimal("100")));

        var captor = org.mockito.ArgumentCaptor.forClass(TankEventRequest.class);
        verify(tankService).logEvent(eq(TANK), captor.capture());
        org.assertj.core.api.Assertions.assertThat(captor.getValue().getEventType())
                .isEqualTo(TankEventType.REFILLED);
        org.assertj.core.api.Assertions.assertThat(captor.getValue().getAmountGallons())
                .isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("deliver replay on an already-completed stop does not refill the tank again")
    void deliver_completedStop_isIdempotent() {
        var line = new com.fecos.programs.TreatmentPlanLineEntity();
        line.setTankId(TANK);

        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.IN_PROGRESS)));
        when(stopRepository.findByIdAndRouteIdAndIsDeletedFalse(STOP, ROUTE))
                .thenReturn(Optional.of(stop(RouteStopStatus.COMPLETED)));
        // Full refill path is stubbed leniently: the guard must short-circuit before any of
        // it runs. Without the guard these make the tank refill fire and the test fails.
        lenient().when(itemRepository.findByIdAndStopIdAndIsDeletedFalse(ITEM, STOP))
                .thenReturn(Optional.of(item()));
        lenient().when(planLineRepository.findActiveLineForWellAndProduct(
                eq(TENANT), eq(WELL), eq(PRODUCT), eq(com.fecos.programs.TreatmentPlanStatus.ACTIVE)))
                .thenReturn(Optional.of(line));
        stubEmptyToResponse();

        service().deliverStop(ROUTE, STOP, deliverReq(new BigDecimal("100")));

        verify(tankService, never()).logEvent(any(), any());
        verify(itemRepository, never()).save(any());
    }

    @Test
    @DisplayName("deliver is hard-blocked when the quantity exceeds remaining tank capacity (P0-1 AC7)")
    void deliver_overTankCapacity_rejected() {
        var line = new com.fecos.programs.TreatmentPlanLineEntity();
        line.setTankId(TANK);

        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.IN_PROGRESS)));
        when(stopRepository.findByIdAndRouteIdAndIsDeletedFalse(STOP, ROUTE))
                .thenReturn(Optional.of(stop(RouteStopStatus.PENDING)));
        when(itemRepository.findByIdAndStopIdAndIsDeletedFalse(ITEM, STOP))
                .thenReturn(Optional.of(item()));
        when(planLineRepository.findActiveLineForWellAndProduct(
                eq(TENANT), eq(WELL), eq(PRODUCT), eq(com.fecos.programs.TreatmentPlanStatus.ACTIVE)))
                .thenReturn(Optional.of(line));
        when(tankService.remainingCapacityGallons(TANK)).thenReturn(new BigDecimal("50"));

        assertThatThrownBy(() -> service().deliverStop(ROUTE, STOP, deliverReq(new BigDecimal("100"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("remaining capacity");

        verify(tankService, never()).logEvent(any(), any());
    }

    @Test
    @DisplayName("deliver freezes billing: line_total = rate × actual gallons and the line is locked")
    void deliver_snapshotsBilling() {
        var it = item();
        it.setRatePerGallon(new BigDecimal("2.500"));

        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.IN_PROGRESS)));
        when(stopRepository.findByIdAndRouteIdAndIsDeletedFalse(STOP, ROUTE))
                .thenReturn(Optional.of(stop(RouteStopStatus.PENDING)));
        when(itemRepository.findByIdAndStopIdAndIsDeletedFalse(ITEM, STOP))
                .thenReturn(Optional.of(it));
        when(planLineRepository.findActiveLineForWellAndProduct(
                eq(TENANT), eq(WELL), eq(PRODUCT), eq(com.fecos.programs.TreatmentPlanStatus.ACTIVE)))
                .thenReturn(Optional.empty());
        stubEmptyToResponse();

        service().deliverStop(ROUTE, STOP, deliverReq(new BigDecimal("40")));

        org.assertj.core.api.Assertions.assertThat(it.getLineTotal()).isEqualByComparingTo("100.000");
        org.assertj.core.api.Assertions.assertThat(it.getBillingLockedAt()).isNotNull();
    }

    @Test
    @DisplayName("return-inventory replay on a completed route does not create a second return")
    void returnInventory_completedRoute_isIdempotent() {
        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.COMPLETED)));
        stubEmptyToResponse();

        var req = new ReturnInventoryRequest();
        var ri = new ReturnInventoryRequest.ReturnItem();
        ri.setProductId(PRODUCT);
        ri.setQty(new BigDecimal("25"));
        ri.setUnit("GAL");
        req.setItems(List.of(ri));

        service().returnInventory(ROUTE, req);

        verify(inventoryService, never()).returnForRoute(
                any(), any(), any(), any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("creating a route with a zero-rate line item is fully rejected — no item persisted")
    void create_zeroRateItem_noPartialPersist() {
        UUID lease = UUID.randomUUID();
        when(routeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(leaseRepository.findByIdAndTenantIdAndIsDeletedFalse(lease, TENANT)).thenReturn(Optional.empty());
        when(productRepository.findByIdAndTenantIdAndIsDeletedFalse(PRODUCT, TENANT)).thenReturn(Optional.empty());

        var item = new RouteStopItemRequest();
        item.setProductId(PRODUCT);
        item.setQuantity(new BigDecimal("10"));
        item.setUnit("GAL");
        item.setRatePerGallon(BigDecimal.ZERO);

        var stop = new RouteStopRequest();
        stop.setLeaseId(lease);
        stop.setWellId(WELL);
        stop.setItems(List.of(item));

        var req = new RouteRequest();
        req.setStops(List.of(stop));

        assertThatThrownBy(() -> service().create(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("greater than 0");
        verify(itemRepository, never()).save(any());
    }

    @Test
    @DisplayName("adding a stop item with a zero billing rate is rejected and never saved")
    void addItem_zeroRate_rejected() {
        when(routeRepository.findByIdAndTenantIdAndIsDeletedFalse(ROUTE, TENANT))
                .thenReturn(Optional.of(route(UUID.randomUUID(), UUID.randomUUID(), RouteStatus.PLANNED)));
        when(stopRepository.findByIdAndRouteIdAndIsDeletedFalse(STOP, ROUTE))
                .thenReturn(Optional.of(stop(RouteStopStatus.PENDING)));
        when(productRepository.findByIdAndTenantIdAndIsDeletedFalse(PRODUCT, TENANT))
                .thenReturn(Optional.empty());

        var req = new RouteStopItemRequest();
        req.setProductId(PRODUCT);
        req.setQuantity(new BigDecimal("100"));
        req.setUnit("GAL");
        req.setRatePerGallon(BigDecimal.ZERO);

        assertThatThrownBy(() -> service().addItem(ROUTE, STOP, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("greater than 0");
        verify(itemRepository, never()).save(any());
    }
}
