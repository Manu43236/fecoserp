-- Leftover-chemical accountability on tank removal.
-- Disposition rides on the existing REMOVED tank_events row (no new table).
ALTER TABLE tank_events ADD COLUMN IF NOT EXISTS disposition_type      VARCHAR(30);
ALTER TABLE tank_events ADD COLUMN IF NOT EXISTS disposition_qty       NUMERIC(10, 2);
ALTER TABLE tank_events ADD COLUMN IF NOT EXISTS disposition_target_id UUID;
ALTER TABLE tank_events ADD COLUMN IF NOT EXISTS disposition_reason    TEXT;
ALTER TABLE tank_events ADD COLUMN IF NOT EXISTS disposition_ack       BOOLEAN;
