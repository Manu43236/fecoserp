package com.fecos.reports;

import com.fecos.clients.ClientEntity;
import com.fecos.clients.ClientRepository;
import com.fecos.leases.LeaseEntity;
import com.fecos.leases.LeaseRepository;
import com.fecos.pdf.FecosPdfBuilder;
import com.fecos.products.ProductEntity;
import com.fecos.products.ProductRepository;
import com.fecos.routes.*;
import com.fecos.users.UserRepository;
import com.fecos.wells.WellRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The delivery billing / service report in Joseph's column layout. Rows are the delivered
 * (COMPLETED) chemical lines in a date range, using the figures snapshotted on each line —
 * so the report reflects what was billed at delivery, not current master rates.
 */
@Service
@RequiredArgsConstructor
public class BillingReportService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MM/dd/yyyy");
    private static final String[] HEADERS = {
            "Service Date", "Company Name", "Lease & Well #", "County", "Chemical",
            "Gallons Delivered", "Special Treat", "Comments", "Price Per Gallon",
            "Total Price", "Account Rep"
    };

    private final RouteRepository routeRepo;
    private final RouteStopRepository stopRepo;
    private final RouteStopItemRepository itemRepo;
    private final LeaseRepository leaseRepo;
    private final WellRepository wellRepo;
    private final ClientRepository clientRepo;
    private final ProductRepository productRepo;
    private final UserRepository userRepo;
    private final ExcelExportService excelExport;
    private final FecosPdfBuilder pdfBuilder;

    public record BillingRow(
            String serviceDate, String companyName, String leaseWell, String county,
            String chemical, String gallons, boolean specialTreat, String comments,
            String pricePerGallon, String totalPrice, String accountRep) {}

    public List<BillingRow> rows(LocalDate from, LocalDate to, UUID clientId) {
        UUID tenantId = currentTenantId();

        var routes = routeRepo.search(tenantId, null, null, null, null, null, PageRequest.of(0, 5000))
                .getContent().stream()
                .filter(r -> r.getRouteDate() != null
                        && !r.getRouteDate().isBefore(from) && !r.getRouteDate().isAfter(to))
                .toList();
        var routeMap = new HashMap<UUID, RouteEntity>();
        routes.forEach(r -> routeMap.put(r.getId(), r));
        var routeIds = routeMap.keySet();
        if (routeIds.isEmpty()) return List.of();

        var stops = stopRepo.findAllByRouteIdInAndIsDeletedFalse(routeIds).stream()
                .filter(s -> s.getStatus() == RouteStopStatus.COMPLETED)
                .toList();
        if (stops.isEmpty()) return List.of();
        var stopIds = stops.stream().map(RouteStopEntity::getId).toList();
        var items = itemRepo.findAllByStopIdInAndIsDeletedFalse(new java.util.HashSet<>(stopIds));
        var itemsByStop = new HashMap<UUID, List<RouteStopItemEntity>>();
        items.forEach(i -> itemsByStop.computeIfAbsent(i.getStopId(), k -> new ArrayList<>()).add(i));

        // Memoized per-id lookups — a report spans few distinct leases/wells/clients.
        Map<UUID, LeaseEntity> leaseCache = new HashMap<>();
        Map<UUID, String> wellCache = new HashMap<>();
        Map<UUID, ClientEntity> clientCache = new HashMap<>();
        Map<UUID, String> productCache = new HashMap<>();
        Map<UUID, String> userCache = new HashMap<>();

        List<BillingRow> out = new ArrayList<>();
        for (RouteStopEntity stop : stops) {
            LeaseEntity lease = stop.getLeaseId() == null ? null
                    : leaseCache.computeIfAbsent(stop.getLeaseId(), id ->
                        leaseRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId).orElse(null));
            if (lease == null) continue;
            if (clientId != null && !clientId.equals(lease.getClientId())) continue;

            ClientEntity client = clientCache.computeIfAbsent(lease.getClientId(), id ->
                    clientRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId).orElse(null));
            String companyName = client != null ? client.getCompanyName() : "";
            String accountRep = client != null && client.getAccountRepId() != null
                    ? userCache.computeIfAbsent(client.getAccountRepId(), id ->
                        userRepo.findById(id).map(u -> u.getFullName()).orElse(""))
                    : "";
            String wellName = stop.getWellId() == null ? "" : wellCache.computeIfAbsent(stop.getWellId(), id ->
                    wellRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId).map(w -> w.getWellName()).orElse(""));
            String leaseWell = (lease.getLeaseName() != null ? lease.getLeaseName() : "")
                    + (wellName.isBlank() ? "" : " / " + wellName);
            String serviceDate = stop.getDeliveredAt() != null
                    ? stop.getDeliveredAt().toLocalDate().format(DATE_FMT)
                    : routeMap.get(stop.getRouteId()).getRouteDate().format(DATE_FMT);

            for (RouteStopItemEntity item : itemsByStop.getOrDefault(stop.getId(), List.of())) {
                String chemical = productCache.computeIfAbsent(item.getProductId(), id ->
                        productRepo.findById(id).map(ProductEntity::getName).orElse("?"));
                BigDecimal gallons = item.getActualQtyDelivered() != null
                        ? item.getActualQtyDelivered() : item.getQuantity();
                out.add(new BillingRow(
                        serviceDate, companyName, leaseWell,
                        lease.getCounty() != null ? lease.getCounty() : "",
                        chemical, plain(gallons), item.isSpecialTreat(),
                        item.getNotes() != null ? item.getNotes() : "",
                        money(item.getRatePerGallon()), money(item.getLineTotal()), accountRep));
            }
        }
        return out;
    }

    public byte[] excel(LocalDate from, LocalDate to, UUID clientId) {
        List<String[]> data = rows(from, to, clientId).stream().map(r -> new String[]{
                r.serviceDate(), r.companyName(), r.leaseWell(), r.county(), r.chemical(),
                r.gallons(), r.specialTreat() ? "Yes" : "", r.comments(), r.pricePerGallon(),
                r.totalPrice(), r.accountRep()
        }).toList();
        return excelExport.build("Billing", HEADERS, data);
    }

    public byte[] pdf(LocalDate from, LocalDate to, UUID clientId) {
        var data = rows(from, to, clientId);
        var out = new ByteArrayOutputStream();
        try {
            var s = pdfBuilder.start(out);
            s.header("FECOS", null)
             .title("Service / Billing Report")
             .subtitle(from.format(DATE_FMT) + " — " + to.format(DATE_FMT));
            List<String[]> tableRows = data.stream().map(r -> new String[]{
                    r.serviceDate(), r.companyName(), r.leaseWell(), r.county(), r.chemical(),
                    r.gallons(), r.specialTreat() ? "Yes" : "", r.comments(), r.pricePerGallon(),
                    r.totalPrice(), r.accountRep()
            }).toList();
            if (tableRows.isEmpty()) s.text("No deliveries in this period.");
            else s.dataTable(HEADERS, tableRows);
            s.build(); // closes the doc; bytes land in `out` (build() itself returns empty)
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Billing PDF failed", e);
        }
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v == null ? "" : v.toPlainString();
    }

    private UUID currentTenantId() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findById(UUID.fromString(userId))
                .orElseThrow(() -> new EntityNotFoundException("Current user not found"))
                .getTenantId();
    }
}
