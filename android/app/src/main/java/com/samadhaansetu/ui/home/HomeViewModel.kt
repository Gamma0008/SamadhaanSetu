package com.samadhaansetu.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.samadhaansetu.BuildConfig
import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.Challenge
import com.samadhaansetu.data.SettingsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

data class HomeUiState(
    val cards: List<Challenge> = emptyList(),
    val isLive: Boolean = false,
    val error: String? = null,
)

/**
 * S1 farmer home: verified feed around the GPS fix (Ranchi fallback when
 * the fix is missing), refreshed on every marketplace WS frame. No polling.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val api: ApiService,
    private val settings: SettingsSource,
    private val location: LocationProvider,
    http: OkHttpClient,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state

    private var socket: WebSocket? = null
    private val httpClient = http

    init {
        refresh()
        watchFeed()
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (lat, lon) = location.lastLocation() ?: RANCHI
                val cards = api.marketplace("verified", lat, lon, 20)
                _state.value = HomeUiState(cards = cards, isLive = _state.value.isLive)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    private fun watchFeed() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val base = settings.currentApiUrl(BuildConfig.API_URL)
                if (base.isEmpty()) return@launch
                val url = base.trimEnd('/') .replaceFirst("http", "ws") + "/ws"
                socket = httpClient.newWebSocket(
                    Request.Builder().url(url).build(),
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            _state.value = _state.value.copy(isLive = true)
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if ("quorum_reached" in text || "claimed" in text ||
                                "escrow_locked" in text || "milestone" in text
                            ) {
                                refresh()
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            _state.value = _state.value.copy(isLive = false)
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, r: Response?) {
                            _state.value = _state.value.copy(isLive = false)
                        }
                    },
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(isLive = false)
            }
        }
    }

    override fun onCleared() {
        socket?.close(1000, null)
    }

    companion object {
        /** BIT Mesra fallback: feed still loads with ref_lat/lon when GPS is null. */
        val RANCHI = 23.35 to 85.30
    }
}
