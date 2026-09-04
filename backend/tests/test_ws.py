"""WebSocket feed tests: connect, broadcast, two-client fan-out, quorum live.

Publish is triggered over HTTP (POST /ws/test, POST /verifications) so no
portal-loop plumbing is needed: events sit in the registry queue until the
test thread receives them.
"""

import asyncio
import uuid

import asyncpg
from conftest import TEST_DSN


def _seed_awaiting_sync():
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
                    "ws-seed-" + str(uuid.uuid4()),
                    "Broken handpump needs urgent repair work",
                    "governance",
                    85.43,
                    23.41,
                    "Ranchi",
                    "awaiting_verify",
                    0,
                    0,
                )
            )
        finally:
            await conn.close()

    return asyncio.run(_go())


def test_ws_receives_publish(http, _clean):
    with http.websocket_connect("/ws") as ws:
        r = http.get("/ws/test")
        assert r.status_code == 200
        assert r.json()["ok"] is True
        msg = ws.receive_json()
        assert msg["channel"] == "marketplace:new_verified"
        assert msg["event"]["type"] == "test"


def test_ws_two_clients_same_broadcast(http, _clean):
    with http.websocket_connect("/ws") as ws1:
        with http.websocket_connect("/ws") as ws2:
            # Client heartbeats are ignored; the feed keeps flowing.
            ws1.send_text("ping")
            http.get("/ws/test")
            first = ws1.receive_json()
            second = ws2.receive_json()
            assert first == second
            assert first["event"]["type"] == "test"


def test_ws_receives_quorum_reached(http, _clean):
    cid = _seed_awaiting_sync()
    with http.websocket_connect("/ws") as ws:
        assert (
            http.post(
                "/api/v1/verifications",
                json={
                    "challenge_id": cid,
                    "verifier_id": "prof-a",
                    "verifier_type": "prof",
                },
            ).status_code
            == 201
        )
        assert (
            http.post(
                "/api/v1/verifications",
                json={
                    "challenge_id": cid,
                    "verifier_id": "student-b",
                    "verifier_type": "student",
                },
            ).status_code
            == 201
        )
        msg = ws.receive_json()
        assert msg["channel"] == "marketplace:new_verified"
        assert msg["event"] == {
            "type": "quorum_reached",
            "challenge_id": cid,
            "verifiers": 2,
        }
