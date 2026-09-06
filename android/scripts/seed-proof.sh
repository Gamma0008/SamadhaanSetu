#!/bin/bash
# Seed 2 funded proof-fence probes (Gumla) + escrows with 3 milestones.
# Titles carry a timestamp so the instrumented test finds its own pair.
set -e
STAMP=$(date +%s)
NEAR_TITLE="Proof fence probe NEAR $STAMP"
FAR_TITLE="Proof fence probe FAR $STAMP"
psql postgresql://localhost:5432/sicp -v ON_ERROR_STOP=1 <<EOF
WITH c AS (
  INSERT INTO challenges
    (client_request_id, title, category, geom, district, status, verifications, upvotes)
  VALUES
    ('proof-near-$STAMP', '$NEAR_TITLE', 'livelihood',
     ST_MakePoint(84.54, 23.04)::geography, 'Gumla', 'funded', 2, 0),
    ('proof-far-$STAMP', '$FAR_TITLE', 'livelihood',
     ST_MakePoint(84.54, 23.04)::geography, 'Gumla', 'funded', 2, 0)
  RETURNING id, title
),
e AS (
  INSERT INTO escrow (challenge_id, funder_id, amount, milestones)
  SELECT c.id, 'ngo-tata-trust-01', 300000,
    '[{"n":1,"pct":30,"title":"Start"},{"n":2,"pct":40,"title":"Proof"},{"n":3,"pct":30,"title":"Confirm"}]'::jsonb
  FROM c
  RETURNING id, challenge_id
)
SELECT c.title, c.id AS challenge_id, e.id AS escrow_id
FROM c JOIN e ON e.challenge_id = c.id;
EOF
echo "TITLES: $NEAR_TITLE | $FAR_TITLE"
