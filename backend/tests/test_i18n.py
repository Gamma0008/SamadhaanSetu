"""i18n tests: lang stored on intake, ?lang= resolves titles, bad lang 422."""

import asyncio
import uuid

import asyncpg
from conftest import OSM_RANCHI, TEST_DSN, _payload


def test_post_lang_hi_stores_lang(http, _clean, httpx_mock):
    httpx_mock.add_response(json=OSM_RANCHI)
    body = _payload(
        client_request_id="lang-" + str(uuid.uuid4()),
        title="Mahua cold storage need unit",
        lang="hi",
    )
    r = http.post("/api/v1/challenges", json=body)
    assert r.status_code == 202

    async def _check():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchrow(
                "SELECT lang, title_hi, title_bn FROM challenges"
                " WHERE id = $1::uuid",
                r.json()["challenge_id"],
            )
        finally:
            await conn.close()

    row = asyncio.run(_check())
    assert row["lang"] == "hi"
    assert row["title_hi"] == "Mahua cold storage need unit"
    assert row["title_bn"] is None


def test_marketplace_lang_hi_returns_hi_title(http, _clean):
    async def _seed():
        conn = await asyncpg.connect(TEST_DSN, statement_cache_size=0)
        try:
            return await conn.fetchval(
                "INSERT INTO challenges"
                " (client_request_id, title, category, geom, district,"
                "  status, verifications, lang, title_hi)"
                " VALUES ($1, $2, 'livelihood',"
                "  ST_MakePoint(84.54, 23.04)::geography,"
                "  'Gumla', 'verified', 2, 'hi', $3) RETURNING id",
                "lang-" + str(uuid.uuid4()),
                "Mahua cold storage need unit",
                "महुआ कोल्ड स्टोरेज चाहिए",
            )
        finally:
            await conn.close()

    cid = str(asyncio.run(_seed()))
    r = http.get("/api/v1/marketplace?lang=hi")
    assert r.status_code == 200
    titles = {i["challenge_id"]: i["title"] for i in r.json()}
    assert titles[cid] == "महुआ कोल्ड स्टोरेज चाहिए"
    r = http.get("/api/v1/challenges?lang=hi")
    assert r.status_code == 200
    assert [i for i in r.json() if i["challenge_id"] == cid][0][
        "title"
    ] == "महुआ कोल्ड स्टोरेज चाहिए"


def test_invalid_lang_422(http, _clean):
    # No OSM mock: lang=xx fails Pydantic validation before any geocode call.
    r = http.post(
        "/api/v1/challenges",
        json=_payload(title="Mahua cold storage need unit", lang="xx"),
    )
    assert r.status_code == 422
    assert http.get("/api/v1/marketplace?lang=xx").status_code == 422
    assert http.get("/api/v1/challenges?lang=xx").status_code == 422
