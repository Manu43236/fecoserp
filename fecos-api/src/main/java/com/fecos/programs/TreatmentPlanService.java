package com.fecos.programs;

import com.fecos.clients.ClientRepository;
import com.fecos.leases.LeaseRepository;
import com.fecos.products.ProductRepository;
import com.fecos.pumpshop.PumpRepository;
import com.fecos.pumpshop.PumpStatus;
import com.fecos.tanks.TankRepository;
import com.fecos.tanks.TankService;
import com.fecos.tanks.TankStatus;
import com.fecos.common.RefNumberService;
import com.fecos.users.UserRepository;
import com.fecos.wells.WellRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TreatmentPlanService {

    private final TreatmentPlanRepository planRepository;
    private final TreatmentPlanLineRepository lineRepository;
    private final WellRepository wellRepository;
    private final LeaseRepository leaseRepository;
    private final ClientRepository clientRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final TankService tankService;
    private final TankRepository tankRepository;
    private final PumpRepository pumpRepository;
    private final RefNumberService refNumberService;
    private final RateChangeHistoryRepository rateChangeRepo;
    private final com.fecos.lab.LabResultRepository labResultRepository;

    public Page<TreatmentPlanResponse> list(TreatmentPlanStatus status, UUID wellId, UUID accountRepId, int page, int size) {
        UUID tenantId = currentTenantId();
        return planRepository
                .search(tenantId, status, wellId, accountRepId, PageRequest.of(page, size))
                .map(p -> toResponse(p, false));
    }

    public TreatmentPlanResponse findById(UUID id) {
        return toResponse(findForTenant(id), true);
    }

    @Transactional
    public TreatmentPlanResponse create(TreatmentPlanRequest req) {
        UUID tenantId = currentTenantId();
        TreatmentPlanEntity p = new TreatmentPlanEntity();
        p.setTenantId(tenantId);
        p.setCreatedBy(currentUserId());
        int seq = planRepository.maxRefSeq(tenantId) + 1;
        p.setRefSeq(seq);
        p.setRefNumber(refNumberService.next(tenantId, "TP", seq));
        apply(p, req, tenantId);
        return toResponse(planRepository.save(p), false);
    }

    /**
     * Apply an approved lab recommendation to a well's treatment.
     *
     * <p>{@code inPlace}: update the matching active line's rate, log it to rate-change history, and
     * re-baseline the tank — the program keeps running (the well is never left untreated).
     *
     * <p>Otherwise: clone the active program into a DRAFT replacement that carries its tanks/pumps and
     * line items (with the recommended rate applied), then supersede the active one — nothing is stranded.
     * Returns the id of the draft to open, or {@code null} for an in-place update.
     */
    @Transactional
    public UUID applyLabRecommendation(UUID wellId, UUID labSampleId, UUID recProductId,
                                       BigDecimal recRate, boolean inPlace, String reason) {
        UUID tenantId = currentTenantId();
        List<TreatmentPlanEntity> active = planRepository
                .findAllByTenantIdAndWellIdAndStatusAndIsDeletedFalse(tenantId, wellId, TreatmentPlanStatus.ACTIVE);

        if (inPlace) {
            if (recProductId == null || recRate == null) {
                throw new IllegalArgumentException("A recommended product and rate are required to update in place");
            }
            boolean matched = false;
            for (TreatmentPlanEntity p : active) {
                for (TreatmentPlanLineEntity line : lineRepository
                        .findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(p.getId())) {
                    if (recProductId.equals(line.getProductId())) {
                        matched = true;
                        if (line.getRecRate().compareTo(recRate) != 0) {
                            BigDecimal old = line.getRecRate();
                            line.setRecRatePrevious(old);
                            line.setRecRate(recRate);
                            line.setRecRateUpdatedBy(currentUserId());
                            line.setRecRateUpdatedAt(Instant.now());
                            lineRepository.save(line);
                            recordLabRateChange(tenantId, p, line, old, recRate, reason);
                            if (line.getTankId() != null) tankService.logRateChangeWithLevel(line.getTankId(), recRate);
                        }
                    }
                }
            }
            if (!matched) {
                throw new IllegalArgumentException(
                        "No active program line uses the recommended product; use Replace Program instead");
            }
            return null;
        }

        // Replacement DRAFT carrying the active program's lines + tanks.
        TreatmentPlanEntity source = active.isEmpty() ? null : active.get(0);
        TreatmentPlanEntity draft = new TreatmentPlanEntity();
        draft.setTenantId(tenantId);
        draft.setCreatedBy(currentUserId());
        int seq = planRepository.maxRefSeq(tenantId) + 1;
        draft.setRefSeq(seq);
        draft.setRefNumber(refNumberService.next(tenantId, "TP", seq));
        draft.setWellId(wellId);
        draft.setStatus(TreatmentPlanStatus.DRAFT);
        draft.setLabSampleId(labSampleId);
        if (source != null) {
            draft.setAccountRepId(source.getAccountRepId());
            draft.setVisitSchedule(source.getVisitSchedule());
        }
        planRepository.save(draft);

        boolean recCarried = false;
        if (source != null) {
            for (TreatmentPlanLineEntity src : lineRepository
                    .findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(source.getId())) {
                boolean isRec = recProductId != null && recProductId.equals(src.getProductId());
                TreatmentPlanLineEntity line = new TreatmentPlanLineEntity();
                line.setTenantId(tenantId);
                line.setCreatedBy(currentUserId());
                line.setProgramId(draft.getId());
                line.setProductId(src.getProductId());
                line.setRecRate(isRec && recRate != null ? recRate : src.getRecRate());
                line.setMethod(src.getMethod());
                line.setSchedule(src.getSchedule());
                line.setTankOwner(src.getTankOwner());
                line.setTankId(src.getTankId());
                line.setThirdPartyName(src.getThirdPartyName());
                line.setThirdPartyCapacityGallons(src.getThirdPartyCapacityGallons());
                line.setThirdPartySerial(src.getThirdPartySerial());
                lineRepository.save(line);
                if (isRec) recCarried = true;
            }
        }
        // Recommended product wasn't already in the plan — add it (tank assigned later by the user).
        if (!recCarried && recProductId != null && recRate != null) {
            TreatmentPlanLineEntity line = new TreatmentPlanLineEntity();
            line.setTenantId(tenantId);
            line.setCreatedBy(currentUserId());
            line.setProgramId(draft.getId());
            line.setProductId(recProductId);
            line.setRecRate(recRate);
            line.setMethod(TreatmentPlanMethod.CONTINUOUS);
            lineRepository.save(line);
        }

        active.forEach(p -> {
            p.setStatus(TreatmentPlanStatus.SUPERSEDED);
            p.setSupersededAt(Instant.now());
            planRepository.save(p);
        });
        return draft.getId();
    }

    private void recordLabRateChange(UUID tenantId, TreatmentPlanEntity p, TreatmentPlanLineEntity line,
                                     BigDecimal oldRate, BigDecimal newRate, String reason) {
        RateChangeHistoryEntity h = new RateChangeHistoryEntity();
        h.setTenantId(tenantId);
        h.setProgramId(p.getId());
        h.setPlanLineId(line.getId());
        h.setWellId(p.getWellId());
        h.setProductName(productRepository.findById(line.getProductId()).map(pr -> pr.getName()).orElse(null));
        h.setOldRate(oldRate);
        h.setNewRate(newRate);
        h.setReason(reason != null ? reason : "Lab recommendation");
        h.setChangedById(currentUserId());
        h.setChangedByName(userRepository.findById(currentUserId()).map(u -> u.getFullName()).orElse(null));
        h.setChangedAt(Instant.now());
        rateChangeRepo.save(h);
    }

    @Transactional
    public TreatmentPlanResponse update(UUID id, TreatmentPlanRequest req) {
        UUID tenantId = currentTenantId();
        TreatmentPlanEntity p = findForTenant(id);
        apply(p, req, tenantId);
        return toResponse(planRepository.save(p), true);
    }

    @Transactional
    public void delete(UUID id) {
        TreatmentPlanEntity p = findForTenant(id);
        if (p.getStatus() == TreatmentPlanStatus.ACTIVE || p.getStatus() == TreatmentPlanStatus.PAUSED)
            throw new IllegalStateException("Cannot delete an active or paused treatment");
        p.setDeleted(true);
        planRepository.save(p);
    }

    @Transactional
    public TreatmentPlanResponse addLine(UUID planId, TreatmentPlanLineRequest req) {
        UUID tenantId = currentTenantId();
        TreatmentPlanEntity p = findForTenant(planId);

        TreatmentPlanLineEntity line = new TreatmentPlanLineEntity();
        line.setTenantId(tenantId);
        line.setCreatedBy(currentUserId());
        line.setProgramId(p.getId());
        applyLine(line, req);
        lineRepository.save(line);

        if (req.getTankId() != null) {
            tankService.assignToPlan(req.getTankId(), p.getWellId());
            if (req.getRecRate() != null && p.getStatus() == TreatmentPlanStatus.ACTIVE) {
                tankService.logRateChange(req.getTankId(), req.getRecRate());
            }
        }

        return toResponse(p, true);
    }

    @Transactional
    public TreatmentPlanResponse updateLine(UUID planId, UUID lineId, TreatmentPlanLineRequest req) {
        TreatmentPlanEntity p = findForTenant(planId);
        TreatmentPlanLineEntity line = lineRepository.findByIdAndProgramIdAndIsDeletedFalse(lineId, planId)
                .orElseThrow(() -> new EntityNotFoundException("Line not found"));
        applyLine(line, req);
        lineRepository.save(line);
        if (req.getTankId() != null) {
            tankService.assignToPlan(req.getTankId(), p.getWellId());
            if (req.getRecRate() != null && p.getStatus() == TreatmentPlanStatus.ACTIVE) {
                tankService.logRateChange(req.getTankId(), req.getRecRate());
            }
        }
        return toResponse(p, true);
    }

    @Transactional
    public TreatmentPlanResponse removeLine(UUID planId, UUID lineId) {
        TreatmentPlanEntity p = findForTenant(planId);
        if (p.getStatus() == TreatmentPlanStatus.ACTIVE || p.getStatus() == TreatmentPlanStatus.PAUSED)
            throw new IllegalStateException("Cannot remove products from a running treatment");
        TreatmentPlanLineEntity line = lineRepository.findByIdAndProgramIdAndIsDeletedFalse(lineId, planId)
                .orElseThrow(() -> new EntityNotFoundException("Line not found"));
        if (line.getTankId() != null) {
            tankService.releaseFromPlan(line.getTankId());
        }
        line.setDeleted(true);
        lineRepository.save(line);
        return toResponse(p, true);
    }

    @Transactional
    public TreatmentPlanResponse transition(UUID planId, String action) {
        TreatmentPlanEntity p = findForTenant(planId);
        UUID tenantId = currentTenantId();

        switch (action) {
            case "start" -> {
                if (p.getStatus() != TreatmentPlanStatus.DRAFT)
                    throw new IllegalStateException("Only DRAFT plans can be started");
                List<TreatmentPlanLineEntity> lines =
                        lineRepository.findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(p.getId());
                if (lines.isEmpty())
                    throw new IllegalStateException("Add at least one product before starting");
                for (TreatmentPlanLineEntity line : lines) {
                    String name = productRepository.findById(line.getProductId())
                            .map(pr -> pr.getName()).orElse("Unknown product");
                    if (line.getTankId() == null)
                        throw new IllegalStateException("Tank not assigned for: " + name);
                    var tank = tankRepository.findById(line.getTankId())
                            .orElseThrow(() -> new IllegalStateException("Tank not found for: " + name));
                    if (tank.getStatus() != TankStatus.INSTALLED)
                        throw new IllegalStateException("Tank not installed at well for: " + name);
                    if (pumpRepository.findDeployedPumpForTank(line.getTankId(), PumpStatus.DEPLOYED).isEmpty())
                        throw new IllegalStateException("No pump deployed for: " + name);
                }
                planRepository.findAllByTenantIdAndWellIdAndStatusAndIsDeletedFalse(
                        tenantId, p.getWellId(), TreatmentPlanStatus.ACTIVE)
                    .forEach(existing -> {
                        if (!existing.getId().equals(p.getId())) {
                            existing.setStatus(TreatmentPlanStatus.SUSPENDED);
                            planRepository.save(existing);
                        }
                    });
                p.setStatus(TreatmentPlanStatus.ACTIVE);
                p.setStartedAt(Instant.now());
                logRateEventsForLines(p.getId());
            }
            case "pause" -> {
                if (p.getStatus() != TreatmentPlanStatus.ACTIVE)
                    throw new IllegalStateException("Only ACTIVE plans can be paused");
                lineRepository.findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(p.getId())
                        .forEach(line -> {
                            if (line.getTankId() != null) tankService.logLevelSnapshot(line.getTankId());
                        });
                p.setStatus(TreatmentPlanStatus.PAUSED);
                p.setPausedAt(Instant.now());
            }
            case "resume" -> {
                if (p.getStatus() != TreatmentPlanStatus.PAUSED && p.getStatus() != TreatmentPlanStatus.SUSPENDED)
                    throw new IllegalStateException("Only PAUSED or SUSPENDED plans can be resumed");
                p.setStatus(TreatmentPlanStatus.ACTIVE);
                p.setResumedAt(Instant.now());
                if (p.getStartedAt() == null) p.setStartedAt(Instant.now());
                lineRepository.findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(p.getId())
                        .forEach(line -> {
                            if (line.getTankId() != null) tankService.logResumeEvent(line.getTankId());
                        });
                logRateEventsForLines(p.getId());
            }
            case "suspend" -> {
                if (p.getStatus() != TreatmentPlanStatus.ACTIVE && p.getStatus() != TreatmentPlanStatus.PAUSED)
                    throw new IllegalStateException("Plan cannot be suspended from its current status");
                p.setStatus(TreatmentPlanStatus.SUSPENDED);
            }
            case "complete" -> {
                if (p.getStatus() == TreatmentPlanStatus.COMPLETED)
                    throw new IllegalStateException("Plan is already completed");
                p.setStatus(TreatmentPlanStatus.COMPLETED);
            }
            default -> throw new IllegalArgumentException("Unknown action: " + action);
        }

        planRepository.save(p);
        return toResponse(p, true);
    }

    private void logRateEventsForLines(UUID planId) {
        lineRepository.findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(planId).forEach(line -> {
            if (line.getTankId() != null && line.getRecRate() != null) {
                tankService.logRateChange(line.getTankId(), line.getRecRate());
            }
        });
    }

    private void apply(TreatmentPlanEntity p, TreatmentPlanRequest req, UUID tenantId) {
        p.setWellId(req.getWellId());
        p.setAccountRepId(req.getAccountRepId());
        p.setNotes(req.getNotes());
        p.setVisitSchedule(req.getVisitSchedule());
        p.setStartDate(req.getStartDate());
        p.setEndDate(req.getEndDate());

        TreatmentPlanStatus newStatus = req.getStatus() != null ? req.getStatus() : TreatmentPlanStatus.DRAFT;

        if (newStatus == TreatmentPlanStatus.ACTIVE && p.getStatus() != TreatmentPlanStatus.ACTIVE) {
            planRepository.findAllByTenantIdAndWellIdAndStatusAndIsDeletedFalse(
                    tenantId, req.getWellId(), TreatmentPlanStatus.ACTIVE)
                .forEach(existing -> {
                    if (!existing.getId().equals(p.getId())) {
                        existing.setStatus(TreatmentPlanStatus.INACTIVE);
                        planRepository.save(existing);
                    }
                });
        }

        p.setStatus(newStatus);
    }

    private void applyLine(TreatmentPlanLineEntity line, TreatmentPlanLineRequest req) {
        line.setProductId(req.getProductId());
        line.setRecRate(req.getRecRate());
        line.setMethod(req.getMethod());
        line.setSchedule(req.getMethod() == TreatmentPlanMethod.BATCH ? req.getSchedule() : null);
        line.setNotes(req.getNotes());
        line.setTankOwner(req.getTankOwner());
        line.setTankLevelPct(req.getTankLevelPct());
        line.setTankLevelCheckedAt(req.getTankLevelCheckedAt());
        line.setTankId(req.getTankId());
        line.setThirdPartyName(req.getThirdPartyName());
        line.setThirdPartyCapacityGallons(req.getThirdPartyCapacityGallons());
        line.setThirdPartySerial(req.getThirdPartySerial());
    }

    private BigDecimal calcThirdPartyLevel(TreatmentPlanLineEntity l) {
        if (l.getTankOwner() != com.fecos.tanks.TankOwner.THIRD_PARTY
                || l.getTankLevelPct() == null
                || l.getTankLevelCheckedAt() == null
                || l.getRecRate() == null) {
            return null;
        }
        BigDecimal capacity = l.getTankId() != null
                ? tankRepository.findById(l.getTankId()).map(t -> t.getCapacityGallons()).orElse(l.getThirdPartyCapacityGallons())
                : l.getThirdPartyCapacityGallons();
        if (capacity == null || capacity.compareTo(BigDecimal.ZERO) == 0) return null;
        long minutesElapsed = ChronoUnit.MINUTES.between(l.getTankLevelCheckedAt(), Instant.now());
        BigDecimal gallonsConsumed = l.getRecRate()
                .multiply(BigDecimal.valueOf(minutesElapsed))
                .divide(BigDecimal.valueOf(24 * 60), 4, RoundingMode.HALF_UP);
        BigDecimal baselineGallons = l.getTankLevelPct()
                .multiply(capacity)
                .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        BigDecimal currentGallons = baselineGallons.subtract(gallonsConsumed);
        return currentGallons
                .multiply(BigDecimal.valueOf(100))
                .divide(capacity, 2, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(BigDecimal.valueOf(100));
    }

    private TreatmentPlanResponse toResponse(TreatmentPlanEntity p, boolean includeLines) {
        String wellName = null, leaseName = null, clientName = null;

        if (p.getWellId() != null) {
            var wellOpt = wellRepository.findByIdAndTenantIdAndIsDeletedFalse(p.getWellId(), p.getTenantId());
            if (wellOpt.isPresent()) {
                var well = wellOpt.get();
                wellName = well.getWellName();
                var leaseOpt = leaseRepository.findByIdAndTenantIdAndIsDeletedFalse(well.getLeaseId(), p.getTenantId());
                if (leaseOpt.isPresent()) {
                    var lease = leaseOpt.get();
                    leaseName = lease.getLeaseName();
                    clientName = clientRepository.findById(lease.getClientId())
                            .map(c -> c.getCompanyName()).orElse(null);
                }
            }
        }

        String accountRepName = null;
        if (p.getAccountRepId() != null) {
            accountRepName = userRepository.findById(p.getAccountRepId())
                    .map(u -> u.getFullName()).orElse(null);
        }

        long lineCount = lineRepository.countByProgramIdAndIsDeletedFalse(p.getId());
        List<TreatmentPlanLineResponse> lines = List.of();
        if (includeLines) {
            lines = lineRepository.findAllByProgramIdAndIsDeletedFalseOrderByCreatedAtAsc(p.getId())
                    .stream()
                    .map(l -> {
                        String productName = productRepository.findById(l.getProductId())
                                .map(pr -> pr.getName()).orElse(l.getProductId().toString());
                        boolean pumpDeployed = false;
                        UUID pumpId = null;
                        String pumpSerial = null;
                        if (l.getTankId() != null) {
                            var pump = pumpRepository.findDeployedPumpForTank(l.getTankId(), PumpStatus.DEPLOYED);
                            if (pump.isPresent()) {
                                pumpDeployed = true;
                                pumpId = pump.get().getId();
                                pumpSerial = pump.get().getSerialNumber();
                            }
                        }
                        String updatedByName = l.getRecRateUpdatedBy() != null
                                ? userRepository.findById(l.getRecRateUpdatedBy()).map(u -> u.getFullName()).orElse(null)
                                : null;
                        String tankSerial = null;
                        BigDecimal tankCapacityGallons = null;
                        if (l.getTankId() != null) {
                            var tank = tankRepository.findById(l.getTankId()).orElse(null);
                            if (tank != null) {
                                tankSerial = tank.getSerialNumber();
                                tankCapacityGallons = tank.getCapacityGallons();
                            }
                        }
                        BigDecimal calculatedLevel;
                        if (l.getTankOwner() == com.fecos.tanks.TankOwner.OWN && l.getTankId() != null) {
                            try {
                                calculatedLevel = tankService.getCalculatedLevel(l.getTankId());
                            } catch (Exception ignored) {
                                calculatedLevel = null;
                            }
                        } else {
                            calculatedLevel = calcThirdPartyLevel(l);
                        }
                        return TreatmentPlanLineResponse.from(l, productName, calculatedLevel, pumpDeployed, pumpId, pumpSerial, updatedByName, tankSerial, tankCapacityGallons);
                    })
                    .toList();
        }

        // Detail view only (plan drawer): surface the latest APPROVED lab recommendation for this well.
        TreatmentPlanResponse.LabRecommendation rec = null;
        if (includeLines && p.getWellId() != null) {
            var results = labResultRepository.findApprovedByWell(
                    p.getTenantId(), p.getWellId(), com.fecos.lab.ApprovalStatus.APPROVED,
                    org.springframework.data.domain.PageRequest.of(0, 1));
            if (!results.isEmpty()) {
                var r = results.get(0);
                boolean hasRec = r.getRecSeverity() != null || r.getRecTreatmentType() != null
                        || r.getRecProductName() != null || r.getRecRate() != null
                        || (r.getRecNotes() != null && !r.getRecNotes().isBlank());
                if (hasRec) {
                    rec = new TreatmentPlanResponse.LabRecommendation(
                            r.getRecSeverity(), r.getRecTreatmentType(), r.getRecProductName(),
                            r.getRecRate(), r.getRecNotes(), r.getApprovedAt());
                }
            }
        }

        return TreatmentPlanResponse.from(p, wellName, leaseName, clientName, accountRepName, lines, lineCount, rec);
    }

    public List<PlanHistoryEvent> history(UUID planId) {
        TreatmentPlanEntity plan = findForTenant(planId);
        List<PlanHistoryEvent> events = new ArrayList<>();
        events.add(new PlanHistoryEvent("CREATED", "Plan Created", plan.getCreatedAt(), null));
        if (plan.getStartedAt() != null)
            events.add(new PlanHistoryEvent("STARTED", "Treatment Started", plan.getStartedAt(), null));
        if (plan.getPausedAt() != null)
            events.add(new PlanHistoryEvent("PAUSED", "Treatment Paused", plan.getPausedAt(), null));
        if (plan.getResumedAt() != null)
            events.add(new PlanHistoryEvent("RESUMED", "Treatment Resumed", plan.getResumedAt(), null));
        if (plan.getSupersededAt() != null)
            events.add(new PlanHistoryEvent("SUPERSEDED", "Plan Superseded", plan.getSupersededAt(), null));
        // Full rate-change audit: old → new, technician, linked visit and reason.
        for (RateChangeHistoryEntity rc : rateChangeRepo.findAllByProgramIdOrderByChangedAtDesc(planId)) {
            String product = rc.getProductName() != null ? rc.getProductName() : "Product";
            StringBuilder detail = new StringBuilder(String.format("%s: %s → %s gal/day",
                    product, trimRate(rc.getOldRate()), trimRate(rc.getNewRate())));
            if (rc.getChangedByName() != null) detail.append(" · by ").append(rc.getChangedByName());
            if (rc.getVisitRef() != null)      detail.append(" · visit ").append(rc.getVisitRef());
            if (rc.getReason() != null && !rc.getReason().isBlank())
                detail.append(" · ").append(rc.getReason().strip());
            events.add(new PlanHistoryEvent("RATE_CHANGE", "Dosage Updated",
                    rc.getChangedAt(), detail.toString()));
        }
        events.sort(Comparator.comparing(PlanHistoryEvent::occurredAt).reversed());
        return events;
    }

    private static String trimRate(BigDecimal v) {
        return v == null ? "—" : v.stripTrailingZeros().toPlainString();
    }

    private TreatmentPlanEntity findForTenant(UUID id) {
        return planRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Treatment plan not found"));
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
}
