"""CSR/NGO escrow: lock milestone funds on claimed challenges.

Decentralized via Postgres (escrow row + audit_log), not blockchain.
A challenge must be status='claimed' with an active claim by the same
funder before funds can be locked; locking flips it to 'funded'.
"""

import json
import logging
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException

from . import redis_client
from . import shovel
from .db import db_pool
from .schemas import EscrowReq

log = logging.getLogger("samadhaansetu.escrow")

router = APIRouter(prefix="/api/v1", tags=["escrow"])

ESCROW_CHANNEL = "marketplace:escrow_locked"


@router.post("/escrow", status_code=201)
async def create_escrow(
    req: EscrowReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Lock funder money in milestones; challenge claimed -> funded."""
    cid = str(req.challenge_id)
    async with pool.acquire() as conn:
        # 1. Challenge must exist and be claimed by this funder.
        challenge = await conn.fetchrow(
            "SELECT id, status FROM challenges WHERE id = $1::uuid", cid
        )
        if challenge is None:
            raise HTTPException(status_code=404, detail="challenge not found")
        taken = await conn.fetchval(
            "SELECT 1 FROM escrow WHERE challenge_id = $1::uuid", cid
        )
        if taken is not None:
            raise HTTPException(
                status_code=409, detail="escrow already locked"
            )
        claim = await conn.fetchrow(
            "SELECT claimer_id FROM claims"
            " WHERE challenge_id = $1::uuid AND status = 'active'",
            cid,
        )
        if claim is None or challenge["status"] != "claimed":
            raise HTTPException(
                status_code=404, detail="challenge is not claimed"
            )
        if claim["claimer_id"] != req.funder_id:
            raise HTTPException(
                status_code=403, detail="only the claimer can lock escrow"
            )
        # 2. Milestones must split exactly 100%.
        milestones = [m.model_dump() for m in req.milestones]
        if abs(sum(m["pct"] for m in milestones) - 100) > 1e-9:
            raise HTTPException(
                status_code=422, detail="milestone pct must sum to 100"
            )
        # 3. Lock the funds (numeric amount, never float in SQL).
        row = await conn.fetchrow(
            "INSERT INTO escrow (challenge_id, funder_id, amount, milestones)"
            " VALUES ($1::uuid, $2, $3::numeric, $4::jsonb)"
            " RETURNING id, locked_at",
            cid,
            req.funder_id,
            str(req.amount),
            json.dumps(milestones),
        )
        # 4. claimed -> funded.
        await conn.execute(
            "UPDATE challenges SET status = 'funded' WHERE id = $1::uuid", cid
        )
        # 5. Append audit row.
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            req.funder_id,
            "ngo",
            "escrow_locked",
            json.dumps(
                {"amount": float(req.amount), "milestones": milestones}
            ),
        )
    # 6. Notify the feed (failure-tolerant, like claims).
    event = {
        "type": "escrow_locked",
        "challenge_id": cid,
        "funder_id": req.funder_id,
        "amount": float(req.amount),
    }
    try:
        await redis_client.publish_event(ESCROW_CHANNEL, event)
        await redis_client.publish_event(f"challenge:{cid}", event)
        await redis_client.publish_event(redis_client.AUDIT_CHANNEL, event)
        await shovel.maybe_forward(ESCROW_CHANNEL, event)
    except Exception as e:
        log.warning("escrow publish failed: %s", type(e).__name__)
    return {
        "escrow_id": str(row["id"]),
        "challenge_id": cid,
        "funder_id": req.funder_id,
        "amount": float(req.amount),
        "milestones": milestones,
        "released": False,
        "locked_at": row["locked_at"].isoformat(),
    }


@router.get("/escrow/{challenge_id}", status_code=200)
async def get_escrow(
    challenge_id: str,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Return the locked escrow (with milestones json) for a challenge."""
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        row = await conn.fetchrow(
            "SELECT id, challenge_id, funder_id, amount, milestones,"
            " released, locked_at FROM escrow WHERE challenge_id = $1::uuid",
            cid,
        )
    if row is None:
        raise HTTPException(status_code=404, detail="escrow not found")
    milestones = row["milestones"]
    if isinstance(milestones, str):
        milestones = json.loads(milestones)
    return {
        "escrow_id": str(row["id"]),
        "challenge_id": str(row["challenge_id"]),
        "funder_id": row["funder_id"],
        "amount": float(row["amount"]),
        "milestones": milestones,
        "released": row["released"],
        "locked_at": row["locked_at"].isoformat(),
    }
