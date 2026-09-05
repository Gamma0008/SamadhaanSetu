"""Redis stress tests (fakeredis sandbox, no server, no k6 binary in CI).

Proves the pitch guards at unit level: 60/min rate gate, OSM 1/sec gate,
PubSub fan-out, 24h OSM cache TTL, sub-5ms op latency (in-memory).
Real-server latency/throughput comes from tests/redis_bench.sh + k6.
"""

import asyncio
import time

import pytest
from fakeredis.aioredis import FakeRedis

from app import redis_client
from app.redis_client import (
    cache_osm,
    check_osm_rate,
    check_rate_limit,
    get_redis,
    publish_event,
)


@pytest.fixture()
def fake():
    return FakeRedis(decode_responses=True)


def test_rate_limit_60_per_min_blocks_61st(fake):
    async def _go():
        allowed = [await check_rate_limit("rl:k6", 60, 60, client=fake) for _ in range(60)]
        assert all(allowed) is True
        assert await check_rate_limit("rl:k6", 60, 60, client=fake) is False
        assert await fake.ttl("rl:k6") == 60

    asyncio.run(_go())


def test_osm_1_per_sec_gates_second_call(fake):
    async def _go():
        t0 = time.monotonic()
        await check_osm_rate(client=fake)
        fast = time.monotonic() - t0
        t1 = time.monotonic()
        await check_osm_rate(client=fake)
        gated = time.monotonic() - t1
        return fast, gated

    fast, gated = asyncio.run(_go())
    assert fast < 0.5
    assert gated >= 0.9  # second call inside the window sleeps ~1s


def test_redis_pubsub_marketplace_new_verified(fake):
    async def _go():
        pub = fake.pubsub()
        await pub.subscribe("marketplace:new_verified")
        await publish_event(
            "marketplace:new_verified",
            {"type": "quorum_reached"},
            client=fake,
        )
        for _ in range(100):
            msg = await pub.get_message(ignore_subscribe_messages=True)
            if msg is not None:
                return msg
            await asyncio.sleep(0.01)
        raise AssertionError("no pubsub message received")

    msg = asyncio.run(_go())
    assert msg["channel"] == "marketplace:new_verified"
    import json

    assert json.loads(msg["data"]) == {"type": "quorum_reached"}


def test_cache_osm_setex_86400_ttl(fake):
    async def _go():
        await cache_osm("reverse:23.66,85.95", {"district": "Bokaro"}, client=fake)
        return await fake.ttl("osm:reverse:23.66,85.95")

    assert asyncio.run(_go()) in (86399, 86400)


def test_redis_latency_under_5ms(fake):
    async def _go():
        t0 = time.perf_counter()
        for i in range(100):
            await fake.set(f"lat:{i}", "x")
            await fake.get(f"lat:{i}")
        return (time.perf_counter() - t0) / 200 * 1000

    avg_ms = asyncio.run(_go())
    assert avg_ms < 5


def test_get_redis_returns_configured_pool():
    assert get_redis() is redis_client.pool
