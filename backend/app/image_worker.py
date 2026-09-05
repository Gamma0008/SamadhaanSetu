"""Thumbnail pipeline: validate -> cover-resize -> R2 (Pillow, mozjpeg-equiv).

Reference compressor is sharp 0.33.1 (Node; see sharp.pixelplumbing.com) and
mobile uses expo-image-manipulator 12.0. The Python backend is Pillow-only:
``make_thumb`` is pure bytes-in/bytes-out (unit-testable); ``create_thumb``
does the R2 download/upload and is mock-safe (no credentials -> key
computed, nothing stored, created=False).
"""

import hashlib
import io
import logging
import os

from PIL import Image, ImageOps

log = logging.getLogger("samadhaansetu.thumbs")

MAX_IMAGE_BYTES = 10 * 1024 * 1024
ALLOWED_FORMATS = ("JPEG", "PNG", "WEBP")


def thumb_key_for(media_key: str, size: int = 300) -> str:
    """challenges/<id>.jpg -> challenges/<id>/thumb_300.jpg."""
    base = media_key.rsplit(".", 1)[0]
    return f"{base}/thumb_{size}.jpg"


def make_thumb(image_bytes: bytes, size: int = 300) -> bytes:
    """Validate and cover-resize to (size, size*2//5) JPEG bytes.

    Raises ValueError on >10MB input or non JPEG/PNG/WEBP content.
    """
    if len(image_bytes) > MAX_IMAGE_BYTES:
        raise ValueError(f"image too large: {len(image_bytes)} > {MAX_IMAGE_BYTES}")
    try:
        img = Image.open(io.BytesIO(image_bytes))
        img.load()
    except Exception as e:
        raise ValueError(f"unreadable image: {type(e).__name__}")
    if img.format not in ALLOWED_FORMATS:
        raise ValueError(f"unsupported format: {img.format}")
    thumb = ImageOps.fit(
        img.convert("RGB"), (size, size * 2 // 5), Image.LANCZOS
    )
    out = io.BytesIO()
    # quality=75 progressive is the Pillow mozjpeg equivalent for this demo.
    thumb.save(out, format="JPEG", quality=75, progressive=True)
    return out.getvalue()


def create_thumb(media_key: str, size: int = 300) -> dict:
    """Best-effort thumbnail for an uploaded key.

    Returns {"thumb_key", "md5", "bytes", "created"}; created=False when R2
    is unconfigured (mock/dev) or the source object is absent. Never raises
    for missing source (caller decides); raises ValueError on bad bytes.
    """
    from . import r2 as r2_mod

    thumb_key = thumb_key_for(media_key, size)
    try:
        client = r2_mod.get_client()
        if os.getenv("R2_ENDPOINT") is None:
            raise ValueError("R2 unconfigured")
        obj = client.get_object(
            Bucket=os.getenv("R2_BUCKET"), Key=media_key
        )
        raw = obj["Body"].read()
    except Exception as e:
        log.warning("thumb skipped for %s: %s", media_key, type(e).__name__)
        return {
            "thumb_key": thumb_key,
            "md5": None,
            "bytes": 0,
            "created": False,
        }
    data = make_thumb(raw, size)
    md5 = hashlib.md5(data).hexdigest()
    client.put_object(
        Bucket=os.getenv("R2_BUCKET"),
        Key=thumb_key,
        Body=data,
        ContentType="image/jpeg",
    )
    log.info("thumb stored %s (%d bytes, md5 %s)", thumb_key, len(data), md5)
    return {"thumb_key": thumb_key, "md5": md5, "bytes": len(data), "created": True}
