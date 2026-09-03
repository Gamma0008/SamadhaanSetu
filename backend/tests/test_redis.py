"""Redis tests: PubSub publish, OSM cache, rate limits, stats cache.

Publish/cache-call assertions use a mocked client; stateful behaviour
(rate windows, TTLs, round-trips) runs against fakeredis. No live server.
"""

import json
from unittest.mock import AsyncMock, patch

import fakeredis.aioredis as fakeredis
import pytest

from app import cache as stats_cache
from app import redis_client
from app.redis_client import (
    MARKETPLACE_CHANNEL,
    cache_osm,
    check_osm_rate,
    check_rate_limit,
    get_cached_osm,
    publish_marketplace,
    ws_register,
    ws_unregister,
)


@pytest.mark.asyncio
async def test_publish_marketplace_calls_publish():
    client = AsyncMock()
    event = {"id": "c1", "status": "verified"}
    await publish_marketplace(event, client=client)
    client.publish.assert_awaited_once_with(MARKETPLACE_CHANNEL, json.dumps(event))


@pytest.mark.asyncio
async def test_cache_osm_setex():
    client = AsyncMock()
    await cache_osm("Ranchi", {"lat": "23.35"}, ttl=86400, client=client)
    client.setex.assert_awaited_once_with(
        "osm:Ranchi", 86400, json.dumps({"lat": "23.35"})
    )


@pytest.mark.asyncio
async def test_osm_rate_limit_blocks_second_call_same_second():
    client = fakeredis.FakeRedis(decode_responses=True)
    with patch("asyncio.sleep", new=AsyncMock()) as asleep:
        await check_osm_rate(client=client)  # first in window: no wait
        asleep.assert_not_awaited()
        await check_osm_rate(client=client)  # second in same window: waits
        asleep.assert_awaited_once_with(1)
    assert await client.ttl(redis_client.OSM_RATE_KEY) <= 1


@pytest.mark.asyncio
async def test_osm_cache_roundtrip_and_miss():
    client = fakeredis.FakeRedis(decode_responses=True)
    assert await get_cached_osm("Nowhere", client=client) is None
    payload = {"lat": "23.35", "lon": "85.30"}
    await cache_osm("Ranchi", payload, client=client)
    assert await get_cached_osm("Ranchi", client=client) == payload
    assert await client.ttl("osm:Ranchi") <= 86400


@pytest.mark.asyncio
async def test_publish_fans_out_to_ws_registry():
    client = fakeredis.FakeRedis(decode_responses=True)
    queue = ws_register()
    try:
        event = {"id": "c2", "status": "verified"}
        await publish_marketplace(event, client=client)
        assert await queue.get() == event
    finally:
        ws_unregister(queue)


@pytest.mark.asyncio
async def test_generic_rate_limit_uses_60s_expiry():
    client = fakeredis.FakeRedis(decode_responses=True)
    assert await check_rate_limit("rl:test", limit=1, client=client) is True
    assert await check_rate_limit("rl:test", limit=1, client=client) is False
    assert await client.ttl("rl:test") <= 60


@pytest.mark.asyncio
async def test_get_stats_cached_60s():
    client = fakeredis.FakeRedis(decode_responses=True)
    calls = 0

    async def compute():
        nonlocal calls
        calls += 1
        return {"challenges": 7, "funded": 2}

    first = await stats_cache.get_stats(client=client, compute=compute)
    second = await stats_cache.get_stats(client=client, compute=compute)
    assert (first, second) == ({"challenges": 7, "funded": 2},) * 2
    assert calls == 1  # second call served from cache
    assert await client.ttl(stats_cache.STATS_KEY) <= 60
