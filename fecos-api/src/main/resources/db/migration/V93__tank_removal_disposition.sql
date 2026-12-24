-- Leftover-chemical accountability on tank removal.
-- Disposition rides on the existing REMOVED tank_events row (no new table).
-- MySQL 8.0: no ADD COLUMN IF NOT EXISTS, no UUID type — UUIDs are CHAR(36) here.
ALTER TABLE tank_events
    ADD COLUMN disposition_type      VARCHAR(30)   NULL,
    ADD COLUMN disposition_qty       DECIMAL(10,2) NULL,
    ADD COLUMN disposition_target_id CHAR(36)      NULL,
    ADD COLUMN disposition_reason    TEXT          NULL,
    ADD COLUMN disposition_ack       BOOLEAN       NULL;
