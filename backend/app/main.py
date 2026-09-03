"""TriSetu FastAPI app: health, challenge intake (OSM geotag + idempotency)."""

import asyncio
import json
import os

import asyncpg
import redis.asyncio as redis
from fastapi import BackgroundTasks, Depends, FastAPI, Header, HTTPException
from fastapi.responses import JSONResponse

from .db import close_pool, get_pool
from .osm import district_from_osm, reverse_geocode
from .schemas import CreateReq

app = FastAPI(title="TriSetu", version="0.1.0")

# Prompt 5 will replace this with a real R2 presigned URL.
MOCK_UPLOAD_URL = "mock-r2-url-to-be-replaced"
# Background triage fake: sleep, then bump verifications + audit row.
TRIAGE_DELAY_SECONDS = 2.0


@app.get("/healthz")
async def healthz():
    # Check Postgres
    try:
        conn = await asyncpg.connect(os.getenv("DATABASE_URL"))
        await conn.execute("SELECT 1")
        await conn.close()
        pg = "ok"
    except Exception as e:
        pg = f"fail:{e}"
    # Check Redis
    try:
        r = redis.from_url(os.getenv("REDIS_URL"))
        await r.ping()
        rd = "ok"
    except Exception as e:
        rd = f"fail:{e}"
    return {"status": "ok", "version": "0.1.0", "postgres": pg, "redis": rd}


async def db_pool() -> asyncpg.Pool:
    """FastAPI dependency: process-wide asyncpg pool (overridable in tests)."""
    return await get_pool()


async def fake_triage(pool: asyncpg.Pool, challenge_id: str) -> None:
    """Triage fake: pretend an expert picked the challenge up for review."""
    await asyncio.sleep(TRIAGE_DELAY_SECONDS)
    await pool.execute(
        "UPDATE challenges SET verifications = verifications + 1 WHERE id = $1::uuid",
        challenge_id,
    )
    await pool.execute(
        "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
        " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
        challenge_id,
        "triage-bot",
        "system",
        "triaged",
        json.dumps({"verifications": 1}),
    )


@app.post("/api/v1/challenges", status_code=202)
async def create_challenge(
    req: CreateReq,
    bg: BackgroundTasks,
    pool: asyncpg.Pool = Depends(db_pool),
    idempotency_key: str | None = Header(default=None, alias="Idempotency-Key"),
):
    effective_key = idempotency_key or req.client_request_id

    # 1. Idempotency: UNIQUE client_request_id -> return the existing row.
    async with pool.acquire() as conn:
        existing = await conn.fetchrow(
            "SELECT id, status FROM challenges WHERE client_request_id = $1",
            effective_key,
        )
        if existing is not None:
            geo = await reverse_geocode(req.lat, req.lon, conn)
            return {
                "challenge_id": str(existing["id"]),
                "status": existing["status"],
                "district": district_from_osm(geo),
                "upload_url": MOCK_UPLOAD_URL,
            }

        # 2. OSM reverse geocode: Redis -> pg osm_cache -> live Nominatim.
        try:
            geo = await reverse_geocode(req.lat, req.lon, conn)
        except Exception as e:
            raise HTTPException(status_code=502, detail=f"osm geocode failed: {e}")
        district = district_from_osm(geo)

        # 3. INSERT challenge (parameterized; ON CONFLICT wins idempotency races).
        row = await conn.fetchrow(
            "INSERT INTO challenges"
            " (client_request_id, title, description, category, geom, status)"
            " VALUES ($1, $2, $3, $4, ST_MakePoint($5, $6)::geography, 'processing')"
            " ON CONFLICT (client_request_id) DO NOTHING"
            " RETURNING id, status",
            effective_key,
            req.title,
            req.description,
            req.category,
            req.lon,
            req.lat,
        )
        if row is None:  # lost a race: another request inserted first
            existing = await conn.fetchrow(
                "SELECT id, status FROM challenges WHERE client_request_id = $1",
                effective_key,
            )
            return {
                "challenge_id": str(existing["id"]),
                "status": existing["status"],
                "district": district,
                "upload_url": MOCK_UPLOAD_URL,
            }

        # 4. Append audit row.
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1, $2, $3, $4, $5::jsonb)",
            row["id"],
            req.actor_id,
            "citizen",
            "created",
            json.dumps({"district": district}),
        )

    # 5. Background triage fake (runs after the 202 is sent).
    bg.add_task(fake_triage, pool, str(row["id"]))

    # 6. 202 with district + mock upload URL (Prompt 5 -> real R2 presign).
    return JSONResponse(
        status_code=202,
        content={
            "challenge_id": str(row["id"]),
            "status": row["status"],
            "district": district,
            "upload_url": MOCK_UPLOAD_URL,
        },
    )


@app.on_event("shutdown")
async def _shutdown() -> None:
    await close_pool()
