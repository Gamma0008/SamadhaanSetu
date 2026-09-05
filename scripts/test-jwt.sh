#!/bin/bash
# Mock-JWT self-test: login -> inspect -> verify signature -> RBAC matrix.
# Usage: JWT_SECRET=<same value as the server> ./scripts/test-jwt.sh
# (Backend reads process env only; no .env file is loaded.)
set -euo pipefail
API="${API:-http://localhost:8000}"
: "${JWT_SECRET:?Set JWT_SECRET to the server value first}"

pass() { echo "PASS: $1"; }
fail() { echo "FAIL: $1"; exit 1; }

echo "== 1. mock-login mints a token =="
curl -s -X POST "$API/api/v1/auth/mock-login" -H 'Content-Type: application/json' -d '{"user_id":"prof-01","role":"prof"}' -o /tmp/jwt_login.json
TOKEN=$(python3 -c 'import json; print(json.load(open("/tmp/jwt_login.json"))["token"])')
[ -n "$TOKEN" ] && pass "token issued (${#TOKEN} chars)" || fail "no token"

echo "== 2. payload carries sub/role/verified/exp =="
python3 - "$TOKEN" <<'EOF'
import json, sys, base64
payload_b64 = sys.argv[1].split(".")[1] + "=="
claims = json.loads(base64.urlsafe_b64decode(payload_b64))
assert claims["sub"] == "prof-01", claims
assert claims["role"] == "prof", claims
assert claims["verified"] is True, claims
assert "exp" in claims, claims
print("PASS: claims", {k: claims[k] for k in ("sub", "role", "verified")})
EOF

echo "== 3. signature validates against JWT_SECRET =="
./backend/.venv/bin/python - "$TOKEN" <<EOF
import jwt
p = jwt.decode("$TOKEN", "$JWT_SECRET", algorithms=["HS256"])
print("PASS: HS256 signature valid for", p["sub"])
EOF

echo "== 4. authed board works =="
CID=$(psql sicp -tAc "SELECT id FROM challenges LIMIT 1")
CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $TOKEN" "$API/api/v1/collab/$CID/board")
[ "$CODE" = "200" ] && pass "board 200" || fail "board $CODE"

echo "== 5. no token -> 401, bad role -> 422, csr create -> 403 =="
[ "$(curl -s -o /dev/null -w "%{http_code}" "$API/api/v1/collab/$CID/board")" = "401" ] && pass "401 without token" || fail "401 check"
[ "$(curl -s -o /dev/null -w "%{http_code}" -X POST "$API/api/v1/auth/mock-login" -H 'Content-Type: application/json' -d '{"user_id":"x","role":"admin"}')" = "422" ] && pass "422 bad role" || fail "422 check"
curl -s -X POST "$API/api/v1/auth/mock-login" -H 'Content-Type: application/json' -d '{"user_id":"csr-01","role":"csr"}' -o /tmp/jwt_csr.json
CSR=$(python3 -c 'import json; print(json.load(open("/tmp/jwt_csr.json"))["token"])')
[ "$(curl -s -o /dev/null -w "%{http_code}" -X POST -H "Authorization: Bearer $CSR" -H 'Content-Type: application/json' "$API/api/v1/collab/$CID/tasks" -d '{"title":"Try create"}')" = "403" ] && pass "403 csr create" || fail "403 check"

echo "ALL JWT CHECKS PASSED"
