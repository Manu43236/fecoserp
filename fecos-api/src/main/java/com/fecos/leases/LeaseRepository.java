package com.fecos.leases;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaseRepository extends JpaRepository<LeaseEntity, UUID> {

    long countByTenantIdAndIsDeletedFalse(UUID tenantId);

    // ── Account Rep coverage ───────────────────────────────────────────────────
    List<LeaseEntity> findAllByTenantIdAndAccountRepIdAndIsDeletedFalse(UUID tenantId, UUID accountRepId);

    @Modifying
    @Query("UPDATE LeaseEntity l SET l.accountRepId = NULL WHERE l.tenantId = :tenantId AND l.accountRepId = :repId")
    void clearAccountRep(@Param("tenantId") UUID tenantId, @Param("repId") UUID repId);

    @Modifying
    @Query("UPDATE LeaseEntity l SET l.accountRepId = :repId WHERE l.tenantId = :tenantId AND l.id IN :ids AND l.isDeleted = false")
    void assignAccountRep(@Param("tenantId") UUID tenantId, @Param("repId") UUID repId, @Param("ids") Collection<UUID> ids);

    @Query("""
        SELECT l FROM LeaseEntity l
        WHERE l.tenantId = :tenantId
          AND l.isDeleted = false
          AND (:search IS NULL OR LOWER(l.leaseName) LIKE LOWER(CONCAT('%', :search, '%')))
          AND (:clientId IS NULL OR l.clientId = :clientId)
          AND (:isActive IS NULL OR l.isActive = :isActive)
        ORDER BY l.leaseName ASC
        """)
    Page<LeaseEntity> search(
            @Param("tenantId") UUID tenantId,
            @Param("search") String search,
            @Param("clientId") UUID clientId,
            @Param("isActive") Boolean isActive,
            Pageable pageable);

    List<LeaseEntity> findAllByTenantIdAndClientIdAndIsDeletedFalse(UUID tenantId, UUID clientId);

    Optional<LeaseEntity> findByIdAndTenantIdAndIsDeletedFalse(UUID id, UUID tenantId);

    boolean existsByLeaseNameAndClientIdAndTenantIdAndIsDeletedFalse(String leaseName, UUID clientId, UUID tenantId);

    Optional<LeaseEntity> findByLeaseNameAndTenantIdAndIsDeletedFalse(String leaseName, UUID tenantId);

    @Query("SELECT l.id FROM LeaseEntity l WHERE l.tenantId = :tenantId AND l.clientId IN :clientIds AND l.isDeleted = false")
    List<UUID> findIdsByTenantIdAndClientIdIn(
            @Param("tenantId") UUID tenantId, @Param("clientIds") java.util.Collection<UUID> clientIds);

    @Query("SELECT COALESCE(MAX(l.refSeq), 0) FROM LeaseEntity l WHERE l.tenantId = :tenantId")
    int maxRefSeq(@Param("tenantId") UUID tenantId);
}
