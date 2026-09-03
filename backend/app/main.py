from fastapi import FastAPI
import asyncpg, redis.asyncio as redis, os
app = FastAPI(title="TriSetu", version="0.1.0")
@app.get("/healthz")
async def healthz():
    # Check Postgres
    try:
        conn = await asyncpg.connect(os.getenv("DATABASE_URL"))
        await conn.execute("SELECT 1")
        await conn.close()
        pg = "ok"
    except Exception as e:
        pg = f"fail:{e}"
    # Check Redis
    try:
        r = redis.from_url(os.getenv("REDIS_URL"))
        await r.ping()
        rd = "ok"
    except Exception as e:
        rd = f"fail:{e}"
    return {"status": "ok", "version": "0.1.0", "postgres": pg, "redis": rd}
