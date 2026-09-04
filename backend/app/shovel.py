"""Optional RabbitMQ shovel: fan feed events out to a broker.

Hackathon default is OFF (no Docker, no broker install required):
  ENABLE_RMQ=false (default) -> maybe_forward() is a pure no-op.

When an operator runs the brew RabbitMQ (3.13.4) with the management
plugin, setting ENABLE_RMQ=true forwards every feed event to the
amq.topic exchange via the HTTP API (stdlib only, no new deps):
  ENABLE_RMQ=true RMQ_HOST=localhost RMQ_USER=guest RMQ_PASS=guest

Prod note: Cloudflare Queue -> RMQ shovel replaces this; the MVP uses
POST /uploaded + direct Redis PubSub instead.
"""

import asyncio
import base64
import json
import logging
import os
import urllib.request

log = logging.getLogger("samadhaansetu.shovel")


def enabled() -> bool:
    """True only when the operator explicitly opted into RabbitMQ."""
    return os.getenv("ENABLE_RMQ", "false").lower() == "true"


def _post_to_rmq(routing_key: str, payload: str) -> None:  # pragma: no cover
    """Blocking HTTP API publish (always runs in a worker thread)."""
    host = os.getenv("RMQ_HOST", "localhost")
    user = os.getenv("RMQ_USER", "guest")
    password = os.getenv("RMQ_PASS", "guest")
    creds = base64.b64encode(f"{user}:{password}".encode()).decode()
    req = urllib.request.Request(
        f"http://{host}:15672/api/exchanges/%2F/amq.topic/publish",
        data=json.dumps(
            {
                "properties": {},
                "routing_key": routing_key,
                "payload": payload,
                "payload_encoding": "string",
            }
        ).encode(),
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Basic {creds}",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=5) as res:
        if res.status != 200:
            raise RuntimeError(f"rmq publish http {res.status}")


async def maybe_forward(channel: str, event: dict) -> bool:
    """Forward a feed event to RabbitMQ when enabled, else no-op.

    Returns True when forwarded. Never raises: broker failures are logged
    and the Redis path (already published) remains the source of truth.
    """
    if not enabled():
        return False
    try:
        await asyncio.to_thread(
            _post_to_rmq, channel, json.dumps(event)
        )
        return True
    except Exception as e:  # pragma: no cover
        log.warning("rmq forward failed: %s", type(e).__name__)
        return False
