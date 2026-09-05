"""Public thumbnails: presigned GET for per-challenge thumbs."""

from uuid import UUID

import asyncpg
from fastapi import APIRouter, Depends, HTTPException, Query

from .db import db_pool
from .image_worker import thumb_key_for
from .r2 import presign_get

router = APIRouter(prefix="/api/v1", tags=["media"])

MOCK_THUMB_URL = "mock-r2-thumb-to-be-replaced"


@router.get("/challenges/{challenge_id}/thumb", status_code=200)
async def get_thumb(
    challenge_id: str,
    size: int = Query(default=300, ge=50, le=1200),
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Thumb URL for a challenge photo (300x120 cover at size=300).

    404 when the challenge is unknown or no photo was uploaded yet
    (PUT to the presigned upload_url, then POST /uploaded, first).
    """
    try:
        cid = str(UUID(challenge_id))
    except ValueError:
        raise HTTPException(status_code=400, detail="invalid challenge_id")
    async with pool.acquire() as conn:
        media_key = await conn.fetchval(
            "SELECT media_key FROM challenges WHERE id = $1::uuid", cid
        )
    if media_key is None:
        raise HTTPException(status_code=404, detail="challenge not found")
    if not media_key:
        raise HTTPException(
            status_code=404,
            detail="no media - PUT to upload_url then POST /uploaded first",
        )
    thumb_key = thumb_key_for(media_key, size)
    try:
        thumb_url = presign_get(thumb_key)
    except Exception as e:
        import logging

        logging.getLogger("samadhaansetu.media").warning(
            "thumb presign failed, returning mock: %s", type(e).__name__
        )
        thumb_url = MOCK_THUMB_URL
    return {
        "challenge_id": cid,
        "size": size,
        "media_key": media_key,
        "thumb_key": thumb_key,
        "thumb_url": thumb_url,
    }
