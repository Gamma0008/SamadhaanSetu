"""Collaboration board: RBAC tasks per challenge.

Matrix: prof/student create + move; csr view-only (verified challenges);
citizen views only challenges they reported (client_request_id contains sub).
Every role needs verified=true from the token.
"""

import json
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field

from . import redis_client
from .auth import get_current_user
from .db import db_pool

router = APIRouter(prefix="/api/v1", tags=["collab"])


@router.get("/users", status_code=200)
async def list_users(
    user: dict = Depends(get_current_user),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Assignee picker source: verified users only, ordered by id."""
    if not user.get("verified"):
        raise HTTPException(status_code=403, detail="unverified user")
    async with pool.acquire() as conn:
        rows = await conn.fetch(
            "SELECT id, role, district FROM users WHERE verified = true ORDER BY id"
        )
    return [
        {"id": r["id"], "role": r["role"], "district": r["district"]} for r in rows
    ]


class TaskCreateReq(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    assignee: str | None = Field(default=None, max_length=128)
    milestone_n: int | None = Field(default=None, ge=1, le=3)
    checklist: list[str] | None = Field(default=None)


class TaskMoveReq(BaseModel):
    status: str = Field(pattern="^(todo|doing|done)$")
    position: float | None = Field(default=None)


def _row_to_task(r) -> dict:
    import json as _json

    raw = r["checklist"]
    checklist = _json.loads(raw) if isinstance(raw, str) else list(raw or [])
    return {
        "task_id": str(r["id"]),
        "challenge_id": str(r["challenge_id"]),
        "title": r["title"],
        "status": r["status"],
        "assignee": r["assignee"],
        "created_by": r["created_by"],
        "position": float(r["position"] or 0),
        "checklist": checklist,
        "milestone_n": r["milestone_n"],
        "created_at": r["created_at"].isoformat(),
    }


async def _challenge_or_404(conn, challenge_id: str) -> dict:
    row = await conn.fetchrow(
        "SELECT id, status, client_request_id FROM challenges WHERE id = $1::uuid",
        challenge_id,
    )
    if row is None:
        raise HTTPException(status_code=404, detail="challenge not found")
    return row


def _authorize_view(user: dict, challenge: dict) -> None:
    if not user.get("verified"):
        raise HTTPException(status_code=403, detail="unverified user")
    if user["role"] == "citizen":
        if user["sub"] not in (challenge["client_request_id"] or ""):
            raise HTTPException(status_code=403, detail="citizens see own reports only")
    if user["role"] == "csr" and challenge["status"] != "verified":
        raise HTTPException(status_code=403, detail="csr sees verified challenges only")


@router.get("/collab/{challenge_id}/board", status_code=200)
async def get_board(
    challenge_id: str,
    user: dict = Depends(get_current_user),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Tasks for one challenge, newest last; role echoed for UI gating."""
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        challenge = await _challenge_or_404(conn, cid)
        _authorize_view(user, challenge)
        rows = await conn.fetch(
            "SELECT id, challenge_id, title, status, assignee, created_by,"
            " position, checklist, milestone_n, created_at"
            " FROM tasks WHERE challenge_id = $1::uuid"
            " ORDER BY position, created_at",
            cid,
        )
    return {
        "challenge_id": cid,
        "role": user["role"],
        "tasks": [_row_to_task(r) for r in rows],
    }


@router.post("/collab/{challenge_id}/tasks", status_code=201)
async def create_task(
    challenge_id: str,
    req: TaskCreateReq,
    user: dict = Depends(get_current_user),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """prof/student create tasks (csr claims, never creates)."""
    if user["role"] not in ("prof", "student"):
        raise HTTPException(status_code=403, detail="only prof/student create tasks")
    if not user.get("verified"):
        raise HTTPException(status_code=403, detail="unverified user")
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        await _challenge_or_404(conn, cid)
        await conn.execute(
            "INSERT INTO users (id, role, verified) VALUES ($1, 'student', true)"
            " ON CONFLICT (id) DO NOTHING",
            user["sub"],
        )
        if req.assignee is not None:
            exists = await conn.fetchval(
                "SELECT 1 FROM users WHERE id = $1", req.assignee
            )
            if exists is None:
                raise HTTPException(status_code=422, detail="unknown assignee")
        row = await conn.fetchrow(
            "INSERT INTO tasks (challenge_id, title, assignee, created_by,"
            " position, checklist, milestone_n)"
            " VALUES ($1::uuid, $2, $3, $4,"
            "  COALESCE((SELECT MAX(position) FROM tasks"
            "   WHERE challenge_id = $1::uuid AND status = 'todo'), 0) + 1000,"
            "  $5::jsonb, $6)"
            " RETURNING id",
            cid,
            req.title,
            req.assignee,
            user["sub"],
            json.dumps(req.checklist or []),
            req.milestone_n,
        )
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            user["sub"],
            "user",
            "task_created",
            json.dumps({"task_id": str(row["id"]), "title": req.title}),
        )
    try:
        await redis_client.publish_event(
            f"collab:{cid}",
            {
                "type": "task_created",
                "challenge_id": cid,
                "task_id": str(row["id"]),
            },
        )
        await redis_client.publish_event(
            redis_client.AUDIT_CHANNEL,
            {"type": "task_created", "challenge_id": cid},
        )
    except Exception:
        pass  # WS is best-effort; the row is committed
    return {"task_id": str(row["id"])}


@router.patch("/collab/tasks/{task_id}/move", status_code=200)
async def move_task(
    task_id: str,
    req: TaskMoveReq,
    user: dict = Depends(get_current_user),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Move a task todo->doing->done (any verified non-citizen role)."""
    if not user.get("verified"):
        raise HTTPException(status_code=403, detail="unverified user")
    if user["role"] == "citizen":
        raise HTTPException(status_code=403, detail="citizens cannot move tasks")
    try:
        tid = str(UUID(task_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid task_id")
    async with pool.acquire() as conn:
        cid = await conn.fetchval(
            "SELECT challenge_id FROM tasks WHERE id = $1::uuid", tid
        )
        if cid is None:
            raise HTTPException(status_code=404, detail="task not found")
        status = await conn.fetchval(
            "UPDATE tasks SET status = $1::task_status,"
            " position = COALESCE($2, position) WHERE id = $3::uuid"
            " RETURNING status",
            req.status,
            req.position,
            tid,
        )
        if status is None:
            raise HTTPException(status_code=404, detail="task not found")
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            str(cid),
            user["sub"],
            "user",
            "task_moved",
            json.dumps({"task_id": tid, "status": req.status}),
        )
    try:
        await redis_client.publish_event(
            f"collab:{cid}",
            {
                "type": "task_moved",
                "challenge_id": str(cid),
                "task_id": tid,
                "status": req.status,
            },
        )
        await redis_client.publish_event(
            f"challenge:{cid}", {"type": "milestone_progress"}
        )
        await redis_client.publish_event(
            redis_client.AUDIT_CHANNEL,
            {"type": "task_moved", "challenge_id": str(cid)},
        )
    except Exception:
        pass  # WS is best-effort; the move is committed
    return {"ok": True, "task_id": tid, "status": status}
