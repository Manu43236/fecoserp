package com.fecos.tanks;

import com.fecos.common.RefNumberService;
import com.fecos.inventory.InventoryService;
import com.fecos.inventory.InventoryTransactionRequest;
import com.fecos.inventory.InventoryTransactionType;
import com.fecos.products.ProductRepository;
import com.fecos.programs.TreatmentPlanLineEntity;
import com.fecos.programs.TreatmentPlanLineRepository;
import com.fecos.users.UserRepository;
import com.fecos.wells.WellRepository;
import com.fecos.leases.LeaseRepository;
import com.fecos.clients.ClientRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TankService {

    private final TankRepository tankRepository;
    private final TankEventRepository eventRepository;
    private final WellRepository wellRepository;
    private final LeaseRepository leaseRepository;
    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final RefNumberService refNumberService;
    private final TreatmentPlanLineRepository planLineRepository;
    private final InventoryService inventoryService;
    private final ProductRepository productRepository;

    public Page<TankResponse> list(TankStatus status, TankOwner owner, String search, int page, int size) {
        UUID tenantId = currentTenantId();
        Pageable pageable = PageRequest.of(page, size);
        String q = (search == null || search.isBlank()) ? null : search.trim();
        return tankRepository.search(tenantId, status, owner, q, pageable)
                .map(t -> toResponse(t, false));
    }

    public TankResponse findById(UUID id) {
        return toResponse(findForTenant(id), true);
    }

    @Transactional
    public TankResponse create(TankRequest req) {
        UUID tenantId = currentTenantId();
        TankEntity t = new TankEntity();
        t.setTenantId(tenantId);
        t.setCreatedBy(currentUserId());
        t.setStatus(TankStatus.AVAILABLE);
        int seq = tankRepository.maxRefSeq(tenantId) + 1;
        t.setRefSeq(seq);
        t.setRefNumber(refNumberService.next(tenantId, "TK", seq));
        apply(t, req);
        return toResponse(tankRepository.save(t), false);
    }

    @Transactional
    public TankResponse update(UUID id, TankRequest req) {
        TankEntity t = findForTenant(id);
        apply(t, req);
        return toResponse(tankRepository.save(t), true);
    }

    @Transactional
    public void markAvailable(UUID id) {
        TankEntity t = findForTenant(id);
        t.setStatus(TankStatus.AVAILABLE);
        tankRepository.save(t);
    }

    // Called by TreatmentPlanService when a line is assigned/released
    @Transactional
    public void assignToPlan(UUID id, UUID wellId) {
        TankEntity t = findForTenant(id);
        t.setStatus(TankStatus.ASSIGNED);
        // Stamp the tank with the well it now serves so tank list/detail shows it (was blank "—").
        if (wellId != null) t.setWellId(wellId);
        tankRepository.save(t);
    }

    @Transactional
    public void releaseFromPlan(UUID id) {
        TankEntity t = findForTenant(id);
        if (t.getStatus() == TankStatus.ASSIGNED) {
            t.setStatus(TankStatus.AVAILABLE);
            t.setWellId(null);  // no longer serving a well
            tankRepository.save(t);
        }
    }

    @Transactional
    public void logLevelSnapshot(UUID tankId) {
        TankEntity tank = tankRepository.findById(tankId)
                .orElseThrow(() -> new EntityNotFoundException("Tank not found"));
        BigDecimal currentLevel = calculateCurrentLevel(tankId, tank.getCapacityGallons());
        TankEventEntity event = new TankEventEntity();
        event.setTenantId(currentTenantId());
        event.setTankId(tankId);
        event.setEventType(TankEventType.PAUSED);
        event.setLevelPct(currentLevel);
        event.setEventAt(Instant.now());
        event.setPerformedById(currentUserId());
        eventRepository.save(event);
    }

    @Transactional
    public void logResumeEvent(UUID tankId) {
        TankEventEntity event = new TankEventEntity();
        event.setTenantId(currentTenantId());
        event.setTankId(tankId);
        event.setEventType(TankEventType.RESUMED);
        event.setEventAt(Instant.now());
        event.setPerformedById(currentUserId());
        eventRepository.save(event);
    }

    @Transactional
    public void logRateChange(UUID tankId, BigDecimal recRate) {
        TankEventEntity event = new TankEventEntity();
        event.setTenantId(currentTenantId());
        event.setTankId(tankId);
        event.setEventType(TankEventType.RATE_CHANGED);
        event.setRecRate(recRate);
        event.setEventAt(Instant.now());
        event.setPerformedById(currentUserId());
        eventRepository.save(event);
    }

    /**
     * Rate change that happens mid-treatment (e.g. a service visit). Snapshots the tank's
     * current computed level onto the RATE_CHANGED event so dead-reckoning re-baselines here:
     * the old rate is already baked into the snapshot, the new rate applies from now on.
     * Unlike {@link #logRateChange}, this does not reset the level back to the last fill.
     */
    @Transactional
    public void logRateChangeWithLevel(UUID tankId, BigDecimal newRate) {
        TankEntity tank = tankRepository.findById(tankId)
                .orElseThrow(() -> new EntityNotFoundException("Tank not found"));
        BigDecimal currentLevel = calculateCurrentLevel(tankId, tank.getCapacityGallons());
        TankEventEntity event = new TankEventEntity();
        event.setTenantId(currentTenantId());
        event.setTankId(tankId);
        event.setEventType(TankEventType.RATE_CHANGED);
        event.setRecRate(newRate);
        event.setLevelPct(currentLevel);
        event.setEventAt(Instant.now());
        event.setPerformedById(currentUserId());
        eventRepository.save(event);
    }

    @Transactional
    public void delete(UUID id) {
        TankEntity t = findForTenant(id);
        if (t.getStatus() == TankStatus.INSTALLED || t.getStatus() == TankStatus.ASSIGNED) {
            throw new IllegalArgumentException("Cannot delete a tank that is currently " + t.getStatus().name().toLowerCase() + " — remove it from the treatment plan first");
        }
        t.setDeleted(true);
        tankRepository.save(t);
    }

    @Transactional
    public TankResponse logEvent(UUID tankId, TankEventRequest req) {
        TankEntity tank = findForTenant(tankId);
        UUID tenantId = currentTenantId();

        TankEventEntity event = new TankEventEntity();
        event.setTenantId(tenantId);
        event.setTankId(tankId);
        event.setEventType(req.getEventType());
        event.setAmountGallons(req.getAmountGallons());
        event.setRecRate(req.getRecRate());
        event.setEventAt(req.getEventAt());
        event.setPerformedById(currentUserId());

        // For FILLED and REFILLED, calculate resulting level
        if (req.getEventType() == TankEventType.FILLED || req.getEventType() == TankEventType.REFILLED) {
            BigDecimal currentLevel = calculateCurrentLevel(tankId, tank.getCapacityGallons());
            BigDecimal currentGallons = currentLevel.multiply(tank.getCapacityGallons())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal newGallons = currentGallons.add(req.getAmountGallons() != null ? req.getAmountGallons() : BigDecimal.ZERO);
            BigDecimal newLevelPct = newGallons.multiply(BigDecimal.valueOf(100))
                    .divide(tank.getCapacityGallons(), 2, RoundingMode.HALF_UP)
                    .min(BigDecimal.valueOf(100));
            event.setLevelPct(newLevelPct);
        }

        if (req.getEventType() == TankEventType.INSTALLED) {
            tank.setStatus(TankStatus.INSTALLED);
            tank.setInstalledAt(req.getEventAt());
            tankRepository.save(tank);
        }

        if (req.getEventType() == TankEventType.REMOVED) {
            handleRemovalDisposition(tank, req, event);
            tank.setStatus(TankStatus.CLEANING);
            tank.setRemovedAt(req.getEventAt());
            tankRepository.save(tank);
        }

        eventRepository.save(event);
        return toResponse(tank, true);
    }

    /**
     * Account for leftover chemical when a tank is removed with level > 0. Blocks removal until a
     * disposition is chosen, applies its side effect (stock receipt, transfer, batch, handover, scrap),
     * and stamps the disposition onto the REMOVED event for audit.
     */
    private void handleRemovalDisposition(TankEntity tank, TankEventRequest req, TankEventEntity event) {
        BigDecimal levelPct = calculateCurrentLevel(tank.getId(), tank.getCapacityGallons());
        BigDecimal leftover = levelPct.multiply(tank.getCapacityGallons())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (leftover.compareTo(BigDecimal.ZERO) <= 0) return; // empty tank — nothing to account for

        TankDispositionType type = req.getDispositionType();
        if (type == null) {
            throw new IllegalArgumentException(
                    "This tank still holds " + leftover.toPlainString()
                    + " gal of chemical. Choose what happens to it before removing the tank.");
        }

        BigDecimal qty = req.getDispositionQty() != null ? req.getDispositionQty() : leftover;
        if (qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Disposition quantity must be greater than 0");
        }
        if (qty.compareTo(leftover) > 0) {
            throw new IllegalArgumentException(
                    "Disposition quantity (" + qty.toPlainString() + " gal) exceeds leftover chemical ("
                    + leftover.toPlainString() + " gal)");
        }

        switch (type) {
            case RETURN_TO_WAREHOUSE -> {
                if (req.getDispositionTargetId() == null) {
                    throw new IllegalArgumentException("Select a warehouse to return the chemical to");
                }
                UUID productId = planLineRepository.findLinesByTankId(tank.getId()).stream()
                        .map(TreatmentPlanLineEntity::getProductId)
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Cannot determine the product in this tank; use another disposition"));
                // unit is NOT NULL on inventory_transactions — carry the product's stock unit.
                String unit = productRepository.findById(productId)
                        .map(p -> p.getUnit())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Cannot determine the product in this tank; use another disposition"));
                InventoryTransactionRequest tx = new InventoryTransactionRequest();
                tx.setWarehouseId(req.getDispositionTargetId());
                tx.setProductId(productId);
                tx.setType(InventoryTransactionType.RECEIPT);
                tx.setQuantity(qty);
                tx.setUnit(unit);
                tx.setTransactionDate(req.getEventAt().atZone(java.time.ZoneOffset.UTC).toLocalDate());
                tx.setNotes("Leftover chemical returned from tank "
                        + (tank.getSerialNumber() != null ? tank.getSerialNumber() : tank.getRefNumber()));
                inventoryService.record(tx);
            }
            case TRANSFER_TO_TANK -> {
                if (req.getDispositionTargetId() == null) {
                    throw new IllegalArgumentException("Select a tank to transfer the chemical to");
                }
                if (req.getDispositionTargetId().equals(tank.getId())) {
                    throw new IllegalArgumentException("Cannot transfer a tank's chemical into itself");
                }
                BigDecimal targetRoom = remainingCapacityGallons(req.getDispositionTargetId());
                if (qty.compareTo(targetRoom) > 0) {
                    throw new IllegalArgumentException(
                            "Target tank can only accept " + targetRoom.toPlainString()
                            + " gal; reduce the quantity or choose another disposition");
                }
                TankEventRequest refill = new TankEventRequest();
                refill.setEventType(TankEventType.REFILLED);
                refill.setAmountGallons(qty);
                refill.setEventAt(req.getEventAt());
                logEvent(req.getDispositionTargetId(), refill); // capacity-checks the target
            }
            case CLIENT_HANDOVER -> {
                if (!Boolean.TRUE.equals(req.getDispositionAck())) {
                    throw new IllegalArgumentException("Record the client's acknowledgement before handover");
                }
            }
            case SCRAP -> {
                if (req.getDispositionReason() == null || req.getDispositionReason().isBlank()) {
                    throw new IllegalArgumentException("A reason is required to scrap leftover chemical");
                }
            }
            case BATCH_INTO_WELL -> { /* pumped into the well; recorded on the event, no stock change */ }
        }

        event.setDispositionType(type);
        event.setDispositionQty(qty);
        event.setDispositionTargetId(req.getDispositionTargetId());
        event.setDispositionReason(req.getDispositionReason());
        event.setDispositionAck(req.getDispositionAck());
    }

    public BigDecimal getCalculatedLevel(UUID tankId) {
        TankEntity tank = findForTenant(tankId);
        return calculateCurrentLevel(tankId, tank.getCapacityGallons());
    }

    /** Gallons the tank can still accept right now (capacity − current level), never below zero. */
    public BigDecimal remainingCapacityGallons(UUID tankId) {
        TankEntity tank = findForTenant(tankId);
        BigDecimal levelPct = calculateCurrentLevel(tankId, tank.getCapacityGallons());
        BigDecimal currentGallons = levelPct.multiply(tank.getCapacityGallons())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return tank.getCapacityGallons().subtract(currentGallons).max(BigDecimal.ZERO);
    }

    // ── Level Calculation (dead reckoning) ────────────────────────────────────────

    BigDecimal calculateCurrentLevel(UUID tankId, BigDecimal capacityGallons) {
        // Baseline = most recent level-bearing event: a fill, refill, pause snapshot, or a
        // mid-treatment rate change that snapshotted the level (logRateChangeWithLevel).
        // RATE_CHANGED rows with no level (plan start/resume) are rate markers only, never baselines.
        List<TankEventEntity> fillEvents = eventRepository
                .findAllByTankIdAndEventTypeInOrderByEventAtDesc(
                        tankId, List.of(TankEventType.FILLED, TankEventType.REFILLED,
                                TankEventType.PAUSED, TankEventType.RATE_CHANGED))
                .stream()
                .filter(e -> e.getLevelPct() != null)
                .toList();

        if (fillEvents.isEmpty()) return BigDecimal.ZERO;

        List<TankEventEntity> removedEvents = eventRepository
                .findAllByTankIdAndEventTypeInOrderByEventAtDesc(
                        tankId, List.of(TankEventType.REMOVED));
        if (!removedEvents.isEmpty() && removedEvents.get(0).getEventAt().isAfter(fillEvents.get(0).getEventAt())) {
            // Tank removed after last fill — only return 0 if not re-installed since the removal
            var installedEvents = eventRepository
                    .findAllByTankIdAndEventTypeInOrderByEventAtDesc(tankId, List.of(TankEventType.INSTALLED));
            boolean reinstalledSinceRemoval = !installedEvents.isEmpty()
                    && installedEvents.get(0).getEventAt().isAfter(removedEvents.get(0).getEventAt());
            if (!reinstalledSinceRemoval) {
                return BigDecimal.ZERO;
            }
            // Re-installed after removal: carry over the fill level
        }

        // If tank was manually emptied after the last fill, level is 0
        var latestEmptied = eventRepository
                .findFirstByTankIdAndEventTypeInOrderByEventAtDesc(
                        tankId, List.of(TankEventType.EMPTIED));
        if (latestEmptied.isPresent() && latestEmptied.get().getEventAt().isAfter(fillEvents.get(0).getEventAt())) {
            return BigDecimal.ZERO;
        }

        TankEventEntity baseline = fillEvents.get(0);
        BigDecimal baselinePct = baseline.getLevelPct() != null ? baseline.getLevelPct() : BigDecimal.ZERO;
        Instant baselineTime = baseline.getEventAt();

        // Cycle start = most recent REMOVED event (prevents old rates from prior cycles bleeding in)
        Instant cycleStart = removedEvents.isEmpty() ? Instant.EPOCH : removedEvents.get(0).getEventAt();

        // Find most recent RATE_CHANGED within this install cycle
        List<TankEventEntity> rateEvents = eventRepository
                .findAllByTankIdAndEventTypeInOrderByEventAtDesc(
                        tankId, List.of(TankEventType.RATE_CHANGED));

        BigDecimal recRate = BigDecimal.ZERO;
        Instant rateTime = null;
        for (TankEventEntity rateEvent : rateEvents) {
            if (!rateEvent.getEventAt().isBefore(cycleStart) && rateEvent.getRecRate() != null) {
                recRate = rateEvent.getRecRate();
                rateTime = rateEvent.getEventAt();
                break;
            }
        }

        if (recRate.compareTo(BigDecimal.ZERO) == 0) {
            // No rate set — return baseline level (tank not pumping)
            return baselinePct;
        }

        // Depletion starts from whichever happened later: the fill/refill, or the rate change
        // This handles refills during active treatment (rate event predates the refill baseline)
        Instant depletionStart = (rateTime != null && rateTime.isAfter(baselineTime)) ? rateTime : baselineTime;
        long minutesElapsed = ChronoUnit.MINUTES.between(depletionStart, Instant.now());
        if (minutesElapsed <= 0) return baselinePct;

        // Gallons consumed = recRate (gal/day) × minutes / (24 × 60)
        BigDecimal gallonsConsumed = recRate
                .multiply(BigDecimal.valueOf(minutesElapsed))
                .divide(BigDecimal.valueOf(24 * 60), 4, RoundingMode.HALF_UP);

        // Convert to percentage consumed
        BigDecimal pctConsumed = gallonsConsumed
                .multiply(BigDecimal.valueOf(100))
                .divide(capacityGallons, 2, RoundingMode.HALF_UP);

        BigDecimal currentPct = baselinePct.subtract(pctConsumed);
        return currentPct.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private void apply(TankEntity t, TankRequest req) {
        t.setSerialNumber(req.getSerialNumber());
        t.setCapacityGallons(req.getCapacityGallons());

        TankOwner owner = req.getOwner() != null ? req.getOwner() : TankOwner.OWN;
        t.setOwner(owner);
        if (owner == TankOwner.THIRD_PARTY) {
            boolean hasClient = req.getClientId() != null;
            boolean hasName = req.getThirdPartyName() != null && !req.getThirdPartyName().isBlank();
            if (hasClient == hasName) {
                throw new IllegalArgumentException(
                        "A third-party tank must belong to either a client or an \"Others\" name — not both or neither");
            }
            t.setClientId(req.getClientId());
            t.setThirdPartyName(hasName ? req.getThirdPartyName().trim() : null);
        } else {
            // Own tank — ignore ownership fields
            t.setClientId(null);
            t.setThirdPartyName(null);
        }

        t.setWellId(req.getWellId());
        if (req.getStatus() != null) t.setStatus(req.getStatus());
        if (req.getInstalledAt() != null) t.setInstalledAt(req.getInstalledAt());
    }

    private TankResponse toResponse(TankEntity t, boolean includeEvents) {
        String wellName = null, leaseName = null, clientName = null;
        // Legacy tanks assigned/installed before wellId was stamped have a null wellId;
        // fall back to the well from the tank's treatment plan line so the link still shows.
        UUID wellId = t.getWellId();
        if (wellId == null) {
            wellId = planLineRepository.findWellIdsByTankId(t.getId()).stream().findFirst().orElse(null);
        }
        if (wellId != null) {
            var wellOpt = wellRepository.findById(wellId);
            if (wellOpt.isPresent()) {
                var well = wellOpt.get();
                wellName = well.getWellName();
                var leaseOpt = leaseRepository.findById(well.getLeaseId());
                if (leaseOpt.isPresent()) {
                    leaseName = leaseOpt.get().getLeaseName();
                    clientName = clientRepository.findById(leaseOpt.get().getClientId())
                            .map(c -> c.getCompanyName()).orElse(null);
                }
            }
        }

        BigDecimal levelPct = t.getStatus() == TankStatus.INSTALLED
                ? calculateCurrentLevel(t.getId(), t.getCapacityGallons())
                : BigDecimal.ZERO;

        BigDecimal levelGallons = levelPct
                .multiply(t.getCapacityGallons())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        Instant lastRefilledAt = eventRepository
                .findFirstByTankIdAndEventTypeInOrderByEventAtDesc(
                        t.getId(), List.of(TankEventType.FILLED, TankEventType.REFILLED))
                .map(TankEventEntity::getEventAt)
                .orElse(null);

        String ownerClientName = t.getClientId() != null
                ? clientRepository.findById(t.getClientId()).map(c -> c.getCompanyName()).orElse(null)
                : null;

        List<TankResponse.TankEventResponse> events = List.of();
        if (includeEvents) {
            events = eventRepository.findAllByTankIdOrderByEventAtDesc(t.getId())
                    .stream()
                    .map(e -> {
                        String performedByName = e.getPerformedById() != null
                                ? userRepository.findById(e.getPerformedById())
                                        .map(u -> u.getFullName()).orElse(null)
                                : null;
                        return new TankResponse.TankEventResponse(
                                e.getId(), e.getEventType(), e.getAmountGallons(),
                                e.getRecRate(), e.getLevelPct(), performedByName,
                                e.getEventAt(), e.getCreatedAt(),
                                e.getDispositionType(), e.getDispositionQty(), e.getDispositionReason());
                    }).toList();
        }

        return new TankResponse(
                t.getId(), t.getRefNumber(), t.getSerialNumber(), t.getCapacityGallons(),
                t.getOwner(), t.getClientId(), ownerClientName, t.getThirdPartyName(),
                wellId, wellName, leaseName, clientName,
                t.getStatus(), t.getInstalledAt(), t.getRemovedAt(),
                levelPct, levelGallons, lastRefilledAt, events, t.getCreatedAt());
    }

    private TankEntity findForTenant(UUID id) {
        return tankRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Tank not found"));
    }

    private UUID currentTenantId() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new EntityNotFoundException("User not found"))
                .getTenantId();
    }

    private UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
