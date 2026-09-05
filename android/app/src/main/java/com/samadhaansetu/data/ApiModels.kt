package com.samadhaansetu.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Exact mirror of backend/app/schemas.py + router return shapes. */

// POST /api/v1/challenges
@Serializable
data class CreateReq(
    val client_request_id: String,
    val title: String, // 10-200 chars (server 422 otherwise)
    val description: String? = null,
    val category: String? = null, // governance|livelihood
    val lat: Double,
    val lon: Double,
    val actor_id: String = "citizen-anon",
    val lang: String = "en", // en|hi|bn
    val content_type: String = "image/jpeg",
)

@Serializable
data class CreateResp(
    val challenge_id: String,
    val status: String,
    val district: String? = null, // "resolving" on cold intake
    val upload_url: String,
)

// GET /api/v1/marketplace (+ /api/v1/challenges item shape)
@Serializable
data class Challenge(
    val challenge_id: String,
    val title: String,
    val category: String? = null,
    val district: String? = null,
    val status: String,
    val verifications: Int,
    val upvotes: Int,
    val distance_m: Double? = null,
    val escrow_total: Double,
    val media_key: String? = null,
    val lat: Double,
    val lon: Double,
)

// GET /healthz
@Serializable
data class Health(
    val status: String,
    val version: String,
    val postgres: String,
    val redis: String,
    val rabbitmq: String? = null,
)

// GET /api/v1/audit
@Serializable
data class AuditEntry(
    val challenge_id: String? = null, // absent on per-challenge trail
    val action: String,
    val actor_id: String,
    val actor_type: String,
    val payload: JsonElement? = null,
    val created_at: String,
)

// POST /api/v1/challenges/{id}/uploaded
@Serializable
data class UploadedReq(
    val media_key: String,
    val actor_id: String = "citizen-anon",
)

@Serializable
data class UploadedResp(
    val challenge_id: String,
    val media_key: String,
    val status: String,
)

// POST /api/v1/verifications
@Serializable
data class VerifyReq(
    val challenge_id: String,
    val verifier_id: String,
    val verifier_type: String, // prof|student|ngo|citizen
)

@Serializable
data class VerifyResp(
    val challenge_id: String,
    val verifiers: Int,
    val status: String,
)

// POST /api/v1/marketplace/{id}/claim
@Serializable
data class ClaimReq(val claimer_id: String)

@Serializable
data class ClaimResp(
    val challenge_id: String,
    val claimer_id: String,
    val status: String,
    val claimed_at: String,
    val expires_at: String,
)

// POST /api/v1/escrow
@Serializable
data class Milestone(
    val n: Int,
    val pct: Double,
    val title: String,
    val proof_key: String? = null,
    val verified: Boolean = false,
)

@Serializable
data class EscrowReq(
    val challenge_id: String,
    val funder_id: String,
    val amount: Double, // server parses into numeric; never float-math client-side
    val milestones: List<Milestone>,
)

@Serializable
data class EscrowResp(
    val escrow_id: String,
    val challenge_id: String,
    val funder_id: String,
    val amount: Double,
    val milestones: List<Milestone>,
    val released: Boolean,
    val locked_at: String,
)

// POST /api/v1/escrow/{id}/proof
@Serializable
data class ProofReq(
    val n: Int,
    val lat: Double,
    val lon: Double,
    val media_key: String,
)

@Serializable
data class ProofResp(
    val escrow_id: String,
    val challenge_id: String,
    val n: Int,
    val distance_m: Double,
    val proof_district: String? = null,
    val verified: Boolean,
    val media_key: String,
)

// POST /api/v1/milestones/{id}/presign
@Serializable
data class PresignReq(
    val n: Int,
    val content_type: String = "image/jpeg",
)

@Serializable
data class PresignResp(
    val escrow_id: String,
    val challenge_id: String,
    val n: Int,
    val media_key: String,
    val upload_url: String,
)

// POST /api/v1/escrow/{id}/confirm
@Serializable
data class ConfirmReq(
    val milestone_n: Int,
    val confirmer_id: String,
    val lat: Double,
    val lon: Double,
)

@Serializable
data class ConfirmResp(
    val escrow_id: String,
    val challenge_id: String,
    val milestone_n: Int,
    val confirms: Int,
    val verified: Boolean,
    val released: Boolean,
    val status: String,
)
