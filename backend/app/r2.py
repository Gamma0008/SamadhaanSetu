"""Cloudflare R2 presigned uploads (boto3 S3-compatible API).

Credentials and endpoint come from the environment only; nothing is logged.
The client is built lazily so importing this module never needs credentials
(dev/test import it freely; tests patch ``app.r2.r2`` with a mock).
"""

import logging
import os

import boto3
from botocore.config import Config
from botocore.exceptions import BotoCoreError, NoCredentialsError

log = logging.getLogger("samadhaansetu.r2")

# Overridable singleton (tests patch app.r2.r2 with a mock client).
r2 = None

PRESIGN_EXPIRES_SECONDS = 3600


def media_key_for(challenge_id: str) -> str:
    return f"challenges/{challenge_id}.jpg"


def milestone_key_for(challenge_id: str, n: int) -> str:
    return f"challenges/{challenge_id}/milestones/{n}.jpg"


def get_client():
    """Return the process-wide R2 client, building it on first use."""
    global r2
    if r2 is None:
        r2 = boto3.client(
            "s3",
            endpoint_url=os.getenv("R2_ENDPOINT"),
            aws_access_key_id=os.getenv("R2_ACCESS_KEY_ID"),
            aws_secret_access_key=os.getenv("R2_SECRET_ACCESS_KEY"),
            config=Config(signature_version="s3v4"),
            region_name="auto",
        )
    return r2


def presign_put(challenge_id: str, content_type: str = "image/jpeg") -> str:
    """Presigned PUT URL for a challenge photo (valid 3600s)."""
    return presign_put_for_key(media_key_for(challenge_id), content_type)


def presign_put_for_key(key: str, content_type: str = "image/jpeg") -> str:
    """Presigned PUT URL for an arbitrary key (e.g. milestone proofs)."""
    client = get_client()
    try:
        return client.generate_presigned_url(
            "put_object",
            Params={
                "Bucket": os.getenv("R2_BUCKET"),
                "Key": key,
                "ContentType": content_type,
            },
            ExpiresIn=PRESIGN_EXPIRES_SECONDS,
        )
    except (BotoCoreError, NoCredentialsError) as e:
        log.warning("r2 presign failed: %s", type(e).__name__)
        raise
