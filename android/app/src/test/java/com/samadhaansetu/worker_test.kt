package com.samadhaansetu

import androidx.work.ListenableWorker.Result
import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.JsonConverterFactory
import com.samadhaansetu.data.R2Client
import com.samadhaansetu.data.db.PendingSync
import com.samadhaansetu.data.db.PendingSyncDao
import com.samadhaansetu.work.PhotoCompressor
import com.samadhaansetu.work.SyncEngine
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** Outbox drain proofs: 202+PUT+uploaded marks synced; 500s retry on one key. */
class WorkerTest {

    private lateinit var server: MockWebServer

    private class FakeDao : PendingSyncDao {
        val rows = mutableMapOf<String, PendingSync>()
        val failed = MutableStateFlow(0)

        override suspend fun insert(item: PendingSync) {
            rows[item.clientRequestId] = item
        }

        override suspend fun pending() = rows.values.toList()

        override suspend fun countByStatus(status: String) =
            rows.values.count { it.status == status }

        override suspend fun updateStatus(id: String, status: String) {
            rows[id] = rows.getValue(id).copy(status = status)
        }

        override suspend fun markFailed(id: String, attempt: Int) {
            rows[id] = rows.getValue(id).copy(status = "failed", retries = attempt)
            failed.value = rows.values.count { it.status == "failed" }
        }

        override suspend fun resetFailed() {
            rows.replaceAll { _, v ->
                if (v.status == "failed") v.copy(status = "pending") else v
            }
            failed.value = 0
        }

        override fun failedCount(): Flow<Int> = failed

        override suspend fun delete(id: String) {
            rows.remove(id)
        }
    }

    private val copyCompressor = PhotoCompressor { src, dst -> src.copyTo(dst, true) }

    private fun engine(dao: FakeDao): SyncEngine {
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(JsonConverterFactory())
            .build()
            .create(ApiService::class.java)
        return SyncEngine(api, R2Client(), dao, copyCompressor)
    }

    private fun pending(media: File?) = PendingSync(
        clientRequestId = "aaaaaaaa-1111-1111-1111-111111111111",
        title = "Broken handpump needs urgent repair work",
        category = "governance",
        lat = 23.41,
        lon = 85.43,
        mediaPath = media?.absolutePath,
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun offline_queued_then_synced() = runBlocking {
        val photo = File.createTempFile("proof", ".jpg").apply { writeBytes(ByteArray(512)) }
        try {
            val dao = FakeDao()
            dao.insert(pending(photo))
            server.enqueue(
                MockResponse().setResponseCode(202).setBody(
                    """{"challenge_id":"22222222-2222-2222-2222-222222222222","status":"processing","district":"resolving","upload_url":"${server.url("/put")}"}""",
                ),
            )
            server.enqueue(MockResponse().setResponseCode(200))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"challenge_id":"22222222-2222-2222-2222-222222222222","media_key":"challenges/22222222-2222-2222-2222-222222222222.jpg","status":"processing"}""",
                ),
            )
            assertEquals(Result.success(), engine(dao).syncOnce(0))
            assertEquals("synced", dao.rows.getValue("aaaaaaaa-1111-1111-1111-111111111111").status)

            val create = server.takeRequest()
            assertEquals(
                "aaaaaaaa-1111-1111-1111-111111111111",
                create.getHeader("Idempotency-Key"),
            )
            val put = server.takeRequest()
            assertEquals("PUT", put.method)
            val uploaded = server.takeRequest()
            val body = uploaded.body.readUtf8()
            assertTrue(
                body.contains("challenges/22222222-2222-2222-2222-222222222222.jpg"),
            )
        } finally {
            photo.delete()
        }
    }

    @Test
    fun retry_no_dupe_same_UUID() = runBlocking {
        val dao = FakeDao()
        dao.insert(pending(null))
        repeat(3) {
            server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
        }
        val engine = engine(dao)
        assertEquals(Result.retry(), engine.syncOnce(0))
        assertEquals(Result.retry(), engine.syncOnce(1))
        assertEquals(Result.failure(), engine.syncOnce(2))
        assertEquals("failed", dao.rows.getValue("aaaaaaaa-1111-1111-1111-111111111111").status)

        // All 3 create attempts carried the same key: the server dedups by it.
        val keys = (1..3).map { server.takeRequest().getHeader("Idempotency-Key") }.toSet()
        assertEquals(setOf("aaaaaaaa-1111-1111-1111-111111111111"), keys)
        assertEquals(3, server.requestCount)
    }
}
