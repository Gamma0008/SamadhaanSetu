package com.samadhaansetu.data

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Same 9 web endpoints (+ health/presign helpers), typed.
 * Paths verified against backend app modules + openapi.yaml.
 * NOTE: healthz lives at root /healthz (not /api/v1/healthz).
 */
interface ApiService {

    @POST("api/v1/challenges")
    suspend fun create(
        @Body req: CreateReq,
        @Header("Idempotency-Key") key: String,
    ): CreateResp // {challenge_id, status, district, upload_url}, HTTP 202

    @GET("api/v1/marketplace")
    suspend fun marketplace(
        @Query("status") s: String,
        @Query("ref_lat") lat: Double? = null,
        @Query("ref_lon") lon: Double? = null,
        @Query("limit") l: Int = 20,
    ): List<Challenge>

    @GET("healthz")
    suspend fun health(): Health

    @GET("api/v1/audit")
    suspend fun audit(
        @Query("limit") limit: Int = 50,
        @Query("challenge_id") challengeId: String? = null,
    ): List<AuditEntry>

    @POST("api/v1/challenges/{id}/uploaded")
    suspend fun uploaded(
        @Path("id") id: String,
        @Body req: UploadedReq,
    ): UploadedResp

    @POST("api/v1/verifications")
    suspend fun verify(@Body req: VerifyReq): VerifyResp

    @POST("api/v1/marketplace/{id}/claim")
    suspend fun claim(
        @Path("id") id: String,
        @Body req: ClaimReq,
    ): ClaimResp

    @POST("api/v1/escrow")
    suspend fun escrow(@Body req: EscrowReq): EscrowResp

    @GET("api/v1/escrow/{challengeId}")
    suspend fun escrowFor(@Path("challengeId") challengeId: String): EscrowResp

    @POST("api/v1/escrow/{id}/proof")
    suspend fun proof(
        @Path("id") escrowId: String,
        @Body req: ProofReq,
    ): ProofResp

    @POST("api/v1/milestones/{id}/presign")
    suspend fun presign(
        @Path("id") escrowId: String,
        @Body req: PresignReq,
    ): PresignResp

    @POST("api/v1/escrow/{id}/confirm")
    suspend fun confirm(
        @Path("id") escrowId: String,
        @Body req: ConfirmReq,
    ): ConfirmResp
}
