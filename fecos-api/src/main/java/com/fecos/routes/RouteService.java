package com.fecos.routes;

import com.fecos.common.RefNumberService;
import com.fecos.inventory.InventoryService;
import com.fecos.inventory.WarehouseRepository;
import com.fecos.leases.LeaseRepository;
import com.fecos.products.ProductRepository;
import com.fecos.programs.TreatmentPlanLineRepository;
import com.fecos.programs.TreatmentPlanStatus;
import com.fecos.tanks.TankEventRequest;
import com.fecos.tanks.TankEventType;
import com.fecos.tanks.TankService;
import com.fecos.users.UserRepository;
import com.fecos.vehicles.VehicleRepository;
import com.fecos.wells.WellRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RouteService {

    private final RouteRepository routeRepository;
    private final RouteStopRepository stopRepository;
    private final RouteStopItemRepository itemRepository;
    private final UserRepository userRepository;
    private final VehicleRepository vehicleRepository;
    private final WarehouseRepository warehouseRepository;
    private final LeaseRepository leaseRepository;
    private final WellRepository wellRepository;
    private final ProductRepository productRepository;
    private final InventoryService inventoryService;
    private final TreatmentPlanLineRepository planLineRepository;
    private final TankService tankService;
    private final com.fecos.clients.ClientRepository clientRepository;
    private final RefNumberService refNumberService;
    private final com.fecos.pricing.ClientProductRateRepository rateRepository;

    public Page<RouteResponse> list(RouteStatus status, UUID driverId, LocalDate routeDate,
                                    LocalDate from, LocalDate to,
                                    int page, int size, boolean withStops) {
        UUID tenantId = currentTenantId();
        return routeRepository.search(tenantId, status, driverId, routeDate, from, to, PageRequest.of(page, size))
                .map(r -> toResponse(r, withStops));
    }

    public RouteResponse findById(UUID id) {
        return toResponse(findForTenant(id), true);
    }

    @Transactional
    public RouteResponse create(RouteRequest req) {
        UUID tenantId = currentTenantId();
        RouteEntity r = new RouteEntity();
        r.setTenantId(tenantId);
        r.setCreatedBy(currentUserId());
        // ponytail: naive max+1 — the (tenant_id, route_number) unique index catches
        // the rare concurrent-create race. Low concurrency here (a few managers); add a
        // retry/sequence only if duplicate-key errors ever show up.
        r.setRouteNumber(routeRepository.maxRouteNumber(tenantId) + 1);
        r.setRefNumber(refNumberService.next(tenantId, "R", r.getRouteNumber()));
        apply(r, req);
        requireDriverForDispatch(r);
        RouteEntity saved = routeRepository.save(r);

        // Single-step creation: persist the whole route (stops + items) at once.
        if (req.getStops() != null) {
            int order = 1;
            for (RouteStopRequest stopReq : req.getStops()) {
                persistStop(saved.getId(), tenantId, stopReq, order++);
            }
        }

        boolean hasStops = req.getStops() != null && !req.getStops().isEmpty();
        return toResponse(saved, hasStops);
    }

    /** Skipped stops across all routes, for the office to review and follow up on. */
    public List<SkippedStopResponse> skippedStops() {
        UUID tenantId = currentTenantId();
        return stopRepository.skippedStops(tenantId).stream()
                .map(row -> new SkippedStopResponse(
                        (UUID) row[0], (UUID) row[1],
                        row[2] != null ? row[2].toString() : null,
                        (String) row[3], (String) row[4], (String) row[5], (String) row[6], (String) row[7]))
                .toList();
    }

    /** Unassigned pool a driver can claim: PLANNED, no driver, today or overdue; optional client/lease filter. */
    public List<RouteResponse> availableForClaim(UUID clientId, UUID leaseId) {
        UUID tenantId = currentTenantId();
        return routeRepository.availableForClaim(tenantId, LocalDate.now(), clientId, leaseId)
                .stream().map(r -> toResponse(r, true)).toList();
    }

    /** A driver claims an unassigned route. Atomic — exactly one driver wins. */
    @Transactional
    public RouteResponse claim(UUID routeId) {
        UUID tenantId = currentTenantId();
        int rows = routeRepository.claim(routeId, tenantId, currentUserId());
        if (rows == 0) {
            RouteEntity r = findForTenant(routeId); // 404 if it no longer exists
            String who = r.getDriverId() != null
                    ? userRepository.findById(r.getDriverId()).map(u -> u.getFullName()).orElse("another driver")
                    : "another driver";
            throw new IllegalStateException("This route was just picked up by " + who);
        }
        return findById(routeId);
    }

    @Transactional
    public RouteResponse update(UUID id, RouteRequest req) {
        RouteEntity r = findForTenant(id);
        RouteStatus prevStatus = r.getStatus();
        apply(r, req);
        requireDriverForDispatch(r);
        RouteEntity saved = routeRepository.save(r);

        if (prevStatus != RouteStatus.DISPATCHED && saved.getStatus() == RouteStatus.DISPATCHED
                && saved.getWarehouseId() != null
                && !inventoryService.hasIssuesForRoute(saved.getTenantId(), saved.getId())) {
            issueInventoryForRoute(saved);
        }
        if (saved.getStatus() == RouteStatus.CANCELLED
                && (prevStatus == RouteStatus.DISPATCHED || prevStatus == RouteStatus.IN_PROGRESS)) {
            inventoryService.reverseRouteIssues(
                    saved.getTenantId(), currentUserId(), currentUserName(), saved.getId());
        }

        return toResponse(saved, true);
    }

    @Transactional
    public void delete(UUID id) {
        RouteEntity r = findForTenant(id);
        r.setDeleted(true);
        routeRepository.save(r);
    }

    @Transactional
    public RouteResponse addStop(UUID routeId, RouteStopRequest req) {
        UUID tenantId = currentTenantId();
        RouteEntity r = findForTenant(routeId);
        int nextOrder = stopRepository.countByRouteIdAndIsDeletedFalse(routeId) + 1;
        persistStop(routeId, tenantId, req, nextOrder);
        return toResponse(r, true);
    }

    /** Create one stop and its delivery items. Caller owns ordering + the transaction. */
    private void persistStop(UUID routeId, UUID tenantId, RouteStopRequest req, int order) {
        RouteStopEntity stop = new RouteStopEntity();
        stop.setTenantId(tenantId);
        stop.setCreatedBy(currentUserId());
        stop.setRouteId(routeId);
        stop.setLeaseId(req.getLeaseId());
        stop.setWellId(req.getWellId());
        stop.setSequenceOrder(order);
        stop.setNotes(req.getNotes());
        RouteStopEntity saved = stopRepository.save(stop);

        UUID clientId = clientIdForLease(req.getLeaseId(), tenantId);
        if (req.getItems() != null) {
            for (RouteStopItemRequest ir : req.getItems()) {
                RouteStopItemEntity item = new RouteStopItemEntity();
                item.setTenantId(tenantId);
                item.setCreatedBy(currentUserId());
                item.setStopId(saved.getId());
                item.setProductId(ir.getProductId());
                item.setQuantity(ir.getQuantity());
                item.setUnit(ir.getUnit());
                item.setNotes(ir.getNotes());
                item.setSpecialTreat(ir.isSpecialTreat());
                applyRate(item, tenantId, clientId, ir);
                itemRepository.save(item);
            }
        }
    }

    /** The client that owns a stop's lease, used to look up its billing rate. */
    private UUID clientIdForLease(UUID leaseId, UUID tenantId) {
        if (leaseId == null) return null;
        return leaseRepository.findByIdAndTenantIdAndIsDeletedFalse(leaseId, tenantId)
                .map(l -> l.getClientId()).orElse(null);
    }

    /**
     * Fill the billing rate on a line and compute its (planned) total. Precedence:
     * explicit rate on the request → the client×product rate → the product default → blank.
     * An explicit rate that matches neither the client rate nor the default is a MANUAL override.
     * With saveAsClientRate the entered rate is persisted as the client's rate (master write) —
     * never silently; the caller opts in per line.
     */
    private void applyRate(RouteStopItemEntity item, UUID tenantId, UUID clientId, RouteStopItemRequest ir) {
        BigDecimal clientRate = clientId == null ? null
                : rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(
                        tenantId, clientId, ir.getProductId())
                        .map(r -> r.getRatePerGallon()).orElse(null);
        BigDecimal productDefault = productRepository.findByIdAndTenantIdAndIsDeletedFalse(ir.getProductId(), tenantId)
                .map(p -> p.getPricePerUnit()).orElse(null);

        BigDecimal rate;
        String source;
        if (ir.getRatePerGallon() != null) {
            rate = ir.getRatePerGallon();
            if (clientRate != null && clientRate.compareTo(rate) == 0) {
                source = "CLIENT_RATE";
            } else if (clientRate == null && productDefault != null && productDefault.compareTo(rate) == 0) {
                source = "PRODUCT_DEFAULT";
            } else {
                source = "MANUAL";
                item.setRateOverriddenBy(currentUserId());
            }
        } else if (clientRate != null) {
            rate = clientRate; source = "CLIENT_RATE";
        } else if (productDefault != null) {
            rate = productDefault; source = "PRODUCT_DEFAULT";
        } else {
            rate = null; source = null;
        }

        // A line that can't be billed must not be saved. Every caller (create, addItem) routes
        // through here, so this is the single guard against zero/negative/missing billing rates.
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Billing rate must be greater than 0 for every line — set a client/product rate "
                    + "or enter a rate before saving the route.");
        }

        item.setRatePerGallon(rate);
        item.setRateSource(source);
        item.setLineTotal(rate != null && item.getQuantity() != null
                ? rate.multiply(item.getQuantity()) : null);

        if (ir.isSaveAsClientRate() && clientId != null && rate != null && rate.signum() > 0) {
            saveClientRate(tenantId, clientId, ir.getProductId(), rate);
        }
    }

    /** Upsert a client×product rate (explicit opt-in only). */
    private void saveClientRate(UUID tenantId, UUID clientId, UUID productId, BigDecimal rate) {
        var existing = rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(
                tenantId, clientId, productId);
        com.fecos.pricing.ClientProductRateEntity e = existing.orElseGet(() -> {
            var n = new com.fecos.pricing.ClientProductRateEntity();
            n.setTenantId(tenantId);
            n.setCreatedBy(currentUserId());
            n.setClientId(clientId);
            n.setProductId(productId);
            return n;
        });
        e.setRatePerGallon(rate);
        rateRepository.save(e);
    }

    /** Gate the Start (→ IN_PROGRESS) transition: warehouse, in-stock products, and no other active route. */
    private void startChecks(RouteEntity r) {
        if (r.getWarehouseId() == null) {
            throw new IllegalArgumentException(
                    "No pickup warehouse set on this route — ask the office to set one before starting.");
        }
        // Fully out-of-stock products block the start — there's nothing to load (partial stock proceeds capped).
        java.util.Set<UUID> needed = new java.util.LinkedHashSet<>();
        for (RouteStopEntity stop : stopRepository.findAllByRouteIdAndIsDeletedFalseOrderBySequenceOrderAsc(r.getId())) {
            for (RouteStopItemEntity item : itemRepository.findAllByStopIdAndIsDeletedFalseOrderByCreatedAtAsc(stop.getId())) {
                if (item.getQuantity() != null && item.getQuantity().compareTo(BigDecimal.ZERO) > 0) {
                    needed.add(item.getProductId());
                }
            }
        }
        if (!needed.isEmpty()) {
            List<String> out = inventoryService.outOfStockNames(r.getTenantId(), r.getWarehouseId(), needed);
            if (!out.isEmpty()) {
                throw new IllegalArgumentException(
                        "Out of stock: " + String.join(", ", out) + ". Ask the office to restock before starting.");
            }
        }
        if (r.getDriverId() != null && routeRepository
                .existsByTenantIdAndDriverIdAndStatusAndIsDeletedFalseAndIdNot(
                        r.getTenantId(), r.getDriverId(), RouteStatus.IN_PROGRESS, r.getId())) {
            throw new IllegalStateException("Finish your current route before starting another.");
        }
    }

    /** A driver must be assigned before a route can be dispatched or started. */
    private void requireDriverForDispatch(RouteEntity r) {
        boolean operational = r.getStatus() == RouteStatus.DISPATCHED
                || r.getStatus() == RouteStatus.IN_PROGRESS;
        if (operational && r.getDriverId() == null) {
            throw new IllegalArgumentException("A driver must be assigned before dispatching the route");
        }
    }

    @Transactional
    public RouteResponse removeStop(UUID routeId, UUID stopId) {
        RouteEntity r = findForTenant(routeId);
        RouteStopEntity stop = stopRepository.findByIdAndRouteIdAndIsDeletedFalse(stopId, routeId)
                .orElseThrow(() -> new EntityNotFoundException("Stop not found"));
        stop.setDeleted(true);
        stopRepository.save(stop);
        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse addItem(UUID routeId, UUID stopId, RouteStopItemRequest req) {
        UUID tenantId = currentTenantId();
        RouteEntity r = findForTenant(routeId);
        RouteStopEntity stop = stopRepository.findByIdAndRouteIdAndIsDeletedFalse(stopId, routeId)
                .orElseThrow(() -> new EntityNotFoundException("Stop not found"));

        RouteStopItemEntity item = new RouteStopItemEntity();
        item.setTenantId(tenantId);
        item.setCreatedBy(currentUserId());
        item.setStopId(stopId);
        item.setProductId(req.getProductId());
        item.setQuantity(req.getQuantity());
        item.setUnit(req.getUnit());
        item.setNotes(req.getNotes());
        item.setSpecialTreat(req.isSpecialTreat());
        applyRate(item, tenantId, clientIdForLease(stop.getLeaseId(), tenantId), req);
        itemRepository.save(item);

        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse removeItem(UUID routeId, UUID stopId, UUID itemId) {
        RouteEntity r = findForTenant(routeId);
        stopRepository.findByIdAndRouteIdAndIsDeletedFalse(stopId, routeId)
                .orElseThrow(() -> new EntityNotFoundException("Stop not found"));
        RouteStopItemEntity item = itemRepository.findByIdAndStopIdAndIsDeletedFalse(itemId, stopId)
                .orElseThrow(() -> new EntityNotFoundException("Item not found"));
        item.setDeleted(true);
        itemRepository.save(item);
        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse updateStatus(UUID routeId, RouteStatus status) {
        RouteEntity r = findForTenant(routeId);
        RouteStatus prevStatus = r.getStatus();

        if (status == RouteStatus.IN_PROGRESS && prevStatus != RouteStatus.IN_PROGRESS) {
            startChecks(r);
        }

        r.setStatus(status);
        requireDriverForDispatch(r);
        RouteEntity saved = routeRepository.save(r);

        // Issue stock when the route goes out — office Dispatch, or a driver's Start on a
        // route that was never dispatched (self-claim path). Never double-issue.
        boolean goingOut = (status == RouteStatus.DISPATCHED || status == RouteStatus.IN_PROGRESS)
                && prevStatus != RouteStatus.DISPATCHED && prevStatus != RouteStatus.IN_PROGRESS;
        if (goingOut && saved.getWarehouseId() != null
                && !inventoryService.hasIssuesForRoute(saved.getTenantId(), saved.getId())) {
            issueInventoryForRoute(saved);
        }
        if (status == RouteStatus.CANCELLED
                && (prevStatus == RouteStatus.DISPATCHED || prevStatus == RouteStatus.IN_PROGRESS)) {
            inventoryService.reverseRouteIssues(
                    saved.getTenantId(), currentUserId(), currentUserName(), saved.getId());
        }

        return toResponse(saved, true);
    }

    @Transactional
    public RouteResponse updateStopStatus(UUID routeId, UUID stopId, RouteStopStatus status,
                                          Double lat, Double lng, String photoUrl, String skipReason) {
        RouteEntity r = findForTenant(routeId);
        RouteStopEntity stop = stopRepository.findByIdAndRouteIdAndIsDeletedFalse(stopId, routeId)
                .orElseThrow(() -> new EntityNotFoundException("Stop not found"));
        stop.setStatus(status);
        if (status == RouteStopStatus.COMPLETED) {
            if (lat != null) stop.setDeliveryLat(lat);
            if (lng != null) stop.setDeliveryLng(lng);
            if (photoUrl != null) stop.setDeliveryPhotoUrl(photoUrl);
            stop.setDeliveredAt(java.time.LocalDateTime.now());
        }
        if (status == RouteStopStatus.SKIPPED && skipReason != null) {
            stop.setSkipReason(skipReason);
        }
        stopRepository.save(stop);
        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse confirmLoad(UUID routeId, LoadConfirmationRequest req) {
        RouteEntity r = findForTenant(routeId);

        if (req.getItems() != null) {
            for (LoadConfirmationRequest.ItemLoad load : req.getItems()) {
                itemRepository.findById(load.getItemId()).ifPresent(item -> {
                    item.setLoadedQty(load.getLoadedQty() != null ? load.getLoadedQty() : item.getQuantity());
                    itemRepository.save(item);
                });
            }
        }

        r.setLoadConfirmedAt(java.time.LocalDateTime.now());
        routeRepository.save(r);
        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse deliverStop(UUID routeId, UUID stopId, DeliverStopRequest req) {
        UUID tenantId = currentTenantId();
        RouteEntity r = findForTenant(routeId);
        RouteStopEntity stop = stopRepository.findByIdAndRouteIdAndIsDeletedFalse(stopId, routeId)
                .orElseThrow(() -> new EntityNotFoundException("Stop not found"));

        // Idempotent replay guard: a dropped response makes the mobile sync queue retry the
        // same deliver. The first call already set actualQtyDelivered and logged the tank
        // REFILLED event (both committed in this transaction), so re-applying would raise the
        // tank a second time. Once the stop is COMPLETED, treat repeats as no-ops.
        if (stop.getStatus() == RouteStopStatus.COMPLETED) {
            return toResponse(r, true);
        }

        stop.setStatus(RouteStopStatus.COMPLETED);
        if (req.getLat() != null) stop.setDeliveryLat(req.getLat());
        if (req.getLng() != null) stop.setDeliveryLng(req.getLng());
        if (req.getPhotoUrl() != null) stop.setDeliveryPhotoUrl(req.getPhotoUrl());
        stop.setDeliveredAt(req.getDeliveredAt() != null ? req.getDeliveredAt() : java.time.LocalDateTime.now());
        if (req.getNotes() != null) stop.setNotes(req.getNotes());

        var receivedAt = java.time.LocalDateTime.now();
        stop.setReceivedAt(receivedAt);
        if (stop.getDeliveredAt() != null) {
            stop.setSyncedLate(receivedAt.isAfter(stop.getDeliveredAt().plusMinutes(30)));
        }
        stopRepository.save(stop);

        if (req.getItems() != null) {
            for (DeliverStopRequest.ItemDelivery delivery : req.getItems()) {
                itemRepository.findByIdAndStopIdAndIsDeletedFalse(delivery.getItemId(), stopId)
                        .ifPresent(item -> {
                            BigDecimal qty = delivery.getActualQty() != null
                                    ? delivery.getActualQty() : item.getQuantity();
                            item.setActualQtyDelivered(qty);
                            // Freeze the billing figures: final total from the stored rate × actual
                            // gallons. The rate was snapshotted at creation, so later master-rate
                            // changes never touch this line.
                            if (item.getRatePerGallon() != null) {
                                item.setLineTotal(item.getRatePerGallon().multiply(qty));
                            }
                            item.setBillingLockedAt(java.time.LocalDateTime.now());
                            itemRepository.save(item);

                            // Trigger refill on OWN tanks linked via active treatment plan
                            if (qty.compareTo(BigDecimal.ZERO) > 0) {
                                planLineRepository.findActiveLineForWellAndProduct(
                                        tenantId, stop.getWellId(), item.getProductId(),
                                        TreatmentPlanStatus.ACTIVE)
                                        .ifPresent(line -> {
                                            if (line.getTankId() != null) {
                                                // Hard-block: never deliver more than the tank can hold (P0-1 AC7).
                                                // Thrown outside the refill try/catch so it rolls back the whole
                                                // delivery (@Transactional) instead of being swallowed.
                                                BigDecimal remaining =
                                                        tankService.remainingCapacityGallons(line.getTankId());
                                                if (qty.compareTo(remaining) > 0) {
                                                    throw new IllegalArgumentException(
                                                            "Delivered quantity (" + qty.stripTrailingZeros().toPlainString()
                                                            + ") exceeds the tank's remaining capacity ("
                                                            + remaining.stripTrailingZeros().toPlainString()
                                                            + " gal). Reduce the quantity, or mark the stop as 'Tank full'.");
                                                }
                                                TankEventRequest event = new TankEventRequest();
                                                event.setEventType(TankEventType.REFILLED);
                                                event.setAmountGallons(qty);
                                                event.setEventAt(Instant.now());
                                                try {
                                                    tankService.logEvent(line.getTankId(), event);
                                                } catch (Exception ignored) {
                                                    // Don't fail delivery if tank refill fails
                                                }
                                            }
                                        });
                            }
                        });
            }
        }

        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse submitPreTrip(UUID routeId, PreTripRequest req) {
        RouteEntity r = findForTenant(routeId);
        r.setPreTripConfirmedAt(java.time.LocalDateTime.now());
        r.setPreTripHasIssues(req.isHasIssues());
        r.setPreTripNotes(req.getNotes());
        routeRepository.save(r);
        return toResponse(r, true);
    }

    @Transactional
    public RouteResponse returnInventory(UUID routeId, ReturnInventoryRequest req) {
        RouteEntity r = findForTenant(routeId);
        // Idempotent replay guard: a retried sync must not create a second return receipt.
        if (r.getStatus() == RouteStatus.COMPLETED) {
            return toResponse(r, true);
        }
        if (req.getItems() != null && !req.getItems().isEmpty() && r.getWarehouseId() != null) {
            inventoryService.returnForRoute(
                    r.getTenantId(), currentUserId(), currentUserName(),
                    r.getWarehouseId(), r.getId(), r.getRouteDate(), req.getItems());
        }
        r.setStatus(RouteStatus.COMPLETED);
        routeRepository.save(r);
        return toResponse(r, true);
    }

    private void apply(RouteEntity r, RouteRequest req) {
        r.setDriverId(req.getDriverId());
        r.setVehicleId(req.getVehicleId());
        // Free-text truck number wins (supports 3rd-party vehicles); fall back to
        // the matched fleet vehicle's plate when only an id was sent.
        String truck = req.getTruckNumber() != null && !req.getTruckNumber().isBlank()
                ? req.getTruckNumber().trim()
                : (req.getVehicleId() != null
                        ? vehicleRepository.findById(req.getVehicleId()).map(v -> v.getLicensePlate()).orElse(null)
                        : null);
        r.setTruckNumber(truck);
        r.setWarehouseId(req.getWarehouseId());
        r.setRouteDate(req.getRouteDate());
        r.setStatus(req.getStatus() != null ? req.getStatus() : RouteStatus.PLANNED);
        r.setNotes(req.getNotes());
    }

    private void issueInventoryForRoute(RouteEntity r) {
        List<RouteStopEntity> stops = stopRepository
                .findAllByRouteIdAndIsDeletedFalseOrderBySequenceOrderAsc(r.getId());
        List<InventoryService.RouteIssueItem> items = new ArrayList<>();
        for (RouteStopEntity stop : stops) {
            String wellName = wellRepository.findByIdAndTenantIdAndIsDeletedFalse(stop.getWellId(), r.getTenantId())
                    .map(w -> w.getWellName()).orElse("Well");
            for (RouteStopItemEntity item : itemRepository
                    .findAllByStopIdAndIsDeletedFalseOrderByCreatedAtAsc(stop.getId())) {
                // Deduct what was actually loaded (driver-confirmed) when known; else the planned amount.
                BigDecimal qty = item.getLoadedQty() != null ? item.getLoadedQty() : item.getQuantity();
                items.add(new InventoryService.RouteIssueItem(
                        item.getProductId(), qty, item.getUnit(),
                        stop.getSequenceOrder(), wellName));
            }
        }
        if (!items.isEmpty()) {
            inventoryService.issueForRoute(
                    r.getTenantId(), currentUserId(), currentUserName(),
                    r.getWarehouseId(), r.getId(), r.getRouteDate(), items);
        }
    }

    private RouteResponse toResponse(RouteEntity r, boolean includeStops) {
        String driverName = r.getDriverId() != null
                ? userRepository.findById(r.getDriverId()).map(u -> u.getFullName()).orElse(null)
                : null;

        String warehouseName = r.getWarehouseId() != null
                ? warehouseRepository.findByIdAndTenantIdAndIsDeletedFalse(r.getWarehouseId(), r.getTenantId())
                        .map(w -> w.getName()).orElse(null)
                : null;

        int stopCount = stopRepository.countByRouteIdAndIsDeletedFalse(r.getId());
        int completedStopCount = stopRepository.countByRouteIdAndStatusAndIsDeletedFalse(r.getId(), RouteStopStatus.COMPLETED);

        List<RouteStopResponse> stops = List.of();
        if (includeStops) {
            stops = stopRepository.findAllByRouteIdAndIsDeletedFalseOrderBySequenceOrderAsc(r.getId())
                    .stream()
                    .map(s -> {
                        var lease = leaseRepository.findByIdAndTenantIdAndIsDeletedFalse(s.getLeaseId(), r.getTenantId()).orElse(null);
                        String leaseName = lease != null ? lease.getLeaseName() : null;
                        String clientName = lease != null
                                ? clientRepository.findById(lease.getClientId()).map(c -> c.getCompanyName()).orElse(null)
                                : null;
                        // Navigate target = the lease/pad location (wells on a lease are co-located).
                        Double gpsLat = lease != null && lease.getGpsLat() != null ? lease.getGpsLat().doubleValue() : null;
                        Double gpsLng = lease != null && lease.getGpsLng() != null ? lease.getGpsLng().doubleValue() : null;
                        String wellName = wellRepository.findByIdAndTenantIdAndIsDeletedFalse(s.getWellId(), r.getTenantId())
                                .map(w -> w.getWellName()).orElse(null);
                        List<RouteStopItemResponse> items = itemRepository
                                .findAllByStopIdAndIsDeletedFalseOrderByCreatedAtAsc(s.getId())
                                .stream()
                                .map(i -> {
                                    String productName = productRepository.findById(i.getProductId())
                                            .map(p -> p.getName()).orElse(null);
                                    return RouteStopItemResponse.from(i, productName);
                                })
                                .toList();
                        return RouteStopResponse.from(s, leaseName, clientName, wellName, gpsLat, gpsLng, items);
                    })
                    .toList();
        }

        return RouteResponse.from(r, driverName, warehouseName, stopCount, completedStopCount, stops);
    }

    private RouteEntity findForTenant(UUID id) {
        return routeRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Route not found"));
    }

    private UUID currentTenantId() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new EntityNotFoundException("Current user not found"))
                .getTenantId();
    }

    private UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    private String currentUserName() {
        return userRepository.findById(currentUserId())
                .map(u -> u.getFullName()).orElse("System");
    }
}
