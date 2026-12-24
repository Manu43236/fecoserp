-- Fix misspelled, user-entered product categories seen in the Masters UI.
-- These rows are tenant-entered (not seed data), so the fixes are keyed on the
-- misspelled fragment and use REPLACE to preserve the rest of the name.
-- Idempotent: once corrected the LIKE no longer matches, so re-runs are no-ops;
-- a no-match is also a harmless no-op (never fails the migration).
UPDATE product_categories SET name = REPLACE(name, 'Corrion', 'Corrosion')
  WHERE name LIKE '%Corrion%' AND is_deleted = FALSE;

UPDATE product_categories SET name = REPLACE(name, 'Chealator', 'Chelator')
  WHERE name LIKE '%Chealator%' AND is_deleted = FALSE;

UPDATE product_categories SET name = REPLACE(name, 'Convertor', 'Converter')
  WHERE name LIKE '%Convertor%' AND is_deleted = FALSE;

-- "Scal Inhibitor" → "Scale Inhibitor". Word-boundary guard (space/end after "Scal")
-- so it never touches an already-correct "Scale…".
UPDATE product_categories SET name = REPLACE(name, 'Scal ', 'Scale ')
  WHERE name LIKE '%Scal %' AND name NOT LIKE '%Scale %' AND is_deleted = FALSE;
