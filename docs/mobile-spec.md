# SAMADHAANSETU - MOBILE APP SPECIFICATION
**Societal Innovation Collaboration Portal - Jharkhand**

Version 1.0 | 2026-09-04 | Single Backend for Mobile + Web

---

## 1. GOAL

Mobile for rural citizen (2G, offline) to report problem with photo at location. Web for NGO/CSR to browse marketplace, claim, fund, verify proof. Both hit same backend: FastAPI 0.110.0 + Postgres 15 PostGIS + Redis + R2 + OSM.

Citizen Mobile (Offline) -> POST /challenges 202 -> OSM district -> R2 photo -> quorum 2/3 -> verified -> Web Marketplace -> claim 72h -> escrow -> proof 500m -> citizen confirm 2/3 -> released -> audit_log

## 2. USER ROLES

- Citizen: Mobile + Web read - POST challenge, Upload photo, Confirm milestone (500m)
- Student/Prof/NGO verifier: Mobile + Web - POST /verifications (2 of 3 needed)
- NGO/CSR funder: Web primary - GET marketplace, POST claim, POST escrow, POST proof
- Guest: Both - GET marketplace, GET audit, View map

## 3. TECH STACK - PINNED

- Mobile: React Native + Expo 51 (0.74.3), expo-sqlite + WatermelonDB 14, react-native-maps + OSM tiles, Zustand + TanStack Query 5
- Backend: FastAPI 0.110.0, asyncpg 0.29.0, Postgres postgis/postgis:15-3.4 (actual brew 18.6 + PostGIS 3.6.4), Redis 5.0.1, boto3 1.34.0, OSM Nominatim https://nominatim.openstreetmap.org/reverse
- Web: Next.js 14.1.0, Tailwind 3.4.1, Leaflet 1.9.4

## 4. SCREENS - 6 ONLY (ERP Minimal: White #fff + Border #e5e7eb + Text #111827 + Muted #6b7280 + Button #111827)

| # | Screen | Backend Call |
|---|--------|--------------|
| S1 | Home / Nearby - Map OSM + List ST_DWithin 10km + FAB + | GET /marketplace?ref_lat&ref_lon&status=verified |
| S2 | Report Problem - Title 10-200, Description, Category governance/livelihood, Photo picker 720p, Location GPS + Pick on map | POST /api/v1/challenges {client_request_id, title, category, lat, lon} -> 202 {challenge_id, district, upload_url} |
| S3 | Upload Proof - PUT to upload_url progress + retry + Upload later | PUT upload_url (R2) + POST /challenges/{id}/uploaded {media_key} |
| S4 | Challenge Detail - Title, Photo, Map 120px thumb, Status gray-100, Audit timeline, Verify/Confirm buttons | GET /marketplace + GET /escrow/{id} + GET /audit/{id} + POST /verifications, POST /confirm |
| S5 | Marketplace (Read) - Cards with map thumb on top, district, verifies, distance | GET /marketplace?status=verified&district&budget_max |
| S6 | My Reports + Offline Queue - pending_sync badge, Retry all | Local SQLite pending_challenges |

## 5. OFFLINE-FIRST

User taps Submit (offline) -> INSERT pending_challenges (status=pending_sync, client_request_id uuid) -> Show Queued instantly. WorkManager/BGTask watches connectivity -> When online: 1) POST /challenges (idempotent) -> 202, 2) PUT photo to R2, 3) POST /uploaded -> synced. Exponential backoff 5s,30s,2m. Compress image expo-image-manipulator 720p 0.6. Offline banner: "Offline - 2 reports queued".

Local: CREATE TABLE pending_challenges (client_request_id TEXT PRIMARY KEY, title TEXT, category TEXT, lat REAL, lon REAL, photo_uri TEXT, status TEXT);

## 6. MAPS - OSM EVERYWHERE

Backend reverse_geocode(lat,lon) -> GET https://nominatim.openstreetmap.org/reverse?lat=&lon=&format=json Header User-Agent: SamadhaanSetu/1.0 + 3-tier cache Redis -> pg osm_cache -> live @1 req/sec -> district saved. Mobile: react-native-maps urlTemplate https://tile.openstreetmap.org/{z}/{x}/{y}.png. Web: Leaflet same tiles. Static thumb: https://staticmap.openstreetmap.de/staticmap.php?center=lat,lon&zoom=13&size=300x120&markers=lat,lon,red

## 7. MEDIA - R2 FLOW

Mobile: Picker -> compress -> POST /challenges -> 202 {upload_url: https://ACCOUNT.r2.cloudflarestorage.com/samadhaansetu-media/challenges/{id}.jpg?X-Amz-Signature...} -> PUT upload_url --data-binary @photo.jpg -> POST /challenges/{id}/uploaded {media_key}. Web milestone: POST /milestones/{escrow_id}/presign -> PUT -> POST /escrow/{id}/proof {n, lat, lon, media_key} -> ST_DWithin 500m check. Bucket samadhaansetu-media, region auto.

## 8. SHARED WORKFLOW

1) Mobile S2 Citizen Gumla 23.04,84.54 POST demo-01 -> 202 Gumla 2) PUT R2 -> POST uploaded -> awaiting_verify 3) 2 verifies POST /verifications (prof+student) -> verified -> Web+Mobile show card via WS /ws 4) Web NGO POST /claim 72h 5) POST /escrow amount 300000 milestones 30/40/30 -> funded 6) Web POST /proof n=2 at 23.0401,84.5401 10m PASS (120km FAIL 422) 7) Mobile 2 nearby citizens POST /confirm milestone 2 500m -> 40% released -> audit timeline updated both apps.

## 9. API CONTRACT - SINGLE BACKEND

POST /api/v1/challenges 202 | GET /marketplace?status=verified&district&ref_lat&ref_lon&budget_max&limit<=20 | POST /verifications | POST /marketplace/{id}/claim 72h | POST /escrow sum pct 100 | POST /milestones/{id}/presign | POST /escrow/{id}/proof 500m | POST /escrow/{id}/confirm 500m 2/3 | POST /challenges/{id}/uploaded | GET /healthz | WS /ws
Env: NEXT_PUBLIC_API_URL=http://localhost:8000 (web) + EXPO_PUBLIC_API_URL=http://10.0.2.2:8000 (Android emulator) / http://<ip>:8000 (device). CORS allow localhost:3000, exp://

## 10. SECURITY + VERSION

No AWS keys in app (presign 3600s). Pydantic lat -90..90 lon -180..180 title 10-200. Rate limit 60/min Redis. Version pins in report.md single source.

## 11. ACCEPTANCE

Mobile offline -> queued -> online auto sync -> appears in Web marketplace 5 sec. Photo on Mobile appears on Web detail. Same challenge 23.04,84.54 shows same district Gumla both apps. 2 verifies on Mobile -> Web live WS without refresh. Proof 10m pass 120km 422 both. 2 confirms 500m -> Web timeline verified. pytest 56 pass, npm run build pass.

## 12. DELIVERABLES

This spec + openapi.yaml + report.md + seed.sh. ERP minimal white/gray/black only. Timeline: S1+2+3 2d -> S4+5 1d -> Offline 1d -> Maps+R2 1d -> Polish 1d

---
Backend: Desktop Items/SamadhaanSetu/backend | Frontend: frontend | Docs: report.md + openapi.yaml
