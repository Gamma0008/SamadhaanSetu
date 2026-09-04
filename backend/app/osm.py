"""OSM Nominatim reverse geocoding with a two-tier cache.

Lookup order: Redis (24h) -> Postgres osm_cache -> live Nominatim call
(rate-gated to 1 req/sec per OSM usage policy). Live responses are written
back to both tiers. District is derived from the address block.
"""

import json
import os

import httpx

from . import redis_client

# Required by the OSM usage policy: every request must carry a User-Agent.
USER_AGENT = "SamadhaanSetu/1.0 (contact@samadhaansetu.in)"
NOMINATIM_URL = os.getenv(
    "OSM_NOMINATIM_URL", "https://nominatim.openstreetmap.org"
).rstrip("/")
OSM_TIMEOUT_SECONDS = 10.0


def _cache_key(lat: float, lon: float) -> str:
    # 5 decimals ~= 1m precision: stable keys, good hit rate.
    return f"reverse:{round(lat, 5)},{round(lon, 5)}"


def district_from_osm(data: dict) -> str | None:
    """Derive a district name from a Nominatim reverse response."""
    address = data.get("address") or {}
    for field in (
        "state_district",
        "county",
        "city_district",
        "city",
        "town",
        "village",
        "state",
    ):
        if address.get(field):
            return address[field]
    return None


async def reverse_geocode(lat: float, lon: float, pg) -> dict:
    """Return the Nominatim reverse-geocode JSON for (lat, lon).

    ``pg`` is an asyncpg connection (or pool). All SQL is parameterized.
    Raises httpx.HTTPStatusError when Nominatim answers with an error status.
    """
    key = _cache_key(lat, lon)

    # Tier 1: Redis.
    cached = await redis_client.get_cached_osm(key)
    if cached is not None:
        return cached

    # Tier 2: Postgres osm_cache (survives Redis flushes).
    row = await pg.fetchrow("SELECT response FROM osm_cache WHERE query = $1", key)
    if row is not None:
        data = json.loads(row["response"])
        await redis_client.cache_osm(key, data)
        return data

    # Tier 3: live Nominatim call, rate-gated to 1 req/sec.
    await redis_client.check_osm_rate()
    async with httpx.AsyncClient(timeout=OSM_TIMEOUT_SECONDS) as client:
        resp = await client.get(
            f"{NOMINATIM_URL}/reverse",
            params={"lat": lat, "lon": lon, "format": "json"},
            headers={"User-Agent": USER_AGENT},
        )
        resp.raise_for_status()
        data = resp.json()

    await pg.execute(
        "INSERT INTO osm_cache (query, response) VALUES ($1, $2::jsonb)"
        " ON CONFLICT (query) DO UPDATE"
        " SET response = EXCLUDED.response, cached_at = now()",
        key,
        json.dumps(data),
    )
    await redis_client.cache_osm(key, data)
    return data
