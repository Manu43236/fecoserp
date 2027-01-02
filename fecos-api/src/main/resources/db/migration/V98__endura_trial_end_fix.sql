-- Correct the Endura trial end date to 2027-02-17 (inclusive): the trial runs
-- 2027-01-04 → 2027-02-17, which is exactly 45 calendar days. V97 had set 2027-02-18
-- (start.plusDays(45) = 46 inclusive days); this trims it by one day per the agreed spec.
-- Because V97 already ran in production, its UPDATE will not re-execute, so this forward
-- migration performs the correction. Non-destructive: only the subscription_end column of
-- the Endura row, and only while it still holds the old 2027-02-18 value.

UPDATE tenants
SET subscription_end = '2027-02-17'
WHERE subdomain = 'endura'
  AND is_deleted = 0
  AND subscription_type = 'TRIAL'
  AND subscription_end = '2027-02-18';
