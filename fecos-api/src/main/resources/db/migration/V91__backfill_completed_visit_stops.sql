-- Backfill: legacy COMPLETED service visits whose stops were left PENDING.
-- The write-path cascade (completePendingStopsIfVisitCompleted) only fixes visits
-- completed after it shipped; visits completed before it still show "0/N stops".
-- Mark their still-PENDING stops COMPLETED so no COMPLETED visit ever shows 0/N.
-- SKIPPED stops are intentionally left untouched. Idempotent — safe to re-run.
UPDATE service_visit_stops s
JOIN service_visits v ON v.id = s.service_visit_id
SET s.status = 'COMPLETED'
WHERE v.status = 'COMPLETED'
  AND s.status = 'PENDING'
  AND s.is_deleted = FALSE
  AND v.is_deleted = FALSE;
