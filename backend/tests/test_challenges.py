"""Challenge intake tests: 202 flow, idempotency, validation, OSM cache, audit.

Shared fixtures (sicp_test DB, TestClient, clean slate) live in conftest.py.
Nominatim is mocked with pytest-httpx (no live calls).
"""

import json
from unittest.mock import AsyncMock, patch

import asyncpg
import pytest
from conftest import OSM_RANCHI, TEST_DSN, _fetchrow_sync, _payload
from fakeredis.aioredis import FakeRedis

from app import redis_client
from app.osm import district_from_osm


def test_post_202(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 202
    body = r.json()
    # District resolves in background: instant "resolving", then the row.
    assert body["district"] == "resolving"
    assert body["status"] == "processing"
    assert body["upload_url"] == "mock-r2-url-to-be-replaced"
    assert body["challenge_id"]
    # OSM policy: mandatory User-Agent on the live call (background consumed it).
    sent = httpx_mock.get_request()
    assert sent.headers["user-agent"] == "SamadhaanSetu/1.0 (contact@samadhaansetu.in)"
    assert "/reverse" in str(sent.url)
    # Triage fake ran (delay patched to 0): queued for verification.
    # Confirmations now come from POST /api/v1/verifications, not triage.
    row = _fetchrow_sync(
        "SELECT status, verifications, district FROM challenges WHERE id = $1::uuid",
        body["challenge_id"],
    )
    assert row["status"] == "awaiting_verify"
    assert row["verifications"] == 0
    assert row["district"] == "Ranchi"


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
    # Fresh Redis tier: background resolve must be served from Postgres osm_cache.
    monkeypatch.setattr(redis_client, "pool", FakeRedis(decode_responses=True))
    second = http.post("/api/v1/challenges", json=_payload())
    assert second.status_code == 202
    assert second.json()["district"] == "resolving"
    assert httpx_mock.get_requests() == []
    row = _fetchrow_sync(
        "SELECT district FROM challenges WHERE id = $1::uuid",
        second.json()["challenge_id"],
    )
    assert row["district"] == "Ranchi"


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
    resolved = [x for x in rows if x["action"] == "district_resolved"]
    assert len(resolved) == 1
    assert json.loads(resolved[0]["payload"])["district"] == "Ranchi"


@pytest.mark.asyncio
async def test_osm_upstream_error_keeps_202_null_district(http, _clean, httpx_mock):
    # OSM now resolves in background: upstream 500 no longer fails intake.
    httpx_mock.add_response(status_code=500)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 202
    assert r.json()["district"] == "resolving"
    challenge_id = r.json()["challenge_id"]
    conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
    try:
        district = await conn.fetchval(
            "SELECT district FROM challenges WHERE id = $1::uuid", challenge_id
        )
        actions = [
            x["action"]
            for x in await conn.fetch(
                "SELECT action FROM audit_log WHERE challenge_id = $1::uuid",
                challenge_id,
            )
        ]
    finally:
        await conn.close()
    assert district is None
    assert "district_resolved" not in actions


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
