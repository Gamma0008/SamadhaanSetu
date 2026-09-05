# SamadhaanSetu Android (native Kotlin scaffold)

Native client for the FastAPI backend (`http://localhost:8000`). No Docker:
JDK 17 + Android Studio Hedgehog + SDK Platform 34 on macOS.

## Prereqs

- JDK 17 (`java -version`), Android SDK with `platforms;android-34`
  (`~/Library/Android/sdk/cmdline-tools/latest/bin/sdkmanager "platforms;android-34"`)
- Every version lives in `gradle/libs.versions.toml` only:

| Pin | Version | Source |
|---|---|---|
| Kotlin | 1.9.22 | Compose Compiler 1.5.10 pairs with it (developer.android.com/jetpack/androidx/releases/compose-kotlin) |
| Compose BOM | 2024.02.00 | developer.android.com/jetpack/compose/bom/bom-mapping |
| AGP | 8.2.2 (Gradle 8.2, JDK 17) | developer.android.com/build/releases/gradle-plugin |
| compile/min/target | 34 / 24 / 34 | developer.android.com/tools/releases/platforms |
| Room / WorkManager / Hilt | 2.6.1 / 2.9.0 / 2.50 | developer.android.com/training/data-storage/room, /background/workmanager, /dependency-injection/hilt-android |
| Retrofit / OkHttp / kotlinx-serialization | 2.9.0 / 4.12.0 / 1.6.2 | square.github.io/retrofit, square.github.io/okhttp |
| Coil / osmdroid / DataStore / CameraX / navigation-compose | 2.6.0 / 6.1.18 / 1.0.0 / 1.3.1 / 2.7.6 | coil-kt.github.io/coil, osmdroid.github.io/osmdroid, developer.android.com/topic/libraries/architecture/datastore, developer.android.com/media/camera/camerax, developer.android.com/jetpack/compose/navigation |

## Setup

```bash
cd android
cp local.properties.example local.properties   # gitignored; set your API_URL
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

`API_URL` lives **only** in `local.properties` (gitignored) and lands in
`BuildConfig.API_URL` + DataStore at runtime. Never commit a LAN IP:
emulator uses `http://10.0.2.2:8000` (developer.android.com/studio/run/emulator-networking),
a USB device uses `http://192.168.x.x:8000` with the Mac firewall allowing :8000.

## USB install (tester device)

1. Device: Settings > About phone > tap **Build number x7** > enable **USB debugging**.
2. Plug in, accept the RSA fingerprint, verify: `adb devices` lists it.
3. `adb install -r app/build/outputs/apk/debug/app-debug.apk`

## Permissions (minimal)

Manifest requests **only** `INTERNET` + `ACCESS_NETWORK_STATE`.
`CAMERA` / `ACCESS_FINE_LOCATION` stay commented until the report-photo and
500 m proof-fence features land.

## Routes (scaffold)

`MainActivity` (`@AndroidEntryPoint`, Hilt `@HiltAndroidApp`) hosts a Compose
`NavHost` — `home` / `report` / `detail/{id}` — with a 3-tab bottom bar.
Home shows `BuildConfig.API_URL` so wiring is visible.

## Acceptance log (2026-09-06, JDK 17.0.19, macOS)

- `./gradlew assembleDebug` BUILD SUCCESSFUL → `app-debug.apk` **12.3 MB** (< 50 MB)
- `./gradlew testDebugUnitTest` → `ScaffoldTest.apiUrl_isConfigured` **1 passed**
- `adb devices` → **no device attached** (tester must plug in + accept RSA; see above)

## A2: Network + R2 (ApiService, interceptors, direct PUT)

- `data/ApiModels.kt`: `@Serializable` mirrors of `backend/app/schemas.py` + router returns.
- `data/ApiService.kt`: all 9 web endpoints + presign helper — `POST challenges` (202, `Idempotency-Key` header), `GET marketplace(status, ref_lat, ref_lon, limit)`, `GET healthz` (**root**, not `/api/v1`), `GET audit`, `POST uploaded`, `POST verifications`, `POST claim`, `POST escrow`, `POST proof`, `POST presign`, `POST confirm`.
- `data/NetworkModule.kt` (Hilt): Retrofit base URL = DataStore `api_url` → `BuildConfig.API_URL` fallback; OkHttp adds per-request UUID `Idempotency-Key` (create POSTs), validated `Accept-Language en|hi|bn`, BASIC logging.
- `data/JsonConverterFactory.kt`: hand-rolled kotlinx-serialization converter (explicit type registry incl. `List<Challenge>`) — no extra converter artifact, versions stay in the catalog.
- `data/R2Client.kt`: direct presigned PUT, `image/jpeg` + explicit `Content-Length`, 60 s timeouts for 2G, blocking call on `Dispatchers.IO`.

## A2 acceptance log (2026-09-06)

