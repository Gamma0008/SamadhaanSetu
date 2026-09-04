"""GET /api/v1/challenges tests (isolated sicp_test DB, fixtures in conftest)."""

import asyncio
import uuid

import asyncpg
import pytest
from conftest import TEST_DSN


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
                    s.get("title", "Seeded challenge for list tests"),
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

    return asyncio.run(_go())


def test_lists_all_statuses(http, _clean):
    _seed_sync(
        [
            {"status": "awaiting_verify", "district": "Gumla"},
            {"status": "verified", "district": "Ranchi"},
            {"status": "claimed", "district": "Dumka"},
        ]
    )
    r = http.get("/api/v1/challenges")
    assert r.status_code == 200
    body = r.json()
    assert len(body) == 3
    assert {i["status"] for i in body} == {
        "awaiting_verify",
        "verified",
        "claimed",
    }
    item = body[0]
    for key in (
        "challenge_id",
        "title",
        "district",
        "status",
        "verifications",
        "lat",
        "lon",
        "created_at",
    ):
        assert key in item


def test_status_filter(http, _clean):
    _seed_sync([{"status": "verified"}, {"status": "awaiting_verify"}])
    r = http.get("/api/v1/challenges?status=verified")
    assert r.status_code == 200
    assert [i["status"] for i in r.json()] == ["verified"]


def test_district_and_limit(http, _clean):
    _seed_sync(
        [
            {"status": "verified", "district": "Gumla"},
            {"status": "verified", "district": "Ranchi"},
        ]
    )
    r = http.get("/api/v1/challenges?district=Gumla")
    assert r.status_code == 200
    assert [i["district"] for i in r.json()] == ["Gumla"]
    r = http.get("/api/v1/challenges?limit=1")
    assert r.status_code == 200
    assert len(r.json()) == 1


def test_bad_status_422(http, _clean):
    r = http.get("/api/v1/challenges?status=bogus")
    assert r.status_code == 422
    r = http.get("/api/v1/challenges?limit=101")
    assert r.status_code == 422
