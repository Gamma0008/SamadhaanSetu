-- 003: citizen confirms for milestone release. One row per citizen per
-- milestone (PK enforces uniqueness); 2 distinct nearby confirms release
-- a milestone. Idempotent, safe to re-run.
CREATE TABLE IF NOT EXISTS confirms (
  escrow_id uuid REFERENCES escrow(id),
  milestone_n int NOT NULL,
  confirmer_id text NOT NULL,
  lat float NOT NULL,
  lon float NOT NULL,
  created_at timestamptz DEFAULT now(),
  PRIMARY KEY (escrow_id, milestone_n, confirmer_id)
);
