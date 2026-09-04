"""Escrow lock tests (isolated sicp_test DB, fixtures in conftest)."""

import asyncio
import uuid

import asyncpg
from conftest import TEST_DSN, _fetchrow_sync


def _seed_sync(status="verified"):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return str(
                await conn.fetchval(
                    "INSERT INTO challenges"
                    " (client_request_id, title, category, geom,"
                    "  district, status, verifications, upvotes)"
                    " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography,"
                    "  $6, $7, $8, $9) RETURNING id",
                    "escrow-seed-" + str(uuid.uuid4()),
                    "Mahua cold storage for Gumla village",
                    "livelihood",
                    84.54,
                    23.04,
                    "Gumla",
                    status,
                    2,
                    0,
                )
            )
        finally:
            await conn.close()

    return asyncio.run(_go())


def _milestones(pcts=(30, 40, 30)):
    titles = ("Start", "Proof", "Confirm")
    return [
        {"n": i + 1, "pct": p, "title": t}
        for i, (p, t) in enumerate(zip(pcts, titles))
    ]


def _body(cid, funder="ngo-tata-trust-01", amount=300000, pcts=(30, 40, 30)):
    return {
        "challenge_id": cid,
        "funder_id": funder,
        "amount": amount,
        "milestones": _milestones(pcts),
    }


def _claim(http, cid, claimer="ngo-tata-trust-01"):
    r = http.post(
        f"/api/v1/marketplace/{cid}/claim", json={"claimer_id": claimer}
    )
    assert r.status_code == 200
    return r.json()


def test_create_escrow_201(http, _clean):
    cid = _seed_sync()
    _claim(http, cid)
    r = http.post("/api/v1/escrow", json=_body(cid))
    assert r.status_code == 201
    body = r.json()
    assert body["challenge_id"] == cid
    assert body["funder_id"] == "ngo-tata-trust-01"
    assert body["amount"] == 300000
    assert body["released"] is False
    assert [m["pct"] for m in body["milestones"]] == [30, 40, 30]
    assert _fetchrow_sync(
        "SELECT status FROM challenges WHERE id = $1::uuid", cid
    )["status"] == "funded"
    assert _fetchrow_sync(
        "SELECT action FROM audit_log WHERE challenge_id = $1::uuid"
        " ORDER BY created_at DESC LIMIT 1",
        cid,
    )["action"] == "escrow_locked"


def test_escrow_sum_not_100_422(http, _clean):
    cid = _seed_sync()
    _claim(http, cid)
    r = http.post("/api/v1/escrow", json=_body(cid, pcts=(30, 30, 30)))
    assert r.status_code == 422


def test_escrow_not_claimed_404(http, _clean):
    cid = _seed_sync()
    r = http.post("/api/v1/escrow", json=_body(cid))
    assert r.status_code == 404


def test_escrow_funder_mismatch_403(http, _clean):
    cid = _seed_sync()
    _claim(http, cid, claimer="ngo-a")
    r = http.post("/api/v1/escrow", json=_body(cid, funder="ngo-b"))
    assert r.status_code == 403


def test_escrow_duplicate_409(http, _clean):
    cid = _seed_sync()
    _claim(http, cid)
    assert http.post("/api/v1/escrow", json=_body(cid)).status_code == 201
    r = http.post("/api/v1/escrow", json=_body(cid))
    assert r.status_code == 409


def test_get_escrow(http, _clean):
    cid = _seed_sync()
    _claim(http, cid)
    assert http.post("/api/v1/escrow", json=_body(cid)).status_code == 201
    r = http.get(f"/api/v1/escrow/{cid}")
    assert r.status_code == 200
    body = r.json()
    assert body["challenge_id"] == cid
    assert body["amount"] == 300000
    assert [m["pct"] for m in body["milestones"]] == [30, 40, 30]
    assert sum(m["pct"] for m in body["milestones"]) == 100
