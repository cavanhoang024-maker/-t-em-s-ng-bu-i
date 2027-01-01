package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object ProviderTypes {
    const val FIREBASE_AI_LOGIC = "FIREBASE_AI_LOGIC"
    const val OPENAI_COMPATIBLE = "OPENAI_COMPATIBLE"
}

object KeyStatus {
    const val ACTIVE = "ACTIVE"
    const val COOLING_DOWN = "COOLING_DOWN"
    const val EXHAUSTED = "EXHAUSTED"
    const val PAUSED = "PAUSED"
    const val AUTH_ERROR = "AUTH_ERROR"
}

@Entity(tableName = "providers")
data class ProviderConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // FIREBASE_AI_LOGIC or OPENAI_COMPATIBLE
    val baseUrl: String,
    val modelId: String,
    val encryptedApiKey: String = "",
    val inputCostPer1M: Double = 0.0,
    val outputCostPer1M: Double = 0.0,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val priority: Int = 0
)

/**
 * Encrypted multi-key quota pool entry for smart round-robin rotation,
 * automatic 429 cooldown backoff, and free/low-cost coding tier failover.
 * Keys are entered by the user at runtime and encrypted via Android Keystore AES-256-GCM.
 */
@Entity(tableName = "api_key_pool")
data class ApiKeyPoolEntity(
    @PrimaryKey val id: String,
    val label: String,
    val providerName: String,
    val baseUrl: String,
    val modelId: String,
    val encryptedApiKey: String,
    val isFreeTier: Boolean = true,
    val dailyQuotaLimit: Int = 100,
    val requestsUsedToday: Int = 0,
    val lastResetDayEpoch: Long = 0L,
    val totalRequests: Long = 0L,
    val totalTokens: Long = 0L,
    val errorCount: Int = 0,
    val lastLatencyMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val lastError: String = "",
    val status: String = KeyStatus.ACTIVE,
    val enabled: Boolean = true,
    val priority: Int = 0
)

/**
 * Multi-file coding context attached to a Mesh workspace session.
 */
@Entity(tableName = "context_files")
data class ContextFileEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val fileName: String,
    val content: String,
    val lineCount: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_modules")
data class AgentModuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val roleLabel: String,
    val iconKey: String, // "architecture", "code", "bug", "review", "rocket", "security", "search"
    val accentColor: String, // "cyan", "emerald", "amber", "violet", "coral", "rose"
    val systemPrompt: String,
    val providerId: String,
    val modelOverride: String = "",
    val enabled: Boolean = true,
    val orderIndex: Int = 0,
    val totalTokensUsed: Long = 0L,
    val totalEstimatedCostUsd: Double = 0.0
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val repoFullName: String = "",
    val branchName: String = "",
    val memorySummary: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val senderType: String, // "USER", "AGENT", "SYSTEM"
    val agentId: String? = null,
    val agentName: String = "",
    val agentRole: String = "",
    val accentColor: String = "cyan",
    val modelLabel: String = "",
    val content: String,
    val attachmentSummary: String = "",
    val linkedPatchId: String? = null,
    val targetAgentName: String = "",
    val roundNumber: Int = 1,
    val estimatedTokens: Int = 0,
    val estimatedCostUsd: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "code_patches")
data class CodePatchEntity(
    @PrimaryKey val id: String,
    val sessionId: String? = null,
    val repoFullName: String = "",
    val filePath: String,
    val baseBranch: String = "main",
    val targetBranch: String = "",
    val originalCode: String,
    val patchedCode: String,
    val summary: String,
    val bugsSummary: String = "",
    val commitMessage: String,
    val prTitle: String,
    val prBody: String = "",
    val prNumber: Int? = null,
    val prUrl: String? = null,
    val status: String = "DRAFT", // DRAFT, COMMITTED, PR_OPEN, MERGED
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Dedicated autonomous private room where AI agents plan, ask/answer each other,
 * audit, execute, and synthesize one single unified final result.
 */
@Entity(tableName = "auto_rooms")
data class AutoRoomEntity(
    @PrimaryKey val id: String,
    val goal: String,
    val status: String = "IDLE", // IDLE, PLANNING, DEBATING, EXECUTING, SYNTHESIZING, DONE, STOPPED, ERROR
    val phaseLabel: String = "",
    val maxRounds: Int = 3,
    val currentRound: Int = 0,
    val repoFullName: String = "",
    val branchName: String = "",
    val contextFileName: String = "",
    val contextFileContent: String = "",
    val planSummary: String = "",
    val finalTitle: String = "",
    val finalSummary: String = "",
    val finalCode: String = "",
    val finalFilePath: String = "",
    val finalChecklist: String = "",
    val finalNextAction: String = "",
    val errorMessage: String = "",
    val totalTokens: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "auto_room_messages")
data class AutoRoomMessageEntity(
    @PrimaryKey val id: String,
    val roomId: String,
    val phase: String, // PLAN, QA_ASK, QA_ANSWER, WORK, AUDIT, SYNTHESIS
    val roundNumber: Int = 1,
    val senderAgentId: String = "",
    val senderName: String = "",
    val senderRole: String = "",
    val accentColor: String = "cyan",
    val targetName: String = "",
    val modelLabel: String = "",
    val content: String,
    val estimatedTokens: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)
