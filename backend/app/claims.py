"""NGO/CSR claims: 72h exclusive window on verified challenges."""

import json
import logging
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException

from . import redis_client
from . import shovel
from .db import db_pool
from .schemas import ClaimReq

log = logging.getLogger("samadhaansetu.claims")

router = APIRouter(prefix="/api/v1", tags=["marketplace"])

CLAIMED_CHANNEL = "marketplace:claimed"


async def release_expired_claims(pool: asyncpg.Pool) -> list[str]:
    """Auto-release cron helper: expire stale claims, free the challenges.

    Returns the challenge ids that were released back to 'verified'.
    Run on a schedule with e.g.:
      SELECT * FROM claims WHERE expires_at < now() AND status = 'active';
    """
    async with pool.acquire() as conn:
        rows = await conn.fetch(
            "UPDATE claims SET status = 'expired'"
            " WHERE expires_at < now() AND status = 'active'"
            " RETURNING challenge_id"
        )
        released = [str(r["challenge_id"]) for r in rows]
        if released:
            await conn.execute(
                "UPDATE challenges SET status = 'verified'"
                " WHERE id = ANY($1::uuid[]) AND status = 'claimed'",
                released,
            )
    return released


@router.post("/marketplace/{challenge_id}/claim", status_code=200)
async def claim_challenge(
    challenge_id: str,
    req: ClaimReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Claim a verified challenge: 72h exclusive window for the claimer."""
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        challenge = await conn.fetchrow(
            "SELECT id, status FROM challenges WHERE id = $1::uuid", cid
        )
        if challenge is None:
            raise HTTPException(status_code=404, detail="challenge not found")
        if challenge["status"] != "verified":
            raise HTTPException(
                status_code=409,
                detail=f"only verified challenges can be claimed (status={challenge['status']})",
            )
        taken = await conn.fetchval(
            "SELECT 1 FROM claims WHERE challenge_id = $1::uuid AND status = 'active'",
            cid,
        )
        if taken is not None:
            raise HTTPException(
                status_code=409, detail="challenge already claimed"
            )
        claim = await conn.fetchrow(
            "INSERT INTO claims (challenge_id, claimer_id)"
            " VALUES ($1::uuid, $2)"
            " RETURNING claimer_id, claimed_at, expires_at, status",
            cid,
            req.claimer_id,
        )
        await conn.execute(
            "UPDATE challenges SET status = 'claimed' WHERE id = $1::uuid", cid
        )
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            req.claimer_id,
            "ngo",
            "claimed",
            json.dumps({"expires_at": claim["expires_at"].isoformat()}),
        )
    event = {
        "type": "claimed",
        "challenge_id": cid,
        "claimer_id": req.claimer_id,
    }
    try:
        await redis_client.publish_event(CLAIMED_CHANNEL, event)
        await redis_client.publish_event(f"challenge:{cid}", event)
        await redis_client.publish_event(redis_client.AUDIT_CHANNEL, event)
        await shovel.maybe_forward(CLAIMED_CHANNEL, event)
    except Exception as e:
        log.warning("claim publish failed: %s", type(e).__name__)
    return {
        "challenge_id": cid,
        "claimer_id": claim["claimer_id"],
        "status": claim["status"],
        "claimed_at": claim["claimed_at"].isoformat(),
        "expires_at": claim["expires_at"].isoformat(),
    }
