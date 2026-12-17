package com.fecos.masters;

import com.fecos.common.BulkFileReader;
import com.fecos.common.BulkResult;
import com.fecos.users.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductCategoryService {

    private final ProductCategoryRepository repository;
    private final UserRepository userRepository;

    public List<ProductCategoryResponse> list() {
        return repository.findForTenant(currentTenantId()).stream().map(ProductCategoryResponse::from).toList();
    }

    @Transactional
    public ProductCategoryResponse create(PumpTypeRequest req) {
        return createByName(req.getName().trim());
    }

    @Transactional
    public BulkResult bulkCreate(MultipartFile file) throws Exception {
        int created = 0;
        List<BulkResult.RowError> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // CSV/XLSX single column: name
        List<String[]> rows = BulkFileReader.read(file);
        for (int i = 1; i < rows.size(); i++) { // skip header
            int rowNum = i + 1;
            String[] row = rows.get(i);
            try {
                if (row.length < 1 || row[0] == null || row[0].isBlank()) continue;
                String name = row[0].trim();
                if (!seen.add(name.toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("'" + name + "' is duplicated in the file");
                createByName(name);
                created++;
            } catch (Exception e) {
                errors.add(new BulkResult.RowError(rowNum, e.getMessage()));
            }
        }
        return new BulkResult(created, errors);
    }

    @Transactional
    public ProductCategoryResponse createByName(String name) {
        UUID tenantId = currentTenantId();

        if (!repository.findGlobalByName(name).isEmpty())
            throw new IllegalArgumentException("'" + name + "' is already in the standard list");

        if (!repository.findByNameAndTenant(name, tenantId).isEmpty())
            throw new IllegalArgumentException("'" + name + "' already exists in your custom list");

        List<ProductCategoryEntity> customs = repository.findAllCustomByName(name);
        if (!customs.isEmpty()) {
            ProductCategoryEntity toPromote = customs.get(0);
            toPromote.setTenantId(null);
            toPromote.setSystem(true);
            repository.save(toPromote);
            for (int i = 1; i < customs.size(); i++) {
                customs.get(i).setDeleted(true);
                repository.save(customs.get(i));
            }
            return ProductCategoryResponse.from(toPromote);
        }

        ProductCategoryEntity e = new ProductCategoryEntity();
        e.setTenantId(tenantId);
        e.setName(name);
        e.setSortOrder(999);
        return ProductCategoryResponse.from(repository.save(e));
    }

    @Transactional
    public ProductCategoryResponse toggleActive(UUID id) {
        ProductCategoryEntity e = repository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new IllegalArgumentException("Standard categories cannot be modified"));
        e.setActive(!e.isActive());
        return ProductCategoryResponse.from(repository.save(e));
    }

    @Transactional
    public void delete(UUID id) {
        ProductCategoryEntity e = repository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new IllegalArgumentException("Standard categories cannot be deleted"));
        e.setDeleted(true);
        repository.save(e);
    }

    private UUID currentTenantId() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new EntityNotFoundException("Current user not found"))
                .getTenantId();
    }
}
