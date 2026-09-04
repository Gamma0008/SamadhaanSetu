"""Pydantic v2 schemas for the challenge intake API."""

from decimal import Decimal
from uuid import UUID

from pydantic import BaseModel, Field


class CreateReq(BaseModel):
    client_request_id: str = Field(min_length=1, max_length=128)
    title: str = Field(min_length=10, max_length=200)
    description: str | None = Field(default=None, max_length=2000)
    category: str | None = Field(default=None, pattern="^(governance|livelihood)$")
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    actor_id: str = Field(default="citizen-anon", min_length=1, max_length=128)
    lang: str = Field(default="en", pattern="^(en|hi|bn)$")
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


class EscrowMilestone(BaseModel):
    n: int = Field(ge=1)
    pct: float = Field(gt=0, le=100)
    title: str = Field(min_length=1, max_length=200)
    proof_key: str | None = Field(default=None, max_length=512)
    verified: bool = False


class EscrowReq(BaseModel):
    challenge_id: UUID
    funder_id: str = Field(min_length=1, max_length=128)
    # Decimal, not float: exact money math into the numeric column.
    amount: Decimal = Field(gt=0)
    milestones: list[EscrowMilestone] = Field(min_length=1)


class VerifyReq(BaseModel):
    challenge_id: UUID
    verifier_id: str = Field(min_length=3, max_length=128)
    verifier_type: str = Field(pattern="^(prof|student|ngo|citizen)$")


class ProofReq(BaseModel):
    n: int = Field(ge=1)
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    media_key: str = Field(min_length=1, max_length=512)


class ProofPresignReq(BaseModel):
    n: int = Field(ge=1)
    content_type: str = Field(
        default="image/jpeg", pattern="^image/(jpeg|png|webp)$"
    )


class ConfirmReq(BaseModel):
    milestone_n: int = Field(ge=1)
    confirmer_id: str = Field(min_length=3, max_length=128)
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
