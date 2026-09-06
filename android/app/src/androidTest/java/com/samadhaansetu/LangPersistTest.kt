package com.samadhaansetu

import androidx.test.core.app.ApplicationProvider
import com.samadhaansetu.data.db.DataStoreManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Language persistence: hi written to DataStore survives process kill
 * (disk read in MainActivity.attachBaseContext). The host procedure
 * force-stops + relaunches and dumps Hindi UI strings.
 */
class LangPersistTest {

    @Test
    fun hi_persists_to_disk() = runBlocking {
        val store = DataStoreManager(
            ApplicationProvider.getApplicationContext(),
        )
        store.setLang("hi")
        assertEquals("hi", store.lang.first())
        store.setLang("bn")
        assertEquals("bn", store.lang.first())
        store.setLang("hi")
        assertEquals("hi", store.lang.first())
        println("LANG_PERSIST disk=hi")
    }
}
