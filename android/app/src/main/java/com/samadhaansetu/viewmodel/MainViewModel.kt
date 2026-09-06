package com.samadhaansetu.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.samadhaansetu.data.local.PendingSyncEntity
import com.samadhaansetu.data.remote.dto.AuditEntry
import com.samadhaansetu.data.remote.dto.MarketplaceItem
import com.samadhaansetu.data.repository.ChallengeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class UiState(
    val currentLang: String = "en",
    val userLat: Double = 23.0400,
    val userLon: Double = 84.5400,
    val userDistrict: String = "Gumla",
    val nearbyChallenges: List<MarketplaceItem> = emptyList(),
    val allChallenges: List<MarketplaceItem> = emptyList(),
    val selectedChallenge: MarketplaceItem? = null,
    val challengeAudit: List<AuditEntry> = emptyList(),
    val globalAudit: List<AuditEntry> = emptyList(),
    val pendingList: List<PendingSyncEntity> = emptyList(),
    val unsyncedCount: Int = 0,
    val isLoading: Boolean = false,
    val toastMessage: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: ChallengeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        // Collect unsynced queue from Room WAL database
        viewModelScope.launch {
            repository.unsyncedCountFlow.collect { count ->
                _uiState.update { it.copy(unsyncedCount = count) }
            }
        }
        viewModelScope.launch {
            repository.pendingChallengesFlow.collect { list ->
                _uiState.update { it.copy(pendingList = list) }
            }
        }
        loadNearby()
        loadAllChallenges()
        loadGlobalAudit()
    }

    fun setLanguage(lang: String) {
        _uiState.update { it.copy(currentLang = lang) }
        loadNearby()
        loadAllChallenges()
    }

    fun loadNearby() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val state = _uiState.value
            val result = repository.getNearbyMarketplace(
                refLat = state.userLat,
                refLon = state.userLon,
                lang = state.currentLang
            )
            result.onSuccess { items ->
                _uiState.update { it.copy(nearbyChallenges = items, isLoading = false) }
                if (state.selectedChallenge == null && items.isNotEmpty()) {
                    selectChallenge(items.first())
                }
            }.onFailure {
                // Fallback to sample seed data if backend is offline
                _uiState.update {
                    it.copy(
                        nearbyChallenges = getSeedChallenges(),
                        isLoading = false
                    )
                }
                if (state.selectedChallenge == null) {
                    selectChallenge(getSeedChallenges().first())
                }
            }
        }
    }

    fun loadAllChallenges(status: String = "all", district: String? = null) {
        viewModelScope.launch {
            val result = repository.getAllChallenges(
                status = status,
                district = district,
                lang = _uiState.value.currentLang
            )
            result.onSuccess { items ->
                _uiState.update { it.copy(allChallenges = items) }
            }
        }
    }

    fun selectChallenge(item: MarketplaceItem) {
        _uiState.update { it.copy(selectedChallenge = item) }
        loadAuditForChallenge(item.id)
    }

    fun loadAuditForChallenge(challengeId: String) {
        viewModelScope.launch {
            val result = repository.getChallengeAudit(challengeId)
            result.onSuccess { audit ->
                _uiState.update { it.copy(challengeAudit = audit) }
            }
        }
    }

    fun loadGlobalAudit() {
        viewModelScope.launch {
            val result = repository.getGlobalAudit()
            result.onSuccess { audit ->
                _uiState.update { it.copy(globalAudit = audit) }
            }
        }
    }

    fun submitReportOffline(
        title: String,
        category: String,
        description: String,
        mediaPath: String
    ) {
        viewModelScope.launch {
            val requestId = "req-" + UUID.randomUUID().toString().take(8)
            val state = _uiState.value
            val entity = PendingSyncEntity(
                client_request_id = requestId,
                title = title,
                category = category,
                description = description,
                lat = state.userLat,
                lon = state.userLon,
                mediaPath = mediaPath,
                status = "pending"
            )
            repository.submitChallengeOffline(entity)
            showToast("Report queued in Room database (202 Accepted)")
        }
    }

    fun forceSyncNow() {
        repository.scheduleSyncWorker()
        showToast("WorkManager auto-sync triggered")
    }

    fun castVerification(challengeId: String, verifierType: String = "prof") {
        viewModelScope.launch {
            val verifierId = "verifier-" + UUID.randomUUID().toString().take(6)
            val result = repository.castVerification(challengeId, verifierId, verifierType)
            result.onSuccess { response ->
                showToast("Verification Cast! Quorum: ${response.verifiers}/3 -> ${response.status}")
                loadNearby()
            }.onFailure {
                showToast("Verification failed: ${it.message}")
            }
        }
    }

    fun confirmMilestone(escrowId: String, milestoneN: Int) {
        viewModelScope.launch {
            val state = _uiState.value
            val result = repository.confirmMilestone(
                escrowId = escrowId,
                milestoneN = milestoneN,
                confirmerId = "citizen-" + UUID.randomUUID().toString().take(6),
                lat = state.userLat,
                lon = state.userLon
            )
            result.onSuccess {
                showToast("Citizen Confirmation Success! Milestone Released: ${it.released}")
                loadNearby()
            }.onFailure {
                showToast("Confirmation Error (500m fence): ${it.message}")
            }
        }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun getSeedChallenges(): List<MarketplaceItem> {
        return listOf(
            MarketplaceItem(
                id = "c1",
                title = "Garbage dumping near school",
                title_hi = "स्कूल के पास कचरा फेंकना",
                title_bn = "স্কুলের কাছে আবর্জনা ফেলা",
                category = "Environment",
                district = "Gumla",
                status = "verified",
                lat = 23.04,
                lon = 84.54,
                distance_m = 12.0,
                verifications_count = 2,
                escrow_total = 45000.0,
                thumb = "https://images.unsplash.com/photo-1578328819058-b69f3a3b0f6b?w=600&auto=format&fit=crop&q=60",
                description = "Illegal garbage dumping near the school entrance causing health hazards."
            ),
            MarketplaceItem(
                id = "c2",
                title = "Broken street lights on main road",
                title_hi = "मुख्य सड़क पर टूटी स्ट्रीट लाइटें",
                title_bn = "প্রধান সড়কে ভাঙা স্ট্রিট লাইট",
                category = "Infrastructure",
                district = "Gumla",
                status = "awaiting",
                lat = 23.05,
                lon = 84.55,
                distance_m = 320.0,
                verifications_count = 1,
                escrow_total = 0.0,
                thumb = "https://images.unsplash.com/photo-1541888946425-d0fbb18015f6?w=600&auto=format&fit=crop&q=60",
                description = "Street lights non-functional for 2 weeks, dark and unsafe at night."
            ),
            MarketplaceItem(
                id = "c3",
                title = "Digital learning for rural school",
                title_hi = "ग्रामीण स्कूल के लिए डिजिटल शिक्षा",
                title_bn = "গ্রামীণ স্কুলের জন্য ডিজিটাল শিক্ষা",
                category = "Education",
                district = "Gumla",
                status = "funded",
                lat = 23.06,
                lon = 84.56,
                distance_m = 540.0,
                verifications_count = 3,
                escrow_total = 90000.0,
                thumb = "https://images.unsplash.com/photo-1509062522246-3755977927d7?w=600&auto=format&fit=crop&q=60",
                description = "School lacks computers and internet; tablets and connectivity needed."
            )
        )
    }
}
