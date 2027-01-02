-- Start the Endura tenant's 45-day trial on 2027-01-04 (ends 2027-02-18, inclusive:
-- access is allowed through the end date and blocked the day after — see SubscriptionStatus).
-- 45 days = start.plusDays(45): 2027-01-04 → 2027-02-18, so day one shows "45 days left".
-- Idempotent and non-destructive: only the Endura tenant, and only when no subscription has
-- been configured yet (subscription_type IS NULL), so a later Super-Admin change is never
-- clobbered by a redeploy. Touches ONLY the trial columns — no other Endura operational data.

UPDATE tenants
SET subscription_type  = 'TRIAL',
    subscription_start = '2027-01-04',
    subscription_end   = '2027-02-18',
    subscription_disabled = 0
WHERE subdomain = 'endura'
  AND is_deleted = 0
  AND subscription_type IS NULL;
