# SamadhaanSetu - Societal Innovation Collaboration Portal

## 1. Overview

Citizen -> University -> NGO/CSR marketplace. No officer gatekeeper.
Decentralized without blockchain: Postgres `audit_log` append-only + quorum 2/3 + escrow milestones + citizen geo confirm. Offline 2G-friendly cards, R2 `$0` egress, OSM tiles.

## 2. Architecture

```mermaid
flowchart TD
  A["POST challenges 202"] -->|"triage after 2s"| B["awaiting_verify"]
  B -->|"OSM district cached"| C["reverse geocode"]
  C -->|"R2 presign 3600s"| D["photo upload"]
  B -->|"quorum 2 of 3"| E["verified"]
  E -->|"feed max 20"| F["marketplace"]
  F -->|"claim 72h"| G["claimed"]
  G -->|"lock funds"| H["escrow funded"]
  H -->|"proof within 500m"| I["milestone proof"]
  I -->|"confirm 2 of 3"| J["released"]
  J -->|"all milestones done"| K["completed"]
  E -->|"publish event"| L["Redis WS feed"]
  G -->|"publish event"| L
  H -->|"publish event"| L
  I -->|"publish event"| L
  J -->|"publish event"| L
  A -->|"append only"| M["audit_log"]
  E -->|"append only"| M
  G -->|"append only"| M
  H -->|"append only"| M
  I -->|"append only"| M
  J -->|"append only"| M
  L -->|"optional shovel"| N["RabbitMQ disabled by default"]
```

Notes: no Docker, everything on `localhost`. Postgres + PostGIS is the source of truth, Redis carries live events, R2 holds photos, RabbitMQ shovel is a disabled-by-default forwarder. Geo checks (`ST_DWithin` 500 m) run inside Postgres; coordinates never leave the DB for distance math.

## 3. Tech Stack - Pinned

| Component | Version | Install |
|---|---|---|
| Python | 3.11.7 | `python --version` must print 3.11.7 |
| FastAPI | 0.110.0 | `pip install fastapi==0.110.0` |
| uvicorn | 0.27.1 | `pip install uvicorn==0.27.1` |
| asyncpg | 0.29.0 | `pip install asyncpg==0.29.0` |
| pydantic | 2.6.0 | `pip install pydantic==2.6.0` |
| httpx | 0.26.0 | `pip install httpx==0.26.0` |
| boto3 | 1.34.0 | `pip install boto3==1.34.0` |
| pillow | 10.2.0 | `uv pip install pillow==10.2.0` |
| aio-pika | 9.4.3 | `uv pip install aio-pika==9.4.3` |
| PyJWT | 2.8.0 | `uv pip install PyJWT==2.8.0` |
| redis-py | 5.0.1 | `pip install redis==5.0.1` |
| Postgres | 15 nominal, brew actual 18.6 | `brew install postgresql@15 postgis` |
| PostGIS | 3.4 nominal, brew actual 3.6.4 | ships with `postgis` formula |
| Redis server | 7.2.4 nominal, brew live 8.10.1 | `brew services start redis` |
| Next.js | 14.1.0 | `npm install next@14.1.0` |
| React | 18.2.0 | `npm install react@18.2.0` |
| Tailwind CSS | 3.4.1 | `npm install tailwindcss@3.4.1` |
| Leaflet | 1.9.4 | `npm install leaflet@1.9.4` |
| @dnd-kit/core | 6.1.0 | `npm install --save-exact @dnd-kit/core@6.1.0` |
| TypeScript | 5.3.3 | `npm install typescript@5.3.3` |
| zod | 3.22.4 | `npm install zod@3.22.4` |
| jest | 29.7.0 | `npm install jest@29.7.0` |
| next-intl | 3.12.0 | `npm install --save-exact next-intl@3.12.0` |

Backend pins live in `backend/pyproject.toml`, frontend pins in `frontend/package.json`. Geocoding is OSM Nominatim `https://nominatim.openstreetmap.org/reverse?lat=&lon=&format=json` with mandatory header `User-Agent: SamadhaanSetu/1.0 (contact@samadhaansetu.in)`, 1 req/sec, Redis + `osm_cache` tiers. Contract is `openapi.yaml` at repo root.

## 4. Quick Start - No Docker

```bash
brew install postgresql@15 postgis redis
brew services start postgresql@15 && brew services start redis
createdb sicp && psql sicp -c "CREATE EXTENSION postgis; CREATE EXTENSION pgcrypto;"
psql sicp -f backend/migrations/001_init.sql
psql sicp -f backend/migrations/002_district.sql
psql sicp -f backend/migrations/003_confirms.sql
cd backend && uv venv --python 3.11 && source .venv/bin/activate && uv pip install -e ".[dev]"
cp .env.example .env # fill R2 keys, never commit .env
uvicorn app.main:app --reload --port 8000
cd ../frontend && npm install && npm run dev # localhost:3000/marketplace
```

