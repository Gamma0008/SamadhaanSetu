"""SamadhaanSetu Postgres pool (asyncpg). PgBouncer-friendly: statement_cache_size=0."""

import os

import asyncpg

_pool: asyncpg.Pool | None = None


def _dsn() -> str:
    return os.getenv("DATABASE_URL", "postgresql://localhost:5432/sicp")


async def get_pool() -> asyncpg.Pool:
    """Return a process-wide pool (min_size=5, max_size=20)."""
    global _pool
    if _pool is None:
        # statement_cache_size=0 is required for PgBouncer transaction mode:
        # prepared statements cannot span pooled server connections.
        _pool = await asyncpg.create_pool(
            _dsn(),
            min_size=5,
            max_size=20,
            statement_cache_size=0,
        )
    return _pool


async def close_pool() -> None:
    """Close the process-wide pool (used in app lifespan / tests)."""
    global _pool
    if _pool is not None:
        await _pool.close()
        _pool = None


async def db_pool() -> asyncpg.Pool:
    """FastAPI dependency: process-wide pool (overridable in tests)."""
    return await get_pool()
