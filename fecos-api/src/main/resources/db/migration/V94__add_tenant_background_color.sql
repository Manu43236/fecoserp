-- White-label branding: tenant background colour (nullable; read-time defaulted to FECOS).
ALTER TABLE tenants ADD COLUMN background_color VARCHAR(7) NULL;
