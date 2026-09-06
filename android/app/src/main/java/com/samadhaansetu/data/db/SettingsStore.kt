package com.samadhaansetu.data.db

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

/**
 * Single preferences file ("settings") for the whole app. Every reader
 * MUST use this delegate: two active DataStores on one file crash the
 * process (IllegalStateException).
 */
val Context.settingsStore by preferencesDataStore("settings")
