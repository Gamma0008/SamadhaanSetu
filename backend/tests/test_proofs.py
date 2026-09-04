"""Milestone proof tests: 500m geo fence, presign, audit distance."""

import asyncio
import json
import uuid
from unittest.mock import MagicMock

import asyncpg
import pytest
from conftest import TEST_DSN

from app import r2 as r2_mod

OSM_GUMLA = {
    "place_id": 2,
    "lat": "23.04",
    "lon": "84.54",
    "display_name": "Gumla, Jharkhand, India",
    "address": {"county": "Gumla", "state": "Jharkhand", "country": "India"},
}

GUMLA_LAT, GUMLA_LON = 23.04, 84.54
# ~15m from the challenge: inside the 500m fence.
NEAR_LAT, NEAR_LON = 23.0401, 84.5401
# Ranchi: ~100km away, far outside the fence.
FAR_LAT, FAR_LON = 23.41, 85.43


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
                    "proof-seed-" + str(uuid.uuid4()),
                    "Mahua cold storage for Gumla village",
                    "livelihood",
                    GUMLA_LON,
                    GUMLA_LAT,
                    "Gumla",
                    "funded",
                    2,
                    0,
                )
            )
            eid = str(
                await conn.fetchval(
                    "INSERT INTO escrow (challenge_id, funder_id, amount, milestones)"
                    " VALUES ($1::uuid, $2, $3, $4::jsonb) RETURNING id",
                    cid,
                    "ngo-tata-trust-01",
                    300000,
                    json.dumps(
                        [
                            {"n": 1, "pct": 30, "title": "Start"},
                            {"n": 2, "pct": 40, "title": "Proof"},
                            {"n": 3, "pct": 30, "title": "Confirm"},
                        ]
                    ),
                )
            )
            return cid, eid
        finally:
            await conn.close()

    return asyncio.run(_go())


def _distance_sync(lat, lon):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchval(
                "SELECT ST_Distance(ST_MakePoint($1, $2)::geography,"
                " ST_MakePoint($3, $4)::geography)",
                lon,
                lat,
                GUMLA_LON,
                GUMLA_LAT,
            )
        finally:
            await conn.close()

    return asyncio.run(_go())


def test_proof_within_500m_201(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_GUMLA)
    cid, eid = _seed_sync()
    assert _distance_sync(NEAR_LAT, NEAR_LON) < 500
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 1,
            "lat": NEAR_LAT,
            "lon": NEAR_LON,
            "media_key": f"challenges/{cid}/milestones/1.jpg",
        },
    )
    assert r.status_code == 201
    body = r.json()
    assert body["n"] == 1
    assert body["verified"] is True  # milestone 1 auto-verifies
    assert body["proof_district"] == "Gumla"
    assert body["distance_m"] < 500
    assert body["media_key"] == f"challenges/{cid}/milestones/1.jpg"
    # Escrow row itself carries the proof (jsonb round-trip).
    stored = _escrow_milestones_sync(eid)
    assert stored[0]["proof_key"] == f"challenges/{cid}/milestones/1.jpg"
    assert stored[0]["verified"] is True
    assert stored[1].get("proof_key") is None


def _escrow_milestones_sync(eid):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchval(
                "SELECT milestones FROM escrow WHERE id = $1::uuid", eid
            )
        finally:
            await conn.close()

    stored = asyncio.run(_go())
    return json.loads(stored) if isinstance(stored, str) else stored


def test_proof_outside_500m_422(http, _clean):
    cid, eid = _seed_sync()
    assert _distance_sync(FAR_LAT, FAR_LON) > 50_000  # ~100km, sanity
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 1,
            "lat": FAR_LAT,
            "lon": FAR_LON,
            "media_key": f"challenges/{cid}/milestones/1.jpg",
        },
    )
    assert r.status_code == 422
    assert "proof too far" in r.json()["detail"]
    assert "> 500m" in r.json()["detail"]


def test_proof_presign(http, _clean, monkeypatch):
    _, eid = _seed_sync()
    mock = MagicMock()

    def _fake_presign(OperationName, Params=None, ExpiresIn=None):
        assert OperationName == "put_object"
        return (
            f"https://test.r2.dev/{Params['Key']}"
            f"?X-Amz-Expires={ExpiresIn}&X-Amz-Signature=abc123"
        )

    mock.generate_presigned_url.side_effect = _fake_presign
    monkeypatch.setattr(r2_mod, "r2", mock)
    r = http.post(f"/api/v1/milestones/{eid}/presign", json={"n": 1})
    assert r.status_code == 200
    body = r.json()
    assert "r2.dev" in body["upload_url"]
    assert "milestones/1.jpg" in body["upload_url"]
    assert body["media_key"].endswith("milestones/1.jpg")
    _, kwargs = mock.generate_presigned_url.call_args
    assert kwargs["Params"]["Key"] == body["media_key"]
    assert kwargs["ExpiresIn"] == 3600


def test_proof_wrong_escrow_404(http, _clean):
    r = http.post(
        f"/api/v1/escrow/{uuid.uuid4()}/proof",
        json={"n": 1, "lat": NEAR_LAT, "lon": NEAR_LON, "media_key": "x"},
    )
    assert r.status_code == 404
    r = http.post(
        "/api/v1/escrow/not-a-uuid/proof",
        json={"n": 1, "lat": NEAR_LAT, "lon": NEAR_LON, "media_key": "x"},
    )
    assert r.status_code == 404


def test_proof_unfunded_409(http, _clean):
    cid, eid = _seed_sync()
    import asyncpg as _asyncpg

    async def _unfund():
        conn = await _asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            await conn.execute(
                "UPDATE challenges SET status = 'claimed' WHERE id = $1::uuid",
                cid,
            )
        finally:
            await conn.close()

    asyncio.run(_unfund())
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 1,
            "lat": NEAR_LAT,
            "lon": NEAR_LON,
            "media_key": f"challenges/{cid}/milestones/1.jpg",
        },
    )
    assert r.status_code == 409


def test_proof_bad_milestone_and_key_422(http, _clean):
    cid, eid = _seed_sync()
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 9,
            "lat": NEAR_LAT,
            "lon": NEAR_LON,
            "media_key": f"challenges/{cid}/milestones/9.jpg",
        },
    )
    assert r.status_code == 422
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 1,
            "lat": NEAR_LAT,
            "lon": NEAR_LON,
            "media_key": "someone-else/1.jpg",
        },
    )
    assert r.status_code == 422


def test_proof_presign_bad_milestone_422(http, _clean):
    _, eid = _seed_sync()
    r = http.post(f"/api/v1/milestones/{eid}/presign", json={"n": 9})
    assert r.status_code == 422


def test_audit_distance(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_GUMLA)
    cid, eid = _seed_sync()
    r = http.post(
        f"/api/v1/escrow/{eid}/proof",
        json={
            "n": 1,
            "lat": NEAR_LAT,
            "lon": NEAR_LON,
            "media_key": f"challenges/{cid}/milestones/1.jpg",
        },
    )
    assert r.status_code == 201

    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchrow(
                "SELECT payload FROM audit_log"
                " WHERE challenge_id = $1::uuid AND action = 'milestone_proof'",
                cid,
            )
        finally:
            await conn.close()

    payload = json.loads(asyncio.run(_go())["payload"])
    assert payload["n"] == 1
    assert isinstance(payload["distance_m"], float)
    assert payload["distance_m"] < 500
    assert payload["district"] == "Gumla"
    assert payload["media_key"] == f"challenges/{cid}/milestones/1.jpg"
