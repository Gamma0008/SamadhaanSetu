"""RabbitMQ topology + publisher (aio-pika 9.4.3, topic exchange, quorum queues).

Exchange ``sicp.events`` (topic, durable). Queues are quorum type with a
dead-letter path back to the exchange under routing key ``dlq``. Publishes
use publisher confirms + persistent delivery; the URL comes from the
environment only (RABBITMQ_URL, default localhost guest).
"""

import json
import logging
import os

import aio_pika

log = logging.getLogger("samadhaansetu.mq")

EXCHANGE = "sicp.events"
QUEUES = {
    "challenges.created.q": "challenge.created",
    "media.uploaded.q": "challenge.media.uploaded",
    "triaged.q": "challenge.triaged",
}
DLQ = "challenges.dlq"
DEFAULT_URL = "amqp://guest:guest@localhost:5672/"


def _url() -> str:
    return os.getenv("RABBITMQ_URL", DEFAULT_URL)


async def get_connection() -> aio_pika.abc.AbstractRobustConnection:
    return await aio_pika.connect_robust(_url())


async def declare_topology(channel) -> aio_pika.abc.AbstractExchange:
    """Declare exchange + quorum queues + DLQ; safe to call on every boot."""
    exchange = await channel.declare_exchange(
        EXCHANGE, aio_pika.ExchangeType.TOPIC, durable=True
    )
    for queue_name, routing_key in QUEUES.items():
        queue = await channel.declare_queue(
            queue_name,
            durable=True,
            arguments={
                "x-queue-type": "quorum",
                "x-dead-letter-exchange": EXCHANGE,
                "x-dead-letter-routing-key": "dlq",
            },
        )
        await queue.bind(exchange, routing_key)
    dlq = await channel.declare_queue(
        DLQ, durable=True, arguments={"x-queue-type": "quorum"}
    )
    await dlq.bind(exchange, "dlq")
    return exchange


async def publish(routing_key: str, body: dict) -> None:
    """Publish one persistent event with confirms; raises when down."""
    conn = await get_connection()
    try:
        ch = await conn.channel(publisher_confirms=True)
        try:
            exchange = await ch.get_exchange(EXCHANGE)
        except Exception:
            exchange = await declare_topology(ch)
        await exchange.publish(
            aio_pika.Message(
                body=json.dumps(body).encode(),
                delivery_mode=aio_pika.DeliveryMode.PERSISTENT,
                content_type="application/json",
            ),
            routing_key=routing_key,
        )
    finally:
        await conn.close()
