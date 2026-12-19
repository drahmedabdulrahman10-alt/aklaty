package com.example.data.ai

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
 * OpenAI-compatible `/v1/chat/completions` provider supporting custom base URLs
 * (free LLM API aggregators, OpenRouter, Groq, local Ollama/LM Studio on emulator, etc.)
 * with Bearer token auth and OpenAI `image_url` data-URI multimodal payloads.
 */
class OpenAiCompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val normalClient: OkHttpClient = AiHttpSupport.defaultClient,
    private val testClient: OkHttpClient = AiHttpSupport.testClient
) : AiProvider {

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val validationError = validateConfig()
        if (validationError != null) {
            return@withContext Result.failure(IllegalArgumentException(validationError))
        }
        val cleanBase = UserSettings.normalizeCustomBaseUrl(baseUrl)
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()

        // Step 1: Try GET {base}/models when supported (fast key check).
        var keyVerifiedByModels = false
        try {
            val modelsReq = Request.Builder()
                .url("$cleanBase/models")
                .addHeader("Authorization", "Bearer $cleanKey")
                .get()
                .build()
            val modelsRes = AiHttpSupport.executeWithRetry(testClient, modelsReq, maxRetries = 1)
            when {
                modelsRes.isSuccessful -> {
                    keyVerifiedByModels = true
                }
                modelsRes.code == 401 || modelsRes.code == 403 -> {
                    return@withContext Result.failure(
                        IllegalStateException(mapHttpError(modelsRes.code, modelsRes.body, cleanModel, keyAlreadyVerified = false))
                    )
                }
                // 404 / 405 / 501 or other: some aggregators don't expose /models; fall through to chat completion.
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Result.failure(mapNetworkException(e, keyAlreadyVerified = false))
        }

        // Step 2: Tiny chat completion to confirm the chosen model actually works.
        val tinyRequest = AiRequest(
            prompt = "Reply with ONLY the JSON {\"ok\":true}",
            jsonMode = true,
            maxOutputTokens = 64,
            temperature = 0.0,
            isConnectivityTest = true
        )
        return@withContext generateTextInternal(tinyRequest, keyAlreadyVerified = keyVerifiedByModels).map {
            val via = lastRoutedVia?.let { "\nاللي رد فعلاً: $it" }.orEmpty()
            "الاتصال والموديل ($cleanModel) شغالين بنجاح ✓$via"
        }
    }

    override suspend fun generateText(request: AiRequest): Result<String> = withContext(Dispatchers.IO) {
        generateTextInternal(request, keyAlreadyVerified = false)
    }

    private suspend fun generateTextInternal(
        request: AiRequest,
        keyAlreadyVerified: Boolean
    ): Result<String> {
        val validationError = validateConfig()
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }

        if (request.audio != null) {
            return Result.failure(
                IllegalStateException(
                    "المزود المخصص مش بيدعم التسجيل الصوتي المباشر — اكتب اللي أكلته في خانة النص تحت، أو اختار Gemini للصوت"
                )
            )
        }

        val cleanBase = UserSettings.normalizeCustomBaseUrl(baseUrl)
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()
        val httpClient = if (request.isConnectivityTest) testClient else normalClient
        val maxRetries = if (request.isConnectivityTest) 1 else 2

        val primaryPayload = buildChatPayload(request, cleanModel, includeResponseFormat = request.jsonMode)

        val response = try {
            val firstRes = postChatCompletions(httpClient, cleanBase, cleanKey, primaryPayload, maxRetries)
            // Many OpenAI-compatible aggregators / open models reject response_format: json_object.
            if ((firstRes.code == 400 || firstRes.code == 422) &&
                request.jsonMode &&
                (firstRes.body.contains("response_format", ignoreCase = true) ||
                    firstRes.body.contains("json_object", ignoreCase = true))
            ) {
                val fallbackPayload = buildChatPayload(request, cleanModel, includeResponseFormat = false)
                postChatCompletions(httpClient, cleanBase, cleanKey, fallbackPayload, maxRetries = 1)
            } else {
                firstRes
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(mapNetworkException(e, keyAlreadyVerified = keyAlreadyVerified))
        }

        if (!response.isSuccessful) {
            if (request.image != null && isImageUnsupportedError(response.code, response.body)) {
                return Result.failure(
                    IllegalStateException(
                        "الموديل ($cleanModel) مش بيدعم تحليل الصور — اختار موديل بيدعم الصور (Vision) أو استخدم Gemini"
                    )
                )
            }
            return Result.failure(
                IllegalStateException(
                    mapHttpError(response.code, response.body, cleanModel, keyAlreadyVerified = keyAlreadyVerified)
                )
            )
        }

        return parseChatCompletionResponse(response.body)
    }

    private suspend fun postChatCompletions(
        client: OkHttpClient,
        cleanBase: String,
        apiKey: String,
        payload: JSONObject,
        maxRetries: Int
    ): HttpResponseSnapshot {
        val url = "$cleanBase/chat/completions"
        val httpReq = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(AiHttpSupport.JSON_MEDIA_TYPE))
            .build()
        return AiHttpSupport.executeWithRetry(client, httpReq, maxRetries = maxRetries).also {
            if (it.isSuccessful) lastRoutedVia = it.routedVia
        }
    }

    /** Provider/model that served the last successful call (FreeLLMAPI `X-Routed-Via`). */
    @Volatile
    private var lastRoutedVia: String? = null

    private fun validateConfig(): String? {
        if (!UserSettings.isValidCustomBaseUrl(baseUrl)) {
            return "رابط الـ API غير صالح — استخدم https:// أو http:// لعنوان على شبكة البيت (مثلاً http://192.168.1.5:3001/v1)"
        }
        if (apiKey.trim().isEmpty()) {
            return "من فضلك اكتب مفتاح الـ API المخصص الأول"
        }
        if (!UserSettings.isValidCustomModel(model)) {
            return "من فضلك اكتب اسم الموديل بشكل صحيح (مثلاً gpt-4o-mini)"
        }
        return null
    }

    companion object {

        internal fun buildChatPayload(
            request: AiRequest,
            model: String,
            includeResponseFormat: Boolean
        ): JSONObject {
            val userMessage = JSONObject().apply {
                put("role", "user")
                if (request.image != null) {
                    val dataUri = "data:${request.image.mimeType};base64,${request.image.base64Data}"
                    put(
                        "content",
                        JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "text")
                                put("text", request.prompt)
                            })
                            put(JSONObject().apply {
                                put("type", "image_url")
                                put("image_url", JSONObject().put("url", dataUri))
                            })
                        }
                    )
                } else {
                    put("content", request.prompt)
                }
            }

            return JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().put(userMessage))
                put("temperature", request.temperature)
                put("max_tokens", request.maxOutputTokens.coerceAtLeast(64))
                if (includeResponseFormat) {
                    put("response_format", JSONObject().put("type", "json_object"))
                }
            }
        }

        internal fun parseChatCompletionResponse(bodyStr: String): Result<String> {
            return runCatching {
                val root = JSONObject(bodyStr)

                // Some aggregators return HTTP 200 with an inline JSON error object.
                root.optJSONObject("error")?.let { err ->
                    val msg = AiHttpSupport.sanitizeServerMessage(err.optString("message"))
                    throw IllegalStateException("خطأ من مزود الـ AI: ${msg.ifEmpty { "جرب تاني" }}")
                }

                val choice = root.optJSONArray("choices")?.optJSONObject(0)
                    ?: throw IllegalStateException("الرد فاضي من المزود المخصص — جرب تاني")

                val finishReason = choice.optString("finish_reason").orEmpty().lowercase()
                val message = choice.optJSONObject("message")
                    ?: throw IllegalStateException("الرد غير مكتمل من المزود المخصص — جرب تاني")

                val contentAny = message.opt("content")
                val extracted = when (contentAny) {
                    is String -> contentAny.trim()
                    is JSONArray -> buildString {
                        for (i in 0 until contentAny.length()) {
                            val block = contentAny.optJSONObject(i) ?: continue
                            val type = block.optString("type").lowercase()
                            if (type == "reasoning" || type == "thinking") continue
                            val text = block.optString("text", "")
                            if (text.isNotBlank()) {
                                if (isNotEmpty()) append('\n')
                                append(text)
                            }
                        }
                    }.trim()
                    null -> ""
                    else -> ""
                }

                if (extracted.isEmpty()) {
                    when (finishReason) {
                        "content_filter" ->
                            throw IllegalStateException("الرد اتمنع بواسطة فلاتر الأمان (content_filter) — جرب تاني")
                        "length" ->
                            throw IllegalStateException("الرد اتقطع قبل ما يكمل (length) — جرب تاني")
                        else ->
                            throw IllegalStateException("الرد فاضي من المزود المخصص — جرب تاني")
                    }
                }

                if (finishReason == "length" && extracted.startsWith("{") && !extracted.endsWith("}")) {
                    throw IllegalStateException("الرد اتقطع في نصه (length) — جرب تاني")
                }

                extracted
            }
        }

        internal fun isImageUnsupportedError(code: Int, bodyStr: String): Boolean {
            if (code != 400 && code != 404 && code != 415 && code != 422) return false
            val lower = bodyStr.lowercase()
            return lower.contains("image_url") ||
                lower.contains("vision") ||
                lower.contains("multimodal") ||
                (lower.contains("image") && (lower.contains("not support") || lower.contains("unsupported") || lower.contains("invalid")))
        }

        internal fun mapHttpError(
            code: Int,
            bodyStr: String,
            model: String,
            keyAlreadyVerified: Boolean = false
        ): String {
            val rawMsg = runCatching {
                val root = JSONObject(bodyStr)
                root.optJSONObject("error")?.optString("message")
                    ?: root.optString("message")
            }.getOrDefault("")
            val shortMsg = AiHttpSupport.sanitizeServerMessage(rawMsg)
            val suffix = if (shortMsg.isNotEmpty()) " ($shortMsg)" else ""
            val keyOkPrefix = if (keyAlreadyVerified) "المفتاح سليم ✓، لكن " else ""

            return when (code) {
                400 -> "${keyOkPrefix}الطلب غير صالح (400)$suffix"
                401 -> "مفتاح الـ API غير صحيح أو منتهي (401)$suffix"
                403 -> "مفتاح الـ API غير مصرح له أو مرفوض (403)$suffix"
                404 -> "${keyOkPrefix}الموديل ($model) أو الرابط غير موجود (404)$suffix"
                429 -> "${keyOkPrefix}تم تجاوز حد الطلبات أو الرصيد مؤقتاً (429)$suffix"
                503 -> "${keyOkPrefix}السيرفر مشغول دلوقتي (503) — جرب كمان شوية$suffix"
                in 500..599 -> "${keyOkPrefix}حصل عطل مؤقت في السيرفر ($code) — جرب كمان شوية$suffix"
                else -> "${keyOkPrefix}حصل خطأ من السيرفر ($code)$suffix"
            }
        }

        private fun mapNetworkException(e: Exception, keyAlreadyVerified: Boolean): Exception {
            val prefix = if (keyAlreadyVerified) "المفتاح سليم ✓، لكن " else ""
            return when (e) {
                is UnknownHostException -> IOException("مفيش اتصال بالإنترنت أو رابط السيرفر غير صحيح")
                is SocketTimeoutException -> IOException("${prefix}الاتصال استغرق وقت طويل (Timeout) — جرب تاني")
                is IOException -> IOException("${prefix}تعذر الاتصال بالسيرفر، تأكد من الرابط والشبكة")
                else -> IllegalStateException("${prefix}حصل خطأ غير متوقع: ${AiHttpSupport.sanitizeServerMessage(e.localizedMessage).ifEmpty { "جرب تاني" }}")
            }
        }
    }
}
