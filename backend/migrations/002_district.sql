-- 002: marketplace support. District denormalized from OSM reverse-geocode
-- results (kept in audit payloads); idempotent, safe to re-run.
ALTER TABLE challenges ADD COLUMN IF NOT EXISTS district text;
-- Backfill from the created audit rows written by POST /api/v1/challenges.
UPDATE challenges c
SET district = a.payload ->> 'district'
FROM audit_log a
WHERE a.challenge_id = c.id
  AND a.action = 'created'
  AND c.district IS NULL
  AND a.payload ->> 'district' IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_challenges_district ON challenges (district);
CREATE INDEX IF NOT EXISTS idx_challenges_status ON challenges (status);
