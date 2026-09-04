"""Verification quorum tests (isolated sicp_test DB, fixtures in conftest)."""

import asyncio
import uuid
from unittest.mock import AsyncMock

import asyncpg
from conftest import TEST_DSN, _fetchrow_sync

from app import redis_client


def _seed_sync(status="awaiting_verify"):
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
                    "verify-seed-" + str(uuid.uuid4()),
                    "Broken handpump needs urgent repair work",
                    "governance",
                    85.43,
                    23.41,
                    "Ranchi",
                    status,
                    0,
                    0,
                )
            )
        finally:
            await conn.close()

    return asyncio.run(_go())


def _verify(http, cid, verifier_id, verifier_type="prof"):
    return http.post(
        "/api/v1/verifications",
        json={
            "challenge_id": cid,
            "verifier_id": verifier_id,
            "verifier_type": verifier_type,
        },
    )


def test_verify_once_stays_awaiting(http, _clean):
    cid = _seed_sync()
    r = _verify(http, cid, "prof-a")
    assert r.status_code == 201
    body = r.json()
    assert body == {
        "challenge_id": cid,
        "verifiers": 1,
        "status": "awaiting_verify",
    }
    assert _fetchrow_sync(
        "SELECT status FROM challenges WHERE id = $1::uuid", cid
    )["status"] == "awaiting_verify"


def test_verify_twice_flips_verified(http, _clean, monkeypatch):
    cid = _seed_sync()
    publish = AsyncMock(return_value=1)
    monkeypatch.setattr(redis_client, "publish_marketplace", publish)
    assert _verify(http, cid, "prof-a").status_code == 201
    publish.assert_not_awaited()
    r = _verify(http, cid, "student-b", "student")
    assert r.status_code == 201
    assert r.json() == {
        "challenge_id": cid,
        "verifiers": 2,
        "status": "verified",
    }
    publish.assert_awaited_once()
    event = publish.call_args.args[0]
    assert event["challenge_id"] == cid
    row = _fetchrow_sync(
        "SELECT status, verifications FROM challenges WHERE id = $1::uuid",
        cid,
    )
    assert row["status"] == "verified"
    assert row["verifications"] == 2
    assert _fetchrow_sync(
        "SELECT count(*) AS n FROM audit_log WHERE challenge_id = $1::uuid"
        " AND action = 'quorum_reached'",
        cid,
    )["n"] == 1


def test_verify_duplicate_409(http, _clean):
    cid = _seed_sync()
    assert _verify(http, cid, "prof-a").status_code == 201
    r = _verify(http, cid, "prof-a")
    assert r.status_code == 409


def test_verify_wrong_status_409(http, _clean):
    cid = _seed_sync(status="verified")
    r = _verify(http, cid, "prof-a")
    assert r.status_code == 409
    r = _verify(http, str(uuid.uuid4()), "prof-a")
    assert r.status_code == 404


def test_get_verifiers(http, _clean):
    cid = _seed_sync()
    assert _verify(http, cid, "prof-a").status_code == 201
    assert _verify(http, cid, "student-b", "student").status_code == 201
    r = http.get(f"/api/v1/verifications/{cid}")
    assert r.status_code == 200
    verifiers = r.json()
    assert [v["verifier_id"] for v in verifiers] == ["prof-a", "student-b"]
    assert [v["verifier_type"] for v in verifiers] == ["prof", "student"]
