package com.fecos.dashboard;

import com.fecos.clients.ClientRepository;
import com.fecos.lab.ApprovalStatus;
import com.fecos.lab.LabResultRepository;
import com.fecos.lab.LabSampleRepository;
import com.fecos.lab.LabSampleStatus;
import com.fecos.leases.LeaseRepository;
import com.fecos.routes.RouteRepository;
import com.fecos.routes.RouteStatus;
import com.fecos.servicereports.ServiceReportRepository;
import com.fecos.servicevisits.ServiceVisitRepository;
import com.fecos.servicevisits.ServiceVisitStatus;
import com.fecos.tanks.TankEntity;
import com.fecos.tanks.TankRepository;
import com.fecos.tanks.TankService;
import com.fecos.tanks.TankStatus;
import com.fecos.tenant.TenantRepository;
import com.fecos.users.Role;
import com.fecos.users.UserRepository;
import com.fecos.wells.WellRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final ClientRepository     clientRepository;
    private final WellRepository       wellRepository;
    private final TankRepository       tankRepository;
    private final TankService          tankService;
    private final ServiceVisitRepository visitRepository;
    private final RouteRepository      routeRepository;
    private final LabSampleRepository  labSampleRepository;
    private final LabResultRepository  labResultRepository;
    private final ServiceReportRepository serviceReportRepository;
    private final LeaseRepository      leaseRepository;
    private final UserRepository       userRepository;
    private final TenantRepository     tenantRepository;

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("America/Chicago");

    public DashboardResponse get() {
        UUID userId = currentUserId();
        var  caller = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Current user not found"));
        UUID tenantId = caller.getTenantId();
        Role role     = caller.getPrimaryRole();

        ZoneId zone = tenantZone(tenantId);
        LocalDate today = LocalDate.now(zone);                 // tenant-local day for DATE-column counts
        LocalDateTime dayStart = dayStartInServerZone(today, zone);  // same instant, JVM-zone LocalDateTime

        return switch (role) {
            case ADMIN       -> buildAdmin(tenantId, today, dayStart);
            case MANAGER     -> buildManager(tenantId, today, dayStart);
            case LAB_TECH    -> buildLabTech(tenantId, dayStart);
            case ACCOUNT_REP -> buildAccountRep(tenantId, userId, today);
            default          -> empty();
        };
    }

    private ZoneId tenantZone(UUID tenantId) {
        try {
            return tenantRepository.findById(tenantId)
                    .map(t -> t.getTimezone())
                    .filter(tz -> tz != null && !tz.isBlank())
                    .map(ZoneId::of)
                    .orElse(DEFAULT_ZONE);
        } catch (Exception e) {
            return DEFAULT_ZONE;  // bad/unknown zone id → safe default, never 500 the dashboard
        }
    }

    // Lab timestamps are LocalDateTime written in the JVM default zone. Express the tenant-local
    // midnight as the same instant in that zone so "today" comparisons line up.
    private static LocalDateTime dayStartInServerZone(LocalDate tenantToday, ZoneId tenantZone) {
        return tenantToday.atStartOfDay(tenantZone)
                .withZoneSameInstant(ZoneId.systemDefault())
                .toLocalDateTime();
    }

    // ── ADMIN ─────────────────────────────────────────────────────────────────

    private DashboardResponse buildAdmin(UUID tenantId, LocalDate today, LocalDateTime dayStart) {
        TankCounts tc = tankCounts(tenantId, null);
        long labCompletedToday = labResultRepository
                .countByTenantIdAndCompletedAtGreaterThanEqualAndIsDeletedFalse(tenantId, dayStart);

        return new DashboardResponse(
                clientRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                clientRepository.countByTenantIdAndIsActiveAndIsDeletedFalse(tenantId, true),
                wellRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                tankRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                visitRepository.countByTenantIdAndVisitDateAndIsDeletedFalse(tenantId, today),
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.IN_PROGRESS, today),
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.COMPLETED, today),
                activeRoutes(tenantId, today),
                routeRepository.countByTenantIdAndStatusAndRouteDateAndIsDeletedFalse(tenantId, RouteStatus.COMPLETED, today),
                labPending(tenantId),
                labCompletedToday,
                labResultRepository.countByTenantIdAndApprovalStatusAndIsDeletedFalse(tenantId, ApprovalStatus.PENDING_REVIEW),
                labResultRepository.countByTenantIdAndHasCriticalValuesTrueAndIsDeletedFalse(tenantId),
                tc.critical(), tc.warning(), tc.healthy(),
                serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId),
                0, 0, labCompletedToday, 0,   // lab-tech: samplesCompletedToday shared with admin card
                0, 0, 0, 0, 0, 0, 0, 0,  // account-rep only
                leaseRepository.countByTenantIdAndIsDeletedFalse(tenantId)
        );
    }

    // ── MANAGER ───────────────────────────────────────────────────────────────

    private DashboardResponse buildManager(UUID tenantId, LocalDate today, LocalDateTime dayStart) {
        TankCounts tc = tankCounts(tenantId, null);
        long labCompletedToday = labResultRepository
                .countByTenantIdAndCompletedAtGreaterThanEqualAndIsDeletedFalse(tenantId, dayStart);

        return new DashboardResponse(
                clientRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                clientRepository.countByTenantIdAndIsActiveAndIsDeletedFalse(tenantId, true),
                wellRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                tankRepository.countByTenantIdAndIsDeletedFalse(tenantId),
                visitRepository.countByTenantIdAndVisitDateAndIsDeletedFalse(tenantId, today),
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.IN_PROGRESS, today),
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.COMPLETED, today),
                activeRoutes(tenantId, today),
                routeRepository.countByTenantIdAndStatusAndRouteDateAndIsDeletedFalse(tenantId, RouteStatus.COMPLETED, today),
                labPending(tenantId),
                labCompletedToday,
                labResultRepository.countByTenantIdAndApprovalStatusAndIsDeletedFalse(tenantId, ApprovalStatus.PENDING_REVIEW),
                labResultRepository.countByTenantIdAndHasCriticalValuesTrueAndIsDeletedFalse(tenantId),
                tc.critical(), tc.warning(), tc.healthy(),
                serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId),
                0, 0, labCompletedToday, 0,   // lab-tech: samplesCompletedToday shared with manager card
                0, 0, 0, 0, 0, 0, 0, 0,
                leaseRepository.countByTenantIdAndIsDeletedFalse(tenantId)
        );
    }

    // ── LAB_TECH ──────────────────────────────────────────────────────────────

    private DashboardResponse buildLabTech(UUID tenantId, LocalDateTime dayStart) {
        long completedToday = labResultRepository
                .countByTenantIdAndCompletedAtGreaterThanEqualAndIsDeletedFalse(tenantId, dayStart);
        return new DashboardResponse(
                0, 0, 0, 0, 0, 0, 0, 0, 0,
                labPending(tenantId),
                completedToday,
                labResultRepository.countByTenantIdAndApprovalStatusAndIsDeletedFalse(tenantId, ApprovalStatus.PENDING_REVIEW),
                labResultRepository.countByTenantIdAndHasCriticalValuesTrueAndIsDeletedFalse(tenantId),
                0, 0, 0, // tank counts (not shown for lab tech)
                serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId),
                labSampleRepository.countByTenantIdAndStatusAndIsDeletedFalse(tenantId, LabSampleStatus.RECEIVED),
                labSampleRepository.countByTenantIdAndStatusAndIsDeletedFalse(tenantId, LabSampleStatus.IN_PROGRESS),
                completedToday,
                labSampleRepository.countOverdue(tenantId, dayStart), // overdue = received before today, still open
                0, 0, 0, 0, 0, 0, 0, 0,
                0
        );
    }

    // ── ACCOUNT_REP — my-clients breakdown ───────────────────────────────────

    public List<ClientHealthResponse> getMyClients() {
        UUID repId    = currentUserId();
        var  caller   = userRepository.findById(repId).orElseThrow(() -> new EntityNotFoundException("User not found"));
        UUID tenantId = caller.getTenantId();

        return clientRepository.findAllByTenantIdAndAccountRepIdAndIsDeletedFalse(tenantId, repId)
                .stream()
                .map(c -> {
                    List<UUID> leaseIds = leaseRepository.findIdsByTenantIdAndClientIdIn(tenantId, List.of(c.getId()));
                    if (leaseIds.isEmpty())
                        return new ClientHealthResponse(c.getId(), c.getCompanyName(), c.isActive(), 0, 0, 0, 0);
                    List<UUID> wellIds = wellRepository.findIdsByTenantIdAndLeaseIdIn(tenantId, leaseIds);
                    if (wellIds.isEmpty())
                        return new ClientHealthResponse(c.getId(), c.getCompanyName(), c.isActive(), 0, 0, 0, 0);
                    TankCounts tc = tankCounts(tenantId, wellIds);
                    long labPending =
                            labSampleRepository.countByTenantIdAndWellIdInAndStatusAndIsDeletedFalse(tenantId, wellIds, LabSampleStatus.RECEIVED)
                          + labSampleRepository.countByTenantIdAndWellIdInAndStatusAndIsDeletedFalse(tenantId, wellIds, LabSampleStatus.IN_PROGRESS);
                    return new ClientHealthResponse(c.getId(), c.getCompanyName(), c.isActive(), tc.critical(), tc.warning(), tc.healthy(), labPending);
                })
                .toList();
    }

    // ── ACCOUNT_REP ───────────────────────────────────────────────────────────

    private DashboardResponse buildAccountRep(UUID tenantId, UUID repId, LocalDate today) {
        List<UUID> clientIds = clientRepository.findIdsByTenantIdAndAccountRepId(tenantId, repId);
        if (clientIds.isEmpty()) return emptyRep(tenantId);

        List<UUID> leaseIds = leaseRepository.findIdsByTenantIdAndClientIdIn(tenantId, clientIds);
        List<UUID> wellIds  = leaseIds.isEmpty()
                ? Collections.emptyList()
                : wellRepository.findIdsByTenantIdAndLeaseIdIn(tenantId, leaseIds);

        TankCounts tc = wellIds.isEmpty()
                ? new TankCounts(0, 0, 0)
                : tankCounts(tenantId, wellIds);

        long myLabPending = wellIds.isEmpty() ? 0
                : labSampleRepository.countByTenantIdAndWellIdInAndStatusAndIsDeletedFalse(tenantId, wellIds, LabSampleStatus.RECEIVED)
                + labSampleRepository.countByTenantIdAndWellIdInAndStatusAndIsDeletedFalse(tenantId, wellIds, LabSampleStatus.IN_PROGRESS);

        return new DashboardResponse(
                0, 0, 0, 0, 0,
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.IN_PROGRESS, today),
                visitRepository.countByTenantIdAndStatusAndVisitDateAndIsDeletedFalse(tenantId, ServiceVisitStatus.COMPLETED, today),
                0, 0, 0, 0, 0, 0,
                tc.critical(), tc.warning(), tc.healthy(),
                serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId),
                0, 0, 0, 0,
                (long) clientIds.size(),
                clientRepository.countByTenantIdAndAccountRepIdAndIsActiveAndIsDeletedFalse(tenantId, repId, true),
                wellIds.isEmpty() ? 0 : wellRepository.countByTenantIdAndLeaseIdInAndIsDeletedFalse(tenantId, leaseIds),
                tc.critical(), tc.warning(), tc.healthy(),
                myLabPending,
                serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId),
                0  // totalLeases — admin/manager only
        );
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private record TankCounts(long critical, long warning, long healthy) {}

    // tanks in ASSIGNED or INSTALLED status are "in service" and should be health-monitored
    private static final List<TankStatus> IN_SERVICE = List.of(TankStatus.ASSIGNED, TankStatus.INSTALLED);

    private TankCounts tankCounts(UUID tenantId, List<UUID> wellIds) {
        List<TankEntity> tanks = wellIds == null
                ? tankRepository.findAllByTenantIdAndStatusInAndIsDeletedFalse(tenantId, IN_SERVICE)
                : tankRepository.findAllByTenantIdAndWellIdInAndStatusInAndIsDeletedFalse(tenantId, wellIds, IN_SERVICE);

        long critical = 0, warning = 0, healthy = 0;
        for (TankEntity t : tanks) {
            BigDecimal pct = tankService.getCalculatedLevel(t.getId());
            double v = pct == null ? 0 : pct.doubleValue();
            if (v < 30)      critical++;
            else if (v < 60) warning++;
            else             healthy++;
        }
        return new TankCounts(critical, warning, healthy);
    }

    private long labPending(UUID tenantId) {
        return labSampleRepository.countByTenantIdAndStatusAndIsDeletedFalse(tenantId, LabSampleStatus.RECEIVED)
             + labSampleRepository.countByTenantIdAndStatusAndIsDeletedFalse(tenantId, LabSampleStatus.IN_PROGRESS);
    }

    private long activeRoutes(UUID tenantId, LocalDate today) {
        return routeRepository.countByTenantIdAndStatusAndRouteDateAndIsDeletedFalse(tenantId, RouteStatus.IN_PROGRESS, today)
             + routeRepository.countByTenantIdAndStatusAndRouteDateAndIsDeletedFalse(tenantId, RouteStatus.DISPATCHED, today);
    }

    private DashboardResponse empty() {
        return new DashboardResponse(0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0);
    }

    private DashboardResponse emptyRep(UUID tenantId) {
        // rep with no clients — still show SOAR/tank counts for awareness
        TankCounts tc = tankCounts(tenantId, null);
        long soar = serviceReportRepository.countByTenantIdAndSoarTrueAndSoarAckByIsNullAndIsDeletedFalse(tenantId);
        return new DashboardResponse(0,0,0,0,0,0,0,0,0,0,0,0,0,tc.critical(),tc.warning(),tc.healthy(),soar,0,0,0,0,0,0,0,0,0,0,0,0,0);
    }

    private UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

}
