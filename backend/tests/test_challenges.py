"""Challenge intake tests: 202 flow, idempotency, validation, OSM cache, audit.

HTTP goes through TestClient against an isolated sicp_test database
(auto-created + migrated by the session fixture). Nominatim is mocked with
pytest-httpx (no live calls). Redis module pool is patched to fakeredis.
"""

import asyncio
import json
import uuid
from pathlib import Path
from unittest.mock import AsyncMock, patch

import asyncpg
import pytest
from fakeredis.aioredis import FakeRedis
from fastapi.testclient import TestClient

from app import main
from app import redis_client
from app.main import app
from app.osm import district_from_osm

ADMIN_DSN = "postgresql://localhost:5432/postgres"
TEST_DB = "sicp_test"
TEST_DSN = f"postgresql://localhost:5432/{TEST_DB}"
MIGRATION_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "001_init.sql"
).read_text()

OSM_RANCHI = {
    "place_id": 1,
    "lat": "23.35",
    "lon": "85.30",
    "display_name": "Ranchi, Jharkhand, India",
    "address": {"county": "Ranchi", "state": "Jharkhand", "country": "India"},
}


def _payload(**over):
    body = {
        "client_request_id": "t-" + str(uuid.uuid4()),
        "title": "Broken handpump needs urgent repair work",
        "description": "No water for a week",
        "category": "governance",
        "lat": 23.35,
        "lon": 85.30,
    }
    body.update(over)
    return body


def _ensure_db():
    async def _setup():
        admin = await asyncpg.connect(ADMIN_DSN, statement_cache_size=0)
        try:
            exists = await admin.fetchval(
                "SELECT 1 FROM pg_database WHERE datname = $1", TEST_DB
            )
            if not exists:
                await admin.execute(f'CREATE DATABASE "{TEST_DB}"')
        finally:
            await admin.close()
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            if await conn.fetchval("SELECT to_regclass('public.challenges')") is None:
                await conn.execute(MIGRATION_SQL)
        finally:
            await conn.close()

    asyncio.run(_setup())


_test_pool = None


async def _test_pool_factory():
    """Create the test pool lazily inside the TestClient portal loop."""
    global _test_pool
    if _test_pool is None:
        _test_pool = await asyncpg.create_pool(
            TEST_DSN, min_size=1, max_size=5, statement_cache_size=0
        )
    return _test_pool


async def _close_test_pool():
    global _test_pool
    if _test_pool is not None:
        await _test_pool.close()
        _test_pool = None


@pytest.fixture(scope="session")
def http():
    _ensure_db()
    app.dependency_overrides[main.db_pool] = _test_pool_factory
    # NOTE: the `with` block is required: without it starlette spins a fresh
    # portal (event loop) per request, which breaks the loop-bound asyncpg pool.
    with TestClient(app) as client:
        yield client
        client.portal.call(_close_test_pool)
    app.dependency_overrides.clear()


@pytest.fixture()
def _clean(monkeypatch):
    async def _truncate():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            await conn.execute(
                "TRUNCATE audit_log, verifications, claims, escrow,"
                " challenges, osm_cache"
            )
        finally:
            await conn.close()

    asyncio.run(_truncate())
    monkeypatch.setattr(main, "TRIAGE_DELAY_SECONDS", 0)
    monkeypatch.setattr(redis_client, "pool", FakeRedis(decode_responses=True))
    yield


def _fetchrow_sync(query, *args):
    """Run one query on a short-lived connection (create/use/close, same loop)."""

    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchrow(query, *args)
        finally:
            await conn.close()

    return asyncio.run(_go())


