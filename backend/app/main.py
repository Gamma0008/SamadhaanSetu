"""SamadhaanSetu FastAPI app: health, challenge intake (OSM geotag + idempotency)."""

import asyncio
import json
import logging
import os
from uuid import UUID

import asyncpg
import redis.asyncio as redis
from fastapi import BackgroundTasks, Depends, FastAPI, Header, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from . import audit as audit_routes
from . import auth as auth_routes
from . import challenges_list as challenges_list_routes
from . import claims as claims_routes
from . import collab as collab_routes
from . import confirms as confirms_routes
from . import escrow as escrow_routes
from . import marketplace as marketplace_routes
from . import media as media_routes
from . import redis_client
from .mq import publish as mq_publish
from . import proofs as proofs_routes
from . import stats as stats_routes
from . import verifications as verifications_routes
from . import ws as ws_routes
from .db import close_pool, db_pool, get_pool
from .osm import district_from_osm, reverse_geocode
from .r2 import presign_put
from .schemas import CreateReq, UploadedReq

log = logging.getLogger("samadhaansetu.main")

app = FastAPI(title="SamadhaanSetu", version="0.1.0")

# Browser frontend (localhost:3000) calls this API cross-origin; without
# these headers every fetch fails in the browser ("Failed to fetch") while
# curl keeps working. Local dev origins only, no credentials, no wildcard.
app.add_middleware(
    CORSMiddleware,
    allow_origins=[
        "http://localhost:3000",
        "http://127.0.0.1:3000",
    ],
    allow_methods=["GET", "POST", "PATCH", "OPTIONS"],
    allow_headers=["Content-Type", "Idempotency-Key", "Authorization"],
)

app.include_router(marketplace_routes.router)
app.include_router(auth_routes.router)
app.include_router(collab_routes.router)
app.include_router(media_routes.router)
app.include_router(challenges_list_routes.router)
app.include_router(claims_routes.router)
app.include_router(escrow_routes.router)
app.include_router(verifications_routes.router)
app.include_router(proofs_routes.router)
app.include_router(confirms_routes.router)
app.include_router(ws_routes.router)
app.include_router(audit_routes.router)
app.include_router(stats_routes.router)

# Fallback when R2 is unreachable/unconfigured (dev without keys, tests
# that do not mock). Production intake returns real presigned URLs.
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
    # Check RabbitMQ (best-effort, 2s cap; API works without it via fallback)
    try:
        from .mq import get_connection as _mq_conn

        _mq = await asyncio.wait_for(_mq_conn(), timeout=2)
        await _mq.close()
        mq = "ok"
    except Exception as e:
        mq = f"fail:{type(e).__name__}"
    return {"status": "ok", "version": "0.1.0", "postgres": pg, "redis": rd, "rabbitmq": mq}


def upload_url_for(challenge_id: str, content_type: str) -> str:
    """Presigned R2 PUT URL, falling back to the mock when R2 is unavailable."""
    try:
        return presign_put(challenge_id, content_type)
    except Exception as e:
        log.warning("presign failed, returning mock upload url: %s", type(e).__name__)
        return MOCK_UPLOAD_URL


async def resolve_district_and_publish(
    pool: asyncpg.Pool, challenge_id: str, lat: float, lon: float
) -> None:
    """Background intake: OSM district -> row + audit -> MQ publish.

    Runs after the 202 is sent so cold Nominatim (~400ms) and the broker
    never block the response. Failures only log: the row stays queryable
    (district NULL = still resolving) and the MQ fallback below still
    triages via fake_triage.
    """
    district = None
    try:
        async with pool.acquire() as conn:
            geo = await reverse_geocode(lat, lon, conn)
            district = district_from_osm(geo)
            if district is not None:
                await conn.execute(
                    "UPDATE challenges SET district = $1 WHERE id = $2::uuid",
                    district,
                    challenge_id,
                )
                await conn.execute(
                    "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                    " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
                    challenge_id,
                    "geo-worker",
                    "system",
                    "district_resolved",
                    json.dumps({"district": district}),
                )
    except Exception as e:
        log.warning("background resolve failed %s: %s", challenge_id, e)
    # Publish (worker triages); broker down -> in-process fake keeps 202 alive.
    try:
        await mq_publish(
            "challenge.created",
            {"challenge_id": challenge_id, "district": district, "lat": lat, "lon": lon},
        )
    except Exception as e:
        log.warning("mq publish failed, fallback BackgroundTasks: %s", type(e).__name__)
        await fake_triage(pool, challenge_id)


async def fake_triage(pool: asyncpg.Pool, challenge_id: str) -> None:
    """Triage fake: move the challenge into the verification queue.

    Only flips processing -> awaiting_verify + a triaged audit row.
    Confirmations (and the verifications counter) now come from the real
    quorum endpoint POST /api/v1/verifications, not from here.
    """
    await asyncio.sleep(TRIAGE_DELAY_SECONDS)
    await pool.execute(
        "UPDATE challenges SET status = 'awaiting_verify'"
        " WHERE id = $1::uuid AND status = 'processing'",
        challenge_id,
    )
    await pool.execute(
        "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
        " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
        challenge_id,
        "triage-bot",
        "system",
        "triaged",
        json.dumps({"status": "awaiting_verify"}),
    )


