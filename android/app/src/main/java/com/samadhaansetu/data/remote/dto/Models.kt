package com.samadhaansetu.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class ChallengeIntakeRequest(
    val client_request_id: String,
    val title: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val lang: String = "en"
)

@Serializable
data class ChallengeIntakeResponse(
    val challenge_id: String,
    val status: String,
    val district: String,
    val upload_url: String
)

@Serializable
data class UploadConfirmRequest(
    val media_key: String
)

@Serializable
data class UploadConfirmResponse(
    val challenge_id: String,
    val media_key: String,
    val status: String
)

@Serializable
data class MarketplaceItem(
    val id: String,
    val title: String,
    val title_hi: String? = null,
    val title_bn: String? = null,
    val category: String,
    val district: String,
    val status: String,
    val lat: Double,
    val lon: Double,
    val distance_m: Double? = null,
    val verifications_count: Int = 0,
    val escrow_total: Double = 0.0,
    val thumb: String? = null,
    val description: String? = null
)

@Serializable
data class VerificationRequest(
    val challenge_id: String,
    val verifier_id: String,
    val verifier_type: String // "prof" | "student" | "ngo" | "citizen"
)

@Serializable
data class VerificationResponse(
    val challenge_id: String,
    val verifiers: Int,
    val status: String
)

@Serializable
data class ClaimRequest(
    val claimer_id: String
)

@Serializable
data class ClaimResponse(
    val challenge_id: String,
    val status: String,
    val expires_at: String
)

@Serializable
data class MilestoneProofRequest(
    val n: Int,
    val lat: Double,
    val lon: Double,
    val media_key: String
)

@Serializable
data class MilestoneProofResponse(
    val n: Int,
    val distance_m: Double,
    val proof_district: String,
    val verified: Boolean,
    val media_key: String
)

@Serializable
data class MilestoneConfirmRequest(
    val milestone_n: Int,
    val confirmer_id: String,
    val lat: Double,
    val lon: Double
)

@Serializable
data class MilestoneConfirmResponse(
    val milestone_n: Int,
    val confirms: Int,
    val verified: Boolean,
    val released: Boolean,
    val status: String
)

@Serializable
data class AuditEntry(
    val id: String? = null,
    val challenge_id: String,
    val actor_id: String,
    val actor_role: String,
    val action: String,
    val created_at: String
)

@Serializable
data class HealthResponse(
    val postgres: String,
    val redis: String
)
