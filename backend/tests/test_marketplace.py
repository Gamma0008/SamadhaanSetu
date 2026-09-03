"""Marketplace feed + claim tests (isolated sicp_test DB, fixtures in conftest)."""

import asyncio
import uuid
from datetime import datetime, timezone

import asyncpg
import pytest
from conftest import TEST_DSN

from app.claims import release_expired_claims


async def _seed_async(specs):
    """Same as _seed_sync but awaitable inside async tests."""
    conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
    try:
        ids = []
        for s in specs:
            cid = await conn.fetchval(
                "INSERT INTO challenges"
                " (client_request_id, title, category, geom,"
                "  district, status, verifications, upvotes)"
                " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography,"
                "  $6, $7, $8, $9) RETURNING id",
                "seed-" + str(uuid.uuid4()),
                s.get("title", "Seeded challenge for marketplace tests"),
                s.get("category", "governance"),
                s.get("lon", 85.43),
                s.get("lat", 23.41),
                s.get("district", "Ranchi"),
                s.get("status", "verified"),
                s.get("verifications", 0),
                s.get("upvotes", 0),
            )
            ids.append(str(cid))
        return ids
    finally:
        await conn.close()


def _seed_sync(specs):

    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            ids = []
            for s in specs:
                cid = await conn.fetchval(
                    "INSERT INTO challenges"
                    " (client_request_id, title, category, geom,"
                    "  district, status, verifications, upvotes)"
                    " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography,"
                    "  $6, $7, $8, $9) RETURNING id",
                    "seed-" + str(uuid.uuid4()),
                    s.get("title", "Seeded challenge for marketplace tests"),
                    s.get("category", "governance"),
                    s.get("lon", 85.43),
                    s.get("lat", 23.41),
                    s.get("district", "Ranchi"),
                    s.get("status", "verified"),
                    s.get("verifications", 0),
                    s.get("upvotes", 0),
                )
                ids.append(str(cid))
                if s.get("escrow") is not None:
                    await conn.execute(
                        "INSERT INTO escrow (challenge_id, funder_id, amount, milestones)"
                        " VALUES ($1::uuid, $2, $3, $4::jsonb)",
                        str(cid),
                        "csr-1",
                        s["escrow"],
                        '{"m1": "photo proof"}',
                    )
            return ids
        finally:
            await conn.close()

    return asyncio.run(_go())


def _verified(**over):
    spec = {"status": "verified"}
    spec.update(over)
    return spec


def test_feed_returns_only_verified(http, _clean):
    _seed_sync(
        [
            _verified(district="Ranchi", verifications=5, upvotes=10),
            {"status": "processing", "district": "Ranchi"},
            {"status": "claimed", "district": "Ranchi"},
        ]
    )
    r = http.get("/api/v1/marketplace")
    assert r.status_code == 200
    items = r.json()
    assert len(items) == 1
    item = items[0]
    assert item["status"] == "verified"
    assert item["district"] == "Ranchi"
    assert item["verifications"] == 5
    assert item["upvotes"] == 10
    assert isinstance(item["distance_m"], float) and item["distance_m"] >= 0
    assert item["escrow_total"] == 0.0
    assert item["challenge_id"] and item["title"]


def test_feed_district_filter(http, _clean):
    _seed_sync([_verified(district="Ranchi"), _verified(district="Dhanbad")])
    r = http.get("/api/v1/marketplace", params={"district": "Ranchi"})
    assert r.status_code == 200
    items = r.json()
    assert len(items) == 1
    assert items[0]["district"] == "Ranchi"
    r = http.get("/api/v1/marketplace", params={"district": "Nowhere"})
    assert r.json() == []


def test_feed_category_budget_filters(http, _clean):
    _seed_sync(
        [
            _verified(category="governance", escrow=5000),
            _verified(category="livelihood"),
        ]
    )
    r = http.get("/api/v1/marketplace", params={"category": "livelihood"})
    assert [i["category"] for i in r.json()] == ["livelihood"]
    r = http.get("/api/v1/marketplace", params={"budget_max": 1000})
    assert [i["category"] for i in r.json()] == ["livelihood"]
    r = http.get("/api/v1/marketplace", params={"budget_max": 10000})
    assert len(r.json()) == 2
    gov = [i for i in r.json() if i["category"] == "governance"][0]
    assert gov["escrow_total"] == 5000.0


def test_feed_validation(http, _clean):
    assert http.get("/api/v1/marketplace", params={"status": "bogus"}).status_code == 422
    assert http.get("/api/v1/marketplace", params={"limit": 25}).status_code == 422
    assert http.get("/api/v1/marketplace", params={"category": "bogus"}).status_code == 422


def test_claim_72h_window(http, _clean):
    (cid,) = _seed_sync([_verified()])
    r = http.post(f"/api/v1/marketplace/{cid}/claim", json={"claimer_id": "ngo-1"})
    assert r.status_code == 200
    body = r.json()
    assert body["challenge_id"] == cid
    assert body["claimer_id"] == "ngo-1"
    assert body["status"] == "active"
    claimed = datetime.fromisoformat(body["claimed_at"])
    expires = datetime.fromisoformat(body["expires_at"])
    delta_hours = (expires - claimed).total_seconds() / 3600
    assert 71 < delta_hours < 73


def test_duplicate_claim_409(http, _clean):
    (cid,) = _seed_sync([_verified()])
    first = http.post(f"/api/v1/marketplace/{cid}/claim", json={"claimer_id": "ngo-1"})
    assert first.status_code == 200
    second = http.post(
        f"/api/v1/marketplace/{cid}/claim", json={"claimer_id": "ngo-2"}
    )
    assert second.status_code == 409
    # Claimed challenges leave the default verified feed.
    assert http.get("/api/v1/marketplace").json() == []


def test_claim_non_verified_409_and_unknown_404(http, _clean):
    (pid,) = _seed_sync([{"status": "processing"}])
    r = http.post(
        f"/api/v1/marketplace/{pid}/claim", json={"claimer_id": "ngo-1"}
    )
    assert r.status_code == 409
    r = http.post(
        f"/api/v1/marketplace/{uuid.uuid4()}/claim", json={"claimer_id": "ngo-1"}
    )
    assert r.status_code == 404


@pytest.mark.asyncio
async def test_release_expired_claims(http, _clean):
    (cid,) = await _seed_async([_verified()])
    pool = await asyncpg.create_pool(TEST_DSN, min_size=1, max_size=1)
    try:
        async with pool.acquire() as conn:
            await conn.execute(
                "INSERT INTO claims (challenge_id, claimer_id, claimed_at, expires_at)"
                " VALUES ($1::uuid, $2, now() - interval '73 hours',"
                "  now() - interval '1 hour')",
                cid,
                "ngo-1",
            )
            await conn.execute(
                "UPDATE challenges SET status = 'claimed' WHERE id = $1::uuid", cid
            )
        released = await release_expired_claims(pool)
        async with pool.acquire() as conn:
            status = await conn.fetchval(
                "SELECT status FROM claims WHERE challenge_id = $1::uuid", cid
            )
            back = await conn.fetchval(
                "SELECT status FROM challenges WHERE id = $1::uuid", cid
            )
    finally:
        await pool.close()
    assert released == [cid]
    assert status == "expired"
    assert back == "verified"
