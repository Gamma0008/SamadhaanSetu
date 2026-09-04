"""Citizen confirm tests: 2-of-N nearby confirms release milestones."""

import asyncio
import json
import uuid

import asyncpg
from conftest import TEST_DSN, _fetchrow_sync

GUMLA_LAT, GUMLA_LON = 23.04, 84.54
NEAR_A = (23.0401, 84.5401)  # ~15m, inside the 500m fence
NEAR_B = (23.0399, 84.5399)  # ~15m, second citizen
FAR = (23.41, 85.43)  # Ranchi, ~100km outside the fence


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
                    "confirm-seed-" + str(uuid.uuid4()),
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
                            {
                                "n": 1,
                                "pct": 30,
                                "title": "Start",
                                "proof_key": f"challenges/{cid}/milestones/1.jpg",
                            },
                            {
                                "n": 2,
                                "pct": 40,
                                "title": "Proof",
                                "proof_key": f"challenges/{cid}/milestones/2.jpg",
                            },
                            {
                                "n": 3,
                                "pct": 30,
                                "title": "Confirm",
                                "proof_key": f"challenges/{cid}/milestones/3.jpg",
                            },
                        ]
                    ),
                )
            )
            return cid, eid
        finally:
            await conn.close()

    return asyncio.run(_go())


def _confirm(http, eid, n, confirmer_id, latlon):
    lat, lon = latlon
    return http.post(
        f"/api/v1/escrow/{eid}/confirm",
        json={
            "milestone_n": n,
            "confirmer_id": confirmer_id,
            "lat": lat,
            "lon": lon,
        },
    )


def _milestones_sync(eid):
    row = _fetchrow_sync(
        "SELECT milestones FROM escrow WHERE id = $1::uuid", eid
    )
    raw = row["milestones"]
    return json.loads(raw) if isinstance(raw, str) else raw


def test_confirm_once_not_released(http, _clean):
    _, eid = _seed_sync()
    r = _confirm(http, eid, 2, "citizen-a", NEAR_A)
    assert r.status_code == 201
    body = r.json()
    assert body == {
        "escrow_id": eid,
        "challenge_id": body["challenge_id"],
        "milestone_n": 2,
        "confirms": 1,
        "verified": False,
        "released": False,
        "status": "funded",
    }
    assert _milestones_sync(eid)[1].get("verified") is not True


def test_confirm_twice_released(http, _clean):
    _, eid = _seed_sync()
    assert _confirm(http, eid, 2, "citizen-a", NEAR_A).status_code == 201
    r = _confirm(http, eid, 2, "citizen-b", NEAR_B)
    assert r.status_code == 201
    body = r.json()
    assert body["confirms"] == 2
    assert body["verified"] is True
    assert body["released"] is True
    assert _milestones_sync(eid)[1]["verified"] is True
    row = _fetchrow_sync(
        "SELECT payload FROM audit_log WHERE action = 'milestone_released'"
    )
    payload = json.loads(row["payload"])
    assert payload["n"] == 2
    assert payload["confirms"] == 2
    assert payload["distance_m"] < 500


def test_confirm_far_422(http, _clean):
    _, eid = _seed_sync()
    r = _confirm(http, eid, 2, "citizen-a", FAR)
    assert r.status_code == 422
    assert "too far" in r.json()["detail"]


def test_confirm_duplicate_409(http, _clean):
    _, eid = _seed_sync()
    assert _confirm(http, eid, 2, "citizen-a", NEAR_A).status_code == 201
    r = _confirm(http, eid, 2, "citizen-a", NEAR_B)
    assert r.status_code == 409


def test_all_3_milestones_completed(http, _clean):
    cid, eid = _seed_sync()
    for n in (1, 2, 3):
        assert _confirm(http, eid, n, "citizen-a", NEAR_A).status_code == 201
        r = _confirm(http, eid, n, "citizen-b", NEAR_B)
        assert r.status_code == 201
        assert r.json()["verified"] is True
    assert all(m["verified"] for m in _milestones_sync(eid))
    assert _fetchrow_sync(
        "SELECT status FROM challenges WHERE id = $1::uuid", cid
    )["status"] == "completed"
    r = http.get(f"/api/v1/escrow/{eid}/confirms")
    assert r.status_code == 200
    assert len(r.json()) == 6
