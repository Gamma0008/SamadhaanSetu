"""Live feed: WebSocket broadcast of every marketplace:* event.

Clients connect to /ws and receive {"channel", "event"} frames for quorum,
claims, escrow locks, proofs and releases. Delivery runs on the existing
in-process WS registry in redis_client (publish_* fans out to local queues
AND to Redis PubSub, so other processes stay informed; a cross-process
psubscribe bridge is future work, not needed for single-process MVP).
"""

import asyncio
import logging

from fastapi import APIRouter, WebSocket, WebSocketDisconnect

from . import redis_client
from .claims import CLAIMED_CHANNEL
from .confirms import RELEASE_CHANNEL
from .escrow import ESCROW_CHANNEL
from .proofs import PROOF_CHANNEL
from .redis_client import (
    MARKETPLACE_CHANNEL,
    ws_register,
    ws_unregister,
)

log = logging.getLogger("samadhaansetu.ws")

router = APIRouter(tags=["feed"])

WS_CHANNELS = [
    MARKETPLACE_CHANNEL,
    CLAIMED_CHANNEL,
    ESCROW_CHANNEL,
    PROOF_CHANNEL,
    RELEASE_CHANNEL,
]


@router.get("/ws/test")
async def ws_test():
    """Manual trigger: fan a test event out to every /ws client."""
    event = {"type": "test", "msg": "hello feed"}
    await redis_client.publish_event(MARKETPLACE_CHANNEL, event)
    return {"ok": True, "event": event}


@router.websocket("/ws")
async def feed(websocket: WebSocket):
    """Push feed events until the client disconnects.

    Optional ?channel= (repeatable) subscribes to per-challenge
    collab:/challenge: channels and to audit:global (every committed
    write publishes there); names are charset-validated, max 64 chars.
    """
    await websocket.accept()
    extra = []
    for name in websocket.query_params.getlist("channel"):
        if (
            len(name) <= 64
            and all(c.isalnum() or c in ":_-" for c in name)
            and (
                name.startswith("collab:")
                or name.startswith("challenge:")
                or name.startswith("audit:")
            )
        ):
            extra.append(name)
    queues = [(ch, ws_register(channel=ch)) for ch in [*WS_CHANNELS, *extra]]
    try:
        while True:
            getters = {asyncio.ensure_future(q.get()): ch for ch, q in queues}
            receiver = asyncio.ensure_future(websocket.receive_text())
            tasks = [*getters, receiver]
            done, pending = await asyncio.wait(
                tasks, return_when=asyncio.FIRST_COMPLETED
            )
            for task in pending:
                task.cancel()
            if pending:
                await asyncio.gather(*pending, return_exceptions=True)
            if receiver in done:
                try:
                    receiver.result()
                except Exception:
                    break  # disconnect (or broken pipe): unregister + exit
                continue  # client text (heartbeat): ignored
            for task in done:
                if task is receiver:
                    continue
                try:
                    await websocket.send_json(
                        {"channel": getters[task], "event": task.result()}
                    )
                except Exception:
                    return  # send failed: finally unregisters, then exit
    finally:
        for ch, q in queues:
            ws_unregister(q, channel=ch)
