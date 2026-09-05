"""Citizen confirms: 2-of-N nearby confirms release milestone funds.

No officer signature: release authority is 2 distinct citizens, each
proven within 500m of the challenge (PostGIS ST_DWithin on geography).
One row per citizen per milestone (PK); reaching 2 flips the milestone
verified. When every milestone is verified the challenge completes.
"""

import json
import logging
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException

from . import redis_client
from . import shovel
from .db import db_pool
from .schemas import ConfirmReq

log = logging.getLogger("samadhaansetu.confirms")

router = APIRouter(prefix="/api/v1", tags=["confirms"])

CONFIRM_FENCE_M = 500
CONFIRM_QUORUM = 2

RELEASE_CHANNEL = "marketplace:milestone_released"


def _milestones_list(raw) -> list:
    return json.loads(raw) if isinstance(raw, str) else list(raw)


async def _load_escrow(conn, escrow_id: str) -> dict:
    try:
        eid = str(UUID(escrow_id))
    except ValueError:
        raise HTTPException(status_code=404, detail="escrow not found")
    row = await conn.fetchrow(
        "SELECT id, challenge_id, funder_id, milestones FROM escrow"
        " WHERE id = $1::uuid",
        eid,
    )
    if row is None:
        raise HTTPException(status_code=404, detail="escrow not found")
    return row


@router.post("/escrow/{escrow_id}/confirm", status_code=201)
async def confirm_milestone(
    escrow_id: str,
    req: ConfirmReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Record one citizen confirm; second distinct confirm releases funds."""
    async with pool.acquire() as conn:
        # 1. Escrow must exist.
        escrow = await _load_escrow(conn, escrow_id)
        cid = str(escrow["challenge_id"])
        # 2. Challenge must still be funded.
        funded = await conn.fetchval(
            "SELECT status FROM challenges WHERE id = $1::uuid", cid
        )
        if funded is None or funded != "funded":
            raise HTTPException(
                status_code=409, detail="challenge is not funded"
            )
        # Milestone must exist and carry a proof photo.
        milestones = _milestones_list(escrow["milestones"])
        if req.milestone_n < 1 or req.milestone_n > len(milestones):
            raise HTTPException(
                status_code=422,
                detail=f"milestone {req.milestone_n} does not exist",
            )
        if not milestones[req.milestone_n - 1].get("proof_key"):
            raise HTTPException(
                status_code=422,
                detail=f"milestone {req.milestone_n} has no proof yet",
            )
        # 3. Confirmer must be within 500m of the challenge.
        geo = await conn.fetchrow(
            "SELECT ST_Distance(ST_MakePoint($1, $2)::geography, c.geom)"
            " AS distance_m,"
            " ST_DWithin(ST_MakePoint($1, $2)::geography, c.geom, $4)"
            " AS inside FROM challenges c WHERE c.id = $3::uuid",
            req.lon,
            req.lat,
            cid,
            CONFIRM_FENCE_M,
        )
        distance_m = float(geo["distance_m"])
        if not geo["inside"]:
            raise HTTPException(
                status_code=422,
                detail=f"confirmer too far: {distance_m:.0f}m"
                f" > {CONFIRM_FENCE_M}m",
            )
        # 4. One confirm per citizen per milestone (PK).
        inserted = await conn.fetchrow(
            "INSERT INTO confirms (escrow_id, milestone_n, confirmer_id, lat, lon)"
            " VALUES ($1::uuid, $2, $3, $4, $5)"
            " ON CONFLICT DO NOTHING RETURNING confirmer_id",
            str(escrow["id"]),
            req.milestone_n,
            req.confirmer_id,
            req.lat,
            req.lon,
        )
        if inserted is None:
            raise HTTPException(
                status_code=409, detail="citizen already confirmed"
            )
        # 5. Quorum at 2: release the milestone.
        count = await conn.fetchval(
            "SELECT COUNT(*) FROM confirms"
            " WHERE escrow_id = $1::uuid AND milestone_n = $2",
            str(escrow["id"]),
            req.milestone_n,
        )
        verified = milestones[req.milestone_n - 1].get("verified", False)
        released = False
        if count >= CONFIRM_QUORUM and not verified:
            milestones[req.milestone_n - 1]["verified"] = True
            verified = True
            released = True
            await conn.execute(
                "UPDATE escrow SET milestones = $1::jsonb WHERE id = $2::uuid",
                json.dumps(milestones),
                str(escrow["id"]),
            )
            await conn.execute(
                "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
                cid,
                req.confirmer_id,
                "citizen",
                "milestone_released",
                json.dumps(
                    {
                        "n": req.milestone_n,
                        "confirms": count,
                        "distance_m": distance_m,
                    }
                ),
            )
        # All milestones verified -> challenge completed.
        status = funded
        if all(m.get("verified") for m in milestones) and status != "completed":
            await conn.execute(
                "UPDATE challenges SET status = 'completed' WHERE id = $1::uuid",
                cid,
            )
            await conn.execute(
                "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
                cid,
                "quorum",
                "system",
                "challenge_completed",
                json.dumps({"milestones": len(milestones)}),
            )
            status = "completed"
    # 6. Notify the live feed (failure-tolerant): every confirm refreshes
    # the challenge page + audit timeline; releases also fan out globally.
    event = {
        "type": "milestone_released" if released else "confirm_recorded",
        "escrow_id": str(escrow["id"]),
        "challenge_id": cid,
        "milestone_n": req.milestone_n,
        "confirms": count,
    }
    try:
        if released:
            await redis_client.publish_event(RELEASE_CHANNEL, event)
            await shovel.maybe_forward(RELEASE_CHANNEL, event)
        await redis_client.publish_event(f"challenge:{cid}", event)
        await redis_client.publish_event(redis_client.AUDIT_CHANNEL, event)
    except Exception as e:
        log.warning("confirm publish failed: %s", type(e).__name__)
    return {
        "escrow_id": str(escrow["id"]),
        "challenge_id": cid,
        "milestone_n": req.milestone_n,
        "confirms": count,
        "verified": verified,
        "released": released,
        "status": status,
    }


@router.get("/escrow/{escrow_id}/confirms", status_code=200)
async def list_confirms(
    escrow_id: str,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """List citizen confirms for an escrow."""
    async with pool.acquire() as conn:
        escrow = await _load_escrow(conn, escrow_id)
        rows = await conn.fetch(
            "SELECT milestone_n, confirmer_id, lat, lon, created_at FROM confirms"
            " WHERE escrow_id = $1::uuid ORDER BY milestone_n, created_at",
            str(escrow["id"]),
        )
    return [
        {
            "milestone_n": r["milestone_n"],
            "confirmer_id": r["confirmer_id"],
            "lat": r["lat"],
            "lon": r["lon"],
            "created_at": r["created_at"].isoformat(),
        }
        for r in rows
    ]