Verification (all must pass):

```bash
curl localhost:8000/healthz
psql sicp -c "SELECT PostGIS_Version();"
redis-cli ping
cd backend && .venv/bin/python -m pytest tests -q
```

Security notes: `.env.example` is committed, `.env` never is. All SQL is parameterized (`$1`, `$2`, no f-string queries). CORS is locked to `http://localhost:3000` and `http://127.0.0.1:3000`, methods `GET, POST, OPTIONS`, headers `Content-Type, Idempotency-Key` only. No wildcard, no credentials. See `backend/app/main.py`.

Env vars (`backend/.env.example`, no secrets in git):

| Var | Example |
|---|---|
| `DATABASE_URL` | `postgresql://postgres:***@localhost:5432/sicp` |
| `REDIS_URL` | `redis://localhost:6379/0` |
| `RABBITMQ_URL` | `amqp://guest:***@localhost:5672/` |
| `JWT_SECRET` | `***` (HS256, 24h mock tokens; backend reads process env only) |
| `R2_ENDPOINT` | `https://ACCOUNT.r2.cloudflarestorage.com` |
| `R2_ACCESS_KEY_ID` | `your_r..._key` |
| `R2_SECRET_ACCESS_KEY` | `***` |
| `R2_BUCKET` | `samadhaansetu-media` |
| `OSM_NOMINATIM_URL` | `https://nominatim.openstreetmap.org` |

Without R2 keys intake still returns 202 with `upload_url: "mock-r2-url-to-be-replaced"`.

Status flow (single `status` column, guarded transitions): `processing` -> `awaiting_verify` (triage, 2 s) -> `verified` (quorum 2 distinct verifiers) -> `claimed` (72 h window) -> `funded` (escrow locked) -> `completed` (every milestone released). Quorum = 2, geo fence = 500 m, milestones must sum to 100, amounts are `numeric` never float.

## 5. API Contract (9 endpoints)

Full contract: `openapi.yaml`. Base `http://localhost:8000`.

| Method | Path | Status | Example curl |
|---|---|---|---|
| POST | `/api/v1/challenges` | 202 `{challenge_id, status, district, upload_url}` | `curl -X POST localhost:8000/api/v1/challenges -H 'Content-Type: application/json' -H 'Idempotency-Key: k1' -d '{"client_request_id":"k1","title":"Broken handpump needs urgent repair work","category":"governance","lat":23.41,"lon":85.43}'` |
| GET | `/api/v1/marketplace?district=&category=&budget_max=&status=verified&ref_lat=&ref_lon=&limit<=20` | 200 feed, max 20 | `curl "localhost:8000/api/v1/marketplace?status=verified&limit=2"` |
| POST | `/api/v1/verifications` | 201, quorum 2 flips to verified | `curl -X POST localhost:8000/api/v1/verifications -H 'Content-Type: application/json' -d '{"challenge_id":"<id>","verifier_id":"prof-bit-mesra-01","verifier_type":"prof"}'` |
| POST | `/api/v1/marketplace/{id}/claim` | 200, 72 h exclusive window | `curl -X POST localhost:8000/api/v1/marketplace/<id>/claim -H 'Content-Type: application/json' -d '{"claimer_id":"ngo-tata-trust-01"}'` |
| POST | `/api/v1/escrow` | 201, claimed to funded | `curl -X POST localhost:8000/api/v1/escrow -H 'Content-Type: application/json' -d '{"challenge_id":"<claimed-id>","funder_id":"ngo-tata-trust-01","amount":300000,"milestones":[{"n":1,"pct":30,"title":"Start"},{"n":2,"pct":40,"title":"Proof"},{"n":3,"pct":30,"title":"Confirm"}]}'` |
| POST | `/api/v1/escrow/{id}/proof` | 201, 500 m fence | `curl -X POST localhost:8000/api/v1/escrow/<escrow>/proof -H 'Content-Type: application/json' -d '{"n":1,"lat":23.0401,"lon":84.5401,"media_key":"challenges/<cid>/milestones/1.jpg"}'` |
| POST | `/api/v1/escrow/{id}/confirm` | 201, 2 confirms release | `curl -X POST localhost:8000/api/v1/escrow/<escrow>/confirm -H 'Content-Type: application/json' -d '{"milestone_n":2,"confirmer_id":"citizen-a","lat":23.0401,"lon":84.5401}'` |
| POST | `/api/v1/challenges/{id}/uploaded` | 200 media webhook stand-in | `curl -X POST localhost:8000/api/v1/challenges/<id>/uploaded -H 'Content-Type: application/json' -d '{"media_key":"challenges/<id>.jpg"}'` |
| GET | `/api/v1/challenges/{id}/audit` | 200 ordered trail | `curl localhost:8000/api/v1/challenges/<id>/audit` |
| GET | `/api/v1/audit?challenge_id=&limit<=200` | 200 newest-first, filter optional | `curl "localhost:8000/api/v1/audit?challenge_id=<id>&limit=2"` |
| GET | `/api/v1/stats` | 200 `{total, by_status, by_district, ws_clients}` | `curl localhost:8000/api/v1/stats` |

