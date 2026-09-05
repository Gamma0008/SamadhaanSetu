"""CSR/NGO pick feed: verified challenges with distance + escrow totals."""

import asyncpg
from fastapi import APIRouter, Depends, Header, Query

from .db import db_pool
from .lang import resolve_lang

router = APIRouter(prefix="/api/v1", tags=["marketplace"])


@router.get("/marketplace")
async def marketplace(
    district: str | None = Query(default=None, max_length=128),
    category: str | None = Query(default=None, pattern="^(governance|livelihood)$"),
    budget_max: float | None = Query(default=None, ge=0),
    status: str = Query(default="verified", pattern="^(verified|claimed|funded)$"),
    ref_lat: float = Query(default=23.35, ge=-90, le=90),
    ref_lon: float = Query(default=85.30, ge=-180, le=180),
    limit: int = Query(default=20, ge=1, le=20),
    lang: str | None = Query(default=None, pattern="^(en|hi|bn)$"),
    accept_language: str | None = Header(default=None, alias="Accept-Language"),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Pick feed: filter by district/category/budget, nearest-first capable.

    ``budget_max`` compares against total escrow locked per challenge.
    ``distance_m`` is meters from (ref_lat, ref_lon). Newest-signal order:
    verifications DESC, upvotes DESC. Hard cap: 20 rows.
    ``lang`` picks the title translation (hi/bn fall back to title).
    """
    want = resolve_lang(lang, accept_language)
    rows = await pool.fetch(
        "SELECT c.id,"
        " CASE WHEN $8 = 'hi' THEN COALESCE(c.title_hi, c.title)"
        "  WHEN $8 = 'bn' THEN COALESCE(c.title_bn, c.title)"
        "  ELSE c.title END AS title,"
        " c.category, c.district, c.status,"
        " c.verifications, c.upvotes, c.media_key,"
        " ST_Distance(c.geom, ST_MakePoint($1, $2)::geography) AS distance_m,"
        " COALESCE((SELECT SUM(e.amount) FROM escrow e"
        "  WHERE e.challenge_id = c.id), 0) AS escrow_total,"
        " ST_Y(c.geom::geometry) AS lat, ST_X(c.geom::geometry) AS lon"
        " FROM challenges c"
        " WHERE c.status = $3"
        " AND ($4::text IS NULL OR c.district = $4)"
        " AND ($5::text IS NULL OR c.category = $5)"
        " AND ($6::float IS NULL OR COALESCE((SELECT SUM(e2.amount) FROM escrow e2"
        "  WHERE e2.challenge_id = c.id), 0) <= $6)"
        " ORDER BY c.verifications DESC, c.upvotes DESC"
        " LIMIT $7",
        ref_lon,
        ref_lat,
        status,
        district,
        category,
        budget_max,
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
            "media_key": r["media_key"],
            "distance_m": float(r["distance_m"])
            if r["distance_m"] is not None
            else None,
            "escrow_total": float(r["escrow_total"]),
            "lat": float(r["lat"]),
            "lon": float(r["lon"]),
        }
        for r in rows
    ]
