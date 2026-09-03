"""Pydantic v2 schemas for the challenge intake API."""

from pydantic import BaseModel, Field


class CreateReq(BaseModel):
    client_request_id: str = Field(min_length=1, max_length=128)
    title: str = Field(min_length=10, max_length=200)
    description: str | None = Field(default=None, max_length=2000)
    category: str | None = Field(default=None, pattern="^(governance|livelihood)$")
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    actor_id: str = Field(default="citizen-anon", min_length=1, max_length=128)
    content_type: str = Field(
        default="image/jpeg", pattern="^image/(jpeg|png|webp)$"
    )


class CreateRes(BaseModel):
    challenge_id: str
    status: str
    district: str | None
    upload_url: str


class UploadedReq(BaseModel):
    media_key: str = Field(min_length=1, max_length=512)
    actor_id: str = Field(default="citizen-anon", min_length=1, max_length=128)


class ClaimReq(BaseModel):
    claimer_id: str = Field(min_length=1, max_length=128)


class MarketplaceItem(BaseModel):
    challenge_id: str
    title: str
    category: str | None
    district: str | None
    status: str
    verifications: int
    upvotes: int
    distance_m: float | None
    escrow_total: float
    lat: float
    lon: float
