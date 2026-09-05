"""Postgres live feed tests: audit filter, stats, WS broadcast on writes.

Flow under test: DB commit -> redis publish (challenge:{id} + audit:global)
-> in-process WS registry -> subscribed clients. No polling anywhere.
"""

import asyncio
import uuid

import asyncpg
from conftest import TEST_DSN


def _seed_challenge_sync(status="verified", district="Ranchi"):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return str(
                await conn.fetchval(
                    "INSERT INTO challenges"
                    " (client_request_id, title, category, geom,"
                    "  district, status, verifications, upvotes)"
                    " VALUES ($1, $2, 'governance',"
                    "  ST_MakePoint(85.43, 23.41)::geography,"
                    "  $3, $4, 2, 0) RETURNING id",
                    "live-seed-" + str(uuid.uuid4()),
                    "Broken handpump needs urgent repair work",
                    district,
                    status,
                )
            )
        finally:
            await conn.close()

    return asyncio.run(_go())


def _seed_audits_sync(cid, n, action="created"):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            for _ in range(n):
                await conn.execute(
                    "INSERT INTO audit_log"
                    " (challenge_id, actor_id, actor_type, action, payload)"
                    " VALUES ($1::uuid, 'citizen-anon', 'citizen', $2, '{}')",
                    cid,
                    action,
                )
        finally:
            await conn.close()

    asyncio.run(_go())


def _login(http, user_id, role):
    r = http.post(
        "/api/v1/auth/mock-login", json={"user_id": user_id, "role": role}
    )
    assert r.status_code == 200, r.text
    return r.json()["token"]


def test_audit_list_caps_at_default_50(http, _clean):
    cid = _seed_challenge_sync()
    _seed_audits_sync(cid, 55)
    r = http.get("/api/v1/audit")
    assert r.status_code == 200
    assert len(r.json()) == 50


def test_audit_filter_by_challenge_id(http, _clean):
    cid1 = _seed_challenge_sync()
    cid2 = _seed_challenge_sync(district="Gumla")
    _seed_audits_sync(cid1, 2, action="created")
    _seed_audits_sync(cid2, 3, action="quorum_reached")
    r = http.get(f"/api/v1/audit?challenge_id={cid1}")
    assert r.status_code == 200
    rows = r.json()
    assert len(rows) == 2
    assert {x["challenge_id"] for x in rows} == {cid1}
    assert http.get("/api/v1/audit?challenge_id=not-a-uuid").status_code == 400
    r = http.get(f"/api/v1/audit?challenge_id={uuid.uuid4()}")
    assert r.status_code == 200
    assert r.json() == []


def test_stats_returns_by_status(http, _clean):
    _seed_challenge_sync(status="verified", district="Ranchi")
    _seed_challenge_sync(status="verified", district="Gumla")
    _seed_challenge_sync(status="claimed", district="Ranchi")
    r = http.get("/api/v1/stats")
    assert r.status_code == 200
    body = r.json()
    assert body["total"] == 3
    assert body["by_status"] == {"verified": 2, "claimed": 1}
    districts = {d["district"]: d["count"] for d in body["by_district"]}
    assert districts == {"Ranchi": 2, "Gumla": 1}
    assert isinstance(body["ws_clients"], int)


def test_ws_broadcasts_on_task_move(http, _clean, monkeypatch):
    from app import redis_client as rc

    calls = []
    real_publish = rc.publish_event

    async def _spy(channel, event, client=None):
        calls.append((channel, event))
        return await real_publish(channel, event, client=client)

    monkeypatch.setattr(rc, "publish_event", _spy)
    cid = _seed_challenge_sync()
    prof = _login(http, "prof-01", "prof")
    headers = {"Authorization": f"Bearer {prof}"}
    task_id = http.post(
        f"/api/v1/collab/{cid}/tasks",
        json={"title": "Live me"},
        headers=headers,
    ).json()["task_id"]
    calls.clear()  # ignore the task_created broadcast
    assert (
        http.patch(
            f"/api/v1/collab/tasks/{task_id}/move",
            json={"status": "done"},
            headers=headers,
        ).status_code
        == 200
    )
    channels = [c for c, _ in calls]
    assert f"challenge:{cid}" in channels
    assert "audit:global" in channels


def test_challenge_page_receives_ws_update(http, _clean):
    cid = _seed_challenge_sync()
    prof = _login(http, "prof-01", "prof")
    headers = {"Authorization": f"Bearer {prof}"}
    with http.websocket_connect(f"/ws?channel=challenge:{cid}") as ws:
        task_id = http.post(
            f"/api/v1/collab/{cid}/tasks",
            json={"title": "Push me"},
            headers=headers,
        ).json()["task_id"]
        assert (
            http.patch(
                f"/api/v1/collab/tasks/{task_id}/move",
                json={"status": "done"},
                headers=headers,
            ).status_code
            == 200
        )
        msg = ws.receive_json()
        assert msg["channel"] == f"challenge:{cid}"
