-- Client-by-chemical price-per-gallon rates (tenant-scoped, only combinations that exist).
CREATE TABLE IF NOT EXISTS client_product_rates (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    client_id        UUID NOT NULL,
    product_id       UUID NOT NULL,
    rate_per_gallon  NUMERIC(12,3) NOT NULL,
    created_at       TIMESTAMP NOT NULL DEFAULT now(),
    updated_at       TIMESTAMP NOT NULL DEFAULT now(),
    is_deleted       BOOLEAN NOT NULL DEFAULT false,
    created_by       UUID
);

-- Duplicate checks live INSIDE a tenant only: the same client/product names in another
-- tenant keep their own independent rate.
CREATE UNIQUE INDEX IF NOT EXISTS ux_client_product_rate_active
    ON client_product_rates (tenant_id, client_id, product_id)
    WHERE is_deleted = false;

CREATE INDEX IF NOT EXISTS ix_client_product_rate_client
    ON client_product_rates (tenant_id, client_id) WHERE is_deleted = false;

-- Billing fields on the route-stop chemical line. Rate is copied onto the line at route
-- creation, so it is a snapshot: later master-rate changes never alter existing lines.
ALTER TABLE route_stop_items
    ADD COLUMN IF NOT EXISTS rate_per_gallon    NUMERIC(12,3),
    ADD COLUMN IF NOT EXISTS line_total         NUMERIC(16,3),
    ADD COLUMN IF NOT EXISTS rate_source        VARCHAR(20),
    ADD COLUMN IF NOT EXISTS rate_overridden_by UUID,
    ADD COLUMN IF NOT EXISTS special_treat      BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS billing_locked_at  TIMESTAMP;
