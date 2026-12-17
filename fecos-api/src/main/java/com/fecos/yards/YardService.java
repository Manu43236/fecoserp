package com.fecos.yards;

import com.fecos.common.BulkFileReader;
import com.fecos.common.BulkResult;
import com.fecos.common.RefNumberService;
import com.fecos.users.UserRepository;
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
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class YardService {

    private final YardRepository yardRepository;
    private final UserRepository userRepository;
    private final RefNumberService refNumberService;

    public Page<YardResponse> list(String search, int page, int size) {
        return yardRepository
                .search(currentTenantId(), search, PageRequest.of(page, size))
                .map(YardResponse::from);
    }

    public List<YardResponse> listActive() {
        return yardRepository
                .findByTenantIdAndIsDeletedFalseAndIsActiveTrue(currentTenantId())
                .stream().map(YardResponse::from).toList();
    }

    public YardResponse findById(UUID id) {
        return YardResponse.from(findForTenant(id));
    }

    @Transactional
    public YardResponse create(YardRequest req) {
        UUID tenantId = currentTenantId();
        if (yardRepository.existsByNameAndTenantIdAndIsDeletedFalse(req.getName(), tenantId))
            throw new IllegalArgumentException("A yard with this name already exists");

        YardEntity y = new YardEntity();
        y.setTenantId(tenantId);
        y.setCreatedBy(currentUserId());
        int seq = yardRepository.maxRefSeq(tenantId) + 1;
        y.setRefSeq(seq);
        y.setRefNumber(refNumberService.next(tenantId, "Y", seq));
        apply(y, req);
        return YardResponse.from(yardRepository.save(y));
    }

    @Transactional
    public YardResponse update(UUID id, YardRequest req) {
        YardEntity y = findForTenant(id);
        apply(y, req);
        return YardResponse.from(yardRepository.save(y));
    }

    @Transactional
    public void delete(UUID id) {
        YardEntity y = findForTenant(id);
        y.setDeleted(true);
        yardRepository.save(y);
    }

    @Transactional
    public BulkResult bulkCreate(MultipartFile file) throws Exception {
        UUID tenantId = currentTenantId();
        UUID userId   = currentUserId();
        int created   = 0;
        List<BulkResult.RowError> errors = new ArrayList<>();
        int[] seq = { yardRepository.maxRefSeq(tenantId) };
        // names already taken (existing + within this file) — case-insensitive
        Set<String> seen = new HashSet<>();

        // CSV/XLSX columns: name,location,isActive
        List<String[]> rows = BulkFileReader.read(file);
        for (int i = 1; i < rows.size(); i++) { // skip header
            int rowNum = i + 1;
            String[] row = rows.get(i);
            try {
                if (row.length < 1 || row[0] == null || row[0].isBlank()) continue;
                String name     = row[0].trim();
                String location = row.length > 1 ? notBlank(row[1]) : null;
                boolean active  = row.length <= 2 || parseActive(row[2]);

                if (!seen.add(name.toLowerCase())
                        || yardRepository.existsByNameAndTenantIdAndIsDeletedFalse(name, tenantId))
                    throw new IllegalArgumentException("A yard named \"" + name + "\" already exists");

                seq[0]++;
                YardEntity y = new YardEntity();
                y.setTenantId(tenantId);
                y.setCreatedBy(userId);
                y.setName(name);
                y.setLocation(location);
                y.setActive(active);
                y.setRefSeq(seq[0]);
                y.setRefNumber(refNumberService.next(tenantId, "Y", seq[0]));
                yardRepository.save(y);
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
        String v = s.trim().toLowerCase();
        return !(v.equals("false") || v.equals("no") || v.equals("0") || v.equals("inactive"));
    }

    private void apply(YardEntity y, YardRequest req) {
        y.setName(req.getName());
        y.setLocation(req.getLocation());
        y.setActive(req.isActive());
    }

    private YardEntity findForTenant(UUID id) {
        return yardRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Yard not found"));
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
