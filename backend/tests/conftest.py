"""Shared fixtures: isolated sicp_test DB, TestClient, clean-slate per test.

The `http` session fixture serves the FastAPI app with the asyncpg pool
dependency overridden to a sicp_test pool created inside the TestClient
portal loop (starlette spawns a fresh loop per request without `with`,
which breaks loop-bound pools). `_clean` truncates writable tables,
freezes triage, and swaps the Redis pool for fakeredis.
"""

import asyncio
import uuid
from pathlib import Path

import asyncpg
import pytest
from fakeredis.aioredis import FakeRedis
from fastapi.testclient import TestClient

from app import main
from app import redis_client
from app.main import app

ADMIN_DSN = "postgresql://localhost:5432/postgres"
TEST_DB = "sicp_test"
TEST_DSN = f"postgresql://localhost:5432/{TEST_DB}"
MIGRATION_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "001_init.sql"
).read_text()
MIGRATION_002_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "002_district.sql"
).read_text()
MIGRATION_003_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "003_confirms.sql"
).read_text()
MIGRATION_004_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "004_language.sql"
).read_text()
MIGRATION_005_SQL = (
    Path(__file__).resolve().parent.parent / "migrations" / "005_users_tasks.sql"
).read_text()

OSM_RANCHI = {
    "place_id": 1,
    "lat": "23.35",
    "lon": "85.30",
    "display_name": "Ranchi, Jharkhand, India",
    "address": {"county": "Ranchi", "state": "Jharkhand", "country": "India"},
}


def _payload(**over):
    body = {
        "client_request_id": "t-" + str(uuid.uuid4()),
        "title": "Broken handpump needs urgent repair work",
        "description": "No water for a week",
        "category": "governance",
        "lat": 23.35,
        "lon": 85.30,
    }
    body.update(over)
    return body


def _ensure_db():
    async def _setup():
        admin = await asyncpg.connect(ADMIN_DSN, statement_cache_size=0)
        try:
            exists = await admin.fetchval(
                "SELECT 1 FROM pg_database WHERE datname = $1", TEST_DB
            )
            if not exists:
                await admin.execute(f'CREATE DATABASE "{TEST_DB}"')
        finally:
            await admin.close()
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            if await conn.fetchval("SELECT to_regclass('public.challenges')") is None:
                await conn.execute(MIGRATION_SQL)
            has_district = await conn.fetchval(
                "SELECT 1 FROM information_schema.columns"
                " WHERE table_name = 'challenges' AND column_name = 'district'"
            )
            if not has_district:
                await conn.execute(MIGRATION_002_SQL)
            if await conn.fetchval("SELECT to_regclass('public.confirms')") is None:
                await conn.execute(MIGRATION_003_SQL)
            has_lang = await conn.fetchval(
                "SELECT 1 FROM information_schema.columns"
                " WHERE table_name = 'challenges' AND column_name = 'lang'"
            )
            if not has_lang:
                await conn.execute(MIGRATION_004_SQL)
            has_users = await conn.fetchval(
                "SELECT to_regclass('public.users')"
            )
            if has_users is None:
                await conn.execute(MIGRATION_005_SQL)
            has_position = await conn.fetchval(
                "SELECT 1 FROM information_schema.columns"
                " WHERE table_name = 'tasks' AND column_name = 'position'"
            )
            if not has_position:
                await conn.execute(
                    (
                        Path(__file__).resolve().parent.parent
                        / "migrations"
                        / "006_task_blocks.sql"
                    ).read_text()
                )
        finally:
            await conn.close()

    asyncio.run(_setup())


_test_pool = None


async def _test_pool_factory():
    """Create the test pool lazily inside the TestClient portal loop."""
    global _test_pool
    if _test_pool is None:
        _test_pool = await asyncpg.create_pool(
            TEST_DSN, min_size=1, max_size=5, statement_cache_size=0
        )
    return _test_pool


async def _close_test_pool():
    global _test_pool
    if _test_pool is not None:
        await _test_pool.close()
        _test_pool = None


@pytest.fixture(scope="session")
def http():
    _ensure_db()
    app.dependency_overrides[main.db_pool] = _test_pool_factory
    # NOTE: the `with` block is required: without it starlette spins a fresh
    # portal (event loop) per request, which breaks the loop-bound asyncpg pool.
    with TestClient(app) as client:
        yield client
        client.portal.call(_close_test_pool)
    app.dependency_overrides.clear()


@pytest.fixture()
def _clean(monkeypatch):
    async def _truncate():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            await conn.execute(
                "TRUNCATE audit_log, verifications, claims, escrow, confirms,"
                " tasks, challenges, users, osm_cache"
            )
        finally:
            await conn.close()

    asyncio.run(_truncate())
    monkeypatch.setattr(main, "TRIAGE_DELAY_SECONDS", 0)
    # Force the BackgroundTasks fallback: the local broker is up, but no
    # worker consumes in tests, so a successful publish would leave rows
    # stuck in processing. test_mq.py covers the real publish path.
    async def _mq_down(*args, **kwargs):
        raise RuntimeError("mq disabled in tests")

    monkeypatch.setattr(main, "mq_publish", _mq_down)
    monkeypatch.setattr(redis_client, "pool", FakeRedis(decode_responses=True))
    yield


def _fetchrow_sync(query, *args):
    """Run one query on a short-lived connection (create/use/close, same loop)."""

    async def _go():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchrow(query, *args)
        finally:
            await conn.close()

    return asyncio.run(_go())
