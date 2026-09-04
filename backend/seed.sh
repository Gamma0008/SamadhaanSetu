# Save as frontend/scripts/seed.sh - bash seed.sh
API=http://localhost:8000

# 1. Gumla - Mahua livelihood
ID1=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-01" -d '{"client_request_id":"demo-01","title":"Mahua flowers rot in 15 days need cold storage unit","description":"Gumla tribal village 40km from market, sold Rs15 vs Rs60, 200 families","category":"livelihood","lat":23.04,"lon":84.54}' | jq -r .challenge_id)
# 2. Dumka - Water livelihood
ID2=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-02" -d '{"client_request_id":"demo-02","title":"Paddy field drains in 3 days need water harvesting structure","description":"Laterite soil Dumka borewell fails in summer, 15 acre","category":"livelihood","lat":24.26,"lon":87.24}' | jq -r .challenge_id)
# 3. Khunti - Tasar livelihood
ID3=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-03" -d '{"client_request_id":"demo-03","title":"Tasar silk cocoon loss due to no low cost processing unit","description":"Khunti 20 villages rear tasar but middleman takes 60%","category":"livelihood","lat":23.07,"lon":85.27}' | jq -r .challenge_id)
# 4. Ranchi - Handpump governance
ID4=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-04" -d '{"client_request_id":"demo-04","title":"Broken handpump needs urgent repair work near school","description":"Handpump dry 15 days 50 families, school 100 kids affected","category":"governance","lat":23.41,"lon":85.43}' | jq -r .challenge_id)
# 5. Latehar - Lac livelihood
ID5=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-05" -d '{"client_request_id":"demo-05","title":"Lac cultivation dying need scientific training and market link","description":"Latehar lac hosts cut, yield down 70%","category":"livelihood","lat":23.74,"lon":84.50}' | jq -r .challenge_id)
# 6. Bokaro - Pond governance
ID6=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-06" -d '{"client_request_id":"demo-06","title":"Village pond silted need de-silting and deepening work","description":"Bokaro pond 2 acre silted, no water for cattle summer","category":"governance","lat":23.66,"lon":85.95}' | jq -r .challenge_id)
# 7. Jamshedpur - Waste livelihood
ID7=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-07" -d '{"client_request_id":"demo-07","title":"Waste segregation at weekly haat need compost unit","description":"Jamshedpur haat generates 500kg waste weekly, no compost","category":"livelihood","lat":22.79,"lon":86.14}' | jq -r .challenge_id)
# 8. Hazaribag - Millet livelihood
ID8=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-08" -d '{"client_request_id":"demo-08","title":"Millet processing unit needed for women self help group","description":"Hazaribag SHG grows millet but no dehusker, manual loss","category":"livelihood","lat":23.99,"lon":85.36}' | jq -r .challenge_id)
# 9. Palamu - Solar livelihood
ID9=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-09" -d '{"client_request_id":"demo-09","title":"Solar microgrid needed for off grid hamlet electrification","description":"Palamu hamlet 30 houses no grid, kerosene only","category":"livelihood","lat":24.03,"lon":84.06}' | jq -r .challenge_id)
# 10. Dhanbad - Health governance
ID10=$(curl -s -X POST $API/api/v1/challenges -H "Content-Type: application/json" -H "Idempotency-Key: demo-10" -d '{"client_request_id":"demo-10","title":"Coal dust health screening camp needed for workers","description":"Dhanbad coal belt workers silicosis, no camp in 2 years","category":"governance","lat":23.79,"lon":86.43}' | jq -r .challenge_id)

# Auto-verify 1-3,5,7-9 as livelihood -> marketplace (2 verifies each)
for ID in $ID1 $ID2 $ID3 $ID5 $ID7 $ID8 $ID9; do
  curl -s -X POST $API/api/v1/verifications -H "Content-Type: application/json" -d '{"challenge_id":"'$ID'","verifier_id":"prof-01","verifier_type":"prof"}' > /dev/null
  curl -s -X POST $API/api/v1/verifications -H "Content-Type: application/json" -d '{"challenge_id":"'$ID'","verifier_id":"student-02","verifier_type":"student"}' > /dev/null
done

echo "Seeded 10 -> 7 verified in marketplace"
curl -s "$API/api/v1/marketplace?status=verified" | jq 'length'