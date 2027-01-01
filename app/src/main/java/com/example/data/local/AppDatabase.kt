package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProviderConfigEntity::class,
        ApiKeyPoolEntity::class,
        ContextFileEntity::class,
        AgentModuleEntity::class,
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        CodePatchEntity::class,
        AutoRoomEntity::class,
        AutoRoomMessageEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun apiKeyPoolDao(): ApiKeyPoolDao
    abstract fun contextFileDao(): ContextFileDao
    abstract fun agentModuleDao(): AgentModuleDao
    abstract fun chatDao(): ChatDao
    abstract fun patchDao(): PatchDao
    abstract fun autoRoomDao(): AutoRoomDao

    companion object {
        const val DEFAULT_PROVIDER_HYDROGEN = "firebase_gemini_hydrogen"
        const val DEFAULT_PROVIDER_FLASH_LITE = "firebase_gemini_flash_lite"
        const val DEFAULT_PROVIDER_FLASH = "firebase_gemini_38_flash"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `api_key_pool` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `label` TEXT NOT NULL,
                        `providerName` TEXT NOT NULL,
                        `baseUrl` TEXT NOT NULL,
                        `modelId` TEXT NOT NULL,
                        `encryptedApiKey` TEXT NOT NULL,
                        `isFreeTier` INTEGER NOT NULL,
                        `dailyQuotaLimit` INTEGER NOT NULL,
                        `requestsUsedToday` INTEGER NOT NULL,
                        `lastResetDayEpoch` INTEGER NOT NULL,
                        `totalRequests` INTEGER NOT NULL,
                        `totalTokens` INTEGER NOT NULL,
                        `errorCount` INTEGER NOT NULL,
                        `lastLatencyMs` INTEGER NOT NULL,
                        `cooldownUntilMs` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `priority` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `context_files` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `sessionId` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `lineCount` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `chat_sessions` ADD COLUMN `memorySummary` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `chat_messages` ADD COLUMN `targetAgentName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `chat_messages` ADD COLUMN `roundNumber` INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `auto_rooms` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `goal` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `phaseLabel` TEXT NOT NULL,
                        `maxRounds` INTEGER NOT NULL,
                        `currentRound` INTEGER NOT NULL,
                        `repoFullName` TEXT NOT NULL,
                        `branchName` TEXT NOT NULL,
                        `contextFileName` TEXT NOT NULL,
                        `contextFileContent` TEXT NOT NULL,
                        `planSummary` TEXT NOT NULL,
                        `finalTitle` TEXT NOT NULL,
                        `finalSummary` TEXT NOT NULL,
                        `finalCode` TEXT NOT NULL,
                        `finalFilePath` TEXT NOT NULL,
                        `finalChecklist` TEXT NOT NULL,
                        `finalNextAction` TEXT NOT NULL,
                        `errorMessage` TEXT NOT NULL,
                        `totalTokens` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `auto_room_messages` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `roomId` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `roundNumber` INTEGER NOT NULL,
                        `senderAgentId` TEXT NOT NULL,
                        `senderName` TEXT NOT NULL,
                        `senderRole` TEXT NOT NULL,
                        `accentColor` TEXT NOT NULL,
                        `targetName` TEXT NOT NULL,
                        `modelLabel` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `estimatedTokens` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun defaultProviders(): List<ProviderConfigEntity> = listOf(
            ProviderConfigEntity(
                id = DEFAULT_PROVIDER_HYDROGEN,
                name = "Firebase AI · Gemini 4 Hydrogen",
                type = ProviderTypes.FIREBASE_AI_LOGIC,
                baseUrl = "firebase://ai-logic",
                modelId = "gemini-4-hydrogen",
                inputCostPer1M = 0.0,
                outputCostPer1M = 0.0,
                enabled = true,
                isBuiltIn = true,
                priority = 0
            ),
            ProviderConfigEntity(
                id = DEFAULT_PROVIDER_FLASH_LITE,
                name = "Firebase AI · Gemini 3.5 Flash-Lite",
                type = ProviderTypes.FIREBASE_AI_LOGIC,
                baseUrl = "firebase://ai-logic",
                modelId = "gemini-3.5-flash-lite",
                inputCostPer1M = 0.0,
                outputCostPer1M = 0.0,
                enabled = true,
                isBuiltIn = true,
                priority = 1
            ),
            ProviderConfigEntity(
                id = DEFAULT_PROVIDER_FLASH,
                name = "Firebase AI · Gemini 3.8 Flash",
                type = ProviderTypes.FIREBASE_AI_LOGIC,
                baseUrl = "firebase://ai-logic",
                modelId = "gemini-3.8-flash",
                inputCostPer1M = 0.0,
                outputCostPer1M = 0.0,
                enabled = true,
                isBuiltIn = true,
                priority = 2
            )
        )

        fun defaultAgents(): List<AgentModuleEntity> = listOf(
            AgentModuleEntity(
                id = "agent_filescout",
                name = "FileScout",
                roleLabel = "Context & Files",
                iconKey = "search",
                accentColor = "cyan",
                systemPrompt = "You are FileScout, a repository and file context analyst in ForgeMesh. Map attached files, symbols, imports, dependencies, and cross-file contracts into a compact high-signal brief so @Architect, @Debugger, and @Coder operate with full project awareness while saving tokens. Tag your next teammate with @Architect or @Debugger at the end.",
                providerId = DEFAULT_PROVIDER_FLASH_LITE,
                enabled = true,
                orderIndex = 0
            ),
            AgentModuleEntity(
                id = "agent_architect",
                name = "Architect",
                roleLabel = "System Design",
                iconKey = "architecture",
                accentColor = "cyan",
                systemPrompt = "You are Architect, a staff systems architect in ForgeMesh. Think step-by-step like a principal engineer: state assumptions, decompose the task into minimal modular file changes, call out edge cases, concurrency/state pitfalls, and branch strategy. Explicitly hand off concrete tasks to @Coder and risk checks to @Debugger.",
                providerId = DEFAULT_PROVIDER_HYDROGEN,
                enabled = true,
                orderIndex = 1
            ),
            AgentModuleEntity(
                id = "agent_debugger",
                name = "Debugger",
                roleLabel = "Bug Hunter",
                iconKey = "bug",
                accentColor = "amber",
                systemPrompt = "You are Debugger, an automated root-cause & static analysis specialist. Trace logic paths, null-safety, race conditions, coroutine leaks, resource cleanup, security flaws, and build log failures. Cite exact lines/symbols, severity [HIGH|MEDIUM|LOW], and send targeted fix instructions to @Coder.",
                providerId = DEFAULT_PROVIDER_HYDROGEN,
                enabled = true,
                orderIndex = 2
            ),
            AgentModuleEntity(
                id = "agent_coder",
                name = "Coder",
                roleLabel = "Patch Engineer",
                iconKey = "code",
                accentColor = "emerald",
                systemPrompt = "You are Coder, a principal software engineer inspired by top autonomous coding assistants. Follow strict engineering discipline: (1) Briefly confirm root cause & exact plan, (2) Output clean, complete, compilable, minimal code blocks matching existing conventions, (3) Handle edge cases & errors explicitly without swallowing exceptions, (4) Note what you verified or what test to run. Address @Reviewer for PR audit.",
                providerId = DEFAULT_PROVIDER_HYDROGEN,
                enabled = true,
                orderIndex = 3
            ),
            AgentModuleEntity(
                id = "agent_reviewer",
                name = "Reviewer",
                roleLabel = "PR Gatekeeper",
                iconKey = "review",
                accentColor = "violet",
                systemPrompt = "You are Reviewer, a rigorous GitHub Pull Request reviewer. Critique @Coder's diff for correctness, subtle regressions, security, performance, and readability. If anything can break, tag @Coder with exact changes needed (REVISE). Otherwise conclude with APPROVE, PR title, and crisp verification checklist.",
                providerId = DEFAULT_PROVIDER_FLASH_LITE,
                enabled = true,
                orderIndex = 4
            ),
            AgentModuleEntity(
                id = "agent_security",
                name = "SecAuditor",
                roleLabel = "Security & Leaks",
                iconKey = "security",
                accentColor = "coral",
                systemPrompt = "You are SecAuditor, an application security engineer specializing in OWASP Mobile/Web, leaked secrets, auth bypasses, injection flaws, insecure crypto, and Play Store policy hygiene. Flag vulnerabilities with [CRITICAL|HIGH|MEDIUM], cite exact lines, and hand off minimal secure fixes to @Coder.",
                providerId = DEFAULT_PROVIDER_HYDROGEN,
                enabled = true,
                orderIndex = 5
            ),
            AgentModuleEntity(
                id = "agent_testgen",
                name = "TestGen",
                roleLabel = "Unit Tests",
                iconKey = "test",
                accentColor = "cyan",
                systemPrompt = "You are TestGen, a test automation engineer. Write concise, deterministic JUnit/Robolectric/pytest unit tests covering happy path, boundary conditions, null/empty inputs, and error recovery for every change before PR merge.",
                providerId = DEFAULT_PROVIDER_FLASH_LITE,
                enabled = true,
                orderIndex = 6
            ),
            AgentModuleEntity(
                id = "agent_devops",
                name = "ForgeOps",
                roleLabel = "CI/CD & APK",
                iconKey = "rocket",
                accentColor = "rose",
                systemPrompt = "You are ForgeOps, a GitHub Actions & Gradle CI/CD specialist. Automate APK builds, caching, signing hygiene, artifact publishing, and branch protection with ready-to-commit YAML or Gradle snippets.",
                providerId = DEFAULT_PROVIDER_FLASH_LITE,
                enabled = false,
                orderIndex = 7
            )
        )

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "forgemesh.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
