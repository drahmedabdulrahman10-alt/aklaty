package com.example.data.ai

import com.example.data.model.FoodCatalogDefaults
import com.example.data.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Direct REST client for Google Gemini (`generativelanguage.googleapis.com/v1beta`).
 *
 * Key fixes over the legacy implementation:
 * - Two-step key test: fast `GET v1beta/models` (verifies key + model existence) then a tiny generate call.
 * - Model-aware `thinkingConfig` (`thinkingLevel: "low"` for Gemini 3.x/4.x, `thinkingBudget: 0` for 2.5-flash)
 *   with automatic fallback if a model rejects `thinkingConfig`.
 * - Multi-part response parsing that skips `thought: true` parts and surfaces `finishReason` / `blockReason`.
 * - Bounded exponential retry on 429 / 5xx and coroutine-driven OkHttp call cancellation.
 * - Specific Arabic error messages including HTTP status and sanitized server reason.
 */
class GeminiAiProvider(
    private val apiKey: String,
    private val model: String,
    private val normalClient: OkHttpClient = AiHttpSupport.defaultClient,
    private val testClient: OkHttpClient = AiHttpSupport.testClient
) : AiProvider {

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("من فضلك اكتب مفتاح Gemini API الأول")
            )
        }
        if (!UserSettings.isValidGeminiModel(cleanModel)) {
            return@withContext Result.failure(
                IllegalArgumentException("اسم الموديل غير صالح — استخدم حروف إنجليزية وأرقام فقط مثل ${UserSettings.DEFAULT_GEMINI_MODEL}")
            )
        }

        // Step 1: Cheap & fast GET /v1beta/models to prove key validity AND check model availability.
        var keyVerified = false
        try {
            val listReq = Request.Builder()
                .url("$BASE_URL/models?pageSize=200")
                .addHeader("x-goog-api-key", cleanKey)
                .get()
                .build()
            val listRes = AiHttpSupport.executeWithRetry(testClient, listReq, maxRetries = 1)
            if (!listRes.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException(mapHttpError(listRes.code, listRes.body, cleanModel, keyAlreadyVerified = false))
                )
            }
            keyVerified = true
            val foundInPage = hasModelInListResponse(listRes.body, cleanModel)
            if (!foundInPage) {
                // Verify directly with GET /v1beta/models/{model} in case pagination hid it or alias is supported.
                val getModelReq = Request.Builder()
                    .url("$BASE_URL/models/$cleanModel")
                    .addHeader("x-goog-api-key", cleanKey)
                    .get()
                    .build()
                val modelRes = AiHttpSupport.executeWithRetry(testClient, getModelReq, maxRetries = 1)
                if (modelRes.code == 404) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "المفتاح سليم ✓ لكن الموديل ($cleanModel) غير موجود (404) — اختار موديل متاح مثل ${UserSettings.DEFAULT_GEMINI_MODEL} أو gemini-3.5-flash-lite"
                        )
                    )
                }
                if (!modelRes.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(mapHttpError(modelRes.code, modelRes.body, cleanModel, keyAlreadyVerified = true))
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Result.failure(mapNetworkException(e, keyAlreadyVerified = keyVerified))
        }

        // Step 2: Tiny generateContent call with generous token headroom for thinking models.
        val testRequest = AiRequest(
            prompt = "Reply with ONLY the JSON {\"ok\":true}",
            jsonMode = true,
            maxOutputTokens = 256,
            temperature = 0.0,
            isConnectivityTest = true
        )
        return@withContext generateTextInternal(testRequest, keyAlreadyVerified = true).map {
            "المفتاح والموديل ($cleanModel) شغالين بنجاح ✓"
        }
    }

    override suspend fun generateText(request: AiRequest): Result<String> = withContext(Dispatchers.IO) {
        generateTextInternal(request, keyAlreadyVerified = false)
    }

    private suspend fun generateTextInternal(
        request: AiRequest,
        keyAlreadyVerified: Boolean
    ): Result<String> {
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalStateException("محتاج تضيف مفتاح Gemini API في الإعدادات الأول"))
        }
        if (!UserSettings.isValidGeminiModel(cleanModel)) {
            return Result.failure(
                IllegalArgumentException("اسم الموديل غير صالح — استخدم حروف إنجليزية وأرقام فقط مثل ${UserSettings.DEFAULT_GEMINI_MODEL}")
            )
        }

        val httpClient = if (request.isConnectivityTest) testClient else normalClient
        val maxRetries = if (request.isConnectivityTest) 1 else 2

        // Google's free tier often answers 503 "high demand" (or 429 per-model quota) for one
        // model while others work. Real requests fall back to the other preset models; the
        // connectivity test stays on the chosen model so it reports the truth about it.
        val candidates = if (request.isConnectivityTest) {
            listOf(cleanModel)
        } else {
            (listOf(cleanModel) + FoodCatalogDefaults.GEMINI_MODEL_PRESETS).distinct()
        }

        var lastFailure: Throwable? = null
        for ((index, candidate) in candidates.withIndex()) {
            val response = try {
                postWithThinkingFallback(httpClient, cleanKey, candidate, request, maxRetries)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(mapNetworkException(e, keyAlreadyVerified = keyAlreadyVerified))
            }
            if (response.isSuccessful) {
                return parseGenerateContentResponse(response.body)
            }
            lastFailure = IllegalStateException(
                mapHttpError(response.code, response.body, candidate, keyAlreadyVerified = keyAlreadyVerified)
            )
            val modelSpecificFailure = response.code in MODEL_FALLBACK_CODES
            if (!modelSpecificFailure || index == candidates.lastIndex) break
        }
        return Result.failure(lastFailure ?: IllegalStateException("حصل خطأ غير متوقع — جرب تاني"))
    }

    private suspend fun postWithThinkingFallback(
        httpClient: OkHttpClient,
        cleanKey: String,
        model: String,
        request: AiRequest,
        maxRetries: Int
    ): HttpResponseSnapshot {
        val payloadWithThinking = buildPayload(request, model, includeThinkingConfig = true)
        val firstRes = postGenerateContent(httpClient, cleanKey, model, payloadWithThinking, maxRetries)
        // If the model rejected our thinkingConfig parameter, retry once without thinkingConfig.
        return if (firstRes.code == 400 &&
            payloadWithThinking.optJSONObject("generationConfig")?.has("thinkingConfig") == true &&
            firstRes.body.contains("thinking", ignoreCase = true)
        ) {
            val fallbackPayload = buildPayload(request, model, includeThinkingConfig = false)
            postGenerateContent(httpClient, cleanKey, model, fallbackPayload, maxRetries = 1)
        } else {
            firstRes
        }
    }

    private suspend fun postGenerateContent(
        client: OkHttpClient,
        apiKey: String,
        model: String,
        payload: JSONObject,
        maxRetries: Int
    ): HttpResponseSnapshot {
        val url = "$BASE_URL/models/$model:generateContent"
        val httpReq = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(AiHttpSupport.JSON_MEDIA_TYPE))
            .build()
        return AiHttpSupport.executeWithRetry(client, httpReq, maxRetries = maxRetries)
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        /** Errors where another model may still work: overload, per-model quota, retired model. */
        private val MODEL_FALLBACK_CODES = setOf(404, 429, 500, 502, 503, 504)

        internal fun buildPayload(
            request: AiRequest,
            model: String,
            includeThinkingConfig: Boolean = true
        ): JSONObject {
            val parts = JSONArray().apply {
                put(JSONObject().put("text", request.prompt))
                request.image?.let { img ->
                    put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject().apply {
                                put("mimeType", img.mimeType)
                                put("data", img.base64Data)
                            }
                        )
                    )
                }
                request.audio?.let { aud ->
                    put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject().apply {
                                put("mimeType", aud.mimeType)
                                put("data", aud.base64Data)
                            }
                        )
                    )
                }
            }

            val genConfig = JSONObject().apply {
                if (request.jsonMode) {
                    put("responseMimeType", "application/json")
                }
                put("temperature", request.temperature)
                put("maxOutputTokens", request.maxOutputTokens.coerceAtLeast(128))
                if (includeThinkingConfig) {
                    thinkingConfigForModel(model)?.let { put("thinkingConfig", it) }
                }
            }

            return JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(JSONObject().put("parts", parts))
                )
                put("generationConfig", genConfig)
            }
        }

        /**
         * Returns the appropriate `thinkingConfig` for known Gemini families per Google API docs:
         * - Gemini 3.x / 4.x: `thinkingLevel = "low"` (`gemini-3.8-flash` rejects `"minimal"` with 400).
         * - Gemini 2.5 Pro: `thinkingBudget = 128` (cannot disable thinking completely).
         * - Gemini 2.5 Flash / Lite: `thinkingBudget = 0` (minimal latency).
         * - Unknown/older models: null (omit to avoid 400).
         */
        internal fun thinkingConfigForModel(model: String): JSONObject? {
            val m = model.trim().lowercase()
            return when {
                m.startsWith("gemini-3") || m.startsWith("gemini-4") ->
                    JSONObject().put("thinkingLevel", "low")
                m.startsWith("gemini-2.5-pro") ->
                    JSONObject().put("thinkingBudget", 128)
                m.startsWith("gemini-2.5") ->
                    JSONObject().put("thinkingBudget", 0)
                else -> null
            }
        }

        internal fun hasModelInListResponse(bodyStr: String, model: String): Boolean {
            return runCatching {
                val root = JSONObject(bodyStr)
                val arr = root.optJSONArray("models") ?: return false
                val expected = "models/${model.trim()}"
                for (i in 0 until arr.length()) {
                    val name = arr.optJSONObject(i)?.optString("name").orEmpty()
                    if (name.equals(expected, ignoreCase = true)) return true
                }
                false
            }.getOrDefault(false)
        }

        /**
         * Parses a Gemini `generateContent` JSON body:
         * - Handles prompt blocks (`promptFeedback.blockReason`).
         * - Iterates all candidate parts, skipping thought parts (`thought: true`), and joins text parts.
         * - Surfaces `SAFETY`, `RECITATION`, `PROHIBITED_CONTENT`, and `MAX_TOKENS` clearly.
         */
        internal fun parseGenerateContentResponse(bodyStr: String): Result<String> {
            return runCatching {
                val root = JSONObject(bodyStr)

                val promptBlock = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                if (promptBlock.isNotBlank() && !promptBlock.equals("BLOCK_REASON_UNSPECIFIED", ignoreCase = true)) {
                    throw IllegalStateException("الطلب اترفض من فلاتر أمان Gemini ($promptBlock) — جرّب صياغة تانية")
                }

                val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
                    ?: throw IllegalStateException("الرد فاضي من Gemini — جرب تاني")

                val finishReason = candidate.optString("finishReason").orEmpty().uppercase()
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
                val textBuilder = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        val partText = part.optString("text", "")
                        if (partText.isNotBlank()) {
                            if (textBuilder.isNotEmpty()) textBuilder.append('\n')
                            textBuilder.append(partText)
                        }
                    }
                }

                val extracted = textBuilder.toString().trim()
                if (extracted.isEmpty()) {
                    when (finishReason) {
                        "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" ->
                            throw IllegalStateException("الرد اتمنع بواسطة فلاتر أمان Gemini ($finishReason) — جرّب تاني")
                        "MAX_TOKENS" ->
                            throw IllegalStateException("الرد اتقطع قبل ما يكمل (MAX_TOKENS) — جرّب تاني أو اختار موديل أسرع")
                        else ->
                            throw IllegalStateException("الرد فاضي من Gemini — جرب تاني")
                    }
                }

                if (finishReason == "MAX_TOKENS") {
                    // Verify it didn't cut off mid-JSON if JSON was expected; caller will parse JSON,
                    // but if it's obviously truncated JSON we surface MAX_TOKENS cleanly.
                    if (extracted.startsWith("{") && !extracted.endsWith("}")) {
                        throw IllegalStateException("الرد اتقطع في نصه (MAX_TOKENS) — جرّب تاني")
                    }
                }

                extracted
            }
        }

        internal fun mapHttpError(
            code: Int,
            bodyStr: String,
            model: String,
            keyAlreadyVerified: Boolean = false
        ): String {
            val errObj = runCatching { JSONObject(bodyStr).optJSONObject("error") }.getOrNull()
            val statusStr = errObj?.optString("status").orEmpty()
            val rawMsg = errObj?.optString("message").orEmpty()
            val detailReason = extractErrorReason(errObj)
            val shortServerMsg = AiHttpSupport.sanitizeServerMessage(rawMsg)
            val suffix = if (shortServerMsg.isNotEmpty()) " ($shortServerMsg)" else ""
            val keyOkPrefix = if (keyAlreadyVerified) "المفتاح سليم والموديل موجود ✓، لكن " else ""

            return when (code) {
                400 -> {
                    val isBadKey = detailReason.equals("API_KEY_INVALID", ignoreCase = true) ||
                        rawMsg.contains("API key not valid", ignoreCase = true) ||
                        rawMsg.contains("API_KEY_INVALID", ignoreCase = true) ||
                        rawMsg.contains("API key", ignoreCase = true)
                    if (isBadKey) {
                        "مفتاح Gemini API غير صحيح (400) — راجع المفتاح في الإعدادات$suffix"
                    } else {
                        "${keyOkPrefix}الطلب غير صالح (400)$suffix"
                    }
                }
                401 -> "مفتاح Gemini API غير صالح أو مفقود (401)$suffix"
                403 -> {
                    val isPerm = statusStr.equals("PERMISSION_DENIED", ignoreCase = true) ||
                        rawMsg.contains("PERMISSION_DENIED", ignoreCase = true)
                    if (isPerm) {
                        "مفتاح Gemini API غير مصرح له أو مقيّد (403 PERMISSION_DENIED)$suffix"
                    } else {
                        "تم رفض الوصول بمفتاح API ده (403)$suffix"
                    }
                }
                404 -> {
                    val prefix = if (keyAlreadyVerified) "المفتاح سليم ✓ لكن " else ""
                    "${prefix}الموديل ($model) غير موجود (404) — جرّب ${UserSettings.DEFAULT_GEMINI_MODEL} أو gemini-3.5-flash-lite$suffix"
                }
                429 -> "${keyOkPrefix}تم تجاوز حصة الاستخدام أو حد الطلبات مؤقتاً (429)$suffix"
                503 -> "${keyOkPrefix}خدمة Gemini مشغولة دلوقتي بسبب ضغط على السيرفر (503) — جرب كمان شوية أو جرّب gemini-3.5-flash-lite$suffix"
                in 500..599 -> "${keyOkPrefix}حصل عطل مؤقت في سيرفر Gemini ($code) — جرب كمان شوية$suffix"
                else -> "${keyOkPrefix}حصل خطأ من السيرفر ($code)$suffix"
            }
        }

        private fun extractErrorReason(errObj: JSONObject?): String {
            val details = errObj?.optJSONArray("details") ?: return ""
            for (i in 0 until details.length()) {
                val reason = details.optJSONObject(i)?.optString("reason").orEmpty()
                if (reason.isNotBlank()) return reason
            }
            return ""
        }

        private fun mapNetworkException(e: Exception, keyAlreadyVerified: Boolean): Exception {
            val prefix = if (keyAlreadyVerified) "المفتاح سليم ✓، لكن " else ""
            return when (e) {
                is UnknownHostException -> IOException("مفيش اتصال بالإنترنت — كل المزايا الأساسية شغالة أوفلاين عادي")
                is SocketTimeoutException -> IOException("${prefix}الاتصال استغرق وقت طويل (Timeout) — جرب تاني أو تأكد من الشبكة")
                is IOException -> IOException("${prefix}تعذر الاتصال بالإنترنت، تأكد من الشبكة وجرب تاني")
                else -> IllegalStateException("${prefix}حصل خطأ غير متوقع: ${AiHttpSupport.sanitizeServerMessage(e.localizedMessage).ifEmpty { "جرب تاني" }}")
            }
        }
    }
}