def test_post_202(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 202
    body = r.json()
    assert body["district"] == "Ranchi"
    assert body["status"] == "processing"
    assert body["upload_url"] == "mock-r2-url-to-be-replaced"
    assert body["challenge_id"]
    # OSM policy: mandatory User-Agent on the live call.
    sent = httpx_mock.get_request()
    assert sent.headers["user-agent"] == "TriSetu/1.0 (contact@trisetu.in)"
    assert "/reverse" in str(sent.url)
    # Triage fake ran (delay patched to 0) and bumped verifications.
    row = _fetchrow_sync(
        "SELECT verifications FROM challenges WHERE id = $1::uuid",
        body["challenge_id"],
    )
    assert row["verifications"] == 1


@pytest.mark.asyncio
async def test_idempotency(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    payload = _payload()
    first = http.post("/api/v1/challenges", json=payload)
    second = http.post("/api/v1/challenges", json=payload)
    assert first.status_code == second.status_code == 202
    assert first.json()["challenge_id"] == second.json()["challenge_id"]
    conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
    try:
        n = await conn.fetchval(
            "SELECT count(*) FROM challenges WHERE client_request_id = $1",
            payload["client_request_id"],
        )
    finally:
        await conn.close()
    assert n == 1


def test_validation_lat_out_of_range(http, _clean):
    r = http.post("/api/v1/challenges", json=_payload(lat=100.0))
    assert r.status_code == 422


def test_osm_cache_hit(http, _clean, monkeypatch, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    first = http.post("/api/v1/challenges", json=_payload())
    assert first.status_code == 202
    httpx_mock.reset(True)
    # Fresh Redis tier: second call must be served from Postgres osm_cache.
    monkeypatch.setattr(redis_client, "pool", FakeRedis(decode_responses=True))
    second = http.post("/api/v1/challenges", json=_payload())
    assert second.status_code == 202
    assert second.json()["district"] == "Ranchi"
    assert httpx_mock.get_requests() == []


@pytest.mark.asyncio
async def test_audit_log_inserted(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    r = http.post("/api/v1/challenges", json=_payload())
    challenge_id = r.json()["challenge_id"]
    conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
    try:
        rows = await conn.fetch(
            "SELECT action, payload FROM audit_log WHERE challenge_id = $1::uuid",
            challenge_id,
        )
    finally:
        await conn.close()
    created = [x for x in rows if x["action"] == "created"]
    assert len(created) == 1
    assert json.loads(created[0]["payload"])["district"] == "Ranchi"


def test_osm_upstream_error_is_502(http, _clean, httpx_mock):
    httpx_mock.add_response(status_code=500)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 502


def test_district_from_osm_fallbacks():
    assert district_from_osm({"address": {"city": "Dhanbad"}}) == "Dhanbad"
    assert district_from_osm({"address": {"state": "Jharkhand"}}) == "Jharkhand"
    assert district_from_osm({"address": {}}) is None
    assert district_from_osm({}) is None


class _FakePG:
    """Minimal asyncpg stand-in: canned SELECT row, recorded writes."""

    def __init__(self, row=None):
        self.row = row
        self.executed = []

    async def fetchrow(self, query, *args):
        return self.row

    async def execute(self, query, *args):
        self.executed.append((query, args))
        return "INSERT 0 1"


class _StubRedis:
    """Plain-coroutine Redis stand-in.

    fakeredis drives real coroutine machinery that coverage.py cannot
    attribute to awaiting frames (post-await lines go missing); this stub
    keeps unit-test coverage honest. Endpoint tests still use fakeredis.
    """

    def __init__(self):
        self.store = {}
        self.ttls = {}

    async def get(self, key):
        return self.store.get(key)

    async def setex(self, key, ttl, value):
        self.store[key] = value
        self.ttls[key] = ttl

    async def incr(self, key):
        self.store[key] = int(self.store.get(key, 0)) + 1
        return self.store[key]

    async def expire(self, key, ttl):
        self.ttls[key] = ttl

    async def ttl(self, key):
        return self.ttls.get(key, -1)

    async def publish(self, channel, message):
        return 1


@pytest.mark.asyncio
async def test_reverse_geocode_redis_hit(monkeypatch):
    from app import osm as osm_mod

    fake = _StubRedis()
    monkeypatch.setattr(redis_client, "pool", fake)
    await redis_client.cache_osm(osm_mod._cache_key(23.35, 85.30), OSM_RANCHI)
    assert await osm_mod.reverse_geocode(23.35, 85.30, _FakePG()) == OSM_RANCHI


@pytest.mark.asyncio
async def test_reverse_geocode_pg_hit(monkeypatch):
    import json as _json

    from app import osm as osm_mod

    fake = _StubRedis()
    monkeypatch.setattr(redis_client, "pool", fake)
    pg = _FakePG(row={"response": _json.dumps(OSM_RANCHI)})
    assert await osm_mod.reverse_geocode(23.35, 85.30, pg) == OSM_RANCHI
    # pg hit warms the Redis tier.
    assert await redis_client.get_cached_osm(
        osm_mod._cache_key(23.35, 85.30)
    ) == OSM_RANCHI


@pytest.mark.asyncio
async def test_reverse_geocode_live_writeback(monkeypatch, httpx_mock):
    from app import osm as osm_mod

    fake = _StubRedis()
    monkeypatch.setattr(redis_client, "pool", fake)
    httpx_mock.add_response(json=OSM_RANCHI)
    pg = _FakePG()
    assert await osm_mod.reverse_geocode(23.35, 85.30, pg) == OSM_RANCHI
    assert any("INSERT INTO osm_cache" in q for q, _ in pg.executed)
    assert await redis_client.get_cached_osm(
        osm_mod._cache_key(23.35, 85.30)
    ) == OSM_RANCHI


@pytest.mark.asyncio
async def test_reverse_geocode_rate_gate(monkeypatch):
    fake = _StubRedis()
    monkeypatch.setattr(redis_client, "pool", fake)
    with patch("asyncio.sleep", new=AsyncMock()) as asleep:
        # First call: window opens, no sleep. Second: gated.
        await redis_client.check_osm_rate()
        asleep.assert_not_awaited()
        await redis_client.check_osm_rate()
        asleep.assert_awaited_once_with(1)