Auxiliary endpoints (same base, in `openapi.yaml`): `GET /healthz`, `GET /api/v1/verifications/{id}`, `GET /api/v1/escrow/{challenge_id}`, `POST /api/v1/milestones/{escrow_id}/presign`, `GET /api/v1/escrow/{escrow_id}/confirms`, `GET /ws/test`, and WebSocket `ws://localhost:8000/ws` pushing `{"channel","event"}` frames (`quorum_reached`, `claimed`, `escrow_locked`, `milestone_proof`, `milestone_released`).

i18n: `POST /api/v1/challenges` accepts `lang: en|hi|bn` (default `en`, anything else 422); `GET /api/v1/marketplace?lang=hi` and `GET /api/v1/challenges?lang=hi` resolve `title_hi`/`title_bn` with fallback to `title`. `Accept-Language` header works when `?lang=` is absent. Migration `004_language.sql` adds `lang` + `title_hi` + `title_bn` + index.

Images: mobile compresses to 1280px JPEG q0.75 (`mobile/utils/compress.ts`, expo-image-manipulator 12.0; ~5MB -> ~800KB) before `PUT` to the presigned URL. `POST /uploaded` HEAD-verifies the object (definitive 404 -> `upload not found - PUT to upload_url first`; unconfigured R2 skips) and best-effort builds `challenges/<id>/thumb_300.jpg` via Pillow (`app/image_worker.py`: format + 10MB validation, cover fit, q75 progressive). `GET /api/v1/challenges/{id}/thumb?size=300` returns the presigned thumb URL; detail page shows it when `media_key` is set, cards keep OSM tiles.

Events: intake publishes `challenge.created` to topic exchange `sicp.events` (quorum queues + DLQ, publisher confirms); `python -m app.worker` triages to `awaiting_verify` (manual ack after commit, failures -> DLQ). Broker down -> in-process `fake_triage` fallback, 202 unaffected.

Collab: `POST /api/v1/auth/mock-login` mints HS256 mock JWTs (roles citizen/student/prof/csr); board at `/[locale]/collab/[id]` (3 columns, dnd-kit drag, prof/student create, csr view-only, citizen own-only). Real auth swaps mock-login only. Blocks carry `milestone_n` 1|2|3 + checklist + float `position`; moves publish `collab:{id}` + `challenge:{id}` over `/ws?channel=` for live board + detail progress bar. Every committed write (intake, quorum, claim, escrow, proof, confirm, task create/move) also publishes `audit:global`, which the `/[locale]/audit` timeline and the live `/[locale]/stats` dashboard (`GET /api/v1/stats`) subscribe to - no polling anywhere.

WS event envelopes (typed, fanned out per channel; client text is ignored):

| Channel | `event.type` | Trigger |
|---|---|---|
| `marketplace:new_verified` | `quorum_reached` | 2nd distinct verifier |
| `marketplace:claimed` | `claimed` | claim with 72 h expiry |
| `marketplace:escrow_locked` | `escrow_locked` | funds locked, status funded |
| `marketplace:milestone_proof` | `milestone_proof` | proof inside 500 m |
| `marketplace:milestone_released` | `milestone_released` | 2nd confirm on a milestone |
| `challenge:<id>` | `milestone_progress`, `quorum_reached`, `claimed`, `escrow_locked`, `milestone_proof`, `confirm_recorded`, `milestone_released` | any write on that challenge (detail milestone bar + timeline refresh, no polling) |
| `collab:<id>` | `task_created`, `task_moved` | board task writes (collab page refetch) |
| `audit:global` | every type above plus `created` | every committed write (`/audit` timeline + `/stats` dashboard refetch, no polling) |

`GET /ws/test` fans a `{type: test}` frame for manual checks. A shovel hook (`backend/app/shovel.py`, `ENABLE_RMQ=false` default) optionally forwards each event to RabbitMQ; Redis stays source of truth.

## 6. Data Model

From `backend/migrations/001_init.sql` (plus `002_district.sql` adds `district`, `003_confirms.sql` adds `confirms`):

