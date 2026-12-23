package com.fecos.lab;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LabResultRepository extends JpaRepository<LabResultEntity, UUID> {

    Optional<LabResultEntity> findBySampleIdAndIsDeletedFalse(UUID sampleId);

    java.util.List<LabResultEntity> findAllBySampleIdInAndIsDeletedFalse(java.util.Collection<UUID> sampleIds);

    Page<LabResultEntity> findAllByTenantIdAndHasCriticalValuesTrueAndIsDeletedFalseOrderByCreatedAtDesc(
            UUID tenantId, Pageable pageable);

    Page<LabResultEntity> findAllByTenantIdAndApprovalStatusAndIsDeletedFalseOrderByCreatedAtDesc(
            UUID tenantId, ApprovalStatus approvalStatus, Pageable pageable);

    // Reviewed = approved or rejected (anything no longer PENDING_REVIEW) — Approvals History tab.
    Page<LabResultEntity> findAllByTenantIdAndApprovalStatusNotAndIsDeletedFalseOrderByApprovedAtDesc(
            UUID tenantId, ApprovalStatus approvalStatus, Pageable pageable);

    long countByTenantIdAndApprovalStatusAndIsDeletedFalse(UUID tenantId, ApprovalStatus approvalStatus);

    long countByTenantIdAndHasCriticalValuesTrueAndIsDeletedFalse(UUID tenantId);

    // "Done Today" = results whose testing was completed on/after the tenant-local day start,
    // regardless of when the sample was received. Fixes the receivedAt-based miss.
    long countByTenantIdAndCompletedAtGreaterThanEqualAndIsDeletedFalse(
            UUID tenantId, java.time.LocalDateTime from);

    // Latest APPROVED result for a well (join through its samples) — drives the
    // recommendation shown on the treatment plan. Caller pages to the first row.
    @Query("""
            SELECT r FROM LabResultEntity r, LabSampleEntity s
            WHERE r.sampleId = s.id
              AND s.wellId = :wellId
              AND r.tenantId = :tenantId
              AND r.approvalStatus = :status
              AND r.isDeleted = false
              AND s.isDeleted = false
            ORDER BY r.approvedAt DESC
            """)
    List<LabResultEntity> findApprovedByWell(@Param("tenantId") UUID tenantId,
                                             @Param("wellId") UUID wellId,
                                             @Param("status") ApprovalStatus status,
                                             Pageable pageable);
}
