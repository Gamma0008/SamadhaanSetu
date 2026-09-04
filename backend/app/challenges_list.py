"""All-challenges explorer: every status, newest first (feeds /challenges)."""

import asyncpg
from fastapi import APIRouter, Depends, Header, Query

from .db import db_pool
from .lang import resolve_lang

router = APIRouter(prefix="/api/v1", tags=["challenges"])


@router.get("/challenges")
async def list_challenges(
    status: str | None = Query(
        default=None,
        pattern="^(processing|awaiting_verify|verified|claimed|funded|completed)$",
    ),
    district: str | None = Query(default=None, max_length=128),
    limit: int = Query(default=20, ge=1, le=100),
    lang: str | None = Query(default=None, pattern="^(en|hi|bn)$"),
    accept_language: str | None = Header(default=None, alias="Accept-Language"),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Every challenge (not just verified), newest first.

    ``status`` narrows to one of the 6 states; omitted means all.
    ``lang`` picks the title translation (hi/bn fall back to title).
    All SQL parameterized; hard cap 100 rows.
    """
    want = resolve_lang(lang, accept_language)
    rows = await pool.fetch(
        "SELECT id,"
        " CASE WHEN $4 = 'hi' THEN COALESCE(title_hi, title)"
        "  WHEN $4 = 'bn' THEN COALESCE(title_bn, title)"
        "  ELSE title END AS title,"
        " category, district, status,"
        " verifications, upvotes,"
        " ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon,"
        " created_at"
        " FROM challenges"
        " WHERE ($1::text IS NULL OR status = $1)"
        " AND ($2::text IS NULL OR district = $2)"
        " ORDER BY created_at DESC"
        " LIMIT $3",
        status,
        district,
        limit,
        want,
    )
    return [
        {
            "challenge_id": str(r["id"]),
            "title": r["title"],
            "category": r["category"],
            "district": r["district"],
            "status": r["status"],
            "verifications": r["verifications"],
            "upvotes": r["upvotes"],
            "lat": float(r["lat"]),
            "lon": float(r["lon"]),
            "created_at": r["created_at"].isoformat(),
        }
        for r in rows
    ]
