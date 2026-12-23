-- Structured lab recommendation (P1-5). Lab tech records a decision the Account Rep/
-- treatment plan can act on: severity, treatment type, recommended product + rate, notes.
-- Stored on the result so it travels through the existing approval flow.
ALTER TABLE lab_results ADD COLUMN rec_severity       VARCHAR(20)  NULL;  -- LOW|MEDIUM|HIGH|CRITICAL
ALTER TABLE lab_results ADD COLUMN rec_treatment_type VARCHAR(20)  NULL;  -- CONTINUOUS|BATCH
ALTER TABLE lab_results ADD COLUMN rec_product_id     CHAR(36)     NULL;
ALTER TABLE lab_results ADD COLUMN rec_product_name   VARCHAR(255) NULL;
ALTER TABLE lab_results ADD COLUMN rec_rate           DECIMAL(12,4) NULL;
ALTER TABLE lab_results ADD COLUMN rec_notes          TEXT         NULL;
