"""Milestone proofs: geo-fenced photo evidence on funded challenges.

The NGO uploads a proof photo (R2) taken at the work site. The proof
lat/lon must fall within 500m of the challenge location (PostGIS
ST_DWithin on geography); anything farther is rejected with the measured
distance. Proof district comes from OSM reverse geocode (cached tiers).
Milestone 1 (Start) auto-verifies: no citizen confirm needed to begin.
"""

import json
import logging
from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException

from .db import db_pool
from . import redis_client
from . import shovel
from .osm import district_from_osm, reverse_geocode
from .r2 import milestone_key_for, presign_put_for_key
from .schemas import ProofPresignReq, ProofReq

log = logging.getLogger("samadhaansetu.proofs")

router = APIRouter(prefix="/api/v1", tags=["proofs"])

PROOF_FENCE_M = 500
PROOF_CHANNEL = "marketplace:milestone_proof"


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


@router.post("/escrow/{escrow_id}/proof", status_code=201)
async def submit_proof(
    escrow_id: str,
    req: ProofReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Submit geo-fenced photo proof for milestone n."""
    async with pool.acquire() as conn:
        # 1. Escrow must exist.
        escrow = await _load_escrow(conn, escrow_id)
        cid = str(escrow["challenge_id"])
        # 2. Challenge must be funded.
        funded = await conn.fetchval(
            "SELECT status FROM challenges WHERE id = $1::uuid", cid
        )
        if funded is None or funded != "funded":
            raise HTTPException(
                status_code=409, detail="challenge is not funded"
            )
        # Milestone n must exist and be unverified.
        milestones = _milestones_list(escrow["milestones"])
        if req.n < 1 or req.n > len(milestones):
            raise HTTPException(
                status_code=422, detail=f"milestone {req.n} does not exist"
            )
        if milestones[req.n - 1].get("verified"):
            raise HTTPException(
                status_code=409, detail=f"milestone {req.n} already verified"
            )
        # Media key must come from our presign layout for this challenge.
        if not req.media_key.startswith(f"challenges/{cid}/"):
            raise HTTPException(
                status_code=422,
                detail="media_key must be a presigned proof key"
                f" under challenges/{cid}/",
            )
        # 3. Geo fence: proof must be within 500m of the challenge.
        geo = await conn.fetchrow(
            "SELECT ST_Distance(ST_MakePoint($1, $2)::geography, c.geom)"
            " AS distance_m,"
            " ST_DWithin(ST_MakePoint($1, $2)::geography, c.geom, $4)"
            " AS inside FROM challenges c WHERE c.id = $3::uuid",
            req.lon,
            req.lat,
            cid,
            PROOF_FENCE_M,
        )
        distance_m = float(geo["distance_m"])
        if not geo["inside"]:
            raise HTTPException(
                status_code=422,
                detail=f"proof too far: {distance_m:.0f}m > {PROOF_FENCE_M}m",
            )
        # 4. Proof district via OSM (cached tiers; never blocks the proof).
        try:
            proof_geo = await reverse_geocode(req.lat, req.lon, conn)
            proof_district = district_from_osm(proof_geo)
        except Exception as e:
            log.warning("proof osm lookup failed: %s", type(e).__name__)
            proof_district = None
        # Milestone 1 auto-verifies (Start needs no citizen confirm).
        milestones[req.n - 1].update(
            {
                "proof_key": req.media_key,
                "proof_lat": req.lat,
                "proof_lon": req.lon,
                "proof_district": proof_district,
                "verified": True if req.n == 1 else False,
            }
        )
        await conn.execute(
            "UPDATE escrow SET milestones = $1::jsonb WHERE id = $2::uuid",
            json.dumps(milestones),
            str(escrow["id"]),
        )
        # 5. Append audit row with the measured distance.
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            escrow["funder_id"],
            "ngo",
            "milestone_proof",
            json.dumps(
                {
                    "n": req.n,
                    "distance_m": distance_m,
                    "district": proof_district,
                    "media_key": req.media_key,
                }
            ),
        )
    # 6. Notify the feed (failure-tolerant, like claims/escrow).
    event = {
        "type": "milestone_proof",
        "escrow_id": str(escrow["id"]),
        "challenge_id": cid,
        "n": req.n,
        "distance_m": distance_m,
    }
    try:
        await redis_client.publish_event(PROOF_CHANNEL, event)
        await redis_client.publish_event(f"challenge:{cid}", event)
        await redis_client.publish_event(redis_client.AUDIT_CHANNEL, event)
        await shovel.maybe_forward(PROOF_CHANNEL, event)
    except Exception as e:
        log.warning("proof publish failed: %s", type(e).__name__)
    return {
        "escrow_id": str(escrow["id"]),
        "challenge_id": cid,
        "n": req.n,
        "distance_m": distance_m,
        "proof_district": proof_district,
        "verified": milestones[req.n - 1]["verified"],
        "media_key": req.media_key,
    }


@router.post("/milestones/{escrow_id}/presign", status_code=200)
async def presign_proof(
    escrow_id: str,
    req: ProofPresignReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Presigned PUT URL for a milestone proof photo."""
    async with pool.acquire() as conn:
        escrow = await _load_escrow(conn, escrow_id)
        milestones = _milestones_list(escrow["milestones"])
        if req.n < 1 or req.n > len(milestones):
            raise HTTPException(
                status_code=422, detail=f"milestone {req.n} does not exist"
            )
    cid = str(escrow["challenge_id"])
    key = milestone_key_for(cid, req.n)
    try:
        url = presign_put_for_key(key, req.content_type)
    except Exception as e:
        raise HTTPException(
            status_code=502, detail=f"r2 presign failed: {type(e).__name__}"
        )
    return {
        "escrow_id": str(escrow["id"]),
        "challenge_id": cid,
        "n": req.n,
        "media_key": key,
        "upload_url": url,
    }
