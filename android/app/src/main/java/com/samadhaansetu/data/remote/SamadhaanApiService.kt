package com.samadhaansetu.data.remote

import com.samadhaansetu.data.remote.dto.*
import retrofit2.Response
import retrofit2.http.*

interface SamadhaanApiService {

    @POST("api/v1/challenges")
    suspend fun postChallenge(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: ChallengeIntakeRequest
    ): Response<ChallengeIntakeResponse>

    @POST("api/v1/challenges/{id}/uploaded")
    suspend fun confirmUploaded(
        @Path("id") challengeId: String,
        @Body body: UploadConfirmRequest
    ): Response<UploadConfirmResponse>

    @GET("api/v1/marketplace")
    suspend fun getMarketplace(
        @Query("status") status: String = "verified",
        @Query("district") district: String? = null,
        @Query("category") category: String? = null,
        @Query("ref_lat") refLat: Double? = null,
        @Query("ref_lon") refLon: Double? = null,
        @Query("limit") limit: Int = 20,
        @Query("lang") lang: String = "en"
    ): Response<List<MarketplaceItem>>

    @GET("api/v1/challenges")
    suspend fun getChallenges(
        @Query("status") status: String = "all",
        @Query("district") district: String? = null,
        @Query("limit") limit: Int = 20,
        @Query("lang") lang: String = "en"
    ): Response<List<MarketplaceItem>>

    @POST("api/v1/verifications")
    suspend fun postVerification(
        @Body body: VerificationRequest
    ): Response<VerificationResponse>

    @POST("api/v1/marketplace/{id}/claim")
    suspend fun claimChallenge(
        @Path("id") id: String,
        @Body body: ClaimRequest
    ): Response<ClaimResponse>

    @POST("api/v1/escrow/{id}/proof")
    suspend fun submitMilestoneProof(
        @Path("id") escrowId: String,
        @Body body: MilestoneProofRequest
    ): Response<MilestoneProofResponse>

    @POST("api/v1/escrow/{id}/confirm")
    suspend fun confirmMilestone(
        @Path("id") escrowId: String,
        @Body body: MilestoneConfirmRequest
    ): Response<MilestoneConfirmResponse>

    @GET("api/v1/challenges/{id}/audit")
    suspend fun getChallengeAudit(
        @Path("id") challengeId: String
    ): Response<List<AuditEntry>>

    @GET("api/v1/audit")
    suspend fun getGlobalAudit(
        @Query("limit") limit: Int = 50
    ): Response<List<AuditEntry>>

    @GET("healthz")
    suspend fun getHealth(): Response<HealthResponse>
}
