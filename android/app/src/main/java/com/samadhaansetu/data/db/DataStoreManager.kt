package com.samadhaansetu.data.db

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore("settings")

/**
 * Single owner of the preferences DataStore (api_url + lang).
 * Same language set as web next-intl: en|hi|bn, default en.
 */
@Singleton
class DataStoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val data = context.settingsStore.data

    val apiUrl: Flow<String?> = data.map { it[Keys.API_URL] }

    /** Validated lang; anything else falls back to en (server 422s the rest). */
    val lang: Flow<String> = data.map {
        when (it[Keys.LANG]) {
            "hi", "bn" -> it[Keys.LANG]!!
            else -> "en"
        }
    }

    suspend fun setApiUrl(url: String) {
        context.settingsStore.edit { it[Keys.API_URL] = url }
    }

    suspend fun setLang(lang: String) {
        require(lang in setOf("en", "hi", "bn")) { "lang must be en|hi|bn" }
        context.settingsStore.edit { it[Keys.LANG] = lang }
    }

    suspend fun currentApiUrl(fallback: String): String =
        apiUrl.first() ?: fallback

    private object Keys {
        val API_URL = stringPreferencesKey("api_url")
        val LANG = stringPreferencesKey("lang")
    }
}
