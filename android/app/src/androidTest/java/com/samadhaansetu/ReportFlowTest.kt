package com.samadhaansetu

import android.content.Context
import android.Manifest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.samadhaansetu.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * S2 rural flow: FAB -> title -> shutter -> submit => 1 pending_sync row +
 * offline-first snackbar. Photo is best-effort (emulator camera may vary);
 * the row + snackbar are the contract. Permissions + geo fix come from adb.
 */
class ReportFlowTest {

    // System permission dialogs break the compose rule: grant up front
    // (replaces the adb pm grant dance; geo fix still comes from adb).
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain
        .outerRule(
            GrantPermissionRule.grant(
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ),
        )
        .around(compose)

    private fun pendingCount(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
        return try {
            runBlocking { db.pendingSyncDao().countByStatus("pending") }
        } finally {
            db.close()
        }
    }

    /** Gentle poll: a fresh Room builder per check is expensive, so pace it. */
    private fun awaitCount(want: Int, timeoutMs: Long = 30_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var got = totalRows()
        while (got != want && System.currentTimeMillis() < deadline) {
            Thread.sleep(1000)
            got = totalRows()
        }
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        println("DIAG pkg=${ctx.packageName} db=${ctx.getDatabasePath(AppDatabase.NAME)}")
        assertEquals(want, got)
    }

    private fun openDb(): AppDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
    }

    private fun allRows() = runBlocking {
        val db = openDb()
        try {
            db.pendingSyncDao().pending()
        } finally {
            db.close()
        }
    }

    /** Rows are title-scoped: all methods share one install per run. */
    private fun awaitRowsWithTitle(title: String, want: Int, timeoutMs: Long = 30_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var got = allRows().count { it.title == title }
        while (got != want && System.currentTimeMillis() < deadline) {
            Thread.sleep(1000)
            got = allRows().count { it.title == title }
        }
        assertEquals(want, got)
    }

    /** Any status: the worker may flip pending->synced before we poll. */
    private fun totalRows(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
        return try {
            runBlocking { db.pendingSyncDao().pending().size }
        } finally {
            db.close()
        }
    }

    private fun awaitSnackbar() {
        compose.waitUntil(timeoutMillis = 15_000) {
            try {
                compose.onNodeWithText("Queued offline — will send when signal returns")
                    .assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
    }

    private fun latestRow() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
        try {
            db.pendingSyncDao().pending().lastOrNull()
        } finally {
            db.close()
        }
    }

    @Test
    fun three_taps_queue_pending_row() {
        // Click 1: FAB opens the form.
        compose.onNodeWithTag("fabReport").performClick()
        // Title (+ optional description/category left at defaults).
        compose.onNodeWithTag("titleField")
            .performTextInput("Broken handpump needs urgent repair work")
        compose.onNodeWithTag("shutterButton").performClick()
        // Click 3: submit -> Room outbox.
        compose.onNodeWithTag("submitButton").performClick()

        awaitSnackbar()

        awaitRowsWithTitle("Broken handpump needs urgent repair work", 1)
    }

    @Test
    fun district_auto_resolves_gumla() {
        // Same 3 taps (geo fix must be set to 84.54/23.04 via adb beforehand).
        compose.onNodeWithTag("fabReport").performClick()
        compose.onNodeWithTag("titleField")
            .performTextInput("Paddy field needs water harvesting structure")
        // GPS fix + Nominatim reverse are async: wait for the auto chip
        // before submitting, otherwise the row pins district=null.
        compose.waitUntil(timeoutMillis = 90_000) {
            try {
                compose.onNodeWithText("📍 Gumla · Auto").assertExists()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        // Click 2: shutter. Best-effort: the emulator camera sometimes
        // fails to rebind on the second activity, hiding the button;
        // submit (and the row) never depends on the photo.
        runCatching {
            compose.onNodeWithTag("shutterButton").performClick()
        }
        // Click 3: submit -> Room outbox.
        compose.onNodeWithTag("submitButton").performClick()
        awaitSnackbar()

        awaitRowsWithTitle("Paddy field needs water harvesting structure", 1)
        val row = allRows().first { it.title == "Paddy field needs water harvesting structure" }
        assertEquals("Gumla", row.district)
        assertEquals(23.04, row.lat, 0.05)
        assertEquals(84.54, row.lon, 0.05)
    }

    @Test
    fun three_reports_drain_to_synced() {
        // Full pipeline on one install: 3 UI submits -> WorkManager (CONNECTED)
        // -> real backend -> rows marked synced. Backend rows survive the
        // post-run uninstall, so psql/marketplace checks follow.
        repeat(3) { i ->
            compose.onNodeWithTag("fabReport").performClick()
            compose.onNodeWithTag("titleField")
                .performTextInput("Worker drain probe number $i needs repair")
            compose.onNodeWithTag("submitButton").performClick()
            awaitSnackbar()
        }
        val deadline = System.currentTimeMillis() + 180_000
        var got = allRows().count {
            it.title.startsWith("Worker drain probe number") && it.status == "synced"
        }
        while (got != 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(2000)
            got = allRows().count {
                it.title.startsWith("Worker drain probe number") && it.status == "synced"
            }
        }
        assertEquals(3, got)
    }

    private fun syncedCount(): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(AppDatabase.JOURNAL_MODE)
            .build()
        return try {
            runBlocking { db.pendingSyncDao().countByStatus("synced") }
        } finally {
            db.close()
        }
    }
}
