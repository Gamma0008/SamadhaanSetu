package com.samadhaansetu.data

import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * Direct R2 PUT (presigned upload_url from create/presign, no backend proxy).
 * Own client with 60 s timeouts so 2G uploads survive; blocking call is
 * confined to Dispatchers.IO. OkHttp sets Content-Length from the file.
 */
@Singleton
class R2Client @Inject constructor() {

    private val http = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun putDirect(uploadUrl: String, file: File): Boolean =
        withContext(Dispatchers.IO) {
            val body = file.asRequestBody("image/jpeg".toMediaType())
            val req = Request.Builder()
                .url(uploadUrl)
                .put(body)
                .header("Content-Type", "image/jpeg")
                .header("Content-Length", file.length().toString())
                .build()
            http.newCall(req).execute().use { it.isSuccessful }
        }
}
