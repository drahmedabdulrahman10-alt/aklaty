package com.example

import com.example.data.ai.AiMediaInput
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRequest
import com.example.data.ai.AiHttpSupport
import com.example.data.ai.GeminiAiProvider
import com.example.data.ai.GeminiRestService
import com.example.data.ai.OpenAiCompatibleProvider
import com.example.data.model.FoodItem
import com.example.data.model.UserSettings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiProvidersTest {

    // -------------------------------------------------------------------------
    // Gemini response parsing (multi-part, thought parts, finishReason, errors)
    // -------------------------------------------------------------------------

    @Test
    fun geminiParser_skipsThoughtPartsAndJoinsAnswerParts() {
        val body = """
            {
              "candidates": [
                {
                  "finishReason": "STOP",
                  "content": {
                    "parts": [
                      {"thought": true, "text": "Let me think about Egyptian koshari calories..."},
                      {"text": "{\"kcal100\": 164,"},
                      {"text": " \"protein100\": 5.8}"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiAiProvider.parseGenerateContentResponse(body)
        assertTrue(result.isSuccess)
        val parsed = AiHttpSupport.extractJsonObject(result.getOrThrow())
        assertEquals(164, parsed.getInt("kcal100"))
        assertEquals(5.8, parsed.getDouble("protein100"), 0.01)
    }

    @Test
    fun geminiParser_detectsSafetyBlockAndMaxTokens() {
        val safetyBody = """
            {
              "candidates": [
                {
                  "finishReason": "SAFETY",
                  "content": {"parts": []}
                }
              ]
            }
        """.trimIndent()
        val safetyRes = GeminiAiProvider.parseGenerateContentResponse(safetyBody)
        assertTrue(safetyRes.isFailure)
        assertTrue(safetyRes.exceptionOrNull()!!.message!!.contains("SAFETY"))

        val maxTokensThoughtOnly = """
            {
              "candidates": [
                {
                  "finishReason": "MAX_TOKENS",
                  "content": {
                    "parts": [
                      {"thought": true, "text": "thinking burned the whole budget"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val maxRes = GeminiAiProvider.parseGenerateContentResponse(maxTokensThoughtOnly)
        assertTrue(maxRes.isFailure)
        assertTrue(maxRes.exceptionOrNull()!!.message!!.contains("MAX_TOKENS"))

        val promptBlocked = """
            {
              "promptFeedback": {"blockReason": "SAFETY"}
            }
        """.trimIndent()
        val blockRes = GeminiAiProvider.parseGenerateContentResponse(promptBlocked)
        assertTrue(blockRes.isFailure)
        assertTrue(blockRes.exceptionOrNull()!!.message!!.contains("SAFETY"))
    }

    @Test
    fun geminiThinkingConfig_matchesModelFamily() {
        val g3 = GeminiAiProvider.thinkingConfigForModel("gemini-3.8-flash")
        assertNotNull(g3)
        assertEquals("low", g3!!.getString("thinkingLevel"))

        val g25Flash = GeminiAiProvider.thinkingConfigForModel("gemini-2.5-flash")
        assertNotNull(g25Flash)
        assertEquals(0, g25Flash!!.getInt("thinkingBudget"))

        val g25Pro = GeminiAiProvider.thinkingConfigForModel("gemini-2.5-pro")
        assertNotNull(g25Pro)
        assertEquals(128, g25Pro!!.getInt("thinkingBudget"))

        assertNull(GeminiAiProvider.thinkingConfigForModel("gemini-1.5-flash"))
    }

    @Test
    fun geminiErrorMapping_distinguishesInvalidKeyPermissionModelQuotaBusy() {
        val invalidKeyBody = """
            {"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","details":[{"reason":"API_KEY_INVALID"}]}}
        """.trimIndent()
        val err400 = GeminiAiProvider.mapHttpError(400, invalidKeyBody, "gemini-3.8-flash")
        assertTrue(err400.contains("400"))
        assertTrue(err400.contains("مفتاح"))

        val permBody = """{"error":{"code":403,"status":"PERMISSION_DENIED","message":"API key restricted"}}"""
        val err403 = GeminiAiProvider.mapHttpError(403, permBody, "gemini-3.8-flash")
        assertTrue(err403.contains("403"))
        assertTrue(err403.contains("PERMISSION_DENIED"))

        val err404 = GeminiAiProvider.mapHttpError(404, """{"error":{"message":"Model not found"}}""", "gemini-bad", keyAlreadyVerified = true)
        assertTrue(err404.contains("المفتاح سليم"))
        assertTrue(err404.contains("404"))

        val err429 = GeminiAiProvider.mapHttpError(429, """{"error":{"message":"Quota exceeded"}}""", "gemini-3.8-flash", keyAlreadyVerified = true)
        assertTrue(err429.contains("429"))
        assertTrue(err429.contains("المفتاح سليم"))

        val err503 = GeminiAiProvider.mapHttpError(503, """{"error":{"message":"Service overloaded"}}""", "gemini-3.8-flash", keyAlreadyVerified = true)
        assertTrue(err503.contains("503"))
        assertTrue(err503.contains("المفتاح سليم"))
        assertTrue(err503.contains("Service overloaded"))
    }

    @Test
    fun geminiModelListCheck_findsMatchingModelName() {
        val body = """{"models":[{"name":"models/gemini-3.8-flash"},{"name":"models/gemini-3.5-flash-lite"}]}"""
        assertTrue(GeminiAiProvider.hasModelInListResponse(body, "gemini-3.8-flash"))
        assertFalse(GeminiAiProvider.hasModelInListResponse(body, "gemini-nonexistent"))
    }

    // -------------------------------------------------------------------------
    // OpenAI-compatible provider parsing, payload & validation
    // -------------------------------------------------------------------------

    @Test
    fun openAiParser_handlesStringContentArrayContentAndErrors() {
        val simpleBody = """
            {
              "choices": [
                {
                  "finish_reason": "stop",
                  "message": {
                    "role": "assistant",
                    "content": "```json\n{\"ok\":true,\"kcal100\":120}\n```"
                  }
                }
              ]
            }
        """.trimIndent()
        val simpleRes = OpenAiCompatibleProvider.parseChatCompletionResponse(simpleBody)
        assertTrue(simpleRes.isSuccess)
        val obj = AiHttpSupport.extractJsonObject(simpleRes.getOrThrow())
        assertEquals(120, obj.getInt("kcal100"))

        val arrayBody = """
            {
              "choices": [
                {
                  "finish_reason": "stop",
                  "message": {
                    "role": "assistant",
                    "content": [
                      {"type": "reasoning", "text": "internal thought"},
                      {"type": "text", "text": "{\"ok\":true}"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val arrayRes = OpenAiCompatibleProvider.parseChatCompletionResponse(arrayBody)
        assertTrue(arrayRes.isSuccess)
        assertEquals("""{"ok":true}""", arrayRes.getOrThrow())

        val inlineError = """{"error":{"message":"Invalid token"}}"""
        val errRes = OpenAiCompatibleProvider.parseChatCompletionResponse(inlineError)
        assertTrue(errRes.isFailure)
        assertTrue(errRes.exceptionOrNull()!!.message!!.contains("Invalid token"))

        val filteredBody = """{"choices":[{"finish_reason":"content_filter","message":{"content":""}}]}"""
        val filterRes = OpenAiCompatibleProvider.parseChatCompletionResponse(filteredBody)
        assertTrue(filterRes.isFailure)
        assertTrue(filterRes.exceptionOrNull()!!.message!!.contains("content_filter"))
    }

    @Test
    fun openAiPayload_formatsImageAsDataUriAndDetectsVisionRejection() {
        val req = AiRequest(
            prompt = "Analyze plate",
            image = AiMediaInput("image/jpeg", "AAAABBBB"),
            jsonMode = true,
            maxOutputTokens = 512
        )
        val payload = OpenAiCompatibleProvider.buildChatPayload(req, "gpt-4o-mini", includeResponseFormat = true)
        val contentArr = payload.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        assertEquals(2, contentArr.length())
        assertEquals("image_url", contentArr.getJSONObject(1).getString("type"))
        assertEquals(
            "data:image/jpeg;base64,AAAABBBB",
            contentArr.getJSONObject(1).getJSONObject("image_url").getString("url")
        )

        assertTrue(
            OpenAiCompatibleProvider.isImageUnsupportedError(
                400,
                """{"error":{"message":"This model does not support image_url inputs"}}"""
            )
        )
        assertFalse(
            OpenAiCompatibleProvider.isImageUnsupportedError(
                401,
                """{"error":{"message":"Unauthorized"}}"""
            )
        )
    }

    @Test
    fun customUrlAndModelValidation_enforcesHttpsWithLocalhostException() {
        assertTrue(UserSettings.isValidCustomBaseUrl("https://openrouter.ai/api/v1"))
        assertTrue(UserSettings.isValidCustomBaseUrl("https://api.groq.com/openai/v1/"))
        assertTrue(UserSettings.isValidCustomBaseUrl("http://10.0.2.2:11434/v1"))
        assertTrue(UserSettings.isValidCustomBaseUrl("http://localhost:8080/v1"))

        // FreeLLMAPI router on the user's PC over the home Wi-Fi.
        assertTrue(UserSettings.isValidCustomBaseUrl("http://192.168.1.5:3001/v1"))
        assertTrue(UserSettings.isValidCustomBaseUrl("http://172.20.0.4:3001/v1"))
        assertTrue(UserSettings.isValidCustomBaseUrl("http://my-pc.local:3001/v1"))
        assertFalse(UserSettings.isValidCustomBaseUrl("http://172.32.0.4:3001/v1"))
        assertFalse(UserSettings.isValidCustomBaseUrl("http://8.8.8.8/v1"))
        assertFalse(UserSettings.isValidCustomBaseUrl("http://192.168.1.300/v1"))
        assertEquals("auto", UserSettings().customAiModel)
        assertTrue(UserSettings.isValidCustomModel("auto:fast"))
        assertFalse(UserSettings.isValidCustomBaseUrl("http://insecure.example.com/v1"))
        assertFalse(UserSettings.isValidCustomBaseUrl("not a url"))
        assertFalse(UserSettings.isValidCustomBaseUrl("https://user:pass@evil.com/v1"))
        assertFalse(UserSettings.isValidCustomBaseUrl("https://api.example.com/v1?x=1"))
        assertFalse(UserSettings.isValidCustomBaseUrl(""))

        assertEquals(
            "https://api.example.com/v1",
            UserSettings.normalizeCustomBaseUrl("https://api.example.com/v1/chat/completions/")
        )

        assertTrue(UserSettings.isValidCustomModel("gpt-4o-mini"))
        assertTrue(UserSettings.isValidCustomModel("meta-llama/llama-3.3-70b-instruct:free"))
        assertFalse(UserSettings.isValidCustomModel("../evil"))
        assertFalse(UserSettings.isValidCustomModel("bad model with spaces"))
    }

    @Test
    fun aiNutritionService_routesThroughUnifiedAiProviderInterface() = runTest {
        val fakeProvider = object : AiProvider {
            override suspend fun generateText(request: AiRequest): Result<String> {
                return Result.success(
                    """Here is the result:
                    ```json
                    {"kcal100": 164, "protein100": 5.8, "unitName": "طبق", "unitGrams": 250, "meals": ["lunch"], "emoji": "🍲"}
                    ```"""
                )
            }

            override suspend fun testConnection(): Result<String> = Result.success("OK")
        }

        val service = GeminiRestService(providerFactory = { fakeProvider })
        val filled = service.autoFillFood(UserSettings(), "كشري").getOrThrow()
        assertEquals(164, filled.kcal100)
        assertEquals(5.8f, filled.protein100, 0.05f)
        assertEquals("طبق", filled.unitName)
        assertEquals(250, filled.unitGrams)
        assertEquals("🍲", filled.emoji)
    }

    @Test
    fun openAiProvider_rejectsRawAudioGracefullyBeforeNetwork() = runTest {
        val provider = OpenAiCompatibleProvider(
            baseUrl = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-4o-mini"
        )
        val res = provider.generateText(
            AiRequest(prompt = "transcribe", audio = AiMediaInput("audio/mp4", "AAAA"))
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()!!.message!!.contains("التسجيل الصوتي"))
    }
}
