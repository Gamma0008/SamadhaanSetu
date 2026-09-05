package com.samadhaansetu.data

import com.samadhaansetu.data.db.DataStoreManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * Network-facing settings facade over [DataStoreManager] (single DataStore
 * owner). Keeps NetworkModule's signature stable.
 */
@Singleton
class ApiSettings @Inject constructor(
    private val store: DataStoreManager,
) : SettingsSource {
    override val apiUrl: Flow<String?> = store.apiUrl
    override val lang: Flow<String> = store.lang

    suspend fun setApiUrl(url: String) = store.setApiUrl(url)
    suspend fun setLang(lang: String) = store.setLang(lang)
    override suspend fun currentApiUrl(fallback: String): String =
        store.currentApiUrl(fallback)
}
