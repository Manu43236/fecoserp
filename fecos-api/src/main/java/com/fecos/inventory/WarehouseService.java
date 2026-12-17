package com.fecos.inventory;

import com.fecos.common.BulkFileReader;
import com.fecos.common.BulkResult;
import com.fecos.common.RefNumberService;
import com.fecos.users.UserRepository;
import com.fecos.yards.YardEntity;
import com.fecos.yards.YardRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;
    private final YardRepository yardRepository;
    private final UserRepository userRepository;
    private final RefNumberService refNumberService;

    public Page<WarehouseResponse> list(String search, int page, int size) {
        return warehouseRepository
                .search(currentTenantId(), search, PageRequest.of(page, size))
                .map(this::toResponse);
    }

    public List<WarehouseResponse> listActive() {
        return warehouseRepository
                .findByTenantIdAndIsDeletedFalseAndIsActiveTrue(currentTenantId())
                .stream().map(this::toResponse).toList();
    }

    public WarehouseResponse findById(UUID id) {
        return toResponse(findForTenant(id));
    }

    @Transactional
    public WarehouseResponse create(WarehouseRequest req) {
        UUID tenantId = currentTenantId();
        if (warehouseRepository.existsByNameAndTenantIdAndIsDeletedFalse(req.getName(), tenantId))
            throw new IllegalArgumentException("A warehouse with this name already exists");

        WarehouseEntity w = new WarehouseEntity();
        w.setTenantId(tenantId);
        w.setCreatedBy(currentUserId());
        int seq = warehouseRepository.maxRefSeq(tenantId) + 1;
        w.setRefSeq(seq);
        w.setRefNumber(refNumberService.next(tenantId, "WH", seq));
        apply(w, req);
        return toResponse(warehouseRepository.save(w));
    }

    @Transactional
    public WarehouseResponse update(UUID id, WarehouseRequest req) {
        WarehouseEntity w = findForTenant(id);
        apply(w, req);
        return toResponse(warehouseRepository.save(w));
    }

    @Transactional
    public void delete(UUID id) {
        WarehouseEntity w = findForTenant(id);
        w.setDeleted(true);
        warehouseRepository.save(w);
    }

    @Transactional
    public BulkResult bulkCreate(MultipartFile file) throws Exception {
        UUID tenantId = currentTenantId();
        UUID userId   = currentUserId();
        int created   = 0;
        List<BulkResult.RowError> errors = new ArrayList<>();
        int[] seq = { warehouseRepository.maxRefSeq(tenantId) };
        Set<String> seen = new HashSet<>(); // names taken (existing + within file), case-insensitive

        // yard name -> id, case-insensitive
        Map<String, UUID> yardsByName = yardRepository.findByTenantIdAndIsDeletedFalse(tenantId).stream()
                .collect(Collectors.toMap(y -> y.getName().toLowerCase(Locale.ROOT),
                        YardEntity::getId, (a, b) -> a));

        // CSV/XLSX columns: name,location,yard,isActive
        List<String[]> rows = BulkFileReader.read(file);
        for (int i = 1; i < rows.size(); i++) { // skip header
            int rowNum = i + 1;
            String[] row = rows.get(i);
            try {
                if (row.length < 1 || row[0] == null || row[0].isBlank()) continue;
                String name     = row[0].trim();
                String location = row.length > 1 ? notBlank(row[1]) : null;
                String yardName = row.length > 2 ? notBlank(row[2]) : null;
                boolean active  = row.length <= 3 || parseActive(row[3]);

                if (yardName == null)
                    throw new IllegalArgumentException("Yard is required");
                UUID yardId = yardsByName.get(yardName.toLowerCase(Locale.ROOT));
                if (yardId == null)
                    throw new IllegalArgumentException("Yard \"" + yardName + "\" was not found");

                if (!seen.add(name.toLowerCase(Locale.ROOT))
                        || warehouseRepository.existsByNameAndTenantIdAndIsDeletedFalse(name, tenantId))
                    throw new IllegalArgumentException("A warehouse named \"" + name + "\" already exists");

                seq[0]++;
                WarehouseEntity w = new WarehouseEntity();
                w.setTenantId(tenantId);
                w.setCreatedBy(userId);
                w.setName(name);
                w.setLocation(location);
                w.setYardId(yardId);
                w.setActive(active);
                w.setRefSeq(seq[0]);
                w.setRefNumber(refNumberService.next(tenantId, "WH", seq[0]));
                warehouseRepository.save(w);
                created++;
            } catch (Exception e) {
                errors.add(new BulkResult.RowError(rowNum, e.getMessage()));
            }
        }
        return new BulkResult(created, errors);
    }

    private static String notBlank(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static boolean parseActive(String s) {
        if (s == null || s.isBlank()) return true;
        String v = s.trim().toLowerCase(Locale.ROOT);
        return !(v.equals("false") || v.equals("no") || v.equals("0") || v.equals("inactive"));
    }

    private void apply(WarehouseEntity w, WarehouseRequest req) {
        // Yard is required and must belong to this tenant
        yardRepository.findByIdAndTenantIdAndIsDeletedFalse(req.getYardId(), currentTenantId())
                .orElseThrow(() -> new IllegalArgumentException("Selected yard was not found"));
        w.setName(req.getName());
        w.setLocation(req.getLocation());
        w.setYardId(req.getYardId());
        w.setActive(req.isActive());
    }

    private WarehouseResponse toResponse(WarehouseEntity w) {
        String yardName = w.getYardId() == null ? null
                : yardRepository.findById(w.getYardId()).map(y -> y.getName()).orElse(null);
        return WarehouseResponse.from(w, yardName);
    }

    private WarehouseEntity findForTenant(UUID id) {
        return warehouseRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Warehouse not found"));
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
