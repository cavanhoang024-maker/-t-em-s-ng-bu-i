package com.example.data.ai

import com.example.core.SecureKeyStore
import com.example.data.local.ApiKeyPoolDao
import com.example.data.local.ApiKeyPoolEntity
import com.example.data.local.KeyStatus
import java.util.UUID

data class ProviderPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val baseUrl: String,
    val defaultModel: String,
    val isFreeTier: Boolean,
    val defaultDailyLimit: Int
)

object ProviderPresets {
    val ALL: List<ProviderPreset> = listOf(
        ProviderPreset(
            id = "openrouter_qwen_free",
            title = "OpenRouter · Qwen3 Coder (Free)",
            subtitle = "Strong coding & refactoring free tier",
            baseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "qwen/qwen3-coder:free",
            isFreeTier = true,
            defaultDailyLimit = 200
        ),
        ProviderPreset(
            id = "openrouter_deepseek_free",
            title = "OpenRouter · DeepSeek V3 (Free)",
            subtitle = "Deep reasoning & debugging free tier",
            baseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "deepseek/deepseek-chat-v3-0324:free",
            isFreeTier = true,
            defaultDailyLimit = 200
        ),
        ProviderPreset(
            id = "groq_llama",
            title = "Groq · Llama 3.3 70B",
            subtitle = "Ultra-fast inference, generous free quota",
            baseUrl = "https://api.groq.com/openai/v1",
            defaultModel = "llama-3.3-70b-versatile",
            isFreeTier = true,
            defaultDailyLimit = 500
        ),
        ProviderPreset(
            id = "gemini_openai",
            title = "Gemini API (OpenAI-Compat)",
            subtitle = "Use your own Google AI Studio key(s) in pool",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            defaultModel = "gemini-2.5-flash",
            isFreeTier = true,
            defaultDailyLimit = 250
        ),
        ProviderPreset(
            id = "deepseek_coder",
            title = "DeepSeek API · Coder/Chat",
            subtitle = "Low-cost specialized coding endpoint",
            baseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat",
            isFreeTier = false,
            defaultDailyLimit = 1000
        )
    )
}

/**
 * Manages a pool of encrypted user-provided API keys with:
 * - Automatic daily quota resets
 * - Least-used round-robin selection across healthy keys
 * - Exponential backoff cooldowns on HTTP 429 / 503
 * - Auth error quarantine on HTTP 401 / 403
 * - Seamless fallback to built-in Firebase AI Logic when no pool keys are ready
 */
class QuotaPoolManager(
    private val dao: ApiKeyPoolDao
) {
    private fun todayEpoch(): Long = System.currentTimeMillis() / 86_400_000L

    /**
     * Returns candidate healthy keys ordered for optimal quota balancing:
     * lowest usage ratio first, then lowest recent latency, then priority.
     */
    suspend fun getOrderedCandidates(): List<ApiKeyPoolEntity> {
        val now = System.currentTimeMillis()
        val today = todayEpoch()
        dao.resetDailyCountersIfNeeded(today)

        val enabled = dao.getEnabled()
        return enabled
            .filter { entry ->
                val decryptedOk = SecureKeyStore.decrypt(entry.encryptedApiKey).isNotBlank()
                val notPaused = entry.status != KeyStatus.PAUSED && entry.status != KeyStatus.AUTH_ERROR
                val notCooling = entry.cooldownUntilMs <= now
                val underQuota = entry.dailyQuotaLimit <= 0 || entry.requestsUsedToday < entry.dailyQuotaLimit
                decryptedOk && notPaused && notCooling && underQuota
            }
            .sortedWith(
                compareBy<ApiKeyPoolEntity>(
                    { !it.isFreeTier }, // Prefer free/pooled quotas first to save spend
                    { if (it.dailyQuotaLimit > 0) it.requestsUsedToday.toDouble() / it.dailyQuotaLimit else 0.0 },
                    { if (it.lastLatencyMs == 0L) Long.MAX_VALUE / 2 else it.lastLatencyMs },
                    { it.priority }
                )
            )
    }

    suspend fun recordSuccess(entry: ApiKeyPoolEntity, tokens: Int, latencyMs: Long) {
        val today = todayEpoch()
        val nextUsed = if (entry.lastResetDayEpoch == today) entry.requestsUsedToday + 1 else 1
        dao.recordSuccess(
            id = entry.id,
            usedToday = nextUsed,
            dayEpoch = today,
            tokens = tokens.toLong().coerceAtLeast(1L),
            latencyMs = latencyMs
        )
    }

    suspend fun recordFailure(entry: ApiKeyPoolEntity, httpCode: Int?, errorMessage: String) {
        val now = System.currentTimeMillis()
        val nextErrors = entry.errorCount + 1
        val (status, cooldownMs) = when (httpCode) {
            401, 403 -> KeyStatus.AUTH_ERROR to 0L
            429 -> {
                // Exponential backoff: 60s -> 5m -> 15m -> 60m
                val backoff = when {
                    nextErrors <= 1 -> 60_000L
                    nextErrors == 2 -> 300_000L
                    nextErrors == 3 -> 900_000L
                    else -> 3_600_000L
                }
                KeyStatus.COOLING_DOWN to (now + backoff)
            }
            500, 502, 503, 504 -> KeyStatus.COOLING_DOWN to (now + 45_000L)
            else -> {
                if (nextErrors >= 3) KeyStatus.COOLING_DOWN to (now + 120_000L)
                else KeyStatus.ACTIVE to 0L
            }
        }
        dao.recordFailure(
            id = entry.id,
            errors = nextErrors,
            cooldownUntil = cooldownMs,
            errorMsg = errorMessage.take(180),
            status = status
        )
    }

    /**
     * Bulk-imports newline/comma/semicolon-separated API keys into the encrypted Room pool.
     * Never logs raw key strings.
     */
    suspend fun bulkImportKeys(
        rawInput: String,
        labelPrefix: String,
        providerName: String,
        baseUrl: String,
        modelId: String,
        isFreeTier: Boolean,
        dailyQuotaLimit: Int
    ): Int {
        val keys = rawInput
            .split(Regex("[\\r\\n,;]+"))
            .map { it.trim() }
            .filter { it.length >= 12 }
            .distinct()

        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.startsWith("https://")) { "Provider base URL must start with https://" }

        keys.forEachIndexed { idx, rawKey ->
            val id = "pool_${UUID.randomUUID().toString().take(8)}"
            dao.upsert(
                ApiKeyPoolEntity(
                    id = id,
                    label = "${labelPrefix.ifBlank { "Key" }} #${idx + 1}",
                    providerName = providerName.ifBlank { "Custom Pool" },
                    baseUrl = cleanBase,
                    modelId = modelId.trim(),
                    encryptedApiKey = SecureKeyStore.encrypt(rawKey),
                    isFreeTier = isFreeTier,
                    dailyQuotaLimit = dailyQuotaLimit.coerceAtLeast(1),
                    lastResetDayEpoch = todayEpoch(),
                    status = KeyStatus.ACTIVE,
                    enabled = true,
                    priority = idx
                )
            )
        }
        return keys.size
    }
}
