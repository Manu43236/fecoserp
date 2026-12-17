package com.fecos.products;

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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final RefNumberService refNumberService;

    public Page<ProductResponse> list(String search, String category, Boolean isActive, int page, int size) {
        return productRepository
                .search(currentTenantId(), search, category, isActive, PageRequest.of(page, size))
                .map(ProductResponse::from);
    }

    public ProductResponse findById(UUID id) {
        return ProductResponse.from(findForTenant(id));
    }

    @Transactional
    public ProductResponse create(ProductRequest req) {
        UUID tenantId = currentTenantId();
        if (productRepository.existsByNameAndTenantIdAndIsDeletedFalse(req.getName(), tenantId))
            throw new IllegalArgumentException("A product with this name already exists");

        ProductEntity p = new ProductEntity();
        p.setTenantId(tenantId);
        p.setCreatedBy(currentUserId());
        int seq = productRepository.maxRefSeq(tenantId) + 1;
        p.setRefSeq(seq);
        p.setRefNumber(refNumberService.next(tenantId, "PRD", seq));
        apply(p, req);
        return ProductResponse.from(productRepository.save(p));
    }

    @Transactional
    public BulkResult bulkCreate(MultipartFile file) throws Exception {
        UUID tenantId = currentTenantId();
        UUID userId   = currentUserId();
        int created   = 0;
        List<BulkResult.RowError> errors = new ArrayList<>();
        int[] seq = { productRepository.maxRefSeq(tenantId) };
        Set<String> seen = new HashSet<>(); // names taken within the file, case-insensitive

        // CSV/XLSX columns: name,productCode,category,unit,pricePerUnit,description,isActive
        List<String[]> rows = BulkFileReader.read(file);
        for (int i = 1; i < rows.size(); i++) { // skip header
            int rowNum = i + 1;
            String[] row = rows.get(i);
            try {
                if (row.length < 1 || row[0] == null || row[0].isBlank()) continue;
                String name        = row[0].trim();
                String productCode = row.length > 1 ? notBlank(row[1]) : null;
                String category    = row.length > 2 ? notBlank(row[2]) : null;
                String unit        = row.length > 3 ? notBlank(row[3]) : null;
                BigDecimal price   = row.length > 4 ? parsePrice(row[4]) : null;
                String description = row.length > 5 ? notBlank(row[5]) : null;
                boolean active     = row.length <= 6 || parseActive(row[6]);

                if (category == null) throw new IllegalArgumentException("Category is required");
                if (unit == null)     throw new IllegalArgumentException("Unit is required");

                if (!seen.add(name.toLowerCase(Locale.ROOT))
                        || productRepository.existsByNameAndTenantIdAndIsDeletedFalse(name, tenantId))
                    throw new IllegalArgumentException("A product named \"" + name + "\" already exists");

                seq[0]++;
                ProductEntity p = new ProductEntity();
                p.setTenantId(tenantId);
                p.setCreatedBy(userId);
                p.setName(name);
                p.setProductCode(productCode);
                p.setCategory(category);
                p.setUnit(unit);
                p.setPricePerUnit(price);
                p.setDescription(description);
                p.setActive(active);
                p.setRefSeq(seq[0]);
                p.setRefNumber(refNumberService.next(tenantId, "PRD", seq[0]));
                productRepository.save(p);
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

    private static BigDecimal parsePrice(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return new BigDecimal(s.trim().replace(",", "").replace("$", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Price \"" + s.trim() + "\" is not a valid number");
        }
    }

    private static boolean parseActive(String s) {
        if (s == null || s.isBlank()) return true;
        String v = s.trim().toLowerCase(Locale.ROOT);
        return !(v.equals("false") || v.equals("no") || v.equals("0") || v.equals("inactive"));
    }

    @Transactional
    public ProductResponse update(UUID id, ProductRequest req) {
        ProductEntity p = findForTenant(id);
        apply(p, req);
        return ProductResponse.from(productRepository.save(p));
    }

    @Transactional
    public void delete(UUID id) {
        ProductEntity p = findForTenant(id);
        p.setDeleted(true);
        productRepository.save(p);
    }

    private void apply(ProductEntity p, ProductRequest req) {
        p.setName(req.getName());
        p.setProductCode(req.getProductCode());
        p.setCategory(req.getCategory());
        p.setUnit(req.getUnit());
        p.setDescription(req.getDescription());
        p.setPricePerUnit(req.getPricePerUnit());
        p.setActive(req.isActive());
    }

    private ProductEntity findForTenant(UUID id) {
        return productRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));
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
