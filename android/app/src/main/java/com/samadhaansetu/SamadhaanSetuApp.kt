package com.samadhaansetu

import android.app.Application
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.samadhaansetu.work.ChallengeWorkerFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

/**
 * Hilt entry point + Coil singleton factory.
 * OSM tiles require a identifying User-Agent (tile usage policy) -
 * same string as the backend Nominatim client in app/osm.py.
 */
@HiltAndroidApp
class SamadhaanSetuApp : Application(), ImageLoaderFactory, Configuration.Provider {
    @Inject
    lateinit var workerFactory: ChallengeWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header(
                                    "User-Agent",
                                    "SamadhaanSetu/1.0 (contact@samadhaansetu.in)",
                                )
                                .build(),
                        )
                    }
                    .build()
            }
            .build()
}
