package com.samadhaansetu

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.samadhaansetu.data.db.AppDatabase
import com.samadhaansetu.data.db.PendingSync
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 2G outbox proofs on a real device SQLite: insert/query + WAL no-lock. */
@RunWith(AndroidJUnit4::class)
class RoomTest {

    companion object {
        private const val TEST_DB = "test-room.db"
    }

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        // File-backed DB: in-memory SQLite reports journal_mode=memory,
        // so WAL can only be proven on a real file.
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(TEST_DB)
        db = Room.databaseBuilder(context, AppDatabase::class.java, TEST_DB)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(TEST_DB)
    }

    @Test
    fun insert_pending_then_query_1() = runBlocking {
        db.pendingSyncDao().insert(
            PendingSync(
                clientRequestId = "11111111-1111-1111-1111-111111111111",
                title = "Broken handpump needs urgent repair work",
                category = "governance",
                lat = 23.41,
                lon = 85.43,
            ),
        )
        val rows = db.pendingSyncDao().pending()
        assertEquals(1, rows.size)
        assertEquals("pending", rows[0].status)
    }

    @Test
    fun wal_no_lock() = runBlocking {
        val mode = db.query(SimpleSQLiteQuery("PRAGMA journal_mode"), null)
            .use { c -> c.moveToFirst(); c.getString(0) }
        assertEquals("wal", mode.lowercase())

        // Writer + reader overlap: WAL must not block the read.
        withTimeout(10_000) {
            db.pendingSyncDao().insert(
                PendingSync(
                    clientRequestId = "22222222-2222-2222-2222-222222222222",
                    title = "Paddy field drains in 3 days need water",
                    lat = 23.0,
                    lon = 85.0,
                ),
            )
            assertEquals(1, db.pendingSyncDao().countByStatus("pending"))
        }
    }
}
