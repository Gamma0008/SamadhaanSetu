package com.samadhaansetu.data

import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Converter
import retrofit2.Retrofit

/**
 * Minimal kotlinx-serialization Converter.Factory over the pinned
 * kotlinx-serialization-json (no extra converter artifact needed).
 * Explicit per-type registry: adding an endpoint = adding one line below.
 * Handles single models and List<Challenge> (the marketplace feed).
 */
class JsonConverterFactory(private val json: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}) : Converter.Factory() {

    @Suppress("UNCHECKED_CAST")
    private fun serializerFor(type: Type): KSerializer<Any>? {
        val clazz = when (type) {
            is Class<*> -> type
            is ParameterizedType ->
                if (type.rawType == List::class.java &&
                    type.actualTypeArguments.singleOrNull() == Challenge::class.java
                ) {
                    return ListSerializer(serializer<Challenge>()) as KSerializer<Any>
                } else {
                    return null
                }
            else -> return null
        }
        return REGISTRY[clazz] as? KSerializer<Any>
    }

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<Annotation>,
        retrofit: Retrofit,
    ): Converter<ResponseBody, *>? {
        val serializer = serializerFor(type) ?: return null
        return Converter<ResponseBody, Any> { body ->
            body.use { json.decodeFromString(serializer, it.string()) }
        }
    }

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<Annotation>,
        methodAnnotations: Array<Annotation>,
        retrofit: Retrofit,
    ): Converter<*, RequestBody>? {
        val serializer = serializerFor(type) ?: return null
        return Converter<Any, RequestBody> { value ->
            RequestBody.create(
                "application/json; charset=utf-8".toMediaType(),
                json.encodeToString(serializer, value),
            )
        }
    }

    companion object {
        private val REGISTRY: Map<Class<*>, KSerializer<*>> = mapOf(
            CreateReq::class.java to serializer<CreateReq>(),
            CreateResp::class.java to serializer<CreateResp>(),
            Challenge::class.java to serializer<Challenge>(),
            Health::class.java to serializer<Health>(),
            AuditEntry::class.java to serializer<AuditEntry>(),
            UploadedReq::class.java to serializer<UploadedReq>(),
            UploadedResp::class.java to serializer<UploadedResp>(),
            VerifyReq::class.java to serializer<VerifyReq>(),
            VerifyResp::class.java to serializer<VerifyResp>(),
            ClaimReq::class.java to serializer<ClaimReq>(),
            ClaimResp::class.java to serializer<ClaimResp>(),
            Milestone::class.java to serializer<Milestone>(),
            EscrowReq::class.java to serializer<EscrowReq>(),
            EscrowResp::class.java to serializer<EscrowResp>(),
            ProofReq::class.java to serializer<ProofReq>(),
            ProofResp::class.java to serializer<ProofResp>(),
            PresignReq::class.java to serializer<PresignReq>(),
            PresignResp::class.java to serializer<PresignResp>(),
            ConfirmReq::class.java to serializer<ConfirmReq>(),
            ConfirmResp::class.java to serializer<ConfirmResp>(),
        )
    }
}