- `./gradlew testDebugUnitTest` → `NetworkTest`: `create_202_returns_district_Gumla` + `upload_url_put_200` **2 passed** (MockWebServer 4.12.0, same version ref as OkHttp — no new pins); full suite 3/3 with ScaffoldTest.
- `./gradlew assembleDebug` → 12.4 MB APK, BUILD SUCCESSFUL.
- Live backend: `POST /api/v1/challenges` → 202 cold 2.58 s (live OSM), **warm replay 5 ms** (< 100 ms). Emulator run not possible here (no emulator/device); ApiService is proven against the identical contract via MockWebServer.

## A3: Offline Room outbox + DataStore lang + en/hi/bn strings

- `data/db/AppDatabase.kt`: `@Entity pending_sync` (`clientRequestId` UUID PK doubling as `Idempotency-Key`, title/description/category/lat/lon/district/`mediaPath?`, status `pending|syncing|synced|failed`, retries, createdAt) + DAO (`insert`/`pending`/`countByStatus`/`updateStatus`/`delete`) + `@Database` with explicit `WRITE_AHEAD_LOGGING` (`AppDatabase.JOURNAL_MODE`); `DatabaseModule` provides DB + DAO via Hilt.
- `data/db/DataStoreManager.kt`: single owner of the preferences store (`apiUrl` flow, `lang` flow validated `en|hi|bn` default `en` — same set as web next-intl); `ApiSettings` now delegates to it (two delegates on one file would crash).
- `res/values/strings.xml` + `values-hi` + `values-bn`: `marketplace verified district viewDetails report submit` (marketplace/verified/viewDetails verbatim from `frontend/messages/*.json`; district/report/submit inferred from `allDistricts`/`submitProof`).
- `RoomTest` (androidTest): `insert_pending_then_query_1`, `wal_no_lock` (`PRAGMA journal_mode=wal` + overlapped write/read inside 10 s timeout).

## A3 acceptance log (2026-09-06, sicp-emu API 34 arm64)

- `./gradlew connectedDebugAndroidTest` BUILD SUCCESSFUL → `RoomTest` **2 passed, 0 failed**.
- `adb shell run-as com.samadhaansetu.debug sqlite3 databases/app.db "SELECT count(*) FROM pending_sync;"` → **1**. (Debug package carries the `.debug` suffix; table seeded via push since no screen writes to the outbox yet.)
- Emulator recipe: `sdkmanager "emulator" "system-images;android-34;google_apis;arm64-v8a"` → `avdmanager create avd -n sicp-emu -k <image> --device pixel_7` → `emulator -avd sicp-emu -no-window -no-audio -no-boot-anim` (booted ~40 s here).

## S1: Farmer home feed (HomeScreen + GPS + WS live)

- `ui/home/LocationProvider.kt`: `FusedLocationProviderClient.lastLocation` wrapped in `suspendCancellableCoroutine` (null when denied/unavailable; `SecurityException` → null, never crashes).
- `ui/home/HomeViewModel.kt` (`@HiltViewModel`, `StateFlow<HomeUiState>`): GPS fix → `GET marketplace?status=verified&ref_lat&ref_lon` (Ranchi 23.35,85.30 fallback) + OkHttp WS `/ws` (green dot, refetch on quorum/claim/escrow/milestone frames, no polling). `SettingsSource` interface keeps it unit-testable.
- `ui/home/HomeScreen.kt`: ERP cards (1dp `#e5e7eb`, 6dp radius, Coil OSM z13 thumb 300x120, 2-line title, gray-100 district chip, gray-500 `x.x km`, `#111827` View-details button) + permission launcher + `stringResource` i18n.
- `SamadhaanSetuApp` implements Coil `ImageLoaderFactory` with `User-Agent: SamadhaanSetu/1.0` (OSM tile policy; same string as `app/osm.py`). Manifest: `usesCleartextTraffic=true` **DEV ONLY** (local http backend; release = https).
- `HomeTest` (Turbine): mocked 7-card verified feed, asserts count/titles/status + `status=verified&ref_lat` on the recorded request.

## S1 acceptance log (2026-09-06, sicp-emu)

- `frontend/scripts/seed.sh` ran (7 verified in feed); `testDebugUnitTest` 4/4 (Home 1 + Network 2 + Scaffold 1).
- Emulator S1: 7 verified cards + Gumla chips + `85.0 km` + real OSM tiles + green **Live** dot (`/tmp/s1_home_en.png`).
- Per-app locale `hi-IN`: **मार्केटप्लेस** header + **विवरण देखें** buttons + bottom bar (`/tmp/s1_home_hi.png`).

## Maps: free osmdroid thumbs (no Google SDK)

- `util/TileExt.kt`: `lon2tile`/`lat2tile` (z13, Gumla-verified) + `tileUrl` direct-tile builder. Never staticmap (dead host, web Step 13.2).
- `ui/common/OsmThumb.kt`: osmdroid `MapView` (MAPNIK, zoom 13, marker, multitouch off, `onDetach` on dispose) with `User-Agent: SamadhaanSetu/1.0` (tile policy); Coil direct-tile fallback only if the MapView cannot init; `© OpenStreetMap contributors` 9sp gray-500 under every thumb. osmdroid's disk cache serves tiles offline.
- Cards now embed `OsmThumb` instead of the Coil-only image.

