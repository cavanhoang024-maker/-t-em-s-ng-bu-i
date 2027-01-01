package com.example.data.ai

import com.example.data.local.AgentModuleEntity
import com.example.data.local.ApiKeyPoolEntity

enum class TaskKind {
    DEEP_CODING,
    BUG_DEBUG,
    SECURITY_AUDIT,
    TEST_GEN,
    FAST_CONTEXT,
    CICD_DEVOPS
}

data class ScoredCandidate(
    val id: String,
    val label: String,
    val modelId: String,
    val isFirebase: Boolean,
    val poolEntry: ApiKeyPoolEntity? = null,
    val score: Int,
    val reason: String
)

/**
 * Dynamically scores available models, encrypted key-pool entries, and agent modules
 * so ForgeMesh automatically picks the highest-capability, lowest-latency, best-quota option
 * for each coding task without manual micromanagement.
 */
object SmartRouter {

    fun classifyTask(prompt: String, hasImages: Boolean, fileCount: Int): TaskKind {
        val p = prompt.lowercase()
        return when {
            listOf("security", "owasp", "vuln", "secret", "leak", "xss", "sql", "inject", "audit")
                .any { it in p } -> TaskKind.SECURITY_AUDIT
            listOf("unit test", "junit", "robolectric", "pytest", "coverage", "write test", "test case")
                .any { it in p } -> TaskKind.TEST_GEN
            listOf("apk", "action", "workflow", "ci/cd", "gradle", "yaml", "build-apk", "deploy")
                .any { it in p } -> TaskKind.CICD_DEVOPS
            listOf("bug", "crash", "error", "fix", "exception", "null", "fail", "debug", "race", "stack")
                .any { it in p } -> TaskKind.BUG_DEBUG
            hasImages || fileCount >= 2 || prompt.length > 180 ||
                listOf("refactor", "architect", "design", "optimize", "implement", "module", "api")
                    .any { it in p } -> TaskKind.DEEP_CODING
            else -> TaskKind.FAST_CONTEXT
        }
    }

    /**
     * Picks the smallest high-impact team of agents for the task so runs are fast and save quota
     * (only used when the user hasn't manually pinned specific agents).
     */
    fun selectOptimalAgents(
        enabledAgents: List<AgentModuleEntity>,
        prompt: String,
        hasImages: Boolean,
        fileCount: Int
    ): List<AgentModuleEntity> {
        if (enabledAgents.size <= 2) return enabledAgents
        val byId = enabledAgents.associateBy { it.id }
        val kind = classifyTask(prompt, hasImages, fileCount)

        val preferredIds = when (kind) {
            TaskKind.SECURITY_AUDIT -> listOf("agent_security", "agent_coder", "agent_reviewer")
            TaskKind.TEST_GEN -> listOf("agent_testgen", "agent_reviewer")
            TaskKind.CICD_DEVOPS -> listOf("agent_devops", "agent_coder", "agent_reviewer")
            TaskKind.BUG_DEBUG -> listOf("agent_debugger", "agent_coder", "agent_reviewer")
            TaskKind.DEEP_CODING -> buildList {
                if (fileCount >= 2) add("agent_filescout")
                add("agent_architect")
                add("agent_coder")
                add("agent_reviewer")
            }
            TaskKind.FAST_CONTEXT -> listOf("agent_coder", "agent_reviewer")
        }

        val chosen = preferredIds.mapNotNull { byId[it] }
        return if (chosen.isNotEmpty()) chosen else enabledAgents.take(3)
    }

