-- Audit log of every injection-rate change made on a treatment plan line.
-- One immutable row per real change (old != new). Powers plan /history and Reports export.
CREATE TABLE IF NOT EXISTS rate_change_history (
    id                     CHAR(36)      NOT NULL PRIMARY KEY,
    tenant_id              CHAR(36)      NOT NULL,
    program_id             CHAR(36)      NOT NULL,   -- treatment plan id
    plan_line_id           CHAR(36)      NOT NULL,
    well_id                CHAR(36)      NULL,
    service_visit_id       CHAR(36)      NULL,
    service_visit_stop_id  CHAR(36)      NULL,
    service_report_id      CHAR(36)      NULL,
    product_name           VARCHAR(255)  NULL,
    old_rate               DECIMAL(12,4) NULL,
    new_rate               DECIMAL(12,4) NOT NULL,
    reason                 TEXT          NULL,
    changed_by_id          CHAR(36)      NULL,
    changed_by_name        VARCHAR(255)  NULL,
    visit_ref              VARCHAR(40)   NULL,
    changed_at             TIMESTAMP(6)  NOT NULL,
    created_at             TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE INDEX idx_rate_change_program ON rate_change_history (program_id, changed_at);
CREATE INDEX idx_rate_change_tenant  ON rate_change_history (tenant_id);