```sql
CREATE TABLE challenges (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  client_request_id text UNIQUE NOT NULL,
  geom geography(Point,4326) NOT NULL,
  status text NOT NULL CHECK(status IN
    ('processing','awaiting_verify','verified','claimed','funded','completed'))
    DEFAULT 'processing', ...);
CREATE INDEX idx_challenges_geom ON challenges USING GIST(geom);
CREATE TABLE audit_log (... challenge_id uuid REFERENCES challenges(id) ...);
CREATE TABLE verifications (... PRIMARY KEY(challenge_id, verifier_id));
CREATE TABLE claims (... expires_at timestamptz
  DEFAULT now() + interval '72 hours' ...);
CREATE TABLE escrow (... amount numeric NOT NULL, milestones jsonb NOT NULL ...);
CREATE TABLE osm_cache (query text PRIMARY KEY, response jsonb ...);
```

`audit_log` is append-only via trigger `trg_audit_log_no_update` (raises `audit_log is append-only` on UPDATE/DELETE). 500 m fence example (proof + confirm both run one query like this, geometry never leaves Postgres):

```sql
SELECT ST_Distance(geom, ST_MakePoint($2, $3)::geography) AS distance_m,
       ST_DWithin(geom, ST_MakePoint($2, $3)::geography, 500) AS inside
  FROM challenges WHERE id = $1::uuid;
```

## 7. Demo Seeding

```bash
bash frontend/scripts/seed.sh # 10 Jharkhand problems, each verified twice
psql sicp -c "SELECT district, status FROM challenges;"
curl "localhost:8000/api/v1/marketplace?status=verified&limit=20"
```

`seed.sh` posts Gumla x2, Dumka, Ranchi, Khunti, Dhanbad, Hazaribagh, Bokaro, Palamu, Simdega with idempotency keys, waits for triage, then verifies each with prof + student so the feed shows cards with map thumbs. Open `localhost:3000/marketplace` to see them. Note: `audit_log` is append-only, so there is no `TRUNCATE` cleanup for it; demo rows stay by design.

## 8. Verification & Tests

```bash
cd backend && .venv/bin/python -m pytest tests -q   # 91 passed
cd backend && .venv/bin/python -m pytest --cov=app --cov-report=term  # TOTAL 88%, gate 80
cd frontend && npm run build                          # 0 errors
```

Perf (localhost, Step 21 lab): k6 10 VUs/15s -> 870 reqs 0 failed, p95 32.9ms; `tests/redis_bench.sh` -> 166k+ rps, p50 ~0.1ms; 60/min + OSM 1/sec guards proven in `tests/test_redis_stress.py`.

Backend breakdown (91): health 2, db 3, redis 7, redis_stress 6, challenges 11, challenges_list 4, r2 5, r2_image 5, marketplace 8, escrow 6, verifications 5, proofs 8, confirms 5, ws 3, audit 5, i18n 3, mq 5. Coverage gate `fail_under=80` in `backend/.coveragerc`; `app/osm.py` 100 %. Frontend: ERP minimal tokens only (white, gray, black), OSM tiles `https://tile.openstreetmap.org`, `npm run lint` clean.

Test files map 1:1 to routers:

| Test file | Covers |
|---|---|
| `tests/test_health.py` | `GET /healthz`, CORS preflight |
| `tests/test_db.py` | PostGIS types, CHECKs, append-only trigger |
| `tests/test_redis.py` | publish, rate gates, OSM cache TTL |
| `tests/test_challenges.py` | intake 202, idempotency, 422, 502, audit |
| `tests/test_r2.py` | presign Key/ContentType/ExpiresIn |
| `tests/test_marketplace.py` | filters, limit 20, claim 72 h, expiry release |
| `tests/test_escrow.py` | 201, pct sum 100, 403/404/409 |
| `tests/test_verifications.py` | quorum flip, dup 409, publish |
| `tests/test_proofs.py` | 500 m fence near/far, presign, audit |
| `tests/test_confirms.py` | release on 2nd confirm, completed |
| `tests/test_ws.py` | broadcast, heartbeat ignore, quorum E2E |
| `tests/test_audit.py` | ordered trail, 400/404 |

Frontend routes: `/` redirects to `/en/marketplace` (filter grid, live badge, map thumbs), `/[locale]/marketplace/[id]` (Leaflet map, milestone actions, audit timeline).

Build ledger: `report.md` Steps 1-18 plus fixes is the journal; `openapi.yaml` is the contract. This README is the runbook.

Locales: web UI in `frontend/messages/{en,hi,bn}.json` (49 keys each, same shape) served at `/en|/hi|/bn/...` via `next-intl` middleware; header `LanguageSwitcher` persists to `localStorage` + `NEXT_LOCALE` cookie. Mobile spec-only files in `mobile/i18n/` share the same keys (`expo-localization 15.0` + `i18next 23.10` at build time).

---

License MIT. Contact @ SamadhaanSetu.
