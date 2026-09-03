"""DB tests: PostGIS proximity, audit append-only, OSM cache. Localhost only, no Docker."""

import json
import os
import uuid

import asyncpg
import pytest

DSN = os.getenv("DATABASE_URL", "postgresql://localhost:5432/sicp")

BIT_MESRA_LON = 85.43
BIT_MESRA_LAT = 23.41


@pytest.mark.asyncio
async def test_insert_challenge_and_nearby_university():
    conn = await asyncpg.connect(DSN, statement_cache_size=0)
    # Explicit start + unconditional rollback: zero residue in the shared dev DB
    # (a bare `async with conn.transaction()` would COMMIT on clean exit).
    trx = conn.transaction()
    await trx.start()
    try:
        client_request_id = "test-" + str(uuid.uuid4())
        row = await conn.fetchrow(
            "INSERT INTO challenges (client_request_id, title, category, geom)"
            " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography)"
            " RETURNING id, status",
            client_request_id,
            "Test challenge",
            "governance",
            BIT_MESRA_LON,
            BIT_MESRA_LAT,
        )
        assert row is not None
        assert row["status"] == "processing"
        nearby = await conn.fetch(
            "SELECT u.name FROM universities u"
            " JOIN challenges c ON ST_DWithin(u.geom, c.geom, 10000)"
            " WHERE c.client_request_id = $1",
            client_request_id,
        )
        names = {r["name"] for r in nearby}
        assert "BIT Mesra" in names
        assert "Ranchi Univ" not in names
    finally:
        await trx.rollback()
        await conn.close()


@pytest.mark.asyncio
async def test_audit_log_append_only():
    conn = await asyncpg.connect(DSN, statement_cache_size=0)
    trx = conn.transaction()
    await trx.start()
    try:
        challenge_id = await conn.fetchval(
            "INSERT INTO challenges (client_request_id, title, category, geom)"
            " VALUES ($1, $2, $3, ST_MakePoint($4, $5)::geography)"
            " RETURNING id",
            "audit-" + str(uuid.uuid4()),
            "Audit test",
            "livelihood",
            85.30,
            23.35,
        )
        audit_id = await conn.fetchval(
            "INSERT INTO audit_log (challenge_id, actor_id, actor_type, action, payload)"
            " VALUES ($1, $2, $3, $4, $5) RETURNING id",
            challenge_id,
            "tester-1",
            "citizen",
            "created",
            json.dumps({"source": "pytest"}),
        )
        assert audit_id is not None
        with pytest.raises(Exception, match="append-only"):
            await conn.execute(
                "UPDATE audit_log SET action = $1 WHERE id = $2",
                "tampered",
                audit_id,
            )
    finally:
        await trx.rollback()
        await conn.close()


@pytest.mark.asyncio
async def test_osm_cache_insert_select():
    conn = await asyncpg.connect(DSN, statement_cache_size=0)
    trx = conn.transaction()
    await trx.start()
    try:
        query = "test-district-" + str(uuid.uuid4())
        payload = {"lat": "23.35", "lon": "85.30", "display_name": "Ranchi"}
        await conn.execute(
            "INSERT INTO osm_cache (query, response) VALUES ($1, $2)",
            query,
            json.dumps(payload),
        )
        row = await conn.fetchrow(
            "SELECT response FROM osm_cache WHERE query = $1",
            query,
        )
        assert row is not None
        assert json.loads(row["response"]) == payload
    finally:
        await trx.rollback()
        await conn.close()
