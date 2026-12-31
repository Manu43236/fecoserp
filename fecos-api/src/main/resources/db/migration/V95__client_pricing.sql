-- Client-by-chemical price-per-gallon rates (tenant-scoped; only combinations that exist).
-- MySQL dialect: CHAR(36) ids, DECIMAL money, DATETIME(6), TINYINT(1) booleans.
CREATE TABLE IF NOT EXISTS client_product_rates (
    id              CHAR(36)      NOT NULL PRIMARY KEY,
    tenant_id       CHAR(36)      NOT NULL,
    client_id       CHAR(36)      NOT NULL,
    product_id      CHAR(36)      NOT NULL,
    rate_per_gallon DECIMAL(12,3) NOT NULL,
    is_deleted      TINYINT(1)    NOT NULL DEFAULT 0,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by      CHAR(36)
);

-- Idempotent index + column adds: a plain CREATE INDEX / ADD COLUMN aborts (and halts
-- Flyway/Spring startup) if it already exists, so guard on information_schema like V94.
DROP PROCEDURE IF EXISTS fecos_v95_client_pricing;
DELIMITER $$
CREATE PROCEDURE fecos_v95_client_pricing()
BEGIN
    -- MySQL has no partial/filtered unique index, so uniqueness among non-deleted rows is
    -- enforced in the service layer (create() and import both check the active row first).
    -- ponytail: plain lookup index + app-level dedup; the only gap is a concurrent double
    -- create (rare, a few office users) — add a dedupe sweep only if duplicates appear.
    IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
                   WHERE table_schema = DATABASE() AND table_name = 'client_product_rates'
                     AND index_name = 'ix_client_product_rate_lookup') THEN
        CREATE INDEX ix_client_product_rate_lookup
            ON client_product_rates (tenant_id, client_id, product_id);
    END IF;

    -- Billing snapshot on the route-stop chemical line. Rate is copied here at creation, so
    -- later master-rate changes never alter existing (past-billed) lines.
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'rate_per_gallon') THEN
        ALTER TABLE route_stop_items ADD COLUMN rate_per_gallon DECIMAL(12,3) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'line_total') THEN
        ALTER TABLE route_stop_items ADD COLUMN line_total DECIMAL(16,3) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'rate_source') THEN
        ALTER TABLE route_stop_items ADD COLUMN rate_source VARCHAR(20) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'rate_overridden_by') THEN
        ALTER TABLE route_stop_items ADD COLUMN rate_overridden_by CHAR(36) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'special_treat') THEN
        ALTER TABLE route_stop_items ADD COLUMN special_treat TINYINT(1) NOT NULL DEFAULT 0;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'route_stop_items' AND column_name = 'billing_locked_at') THEN
        ALTER TABLE route_stop_items ADD COLUMN billing_locked_at DATETIME(6) NULL;
    END IF;
END$$
DELIMITER ;

CALL fecos_v95_client_pricing();
DROP PROCEDURE IF EXISTS fecos_v95_client_pricing;
