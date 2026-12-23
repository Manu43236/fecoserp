package com.fecos.programs;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RateChangeHistoryRepository extends JpaRepository<RateChangeHistoryEntity, UUID> {

    List<RateChangeHistoryEntity> findAllByProgramIdOrderByChangedAtDesc(UUID programId);

    List<RateChangeHistoryEntity> findAllByTenantIdOrderByChangedAtDesc(UUID tenantId);
}
