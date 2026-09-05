package com.samadhaansetu

import org.junit.Assert.assertTrue
import org.junit.Test

/** Scaffold test: BuildConfig.API_URL must be wired (never empty). */
class ScaffoldTest {
    @Test
    fun apiUrl_isConfigured() {
        assertTrue(
            "BuildConfig.API_URL must not be empty",
            BuildConfig.API_URL.isNotEmpty(),
        )
    }
}
