"""RabbitMQ tests: publish, fallback, consumer ack/nack, topology.

The broker is never touched: app.mq.get_connection and worker helpers are
replaced with fakes. test_mq live behavior is proven separately with a
running brew broker + worker (see report).
"""

import json
from unittest.mock import AsyncMock

import pytest

from app import mq as mq_mod
from app import worker as worker_mod


class FakeExchange:
    def __init__(self):
        self.published = []

    async def publish(self, message, routing_key):
        self.published.append((message, routing_key))


class FakeChannel:
    def __init__(self, exchange):
        self._exchange = exchange
        self.declared_queues = []
        self.binds = []

    async def get_exchange(self, name):
        return self._exchange

    async def declare_exchange(self, name, kind, durable=True):
        self.exchange_declared = (name, kind, durable)
        return FakeExchange()

    async def declare_queue(self, name, durable=True, arguments=None):
        self.declared_queues.append((name, arguments))

        async def _bind(exchange, routing_key):
            self.binds.append((name, routing_key))

        channel = self

        class FakeQueue:
            async def bind(self, exchange, routing_key):
                await _bind(exchange, routing_key)

        return FakeQueue()


class FakeConn:
    def __init__(self, channel):
        self._channel = channel
        self.closed = False

    async def channel(self, publisher_confirms=False):
        self.confirms = publisher_confirms
        return self._channel

    async def close(self):
        self.closed = True


def _patched_conn(monkeypatch, channel):
    conn = FakeConn(channel)

    async def _conn():
        return conn

    monkeypatch.setattr(mq_mod, "get_connection", _conn)
    return conn


def test_publish_challenge_created_called(monkeypatch):
    exchange = FakeExchange()
    conn = _patched_conn(monkeypatch, FakeChannel(exchange))
    import asyncio

    asyncio.run(
        mq_mod.publish(
            "challenge.created", {"challenge_id": "cid-1", "district": "Gumla"}
        )
    )
    assert conn.closed is True
    assert len(exchange.published) == 1
    message, routing_key = exchange.published[0]
    assert routing_key == "challenge.created"
    assert json.loads(message.body) == {
        "challenge_id": "cid-1",
        "district": "Gumla",
    }
    assert message.content_type == "application/json"
    import aio_pika

    assert message.delivery_mode == aio_pika.DeliveryMode.PERSISTENT


def test_publish_fallback_on_mq_down_uses_background(http, _clean, httpx_mock):
    from conftest import OSM_RANCHI, _payload

    # conftest forces mq_publish to raise, so intake must fall back to the
    # in-process triage: row reaches awaiting_verify + triaged audit row.
    httpx_mock.add_response(json=OSM_RANCHI)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 202
    cid = r.json()["challenge_id"]
    audit = http.get(f"/api/v1/challenges/{cid}/audit").json()
    actions = [a["action"] for a in audit]
    assert "created" in actions
    assert "triaged" in actions


class FakeMessage:
    def __init__(self, body: dict):
        self.body = json.dumps(body).encode()
        self.acked = False
        self.nacked = False

    def process(self, requeue=False):
        outer = self
        assert requeue is False  # worker never requeues (DLQ instead)

        class Ctx:
            async def __aenter__(self):
                return outer

            async def __aexit__(self, exc_type, exc, tb):
                if exc_type is None:
                    outer.acked = True
                else:
                    outer.nacked = True
                return False  # propagate, like aio-pika

        return Ctx()


def test_consumer_acks_on_success(monkeypatch):
    monkeypatch.setattr(
        worker_mod, "triage_created", AsyncMock(return_value=True)
    )
    published = []
    monkeypatch.setattr(
        worker_mod, "publish", AsyncMock(side_effect=lambda rk, b: published.append((rk, b)))
    )
    import asyncio

    msg = FakeMessage({"challenge_id": "cid-9"})
    asyncio.run(worker_mod.on_created(msg, pool=object()))
    assert msg.acked is True
    assert published == [("challenge.triaged", {"challenge_id": "cid-9", "moved": True})]


def test_consumer_nacks_to_dlq_on_db_error(monkeypatch):
    monkeypatch.setattr(
        worker_mod, "triage_created", AsyncMock(side_effect=RuntimeError("db down"))
    )
    import asyncio

    msg = FakeMessage({"challenge_id": "cid-9"})
    with pytest.raises(RuntimeError):
        asyncio.run(worker_mod.on_created(msg, pool=object()))
    assert msg.acked is False
    assert msg.nacked is True  # broker dead-letters (no requeue)


def test_topology_declares_quorum_queues(monkeypatch):
    import asyncio

    channel = FakeChannel(FakeExchange())
    asyncio.run(mq_mod.declare_topology(channel))
    names = [name for name, _ in channel.declared_queues]
    assert names == [
        "challenges.created.q",
        "media.uploaded.q",
        "triaged.q",
        "challenges.dlq",
    ]
    for name, args in channel.declared_queues:
        assert args["x-queue-type"] == "quorum"
    for name, args in channel.declared_queues[:3]:
        assert args["x-dead-letter-exchange"] == "sicp.events"
        assert args["x-dead-letter-routing-key"] == "dlq"
    assert ("challenges.dlq", "dlq") in channel.binds