    /**
     * Scores built-in Firebase Gemini models + healthy user pool keys on a 0–100 scale.
     */
    fun rankCandidates(
        poolEntries: List<ApiKeyPoolEntity>,
        taskKind: TaskKind,
        hasImages: Boolean,
        costOptimizerEnabled: Boolean
    ): List<ScoredCandidate> {
        val candidates = mutableListOf<ScoredCandidate>()

        // 1. Built-in Firebase AI Logic models (always available, zero key needed, multimodal)
        candidates += ScoredCandidate(
            id = "fb_hydrogen",
            label = "Gemini 4 Hydrogen",
            modelId = "gemini-4-hydrogen",
            isFirebase = true,
            score = scoreModel("gemini-4-hydrogen", taskKind, isFree = true, quotaRatio = 0.0, latencyMs = 900L, errors = 0, costSaver = costOptimizerEnabled),
            reason = if (taskKind == TaskKind.DEEP_CODING || taskKind == TaskKind.BUG_DEBUG || hasImages) {
                "Top reasoning & code precision"
            } else {
                "Balanced quality"
            }
        )
        candidates += ScoredCandidate(
            id = "fb_flash_lite",
            label = "Gemini 3.5 Flash-Lite",
            modelId = "gemini-3.5-flash-lite",
            isFirebase = true,
            score = scoreModel("gemini-3.5-flash-lite", taskKind, isFree = true, quotaRatio = 0.0, latencyMs = 350L, errors = 0, costSaver = costOptimizerEnabled),
            reason = "Fastest · lowest quota"
        )
        candidates += ScoredCandidate(
            id = "fb_flash",
            label = "Gemini 3.8 Flash",
            modelId = "gemini-3.8-flash",
            isFirebase = true,
            score = scoreModel("gemini-3.8-flash", taskKind, isFree = true, quotaRatio = 0.0, latencyMs = 600L, errors = 0, costSaver = costOptimizerEnabled),
            reason = "High speed & coding"
        )

        // 2. Healthy user quota-pool entries (text-only routes)
        if (!hasImages) {
            poolEntries.forEach { entry ->
                val quotaRatio = if (entry.dailyQuotaLimit > 0) {
                    (entry.requestsUsedToday.toDouble() / entry.dailyQuotaLimit).coerceIn(0.0, 1.0)
                } else 0.0
                val s = scoreModel(
                    modelId = entry.modelId,
                    taskKind = taskKind,
                    isFree = entry.isFreeTier,
                    quotaRatio = quotaRatio,
                    latencyMs = entry.lastLatencyMs.takeIf { it > 0L } ?: 1200L,
                    errors = entry.errorCount,
                    costSaver = costOptimizerEnabled
                )
                candidates += ScoredCandidate(
                    id = entry.id,
                    label = entry.label,
                    modelId = entry.modelId,
                    isFirebase = false,
                    poolEntry = entry,
                    score = s,
                    reason = buildString {
                        if (entry.isFreeTier) append("Free pool") else append("API pool")
                        append(" · ${((1.0 - quotaRatio) * 100).toInt()}% left")
                    }
                )
            }
        }

        return candidates.sortedByDescending { it.score }
    }

    private fun scoreModel(
        modelId: String,
        taskKind: TaskKind,
        isFree: Boolean,
        quotaRatio: Double,
        latencyMs: Long,
        errors: Int,
        costSaver: Boolean
    ): Int {
        val m = modelId.lowercase()
        val capability = when {
            "hydrogen" in m || "qwen3-coder" in m || "deepseek-chat-v3" in m ||
                "claude" in m || "gpt-4o" in m || "o3" in m || "deepseek-r1" in m -> 56
            "3.8-flash" in m || "deepseek" in m || "llama-3.3-70b" in m || "2.5-flash" in m -> 48
            "flash-lite" in m || "mini" in m -> 40
            else -> 44
        }

        val taskBonus = when (taskKind) {
            TaskKind.DEEP_CODING, TaskKind.BUG_DEBUG, TaskKind.SECURITY_AUDIT, TaskKind.TEST_GEN -> if (capability >= 52) 18 else 6
            TaskKind.FAST_CONTEXT -> if ("flash-lite" in m || latencyMs <= 600L) 18 else 10
            TaskKind.CICD_DEVOPS -> if (capability >= 48) 14 else 10
        }

        val quotaBonus = ((1.0 - quotaRatio) * 14.0).toInt()
        val speedBonus = when {
            latencyMs <= 500L -> 10
            latencyMs <= 1200L -> 7
            latencyMs <= 2500L -> 4
            else -> 1
        }
        val freeBonus = if (isFree && costSaver) 6 else 0
        val errorPenalty = (errors * 8).coerceAtMost(32)

        return (capability + taskBonus + quotaBonus + speedBonus + freeBonus - errorPenalty).coerceIn(5, 99)
    }
}
