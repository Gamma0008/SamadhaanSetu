package com.samadhaansetu

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import org.osmdroid.config.Configuration as OsmConfig
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class SamadhaanApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()

        // Configure osmdroid user agent and cache location
        OsmConfig.getInstance().userAgentValue = "SamadhaanSetu/1.0 (contact@samadhaansetu.in)"
        val basePath = File(cacheDir, "osmdroid")
        OsmConfig.getInstance().osmdroidBasePath = basePath
        OsmConfig.getInstance().osmdroidTileCache = File(basePath, "tiles")
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
