package com.samadhaansetu.data

import com.samadhaansetu.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

/** OkHttp + Retrofit graph. Base URL resolves DataStore-first, BuildConfig fallback. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** Fresh idempotency key per challenge-create POST (server replays on key). */
    private val idempotencyInterceptor = Interceptor { chain ->
        val req = chain.request()
        if (req.method == "POST" &&
            req.url.encodedPath.endsWith("api/v1/challenges") &&
            req.header("Idempotency-Key") == null
        ) {
            chain.proceed(
                req.newBuilder()
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .build(),
            )
        } else {
            chain.proceed(req)
        }
    }

    @Provides
    @Singleton
    fun provideOkHttp(settings: ApiSettings): OkHttpClient {
        val langInterceptor = Interceptor { chain ->
            // DataStore read is cached after first load; validated en|hi|bn upstream.
            val lang = runBlocking { settings.lang.first() }
            chain.proceed(
                chain.request().newBuilder()
                    .header("Accept-Language", lang)
                    .build(),
            )
        }
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        return OkHttpClient.Builder()
            .addInterceptor(idempotencyInterceptor)
            .addInterceptor(langInterceptor)
            .addInterceptor(logging)
            .build()
    }

    @Provides
    @Singleton
    fun provideBaseUrl(settings: ApiSettings): String =
        // Once at startup; DataStore.first() is cached, BuildConfig is the default.
        runBlocking { settings.currentApiUrl(BuildConfig.API_URL) }

    @Provides
    @Singleton
    fun provideRetrofit(http: OkHttpClient, baseUrl: String): Retrofit =
        Retrofit.Builder()
            .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
            .client(http)
            .addConverterFactory(JsonConverterFactory())
            .build()

    @Provides
    @Singleton
    fun provideApi(retrofit: Retrofit): ApiService =
        retrofit.create(ApiService::class.java)

    @Provides
    @Singleton
    fun provideSettingsSource(settings: ApiSettings): SettingsSource = settings

    @Provides
    @Singleton
    fun provideLocationProvider(
        impl: com.samadhaansetu.ui.home.FusedLocationProvider,
    ): com.samadhaansetu.ui.home.LocationProvider = impl
}
