"""R2 presigned upload tests: presign params, intake URL, /uploaded audit.

boto3 is never hit: the client at app.r2.r2 is replaced with a mock whose
generate_presigned_url builds deterministic r2.dev URLs from Params.
"""

import json
import uuid
from unittest.mock import MagicMock

import asyncpg
import pytest
from conftest import OSM_RANCHI, TEST_DSN, _payload

from app import r2 as r2_mod


def _mock_client():
    mock = MagicMock()

    def _fake_presign(OperationName, Params=None, ExpiresIn=None):
        assert OperationName == "put_object"
        key = Params["Key"]
        return (
            f"https://test.r2.dev/{key}"
            f"?X-Amz-Expires={ExpiresIn}&X-Amz-Signature=abc123"
        )

    mock.generate_presigned_url.side_effect = _fake_presign
    return mock


def test_presign_put_key_expiry_contenttype(monkeypatch):
    mock = _mock_client()
    monkeypatch.setattr(r2_mod, "r2", mock)
    r2_mod.presign_put("cid-9", "image/png")
    _, kwargs = mock.generate_presigned_url.call_args
    assert kwargs["Params"]["Key"] == "challenges/cid-9.jpg"
    assert kwargs["Params"]["ContentType"] == "image/png"
    assert kwargs["ExpiresIn"] == 3600


def test_presign_put_url_contains_id_and_expiry(monkeypatch):
    monkeypatch.setattr(r2_mod, "r2", _mock_client())
    url = r2_mod.presign_put("cid-7")
    assert "challenges/cid-7.jpg" in url
    assert "X-Amz-Expires=3600" in url
    assert "X-Amz-Signature=" in url


def test_post_challenges_returns_r2_url(http, _clean, monkeypatch, httpx_mock):
    monkeypatch.setattr(r2_mod, "r2", _mock_client())
    httpx_mock.add_response(json=OSM_RANCHI)
    r = http.post("/api/v1/challenges", json=_payload())
    assert r.status_code == 202
    body = r.json()
    assert "r2.dev" in body["upload_url"]
    assert f"challenges/{body['challenge_id']}.jpg" in body["upload_url"]


@pytest.mark.asyncio
async def test_uploaded_inserts_audit(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    created = http.post("/api/v1/challenges", json=_payload()).json()
    challenge_id = created["challenge_id"]
    media_key = f"challenges/{challenge_id}.jpg"

    r = http.post(
        f"/api/v1/challenges/{challenge_id}/uploaded",
        json={"media_key": media_key},
    )
    assert r.status_code == 200
    assert r.json() == {
        "challenge_id": challenge_id,
        "media_key": media_key,
        # Triage (delay patched to 0) already queued it for verification.
        "status": "awaiting_verify",
    }

    conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
    try:
        stored = await conn.fetchval(
            "SELECT media_key FROM challenges WHERE id = $1::uuid", challenge_id
        )
        rows = await conn.fetch(
            "SELECT action, payload FROM audit_log WHERE challenge_id = $1::uuid",
            challenge_id,
        )
    finally:
        await conn.close()
    assert stored == media_key
    uploaded = [x for x in rows if x["action"] == "media_uploaded"]
    assert len(uploaded) == 1
    assert json.loads(uploaded[0]["payload"])["media_key"] == media_key


def test_uploaded_unknown_and_bad_id(http, _clean):
    r = http.post(
        f"/api/v1/challenges/{uuid.uuid4()}/uploaded",
        json={"media_key": "challenges/x.jpg"},
    )
    assert r.status_code == 404
    r = http.post(
        "/api/v1/challenges/not-a-uuid/uploaded",
        json={"media_key": "challenges/x.jpg"},
    )
    assert r.status_code == 400
