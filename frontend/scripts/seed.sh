#!/bin/bash
# Seed 10 Jharkhand problems + 2 verifies each -> marketplace populated.
# Usage: ./scripts/seed.sh  (backend must run on localhost:8000)
set -euo pipefail

API="${API:-http://localhost:8000}"

post() { # key title category lat lon
  curl -s -X POST "$API/api/v1/challenges" \
    -H "Content-Type: application/json" -H "Idempotency-Key: $1" \
    -d '{"client_request_id":"'"$1"'","title":"'"$2"'","description":"Seeded demo problem","category":"'"$3"'","lat":'"$4"',"lon":'"$5"'}' | head -c 120
  echo
}

verify() { # challenge_id verifier_id verifier_type
  curl -s -X POST "$API/api/v1/verifications" \
    -H "Content-Type: application/json" \
    -d '{"challenge_id":"'"$1"'","verifier_id":"'"$2"'","verifier_type":"'"$3"'"}'
  echo
}

echo "== creating 10 challenges =="
post seed-gumla-01 "Mahua flowers rot need cold storage unit" livelihood 23.04 84.54
post seed-gumla-02 "Broken handpump in tribal hamlet" governance 23.05 84.55
post seed-dumka-01 "Paddy field drains need water harvesting" livelihood 24.26 87.24
post seed-ranchi-01 "Handpump dry fifteen days fifty families" governance 23.41 85.43
post seed-khunti-01 "Lac farmers need processing shed" livelihood 23.07 85.27
post seed-dhanbad-01 "Mine water logging in colliery colony" governance 23.79 86.43
post seed-hazaribagh-01 "Forest produce mandi needs storage" livelihood 23.99 85.36
post seed-bokaro-01 "School roof leaks every monsoon" governance 23.67 86.15
post seed-palamu-01 "Check dam silted needs desilting work" livelihood 24.03 84.07
post seed-simdega-01 "Poultry shed for womens self help group" livelihood 22.61 84.50

echo "== waiting for triage =="
sleep 6

echo "== verifying each twice =="
for k in seed-gumla-01 seed-gumla-02 seed-dumka-01 seed-ranchi-01 seed-khunti-01 \
         seed-dhanbad-01 seed-hazaribagh-01 seed-bokaro-01 seed-palamu-01 seed-simdega-01; do
  CID=$(psql sicp -t -c "SELECT id FROM challenges WHERE client_request_id='$k'" | xargs)
  verify "$CID" "prof-seed-01" "prof" | head -c 80; echo
  verify "$CID" "student-seed-02" "student" | head -c 80; echo
done

echo "== marketplace =="
curl -s "$API/api/v1/marketplace?status=verified" | head -c 300
echo
