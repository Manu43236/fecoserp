-- Display/reporting timezone per tenant. Date-boundary math ("today" counts on the
-- dashboard) must use the tenant's local zone, not the server's. US pilot = Central.
ALTER TABLE tenants ADD COLUMN timezone VARCHAR(64) NULL;
UPDATE tenants SET timezone = 'America/Chicago' WHERE timezone IS NULL;
