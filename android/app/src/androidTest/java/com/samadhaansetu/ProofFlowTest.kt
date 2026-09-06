package com.samadhaansetu

import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.ConfirmReq
import com.samadhaansetu.data.JsonConverterFactory
import com.samadhaansetu.data.ProofReq
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit

/**
 * Proof + confirm against the real backend (10.0.2.2 from the emulator).
 *
 * Fixtures come from android/scripts/seed-proof.sh: two funded Gumla
 * challenges ("Proof fence probe NEAR/FAR <stamp>") each with an escrow.
 * The test picks the newest pair by title prefix.
 */
class ProofFlowTest {

    private val api: ApiService = Retrofit.Builder()
        .baseUrl("http://10.0.2.2:8000/")
        .client(OkHttpClient())
        .addConverterFactory(JsonConverterFactory())
        .build()
        .create(ApiService::class.java)

    private fun fundedProbe(prefix: String) = runBlocking {
        api.marketplace("funded", l = 20)
            .filter { it.title.startsWith(prefix) }
            .maxBy { it.title }
    }

    @Test
    fun proof_10m_201_then_two_confirms_release() = runBlocking {
        val item = fundedProbe("Proof fence probe NEAR")
        val escrow = api.escrowFor(item.challenge_id)
        // ~15m from the Gumla site: inside the fence.
        val resp = api.proof(
            escrow.escrow_id,
            ProofReq(
                n = 2,
                lat = 23.0401,
                lon = 84.5401,
                media_key = "challenges/${item.challenge_id}/milestones/2.jpg",
            ),
        )
        println("PROOF_NEAR distance_m=${resp.distance_m} verified=${resp.verified}")
        assertTrue("distance ${resp.distance_m}", resp.distance_m < 500)
        assertFalse(resp.verified) // n=2 waits for the citizen quorum

        val c1 = api.confirm(
            escrow.escrow_id,
            ConfirmReq(2, "proof-citizen-01", 23.0401, 84.5401),
        )
        assertEquals(1, c1.confirms)
        assertFalse(c1.released)

        val c2 = api.confirm(
            escrow.escrow_id,
            ConfirmReq(2, "proof-citizen-02", 23.0402, 84.5402),
        )
        println("CONFIRM quorum=${c2.confirms} released=${c2.released} status=${c2.status}")
        assertEquals(2, c2.confirms)
        assertTrue(c2.released)
        // Pill data source: only n=2 verified, so the challenge stays funded.
        assertEquals("funded", c2.status)
    }

    @Test
    fun proof_120km_422() = runBlocking {
        val item = fundedProbe("Proof fence probe FAR")
        val escrow = api.escrowFor(item.challenge_id)
        // Dhanbad, 200km+ out: the fence must refuse with the measured gap.
        try {
            api.proof(
                escrow.escrow_id,
                ProofReq(
                    n = 2,
                    lat = 23.79,
                    lon = 86.43,
                    media_key = "challenges/${item.challenge_id}/milestones/2.jpg",
                ),
            )
            throw AssertionError("far proof should 422")
        } catch (e: HttpException) {
            val body = e.response()?.errorBody()?.string().orEmpty()
            println("PROOF_FAR code=${e.code()} body=$body")
            assertEquals(422, e.code())
            assertTrue("far body must say too far: $body", body.contains("too far"))
        }
    }
}
