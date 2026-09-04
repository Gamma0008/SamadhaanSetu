"""Public audit trail tests (isolated sicp_test DB, fixtures in conftest)."""

import asyncio
import uuid

import asyncpg
from conftest import TEST_DSN


def _seed_sync():
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            cid = str(
                await conn.fetchval(
                    "INSERT INTO challenges"
                    " (client_request_id, title, category, geom,"
                    "  district, status, verifications, upvotes)"
                    " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography,"
                    "  $6, $7, $8, $9) RETURNING id",
                    "audit-seed-" + str(uuid.uuid4()),
                    "Broken handpump needs urgent repair work",
                    "governance",
                    85.43,
                    23.41,
                    "Ranchi",
                    "verified",
                    2,
                    0,
                )
            )
            await conn.execute(
                "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                " VALUES ($1::uuid, 'citizen-anon', 'citizen', 'created', '{\"district\": \"Ranchi\"}'),"
                " ($1::uuid, 'quorum', 'system', 'quorum_reached', '{\"verifiers\": 2}')",
                cid,
            )
            return cid
        finally:
            await conn.close()

    return asyncio.run(_go())


def test_get_audit_returns_ordered_rows(http, _clean):
    cid = _seed_sync()
    r = http.get(f"/api/v1/challenges/{cid}/audit")
    assert r.status_code == 200
    rows = r.json()
    assert [x["action"] for x in rows] == ["created", "quorum_reached"]
    assert rows[0]["actor_id"] == "citizen-anon"
    assert rows[0]["payload"] == {"district": "Ranchi"}


def test_get_audit_unknown_and_bad_id(http, _clean):
    r = http.get(f"/api/v1/challenges/{uuid.uuid4()}/audit")
    assert r.status_code == 404
    r = http.get("/api/v1/challenges/not-a-uuid/audit")
    assert r.status_code == 400


def test_list_audit_newest_first(http, _clean):
    cid = _seed_sync()
    r = http.get("/api/v1/audit")
    assert r.status_code == 200
    rows = r.json()
    assert len(rows) == 2
    assert rows[0]["challenge_id"] == cid
    assert rows[0]["created_at"] >= rows[1]["created_at"]
    assert {x["action"] for x in rows} == {"created", "quorum_reached"}
    assert rows[0]["actor_id"] in ("citizen-anon", "quorum")


def test_list_audit_limit(http, _clean):
    _seed_sync()
    r = http.get("/api/v1/audit?limit=1")
    assert r.status_code == 200
    assert len(r.json()) == 1


def test_list_audit_bad_limit_422(http, _clean):
    assert http.get("/api/v1/audit?limit=0").status_code == 422
    assert http.get("/api/v1/audit?limit=201").status_code == 422
