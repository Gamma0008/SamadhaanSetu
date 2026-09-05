"""Mock JWT auth (HS256, 24h). No passwords, no Firebase.

SECRET comes from JWT_SECRET only; the dev default is for localhost demos.
Real auth swaps mock-login for a password/OTP check and keeps this module.
"""

import logging
import os
from datetime import datetime, timedelta, timezone

import asyncpg
import jwt
from fastapi import APIRouter, Depends, Header, HTTPException
from pydantic import BaseModel, Field

from .db import db_pool

log = logging.getLogger("samadhaansetu.auth")

router = APIRouter(prefix="/api/v1", tags=["auth"])

ROLES = ("citizen", "student", "prof", "csr")


def _secret() -> str:
    return os.getenv("JWT_SECRET", "dev-samadhaan-secret-change-in-prod")


class MockLoginReq(BaseModel):
    user_id: str = Field(min_length=1, max_length=128)
    role: str = Field(pattern="^(citizen|student|prof|csr)$")


def create_token(user_id: str, role: str) -> str:
    now = datetime.now(timezone.utc)
    return jwt.encode(
        {
            "sub": user_id,
            "role": role,
            "verified": True,
            "iat": now,
            "exp": now + timedelta(hours=24),
        },
        _secret(),
        algorithm="HS256",
    )


def verify_token(token: str) -> dict:
    try:
        return jwt.decode(token, _secret(), algorithms=["HS256"])
    except jwt.PyJWTError as e:
        raise HTTPException(status_code=401, detail=f"invalid token: {type(e).__name__}")


async def get_current_user(
    authorization: str | None = Header(default=None),
) -> dict:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="missing bearer token")
    payload = verify_token(authorization[7:])
    if payload.get("role") not in ROLES:
        raise HTTPException(status_code=401, detail="unknown role")
    return payload


@router.post("/auth/mock-login", status_code=200)
async def mock_login(
    req: MockLoginReq,
    pool: asyncpg.Pool = Depends(db_pool),
):
    """Mint a 24h token; auto-creates the users row (verified mock users)."""
    await pool.execute(
        "INSERT INTO users (id, role, verified) VALUES ($1, $2::user_role, true)"
        " ON CONFLICT (id) DO UPDATE SET role = $2::user_role, verified = true",
        req.user_id,
        req.role,
    )
    return {
        "token": create_token(req.user_id, req.role),
        "user_id": req.user_id,
        "role": req.role,
    }
