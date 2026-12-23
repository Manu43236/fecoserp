package com.fecos.programs;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable audit row for a single injection-rate change on a treatment plan line.
 * Written only when the rate actually changes (old != new), so replays/same-rate
 * submits create nothing. Denormalised names are intentional — this is an audit log.
 */
@Getter
@Setter
@Entity
@Table(name = "rate_change_history")
public class RateChangeHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "program_id", nullable = false)
    private UUID programId;

    @Column(name = "plan_line_id", nullable = false)
    private UUID planLineId;

    @Column(name = "well_id")
    private UUID wellId;

    @Column(name = "service_visit_id")
    private UUID serviceVisitId;

    @Column(name = "service_visit_stop_id")
    private UUID serviceVisitStopId;

    @Column(name = "service_report_id")
    private UUID serviceReportId;

    @Column(name = "product_name")
    private String productName;

    @Column(name = "old_rate", precision = 12, scale = 4)
    private BigDecimal oldRate;

    @Column(name = "new_rate", precision = 12, scale = 4, nullable = false)
    private BigDecimal newRate;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "changed_by_id")
    private UUID changedById;

    @Column(name = "changed_by_name")
    private String changedByName;

    @Column(name = "visit_ref", length = 40)
    private String visitRef;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private Instant createdAt;
}
