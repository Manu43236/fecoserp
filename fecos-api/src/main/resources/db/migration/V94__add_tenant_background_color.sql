-- White-label branding: tenant background colour (nullable; read-time defaulted to FECOS).
-- Idempotent: a plain ADD COLUMN aborts (and halts Spring/Flyway startup) if the column
-- already exists, so guard on information_schema the same way V86 does.

DROP PROCEDURE IF EXISTS fecos_v94_background_color;
DELIMITER $$
CREATE PROCEDURE fecos_v94_background_color()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = DATABASE() AND table_name = 'tenants'
                     AND column_name = 'background_color') THEN
        ALTER TABLE tenants ADD COLUMN background_color VARCHAR(7) NULL;
    END IF;
END$$
DELIMITER ;

CALL fecos_v94_background_color();
DROP PROCEDURE IF EXISTS fecos_v94_background_color;
