package com.example.data.remote

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ProviderHttpException(
    val statusCode: Int,
    override val message: String
) : IllegalStateException("Provider HTTP $statusCode: $message")

data class ProviderCallResult(
    val text: String,
    val latencyMs: Long,
    val totalTokensReported: Int
)

/**
 * HTTPS OpenAI-compatible REST caller supporting custom API key pools
 * (OpenRouter free coding models, Groq, DeepSeek, Google Gemini OpenAI-compat, etc.).
 * Returns latency, token usage, and typed HTTP errors so QuotaPoolManager can rotate keys cleanly.
 */
class CustomProviderClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(55, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun chatCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String
    ): ProviderCallResult = withContext(Dispatchers.IO) {
        val normalizedBase = baseUrl.trim().trimEnd('/')
        require(normalizedBase.startsWith("https://")) {
            "Custom provider endpoint must use HTTPS."
        }
        require(apiKey.isNotBlank()) {
            "API key is missing for this provider entry."
        }

        val url = when {
            normalizedBase.endsWith("/chat/completions") -> normalizedBase
            else -> "$normalizedBase/chat/completions"
        }

        val messages = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val payload = JSONObject()
            .put("model", modelId)
            .put("messages", messages)
            .put("temperature", 0.25)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")

        // OpenRouter best-practice attribution header
        if ("openrouter.ai" in normalizedBase) {
            reqBuilder.header("X-Title", "ForgeMesh")
        }

        val req = reqBuilder
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val startMs = SystemClock.elapsedRealtime()
        client.newCall(req).execute().use { resp ->
            val latencyMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ProviderHttpException(resp.code, bodyStr.take(240).ifBlank { resp.message })
            }
            val json = JSONObject(bodyStr)
            val choices = json.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val content = message?.optString("content")?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Provider returned an empty completion.")
            val usageObj = json.optJSONObject("usage")
            val reportedTokens = usageObj?.optInt("total_tokens", 0) ?: 0
            ProviderCallResult(
                text = content,
                latencyMs = latencyMs,
                totalTokensReported = reportedTokens
            )
        }
    }
}
