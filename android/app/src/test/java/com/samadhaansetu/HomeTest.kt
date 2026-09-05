package com.samadhaansetu

import app.cash.turbine.test
import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.JsonConverterFactory
import com.samadhaansetu.data.SettingsSource
import com.samadhaansetu.ui.home.HomeViewModel
import com.samadhaansetu.ui.home.LocationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** S1 proof: mocked verified feed yields 7 nearby cards. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeTest {

    private lateinit var server: MockWebServer
    private val mainDispatcher = UnconfinedTestDispatcher()

    private val fakeLocation = object : LocationProvider {
        override suspend fun lastLocation() = 23.35 to 85.30
    }

    // Empty base URL: the WS watcher returns early, test stays hermetic.
    private val fakeSettings = object : SettingsSource {
        override val apiUrl: Flow<String?> = flowOf(null)
        override val lang: Flow<String> = flowOf("en")
        override suspend fun currentApiUrl(fallback: String) = ""
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun home_fetches_verified_nearby_7_cards() = runTest {
        val cards = (1..7).joinToString(",") { i ->
            """{"challenge_id":"11111111-1111-1111-1111-11111111111$i","title":"Card $i needs urgent repair work here","status":"verified","verifications":2,"upvotes":$i,"distance_m":${i * 1000},"escrow_total":0,"lat":23.4,"lon":85.4}"""
        }
        server.enqueue(MockResponse().setBody("[$cards]"))

        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(JsonConverterFactory())
            .build()
            .create(ApiService::class.java)
        val vm = HomeViewModel(api, fakeSettings, fakeLocation, OkHttpClient())

        vm.state.test {
            val initial = awaitItem()
            assertTrue(initial.cards.isEmpty())
            val loaded = awaitItem()
            assertEquals(7, loaded.cards.size)
            assertEquals("Card 1 needs urgent repair work here", loaded.cards[0].title)
            assertTrue(loaded.cards.all { it.status == "verified" })
            val req = server.takeRequest()
            assertTrue(req.path!!.contains("status=verified"))
            assertTrue(req.path!!.contains("ref_lat=23.35"))
            cancelAndIgnoreRemainingEvents()
        }
    }
}