@app.post("/api/v1/challenges", status_code=202)
async def create_challenge(
    req: CreateReq,
    bg: BackgroundTasks,
    pool: asyncpg.Pool = Depends(db_pool),
    idempotency_key: str | None = Header(default=None, alias="Idempotency-Key"),
):
    effective_key = idempotency_key or req.client_request_id

    # 1. Idempotency: UNIQUE client_request_id -> return the existing row
    # (stored district, no geocode call on replay).
    async with pool.acquire() as conn:
        existing = await conn.fetchrow(
            "SELECT id, status, district FROM challenges WHERE client_request_id = $1",
            effective_key,
        )
        if existing is not None:
            return {
                "challenge_id": str(existing["id"]),
                "status": existing["status"],
                "district": existing["district"] or "resolving",
                "upload_url": upload_url_for(
                    str(existing["id"]), req.content_type
                ),
            }

        # 2. INSERT fast (no OSM, no broker): district resolves in background.
        # i18n MVP: title stays as submitted; a copy lands in the lang's
        # column so ?lang= feeds resolve today (TODO: Groq translate).
        title_hi = req.title if req.lang == "hi" else None
        title_bn = req.title if req.lang == "bn" else None
        row = await conn.fetchrow(
            "INSERT INTO challenges"
            " (client_request_id, title, description, category, geom, status,"
            "  lang, title_hi, title_bn)"
            " VALUES ($1, $2, $3, $4, ST_MakePoint($5, $6)::geography, 'processing',"
            "  $7, $8, $9)"
            " ON CONFLICT (client_request_id) DO NOTHING"
            " RETURNING id, status",
            effective_key,
            req.title,
            req.description,
            req.category,
            req.lon,
            req.lat,
            req.lang,
            title_hi,
            title_bn,
        )
        if row is None:  # lost a race: another request inserted first
            existing = await conn.fetchrow(
                "SELECT id, status, district FROM challenges WHERE client_request_id = $1",
                effective_key,
            )
            return {
                "challenge_id": str(existing["id"]),
                "status": existing["status"],
                "district": existing["district"] or "resolving",
                "upload_url": upload_url_for(
                    str(existing["id"]), req.content_type
                ),
            }

        # 3. Append audit row (district lands later via district_resolved).
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1, $2, $3, $4, $5::jsonb)",
            row["id"],
            req.actor_id,
            "citizen",
            "created",
            json.dumps({}),
        )
        new_id = str(row["id"])

    # 3b. Live feed: the audit timeline + stats pages refresh on this frame
    # (best-effort; the 202 is already decided above).
    try:
        await redis_client.publish_event(
            redis_client.AUDIT_CHANNEL,
            {"type": "created", "challenge_id": new_id},
        )
    except Exception as e:
        log.warning("intake publish failed: %s", type(e).__name__)

    # 4. Offload: OSM resolve + district update + MQ publish run after the
    # 202 is sent, so cold Nominatim and the broker never block intake.
    # Prod note: replace this direct publish with a transactional outbox
    # (INSERT outbox row in the same DB txn, relay publishes) to survive a
    # crash between commit and publish.
    bg.add_task(resolve_district_and_publish, pool, str(row["id"]), req.lat, req.lon)

    # 5. 202 with R2 presigned upload URL (mock fallback in dev).
    return JSONResponse(
        status_code=202,
        content={
            "challenge_id": str(row["id"]),
            "status": row["status"],
            "district": "resolving",
            "upload_url": upload_url_for(str(row["id"]), req.content_type),
        },
    )


@app.post("/api/v1/challenges/{challenge_id}/uploaded", status_code=200)
async def mark_uploaded(
    challenge_id: str,
    req: UploadedReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """MVP stand-in for the R2 event webhook: client confirms its PUT landed."""
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        row = await conn.fetchrow(
            "SELECT id, status FROM challenges WHERE id = $1::uuid", cid
        )
        if row is None:
            raise HTTPException(status_code=404, detail="challenge not found")
        # HEAD the object when R2 is really configured: a definitive 404
        # means the client skipped the PUT. Unreachable/unconfigured R2
        # (mock/dev) returns None and skips verification, never fails.
        from .r2 import head_exists

        if head_exists(req.media_key) is False:
            raise HTTPException(
                status_code=404,
                detail="upload not found - PUT to upload_url first",
            )
        await conn.execute(
            "UPDATE challenges SET media_key = $1 WHERE id = $2::uuid",
            req.media_key,
            cid,
        )
        await conn.execute(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
            cid,
            req.actor_id,
            "citizen",
            "media_uploaded",
            json.dumps({"media_key": req.media_key}),
        )
    # Best-effort thumbnail (never fails the 200): real R2 stores
    # challenges/<id>/thumb_300.jpg, mock/dev just computes the key.
    try:
        from .image_worker import create_thumb

        create_thumb(req.media_key)
    except Exception as e:
        log.warning("thumb hook failed: %s", type(e).__name__)
    return {
        "challenge_id": cid,
        "media_key": req.media_key,
        "status": row["status"],
    }


@app.on_event("shutdown")
async def _shutdown() -> None:
    await close_pool()
