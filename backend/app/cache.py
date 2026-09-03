"""Marketplace stats with a 60-second Redis cache."""

import json

from .redis_client import pool as _default_pool

STATS_KEY = "stats:marketplace"
STATS_TTL = 60


async def get_stats(client=None, compute=None) -> dict:
    """Return marketplace stats, cached in Redis for 60 seconds.

    ``compute`` is an async callable producing fresh stats on cache miss;
    defaults to an empty-stats stub until the FastAPI layer wires real counts.
    """
    r = client or _default_pool
    raw = await r.get(STATS_KEY)
    if raw is not None:
        return json.loads(raw)
    data = await compute() if compute is not None else {"challenges": 0, "funded": 0}
    await r.setex(STATS_KEY, STATS_TTL, json.dumps(data))
    return data
