package com.samadhaansetu.ui.report

import android.content.Context
import com.samadhaansetu.data.SettingsSource
import com.samadhaansetu.data.db.PendingSync
import com.samadhaansetu.data.db.PendingSyncDao
import com.samadhaansetu.ui.home.LocationProvider
import com.samadhaansetu.work.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

data class ReportUiState(
    val title: String = "",
    val description: String = "",
    val category: String = "governance",
    val photoPath: String? = null,
    val district: String? = null, // null = still resolving
    val lat: Double? = null,
    val lon: Double? = null,
    val speechLang: String = "en-IN",
    val submitting: Boolean = false,
) {
    val titleValid: Boolean get() = title.trim().length >= 10
}

/**
 * S2 report: district auto-resolves (Nominatim, same chain as backend
 * app/osm.py), photo compresses to ~1280w q75, submit writes the Room
 * outbox only - zero network calls, so airplane mode still queues.
 */
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val dao: PendingSyncDao,
    private val location: LocationProvider,
    private val settings: SettingsSource,
    private val http: OkHttpClient,
    private val scheduler: SyncScheduler,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(ReportUiState())
    val state: StateFlow<ReportUiState> = _state

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events

    val failedCount: Flow<Int> = dao.failedCount()

    fun retrySync() {
        viewModelScope.launch(Dispatchers.IO) { scheduler.retryFailed() }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val lang = settings.lang.first()
            _state.value = _state.value.copy(
                speechLang = when (lang) {
                    "hi" -> "hi-IN"
                    "bn" -> "bn-IN"
                    else -> "en-IN"
                },
            )
            resolveDistrict()
        }
    }

    fun onTitle(v: String) {
        _state.value = _state.value.copy(title = v.take(200))
    }

    fun onDescription(v: String) {
        _state.value = _state.value.copy(description = v.take(2000))
    }

    fun onCategory(v: String) {
        if (v == "governance" || v == "livelihood") {
            _state.value = _state.value.copy(category = v)
        }
    }

    fun onPhoto(path: String) {
        _state.value = _state.value.copy(photoPath = path)
    }

    /** Outbox-first submit: Room INSERT, then the snackbar. Never touches network. */
    fun submit() {
        val s = _state.value
        if (!s.titleValid || s.submitting) return
        _state.value = s.copy(submitting = true)
        viewModelScope.launch(Dispatchers.IO) {
            dao.insert(
                PendingSync(
                    clientRequestId = UUID.randomUUID().toString(),
                    title = s.title.trim(),
                    description = s.description.trim().ifEmpty { null },
                    category = s.category,
                    lat = s.lat ?: 0.0,
                    lon = s.lon ?: 0.0,
                    district = s.district,
                    mediaPath = s.photoPath,
                ),
            )
            _state.value = _state.value.copy(submitting = false)
            scheduler.enqueue()
            _events.emit("Queued offline — will send when signal returns")
        }
    }

    private suspend fun resolveDistrict() {
        val (lat, lon) = location.lastLocation() ?: return
        _state.value = _state.value.copy(lat = lat, lon = lon)
        val district = runCatching { reverseDistrict(lat, lon) }.getOrNull()
        if (district != null) {
            _state.value = _state.value.copy(district = district)
        }
    }

    /** Nominatim reverse, app User-Agent per tile policy; mirrors district_from_osm. */
    private fun reverseDistrict(lat: Double, lon: Double): String? {
        val req = Request.Builder()
            .url("https://nominatim.openstreetmap.org/reverse?lat=$lat&lon=$lon&format=json")
            .header("User-Agent", "SamadhaanSetu/1.0 (contact@samadhaansetu.in)")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val addr = Json.parseToJsonElement(body).jsonObject["address"]?.jsonObject
                ?: return null
            for (key in listOf("county", "state_district", "city", "town", "village", "state")) {
                val v = addr[key]?.jsonPrimitive?.contentOrNull
                if (!v.isNullOrBlank()) return v
            }
            return null
        }
    }

    /** Outbox photo dir (filesDir survives process death, unlike cacheDir). */
    fun outboxFile(): File {
        val dir = File(context.filesDir, "outbox").apply { mkdirs() }
        return File(dir, "${UUID.randomUUID()}.jpg")
    }
}
