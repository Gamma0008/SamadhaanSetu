"""Public marketplace stats: counts by status/district + live WS clients.

Read-only, no auth, no secrets. The /stats page polls nothing: it fetches
once and re-fetches on every audit:global WS frame.
"""

import asyncpg
from fastapi import APIRouter, Depends

from . import redis_client
from .db import db_pool

router = APIRouter(prefix="/api/v1", tags=["stats"])


@router.get("/stats", status_code=200)
async def get_stats(pool: asyncpg.Pool = Depends(db_pool)):
    """Totals + breakdowns for the /stats dashboard (public)."""
    total = await pool.fetchval("SELECT COUNT(*) FROM challenges")
    by_status_rows = await pool.fetch(
        "SELECT status, COUNT(*) AS c FROM challenges GROUP BY status"
    )
    by_district_rows = await pool.fetch(
        "SELECT district, COUNT(*) AS c FROM challenges"
        " GROUP BY district ORDER BY c DESC LIMIT 10"
    )
    ws_clients = sum(
        len(queues) for queues in redis_client._subscribers.values()
    )
    return {
        "total": total,
        "by_status": {r["status"]: r["c"] for r in by_status_rows},
        "by_district": [
            {"district": r["district"], "count": r["c"]}
            for r in by_district_rows
        ],
        "ws_clients": ws_clients,
    }
