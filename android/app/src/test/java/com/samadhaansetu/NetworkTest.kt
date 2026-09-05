package com.samadhaansetu

import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.CreateReq
import com.samadhaansetu.data.JsonConverterFactory
import com.samadhaansetu.data.R2Client
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.io.File

/** MockWebServer proofs: 202 create returns Gumla + PUT to upload_url is 200. */
class NetworkTest {

    private lateinit var server: MockWebServer
    private lateinit var api: ApiService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(JsonConverterFactory())
            .build()
            .create(ApiService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun create_202_returns_district_Gumla() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(202)
                .setBody(
                    """{"challenge_id":"11111111-1111-1111-1111-111111111111","status":"processing","district":"Gumla","upload_url":"https://demo.r2.dev/challenges/1.jpg?sig=1"}""",
                ),
        )
        val resp = api.create(
            CreateReq(
                client_request_id = "android-test-1",
                title = "Broken handpump needs urgent repair work",
                category = "governance",
                lat = 23.41,
                lon = 85.43,
            ),
            key = "android-test-1",
        )
        assertEquals("Gumla", resp.district)
        assertTrue(resp.upload_url.contains("challenges/1.jpg"))

        val recorded = server.takeRequest()
        assertEquals("/api/v1/challenges", recorded.path)
        assertEquals("android-test-1", recorded.getHeader("Idempotency-Key"))
    }

    @Test
    fun upload_url_put_200() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200))
        val file = File.createTempFile("put", ".jpg")
        file.writeBytes(ByteArray(1024) { 0xFF.toByte() })
        try {
            val ok = R2Client().putDirect(server.url("/challenges/1.jpg").toString(), file)
            assertTrue(ok)

            val recorded = server.takeRequest()
            assertEquals("PUT", recorded.method)
            assertEquals("image/jpeg", recorded.getHeader("Content-Type"))
            assertEquals("1024", recorded.getHeader("Content-Length"))
        } finally {
            file.delete()
        }
    }
}
