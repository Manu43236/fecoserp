-- Super-Admin-controlled trial / subscription per tenant.
--   subscription_type     NULL = legacy/unconfigured tenant (unrestricted, never blocks login);
--                         'TRIAL' or 'SUBSCRIPTION' once a Super Admin sets one.
--   subscription_start/end the active window; login is blocked once today > end (tenant tz).
--   subscription_disabled explicit Super-Admin "Disable" switch, independent of the dates.
-- Status (Trial/Active/Expired/Disabled) and remaining days are DERIVED at read time from
-- these columns + the tenant timezone — never stored — so extend/reactivate reopens instantly.
-- Pricing stays out of scope here: per-tenant rates already live in their own tables (V95);
-- this block only governs access, leaving clean room for tenant-wise pricing later.
-- Idempotent: guard every ADD COLUMN on information_schema (a bare ADD halts Flyway startup
-- if the column already exists), matching V86/V94.

DROP PROCEDURE IF EXISTS fecos_v96_subscription;
DELIMITER $$
CREATE PROCEDURE fecos_v96_subscription()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = DATABASE() AND table_name = 'tenants'
                     AND column_name = 'subscription_type') THEN
        ALTER TABLE tenants ADD COLUMN subscription_type VARCHAR(20) NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = DATABASE() AND table_name = 'tenants'
                     AND column_name = 'subscription_start') THEN
        ALTER TABLE tenants ADD COLUMN subscription_start DATE NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = DATABASE() AND table_name = 'tenants'
                     AND column_name = 'subscription_end') THEN
        ALTER TABLE tenants ADD COLUMN subscription_end DATE NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = DATABASE() AND table_name = 'tenants'
                     AND column_name = 'subscription_disabled') THEN
        ALTER TABLE tenants ADD COLUMN subscription_disabled TINYINT(1) NOT NULL DEFAULT 0;
    END IF;
END$$
DELIMITER ;

CALL fecos_v96_subscription();
DROP PROCEDURE IF EXISTS fecos_v96_subscription;