## Maps acceptance log (2026-09-06, sicp-emu)

- Online: markers + NH143A tiles + attribution (`/tmp/s1_osm_online.png`).
- Airplane mode: identical tiles from disk cache, WS dot correctly gray (`/tmp/s1_osm_offline.png`).

## S2: Report in 3 taps (CameraX + auto district + Room outbox)

- Click 1: 56dp `#111827` FAB (home only) or Report tab → form. Click 2: Shutter (CameraX `PreviewView` 200dp, capture → 1280w JPEG q75 into `filesDir/outbox`, `Bitmap.compress` — Coil loads, it does not encode). Click 3: 56dp Submit → Room `pending_sync` INSERT → Snackbar "Queued offline — will send when signal returns". Submit path makes zero network calls (airplane-safe by construction).
- Form: title `OutlinedTextField` (10-200, mic via `RecognizerIntent` in `hi-IN`/`bn-IN`/`en-IN` from DataStore lang), red hint under 10 chars; description optional; `ExposedDropdownMenuBox` governance|livelihood; chip "📍 {district} · Auto" (Nominatim reverse, app User-Agent, same county-first chain as `app/osm.py` — no lat/lon typing); camera rationale text when denied/unavailable.
- `ReportViewModel`: district/latlon resolve on init; `submit()` guards `titleValid`; `DataStoreManager`/`PendingSyncDao` injected.
- `ReportFlowTest` (connected): `three_taps_queue_pending_row` (row + snackbar) + `district_auto_resolves_gumla` (waits for the auto chip, asserts district/latlon/status). Pre-grant CAMERA + FINE_LOCATION via adb (a system permission dialog breaks the compose rule); geo fix `84.54/23.04`.
- Manifest: `CAMERA` enabled (was commented until this feature).

## S2 acceptance log (2026-09-06, sicp-emu)

- Online: 2/2 pass — row `{district Gumla, lat 23.04, lon 84.54, status pending}` + photo file + snackbar (`/tmp/s2_report.png` form, `/tmp/s2_district.png` Gumla chip).
- Airplane mode: 1/1 pass (`three_taps…`) — queue works with radios off.
- Unit suite 4/4 still green.

## S3: 2G sync worker (WorkManager drains pending_sync → POST → R2 PUT → /uploaded)

- `work/SyncEngine.kt` (UI-independent, unit-tested): drains `pending|failed` rows → `syncing` → `POST /api/v1/challenges` with `Idempotency-Key = clientRequestId` → optional R2 direct PUT (1280w q75 recompress, skipped when `upload_url` is `mock-*` dev mode) → `POST /uploaded` → `synced`. `HttpException` 429/5xx + `IOException` → back to `pending` (transient, `Result.retry()` LINEAR 10s); other 4xx → `failed`; after `MAX_ATTEMPTS = 3` → `markFailed` + `Result.failure()` (red retry banner calls `retryFailed()` = `resetFailed()` + re-enqueue).
- `work/ChallengeWorker.kt` (thin `CoroutineWorker` shell, `engine.syncOnce(runAttemptCount)`), `ChallengeWorkerFactory` (manual `WorkerFactory`, no unpinned hilt-work artifact), `work/WorkerModule.kt` (`SYNC_WORK_NAME = "sync_pending"`, unique `APPEND`, `CONNECTED` constraint, LINEAR 10s backoff); `SamadhaanSetuApp` is `Configuration.Provider`; manifest drops the default `WorkManagerInitializer` (else the factory never injects).
- `worker_test.kt` (unit, MockWebServer): `offline_queued_then_synced` (202 + PUT + uploaded → synced, Idempotency-Key + media_key asserted) + `retry_no_dupe_same_UUID` (3× 500 → retry/retry/failure, same key all 3, `failed`).
- `ReportFlowTest.three_reports_drain_to_synced` (connected): 3 UI submits → waits for 3 `synced`. Title-scoped asserts (all methods share one install per run; the worker flips pending→synced in seconds on warm backend, so raw counts race). Offline proof: `svc wifi/data disable` (emulator `airplane_mode_on` does NOT cut the host bridge — ping still works) → 3 rows `pending` → re-enable → `synced|3` in <10s → `OK (1 test)`.

## S3 acceptance log (2026-09-06, sicp-emu)

- Unit 6/6 green; connected `ReportFlowTest` 3/3 green.
- True-offline run: `svc wifi disable; svc data disable` (ping "Network is unreachable") → instrument `three_reports_drain_to_synced` queued `3|pending` in 10s → `svc wifi/data enable` → `synced|3` in 10s, `OK (1 test)`.
- Backend: 50 → 53 challenges, newest 3 `Gumla / awaiting_verify` (server-side district resolve covered the null-district offline submits); logcat 3× `WM-WorkerWrapper: Worker result SUCCESS … tags={ com.samadhaansetu.work.ChallengeWorker }`.
