"""All-challenges explorer: every status, newest first (feeds /challenges)."""

import asyncpg
from fastapi import APIRouter, Depends, Query

from .db import db_pool

router = APIRouter(prefix="/api/v1", tags=["challenges"])


@router.get("/challenges")
async def list_challenges(
    status: str | None = Query(
        default=None,
        pattern="^(processing|awaiting_verify|verified|claimed|funded|completed)$",
    ),
    district: str | None = Query(default=None, max_length=128),
    limit: int = Query(default=20, ge=1, le=100),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Every challenge (not just verified), newest first.

    ``status`` narrows to one of the 6 states; omitted means all.
    All SQL parameterized; hard cap 100 rows.
    """
    rows = await pool.fetch(
        "SELECT id, title, category, district, status,"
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
