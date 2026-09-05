"""University/citizen verification quorum: 2 distinct verifiers flip a
challenge from awaiting_verify to verified.

No officer, no blockchain: quorum is rows in the verifications table
(PK challenge_id + verifier_id), counted in Postgres. Reaching quorum
publishes the challenge to the marketplace feed channel.
"""

import json
import logging
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException

from . import redis_client
from . import shovel
from .db import db_pool
from .schemas import VerifyReq

log = logging.getLogger("samadhaansetu.verifications")

router = APIRouter(prefix="/api/v1", tags=["verifications"])

QUORUM = 2


@router.post("/verifications", status_code=201)
async def add_verification(
    req: VerifyReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Record one verifier; second distinct verifier reaches quorum."""
    cid = str(req.challenge_id)
    async with pool.acquire() as conn:
        # 1. Challenge must exist and be awaiting verification.
        challenge = await conn.fetchrow(
            "SELECT id, status FROM challenges WHERE id = $1::uuid", cid
        )
        if challenge is None:
            raise HTTPException(status_code=404, detail="challenge not found")
        if challenge["status"] != "awaiting_verify":
            raise HTTPException(
                status_code=409,
                detail=f"challenge is not awaiting verification (status={challenge['status']})",
            )
        # 2. One row per verifier (PK): conflict means duplicate.
        inserted = await conn.fetchrow(
            "INSERT INTO verifications (challenge_id, verifier_id, verifier_type)"
            " VALUES ($1::uuid, $2, $3)"
            " ON CONFLICT DO NOTHING RETURNING verifier_id",
            cid,
            req.verifier_id,
            req.verifier_type,
        )
        if inserted is None:
            raise HTTPException(
                status_code=409, detail="verifier already confirmed"
            )
        # 3. Append audit row.
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            req.verifier_id,
            req.verifier_type,
            "verified",
            json.dumps({"type": req.verifier_type}),
        )
        # 4. Quorum at 2 distinct verifiers: flip to verified.
        count = await conn.fetchval(
            "SELECT COUNT(*) FROM verifications WHERE challenge_id = $1::uuid",
            cid,
        )
        status = challenge["status"]
        if count >= QUORUM:
            await conn.execute(
                "UPDATE challenges SET status = 'verified', verifications = $2"
                " WHERE id = $1::uuid",
                cid,
                count,
            )
            await conn.execute(
                "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
                cid,
                "quorum",
                "system",
                "quorum_reached",
                json.dumps({"verifiers": count}),
            )
            status = "verified"
    # 5. Notify the feed (failure-tolerant, like claims/escrow).
    if status == "verified":
        event = {
            "type": "quorum_reached",
            "challenge_id": cid,
            "verifiers": count,
        }
        try:
            await redis_client.publish_marketplace(event)
            await redis_client.publish_event(f"challenge:{cid}", event)
            await redis_client.publish_event(redis_client.AUDIT_CHANNEL, event)
            await shovel.maybe_forward("marketplace:new_verified", event)
        except Exception as e:
            log.warning("quorum publish failed: %s", type(e).__name__)
    return {"challenge_id": cid, "verifiers": count, "status": status}


@router.get("/verifications/{challenge_id}", status_code=200)
async def get_verifiers(
    challenge_id: str,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """List the verifiers who confirmed a challenge."""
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
            "SELECT verifier_id, verifier_type, created_at FROM verifications"
            " WHERE challenge_id = $1::uuid ORDER BY created_at",
            cid,
        )
    return [
        {
            "verifier_id": r["verifier_id"],
            "verifier_type": r["verifier_type"],
            "created_at": r["created_at"].isoformat(),
        }
        for r in rows
    ]
