package com.samadhaansetu.ui.detail

import androidx.lifecycle.ViewModel
import com.samadhaansetu.data.ApiService
import com.samadhaansetu.data.Challenge
import com.samadhaansetu.data.ConfirmResp
import com.samadhaansetu.data.EscrowResp
import com.samadhaansetu.data.PresignReq
import com.samadhaansetu.data.ProofReq
import com.samadhaansetu.data.ConfirmReq
import com.samadhaansetu.data.R2Client
import com.samadhaansetu.ui.home.LocationProvider
import com.samadhaansetu.ui.report.compressProof
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import retrofit2.HttpException

data class ProofResult(
    val distanceM: Double,
    val verified: Boolean,
    val mediaKey: String,
    val putSkippedMock: Boolean,
)

data class ConfirmResult(
    val confirms: Int,
    val released: Boolean,
    val status: String,
)

data class DetailState(
    val loading: Boolean = true,
    val challenge: Challenge? = null,
    val escrow: EscrowResp? = null,
    val noFunds: Boolean = false,
    /** Last GPS fix for the fence map (null until located). */
    val gps: Pair<Double, Double>? = null,
    val proofBusy: Boolean = false,
    val proofResult: ProofResult? = null,
    /** Raw server detail (e.g. "proof too far: 118234m > 500m"). */
    val proofError: String? = null,
    val confirmBusy: Boolean = false,
    val confirmResult: ConfirmResult? = null,
    val confirmError: String? = null,
    val error: String? = null,
)

/**
 * Detail + proof + confirm: loads the challenge (searching the three
 * lockable feeds), its escrow, then drives presign -> PUT -> proof and
 * the 2-citizen confirm quorum. No new endpoints beyond escrowFor.
 */
@HiltViewModel
class DetailViewModel @Inject constructor(
    private val api: ApiService,
    private val r2: R2Client,
    private val location: LocationProvider,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailState())
    val state: StateFlow<DetailState> = _state

    private fun set(f: (DetailState) -> DetailState) {
        _state.value = f(_state.value)
    }

    suspend fun refreshGps() {
        runCatching { location.lastLocation() }.onSuccess { fix ->
            if (fix != null) set { it.copy(gps = fix) }
        }
    }

    suspend fun load(challengeId: String) {
        set { it.copy(loading = true, error = null) }
        runCatching {
            var found: Challenge? = null
            for (status in listOf("funded", "claimed", "verified")) {
                found = api.marketplace(status).firstOrNull {
                    it.challenge_id == challengeId
                }
                if (found != null) break
            }
            val item = found ?: error("challenge not found")
            val escrow = runCatching { api.escrowFor(challengeId) }.getOrNull()
            set {
                it.copy(
                    loading = false,
                    challenge = item,
                    escrow = escrow,
                    noFunds = escrow == null,
                )
            }
        }.onFailure { e ->
            set { it.copy(loading = false, error = e.message) }
        }
    }

    /** Full proof chain; photo optional (server checks the key, not the bytes). */
    suspend fun submitProof(n: Int, photo: File?) {
        val item = _state.value.challenge ?: return
        val escrow = _state.value.escrow ?: return
        set { it.copy(proofBusy = true, proofResult = null, proofError = null) }
        runCatching {
            val gps = location.lastLocation()
                ?: error("no GPS fix - wait for location")
            val (lat, lon) = gps
            val localKey = "challenges/${item.challenge_id}/milestones/$n.jpg"
            var key = localKey
            var mock = true
            runCatching {
                val pre = api.presign(escrow.escrow_id, PresignReq(n = n))
                key = pre.media_key
                mock = pre.upload_url.startsWith("mock")
                if (!mock && photo != null && photo.exists()) {
                    val tmp = withContext(Dispatchers.IO) {
                        File.createTempFile("proof", ".jpg").also {
                            compressProof(photo, it)
                        }
                    }
                    try {
                        if (!r2.putDirect(pre.upload_url, tmp)) {
                            error("R2 PUT failed")
                        }
                    } finally {
                        tmp.delete()
                    }
                }
            }
            val resp = api.proof(
                escrow.escrow_id,
                ProofReq(n = n, lat = lat, lon = lon, media_key = key),
            )
            set {
                it.copy(
                    proofBusy = false,
                    proofResult = ProofResult(
                        distanceM = resp.distance_m,
                        verified = resp.verified,
                        mediaKey = resp.media_key,
                        putSkippedMock = mock,
                    ),
                )
            }
            loadEscrow(item.challenge_id)
        }.onFailure { e ->
            set { it.copy(proofBusy = false, proofError = serverDetail(e)) }
        }
    }

    suspend fun submitConfirm(milestoneN: Int, confirmerId: String) {
        val item = _state.value.challenge ?: return
        val escrow = _state.value.escrow ?: return
        set { it.copy(confirmBusy = true, confirmResult = null, confirmError = null) }
        runCatching {
            val gps = location.lastLocation()
                ?: error("no GPS fix - wait for location")
            val resp = api.confirm(
                escrow.escrow_id,
                ConfirmReq(
                    milestone_n = milestoneN,
                    confirmer_id = confirmerId.ifBlank { "citizen-01" },
                    lat = gps.first,
                    lon = gps.second,
                ),
            )
            set {
                it.copy(
                    confirmBusy = false,
                    confirmResult = ConfirmResult(
                        confirms = resp.confirms,
                        released = resp.released,
                        status = resp.status,
                    ),
                )
            }
            load(item.challenge_id)
        }.onFailure { e ->
            set { it.copy(confirmBusy = false, confirmError = serverDetail(e)) }
        }
    }

    private suspend fun loadEscrow(challengeId: String) {
        runCatching { api.escrowFor(challengeId) }.onSuccess { esc ->
            set { it.copy(escrow = esc, noFunds = false) }
        }
    }

    private fun serverDetail(e: Throwable): String {
        val http = e as? HttpException ?: return e.message ?: "request failed"
        val body = runCatching {
            http.response()?.errorBody()?.string()
        }.getOrNull().orEmpty()
        val m = Regex("\"detail\"\\s*:\\s*\"([^\"]+)\"").find(body)
        return m?.groupValues?.get(1) ?: "HTTP ${http.code()}"
    }
}
