package com.example.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AiMediaInput(
    val mimeType: String,
    val base64Data: String
)

data class AiRequest(
    val prompt: String,
    val image: AiMediaInput? = null,
    val audio: AiMediaInput? = null,
    val jsonMode: Boolean = true,
    val maxOutputTokens: Int = 1024,
    val temperature: Double = 0.35,
    val isConnectivityTest: Boolean = false
)

/**
 * Unified interface implemented by all AI backends (Google Gemini and custom OpenAI-compatible).
 */
interface AiProvider {
    suspend fun generateText(request: AiRequest): Result<String>
    suspend fun testConnection(): Result<String>
}

data class HttpResponseSnapshot(
    val code: Int,
    val body: String,
    val retryAfterSeconds: Long?,
    /** FreeLLMAPI-style routers report the provider/model that actually answered. */
    val routedVia: String? = null
) {
    val isSuccessful: Boolean get() = code in 200..299
}

internal object AiHttpSupport {

    val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    val defaultClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val testClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Executes an OkHttp request with coroutine-aware cancellation (PERF-01: closing a modal
     * cancels the underlying socket call immediately) and bounded exponential backoff retries
     * on transient 429 / 500 / 502 / 503 / 504 responses.
     */
    suspend fun executeWithRetry(
        client: OkHttpClient,
        request: Request,
        maxRetries: Int = 2,
        initialBackoffMs: Long = 1000L
    ): HttpResponseSnapshot {
        var attempt = 0
        var backoffMs = initialBackoffMs
        while (true) {
            val snapshot = executeCancellable(client, request)
            val retryable = snapshot.code == 429 ||
                snapshot.code == 500 ||
                snapshot.code == 502 ||
                snapshot.code == 503 ||
                snapshot.code == 504
            if (!retryable || attempt >= maxRetries) {
                return snapshot
            }
            attempt++
            val waitMs = snapshot.retryAfterSeconds
                ?.coerceIn(1L, 5L)
                ?.times(1000L)
                ?: backoffMs
            delay(waitMs)
            backoffMs = (backoffMs * 2).coerceAtMost(4000L)
        }
    }

    private suspend fun executeCancellable(
        client: OkHttpClient,
        request: Request
    ): HttpResponseSnapshot = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { res ->
                        val bodyStr = res.body?.string().orEmpty()
                        val retryAfter = res.header("Retry-After")?.trim()?.toLongOrNull()
                        if (cont.isActive) {
                            val routedVia = res.header("X-Routed-Via")?.trim()?.take(120)?.takeIf { it.isNotEmpty() }
                            cont.resume(HttpResponseSnapshot(res.code, bodyStr, retryAfter, routedVia))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }
            }
        })
    }

    /**
     * Robustly extracts a top-level JSON object from model output that may contain
     * markdown fences, preamble prose, or trailing notes.
     */
    fun extractJsonObject(raw: String): JSONObject {
        val trimmed = raw.trim()
        // 1. Direct parse first (fast path)
        if (trimmed.startsWith("{")) {
            runCatching { return JSONObject(trimmed) }
        }

        // 2. Check inside markdown ```json ... ``` or ``` ... ``` block
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        fenceRegex.findAll(trimmed).forEach { match ->
            val inside = match.groupValues[1].trim()
            if (inside.startsWith("{")) {
                runCatching { return JSONObject(inside) }
            }
        }

        // 3. Scan for the first balanced {...} object honoring JSON strings & escapes
        val start = trimmed.indexOf('{')
        if (start >= 0) {
            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until trimmed.length) {
                val c = trimmed[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                val candidate = trimmed.substring(start, i + 1)
                                runCatching { return JSONObject(candidate) }
                                break
                            }
                        }
                    }
                }
            }
        }

        // 4. Fallback slice from first '{' to last '}'
        val end = trimmed.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        return JSONObject(slice)
    }

    fun sanitizeServerMessage(raw: String?, maxLen: Int = 120): String {
        val cleaned = raw.orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length <= maxLen) cleaned else cleaned.take(maxLen - 1) + "…"
    }
}
