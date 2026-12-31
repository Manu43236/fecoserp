package com.fecos.pricing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ClientProductRateRepository extends JpaRepository<ClientProductRateEntity, UUID> {

    @Query("""
            SELECT r FROM ClientProductRateEntity r
            WHERE r.tenantId = :tenantId AND r.isDeleted = false
              AND (:clientId IS NULL OR r.clientId = :clientId)
              AND (:productId IS NULL OR r.productId = :productId)
            ORDER BY r.updatedAt DESC
            """)
    Page<ClientProductRateEntity> search(
            @Param("tenantId") UUID tenantId,
            @Param("clientId") UUID clientId,
            @Param("productId") UUID productId,
            Pageable pageable);

    Optional<ClientProductRateEntity> findByIdAndTenantIdAndIsDeletedFalse(UUID id, UUID tenantId);

    Optional<ClientProductRateEntity> findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(
            UUID tenantId, UUID clientId, UUID productId);

    java.util.List<ClientProductRateEntity> findAllByTenantIdAndClientIdAndIsDeletedFalse(
            UUID tenantId, UUID clientId);
}
