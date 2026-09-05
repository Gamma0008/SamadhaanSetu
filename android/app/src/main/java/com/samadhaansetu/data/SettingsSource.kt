package com.samadhaansetu.data

import kotlinx.coroutines.flow.Flow

/** Testable settings surface (implemented by ApiSettings, faked in tests). */
interface SettingsSource {
    val apiUrl: Flow<String?>
    val lang: Flow<String>
    suspend fun currentApiUrl(fallback: String): String
}
