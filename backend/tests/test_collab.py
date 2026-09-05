"""RBAC + Kanban tests (mock JWT, isolated sicp_test DB)."""

import asyncio
import uuid

import asyncpg
import jwt
from conftest import TEST_DSN


def _login(http, user_id, role):
    r = http.post(
        "/api/v1/auth/mock-login", json={"user_id": user_id, "role": role}
    )
    assert r.status_code == 200, r.text
    return r.json()["token"]


def _auth(token):
    return {"Authorization": f"Bearer {token}"}


def _seed_challenge(status="verified", client_request_id=None):
    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchval(
                "INSERT INTO challenges"
                " (client_request_id, title, category, geom, district,"
                "  status, verifications)"
                " VALUES ($1, $2, 'governance',"
                "  ST_MakePoint(85.95, 23.66)::geography,"
                "  'Bokaro', $3, 2) RETURNING id",
                client_request_id or ("rbac-" + str(uuid.uuid4())),
                "RBAC board challenge",
                status,
            )
        finally:
            await conn.close()

    return str(asyncio.run(_go()))


def test_mock_login_returns_jwt_prof(http, _clean):
    token = _login(http, "prof-01", "prof")
    payload = jwt.decode(token, options={"verify_signature": False})
    assert payload["sub"] == "prof-01"
    assert payload["role"] == "prof"
    assert payload["verified"] is True
    assert "exp" in payload


def test_board_401_without_token(http, _clean):
    cid = _seed_challenge()
    assert http.get(f"/api/v1/collab/{cid}/board").status_code == 401
    assert (
        http.get(
            f"/api/v1/collab/{cid}/board", headers={"Authorization": "Bearer junk"}
        ).status_code
        == 401
    )


def test_board_403_citizen_not_owner(http, _clean):
    cid = _seed_challenge(client_request_id="rbac-someone-else")
    token = _login(http, "citizen-01", "citizen")
    r = http.get(f"/api/v1/collab/{cid}/board", headers=_auth(token))
    assert r.status_code == 403


def test_create_task_prof_201(http, _clean):
    cid = _seed_challenge()
    _login(http, "student-01", "student")  # assignee row must exist
    token = _login(http, "prof-01", "prof")
    r = http.post(
        f"/api/v1/collab/{cid}/tasks",
        json={"title": "Survey the site", "assignee": "student-01", "milestone_n": 1},
        headers=_auth(token),
    )
    assert r.status_code == 201, r.text
    board = http.get(f"/api/v1/collab/{cid}/board", headers=_auth(token)).json()
    assert board["role"] == "prof"
    assert [(t["title"], t["status"]) for t in board["tasks"]] == [
        ("Survey the site", "todo")
    ]
    assert board["tasks"][0]["milestone_n"] == 1
    assert board["tasks"][0]["position"] == 1000
    assert board["tasks"][0]["checklist"] == []


def test_create_task_csr_403(http, _clean):
    cid = _seed_challenge()
    token = _login(http, "csr-01", "csr")
    r = http.post(
        f"/api/v1/collab/{cid}/tasks",
        json={"title": "Try create"},
        headers=_auth(token),
    )
    assert r.status_code == 403


def test_move_task_todo_to_done_200(http, _clean):
    cid = _seed_challenge()
    prof = _login(http, "prof-01", "prof")
    task_id = http.post(
        f"/api/v1/collab/{cid}/tasks",
        json={"title": "Move me"},
        headers=_auth(prof),
    ).json()["task_id"]
    r = http.patch(
        f"/api/v1/collab/tasks/{task_id}/move",
        json={"status": "done", "position": 2000},
        headers=_auth(prof),
    )
    assert r.status_code == 200
    assert r.json() == {"ok": True, "task_id": task_id, "status": "done"}
    board = http.get(f"/api/v1/collab/{cid}/board", headers=_auth(prof)).json()
    assert board["tasks"][0]["status"] == "done"
    assert board["tasks"][0]["position"] == 2000


def test_move_broadcasts_redis_pub(http, _clean, monkeypatch):
    from app import redis_client as rc

    calls = []
    real_publish = rc.publish_event

    async def _spy(channel, event, client=None):
        calls.append((channel, event))
        return await real_publish(channel, event, client=client)

    monkeypatch.setattr(rc, "publish_event", _spy)
    cid = _seed_challenge()
    prof = _login(http, "prof-01", "prof")
    task_id = http.post(
        f"/api/v1/collab/{cid}/tasks",
        json={"title": "Broadcast me"},
        headers=_auth(prof),
    ).json()["task_id"]
    calls.clear()  # ignore the task_created broadcast
    r = http.patch(
        f"/api/v1/collab/tasks/{task_id}/move",
        json={"status": "doing"},
        headers=_auth(prof),
    )
    assert r.status_code == 200
    channels = [c for c, _ in calls]
    assert f"collab:{cid}" in channels
    assert f"challenge:{cid}" in channels
    moved = [e for c, e in calls if c == f"collab:{cid}"][0]
    assert moved["type"] == "task_moved"
    assert moved["status"] == "doing"


def test_users_list_returns_verified_for_picker(http, _clean):
    _login(http, "student-01", "student")
    token = _login(http, "prof-01", "prof")
    r = http.get("/api/v1/users", headers=_auth(token))
    assert r.status_code == 200
    ids = [u["id"] for u in r.json()]
    assert "prof-01" in ids
    assert "student-01" in ids
    assert http.get("/api/v1/users").status_code == 401
