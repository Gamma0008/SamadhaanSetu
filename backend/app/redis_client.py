"""SamadhaanSetu Redis client: marketplace PubSub feed, WS registry, OSM cache + rate limit.

Redis URL comes from the environment (never hardcoded). Local default has no
password; production URLs carry credentials in REDIS_URL, not in code.
"""

import asyncio
import json
import os

import redis.asyncio as redis

MARKETPLACE_CHANNEL = "marketplace:new_verified"
AUDIT_CHANNEL = "audit:global"
OSM_RATE_KEY = "osm_rate"

pool = redis.from_url(os.getenv("REDIS_URL", "redis://localhost:6379/0"), decode_responses=True)


def get_redis():
    """Return the process-wide Redis client (REDIS_URL env, localhost default)."""
    return pool

# --- WebSocket subscriber registry (in-process fan-out) ----------------------
# WS handlers register an asyncio.Queue per channel; publish_marketplace fans
# the event out to local queues AND to Redis PubSub (for other processes).
_subscribers: dict[str, set[asyncio.Queue]] = {}


def ws_register(channel: str = MARKETPLACE_CHANNEL) -> asyncio.Queue:
    """Register a WS connection queue for a channel; returns the queue."""
    queue: asyncio.Queue = asyncio.Queue()
    _subscribers.setdefault(channel, set()).add(queue)
    return queue


def ws_unregister(queue: asyncio.Queue, channel: str = MARKETPLACE_CHANNEL) -> None:
    """Remove a WS connection queue (always call on disconnect)."""
    queues = _subscribers.get(channel)
    if queues is not None:
        queues.discard(queue)


async def publish_event(channel: str, event: dict, client=None) -> int:
    """Publish a typed event to a feed channel + local WS queues.

    Same fan-out as publish_marketplace but for any marketplace:* channel
    (claimed, escrow_locked, milestone_proof, milestone_released).
    """
    r = client or pool
    payload = json.dumps(event)
    for queue in _subscribers.get(channel, ()):
        queue.put_nowait(event)
    return await r.publish(channel, payload)


async def publish_marketplace(event: dict, client=None) -> int:
    """Publish a verified-challenge event to Redis PubSub + local WS queues."""
    return await publish_event(MARKETPLACE_CHANNEL, event, client)


# --- OSM Nominatim cache (24h) + 1 req/sec rate limit ------------------------


async def cache_osm(query: str, response: dict, ttl: int = 86400, client=None) -> None:
    """Cache an OSM geocode response for ``ttl`` seconds (default 24h)."""
    r = client or pool
    await r.setex(f"osm:{query}", ttl, json.dumps(response))


async def get_cached_osm(query: str, client=None) -> dict | None:
    """Return a cached OSM response, or None on miss."""
    r = client or pool
    raw = await r.get(f"osm:{query}")
    return json.loads(raw) if raw is not None else None


async def check_osm_rate(client=None) -> None:
    """Gate OSM calls to 1 req/sec (Nominatim usage policy).

    First call in a 1-second window sets ``osm_rate`` with EXPIRE 1; any
    further call inside the window sleeps 1 second before proceeding.
    """
    r = client or pool
    count = await r.incr(OSM_RATE_KEY)
    if count == 1:
        await r.expire(OSM_RATE_KEY, 1)
    if count > 1:
        await asyncio.sleep(1)


async def check_rate_limit(key: str, limit: int, window: int = 60, client=None) -> bool:
    """Generic counter gate: allow ``limit`` hits per ``window`` seconds.

    The counter key always carries a ``window``-second expiry (default 60s)
    so buckets self-clean. Returns True when the call is allowed.
    """
    r = client or pool
    count = await r.incr(key)
    if count == 1:
        await r.expire(key, window)
    return count <= limit
