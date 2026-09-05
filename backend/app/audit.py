"""Public audit trail: read-only audit_log rows per challenge."""

import json
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException, Query

from .db import db_pool

router = APIRouter(prefix="/api/v1", tags=["audit"])


def _payload(raw):
    if raw is None:
        return None
    return json.loads(raw) if isinstance(raw, str) else dict(raw)


@router.get("/audit", status_code=200)
async def list_audit(
    limit: int = Query(default=50, ge=1, le=200),
    challenge_id: str | None = Query(default=None),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Global ledger feed: newest audit rows first (append-only, public).

    Optional ?challenge_id= narrows to one challenge (400 on bad UUID).
    Returns a bare list (not an envelope): the shipped /audit page and
    existing clients parse an array.
    """
    if challenge_id is not None:
        try:
            cid = str(UUID(challenge_id))
        except ValueError:
            raise HTTPException(status_code=400, detail="invalid challenge_id")
        rows = await pool.fetch(
            "SELECT challenge_id, action, actor_id, actor_type, payload, created_at"
            " FROM audit_log WHERE challenge_id = $1::uuid"
            " ORDER BY created_at DESC LIMIT $2",
            cid,
            limit,
        )
    else:
        rows = await pool.fetch(
            "SELECT challenge_id, action, actor_id, actor_type, payload, created_at"
            " FROM audit_log ORDER BY created_at DESC LIMIT $1",
            limit,
        )
    return [
        {
            "challenge_id": str(r["challenge_id"]),
            "action": r["action"],
            "actor_id": r["actor_id"],
            "actor_type": r["actor_type"],
            "payload": _payload(r["payload"]),
            "created_at": r["created_at"].isoformat(),
        }
        for r in rows
    ]


@router.get("/challenges/{challenge_id}/audit", status_code=200)
async def get_audit(
    challenge_id: str,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Ordered audit entries for one challenge (append-only, public)."""
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        exists = await conn.fetchval(
            "SELECT 1 FROM challenges WHERE id = $1::uuid", cid
        )
        if exists is None:
            raise HTTPException(status_code=404, detail="challenge not found")
        rows = await conn.fetch(
            "SELECT action, actor_id, actor_type, payload, created_at"
            " FROM audit_log WHERE challenge_id = $1::uuid"
            " ORDER BY created_at",
            cid,
        )
    return [
        {
            "action": r["action"],
            "actor_id": r["actor_id"],
            "actor_type": r["actor_type"],
            "payload": _payload(r["payload"]),
            "created_at": r["created_at"].isoformat(),
        }
        for r in rows
    ]
