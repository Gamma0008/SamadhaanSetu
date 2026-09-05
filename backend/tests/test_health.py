from fastapi.testclient import TestClient
from app.main import app
client = TestClient(app)
def test_healthz():
    r = client.get("/healthz")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"
    assert "version" in r.json()


def test_cors_preflight_allows_frontend_origin():
    """Browser preflight from localhost:3000 must pass (else 'Failed to fetch')."""
    r = client.options(
        "/api/v1/marketplace",
        headers={
            "Origin": "http://localhost:3000",
            "Access-Control-Request-Method": "GET",
        },
    )
    assert r.status_code == 200
    assert r.headers["access-control-allow-origin"] == "http://localhost:3000"


def test_cors_preflight_allows_auth_and_patch():
    """Board requests carry Authorization + PATCH: preflight must allow both."""
    r = client.options(
        "/api/v1/collab/00000000-0000-0000-0000-000000000000/board",
        headers={
            "Origin": "http://localhost:3000",
            "Access-Control-Request-Method": "GET",
            "Access-Control-Request-Headers": "authorization",
        },
    )
    assert r.status_code == 200
    r = client.options(
        "/api/v1/collab/tasks/00000000-0000-0000-0000-000000000000/move",
        headers={
            "Origin": "http://localhost:3000",
            "Access-Control-Request-Method": "PATCH",
            "Access-Control-Request-Headers": "authorization,content-type",
        },
    )
    assert r.status_code == 200
