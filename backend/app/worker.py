"""Triage consumer: challenge.created -> awaiting_verify + triaged audit.

Run: ``python -m app.worker`` (needs DATABASE_URL, REDIS_URL, RABBITMQ_URL).
Manual ack via ``message.process(requeue=False)``: success acks, any
exception nacks without requeue and the broker dead-letters to
``challenges.dlq``. Ack happens only after the DB commit.
"""

import asyncio
import json
import logging
import os

import aio_pika
import asyncpg

from .mq import DLQ, QUEUES, declare_topology, get_connection, publish

log = logging.getLogger("samadhaansetu.worker")

TRIAGE_SLEEP_SECONDS = 2.0


async def triage_created(pool: asyncpg.Pool, challenge_id: str) -> bool:
    """Flip processing -> awaiting_verify + triaged audit. Returns True if
    the row moved (False = already handled, still ack)."""
    await asyncio.sleep(TRIAGE_SLEEP_SECONDS)
    async with pool.acquire() as conn:
        async with conn.transaction():
            status = await conn.fetchval(
                "UPDATE challenges SET status = 'awaiting_verify'"
                " WHERE id = $1::uuid AND status = 'processing'"
                " RETURNING status",
                challenge_id,
            )
            if status is None:
                return False
            await conn.execute(
                "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
                " VALUES ($1::uuid, $2, $3, $4, $5::jsonb)",
                challenge_id,
                "triage-worker",
                "system",
                "triaged",
                json.dumps({"status": "awaiting_verify"}),
            )
    return True


async def on_created(message: aio_pika.IncomingMessage, pool: asyncpg.Pool) -> None:
    async with message.process(requeue=False):
        data = json.loads(message.body)
        moved = await triage_created(pool, data["challenge_id"])
        await publish(
            "challenge.triaged",
            {"challenge_id": data["challenge_id"], "moved": moved},
        )


async def run_worker() -> None:
    pool = await asyncpg.create_pool(
        os.getenv("DATABASE_URL"), min_size=1, max_size=5, statement_cache_size=0
    )
    conn = await get_connection()
    ch = await conn.channel()
    await ch.set_qos(prefetch_count=10)
    await declare_topology(ch)
    queue = await ch.get_queue("challenges.created.q")
    await queue.consume(lambda msg: on_created(msg, pool))
    log.warning("worker consuming %s (DLQ %s)", "challenges.created.q", DLQ)
    await asyncio.Future()  # run forever


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO)
    asyncio.run(run_worker())
