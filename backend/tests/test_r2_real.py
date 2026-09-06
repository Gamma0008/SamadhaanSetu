"""Real R2 verification (Report.md Section 16): live credentials, not mocks.

Branches on app.r2.is_mock(): with keys in .env the tests hit real R2
(presign is offline-signed, list_buckets needs network); without keys they
skip instead of failing so CI stays green.
"""

import os
import uuid

import pytest
from dotenv import load_dotenv

load_dotenv()

from app import r2 as r2_mod
from conftest import _payload


def test_r2_config_has_keys():
    if r2_mod.is_mock():
        pytest.skip("no R2 keys configured (mock mode)")
    assert os.getenv("R2_BUCKET"), "R2_BUCKET must be set"
    assert "r2.cloudflarestorage.com" in os.getenv("R2_ENDPOINT", "")


def test_presign_returns_real_url_not_mock_when_keys_set(monkeypatch):
    if r2_mod.is_mock():
        pytest.skip("no R2 keys configured (mock mode)")
    # Force a fresh client so no other test's mock leaks in.
    monkeypatch.setattr(r2_mod, "r2", None)
    url = r2_mod.presign_put("verify-r2-probe", "image/jpeg")
    assert "mock-r2-url" not in url
    assert url.startswith("https://")
    assert "challenges/verify-r2-probe.jpg" in url


def test_s3_list_buckets_contains_samadhaansetu():
    if r2_mod.is_mock():
        pytest.skip("no R2 keys configured (mock mode)")
    client = r2_mod.get_s3()
    resp = client.list_buckets()
    names = [b["Name"] for b in resp.get("Buckets", [])]
    assert os.getenv("R2_BUCKET") in names


def test_uploaded_head_fails_without_put(http, _clean, monkeypatch, httpx_mock):
    from conftest import OSM_RANCHI

    httpx_mock.add_response(json=OSM_RANCHI)
    created = http.post("/api/v1/challenges", json=_payload()).json()
    challenge_id = created["challenge_id"]
    # Simulate "client never PUT to upload_url": HEAD reports missing.
    monkeypatch.setattr(r2_mod, "head_exists", lambda key: False)
    r = http.post(
        f"/api/v1/challenges/{challenge_id}/uploaded",
        json={"media_key": f"challenges/{challenge_id}.jpg"},
    )
    assert r.status_code == 404
    assert "PUT" in r.json()["detail"]
