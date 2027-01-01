package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.core.BundleFile
import com.example.core.PackageFormats
import com.example.core.SecureKeyStore
import com.example.core.SubPackageBundle
import com.example.core.ensureFirebaseInitialized
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ProviderTypes
import com.example.data.remote.CustomProviderClient
import com.example.data.remote.ProviderHttpException
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class StructuredBugFinding(
    val severity: String,
    val line: String,
    val issue: String,
    val fix: String
)

data class StructuredPatchResult(
    val summary: String,
    val bugs: List<StructuredBugFinding>,
    val patchedCode: String,
    val branchName: String,
    val commitMessage: String,
    val prTitle: String,
    val prBody: String,
    val modelUsed: String,
    val estimatedTokens: Int
)

data class StructuredPrReview(
    val verdict: String, // APPROVE, REQUEST_CHANGES, COMMENT
    val score: Int,
    val summary: String,
    val findings: List<String>,
    val modelUsed: String
)

data class StructuredTestResult(
    val summary: String,
    val testFilePath: String,
    val testCode: String,
    val casesCovered: List<String>,
    val modelUsed: String
)

data class StructuredFinalResult(
    val title: String,
    val executiveSummary: String,
    val suggestedFilePath: String,
    val finalCode: String,
    val checklist: List<String>,
    val nextAction: String,
    val modelUsed: String,
    val estimatedTokens: Int
)

data class StructuredPackageResult(
    val packageName: String,
    val outputExtension: String, // "py", "cpp", "zip", "mcpack", "mcaddon"
    val summary: String,
    val subPackages: List<SubPackageBundle>,
    val modelUsed: String
)

class AiEngine(
    private val appContext: Context? = null,
    private val customProviderClient: CustomProviderClient = CustomProviderClient(),
    private val quotaPoolManager: QuotaPoolManager? = null
) {
    private val defaultFallbackModel by lazy {
        buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL
        )
    }

    private val defaultPrimaryModel by lazy {
        buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW
        )
    }

    private val patchSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "Brief summary of bugs found and optimizations made"),
                "bugs" to Schema.array(
                    description = "List of bugs, vulnerabilities, or bottlenecks discovered",
                    items = Schema.obj(
                        properties = mapOf(
                            "severity" to Schema.enumeration(listOf("HIGH", "MEDIUM", "LOW")),
                            "line" to Schema.string(description = "Line number or symbol name"),
                            "issue" to Schema.string(description = "Clear explanation of the defect"),
                            "fix" to Schema.string(description = "How the patch fixes or optimizes it")
                        )
                    )
                ),
                "patchedCode" to Schema.string(description = "Complete updated source file code with all fixes applied, no markdown fences"),
                "branchName" to Schema.string(description = "Short git branch name like fix/null-safety-parser"),
                "commitMessage" to Schema.string(description = "Conventional commit message"),
                "prTitle" to Schema.string(description = "Concise GitHub Pull Request title"),
                "prBody" to Schema.string(description = "Markdown PR description summarizing changes and testing")
            )
        )
    }

    private val reviewSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "verdict" to Schema.enumeration(listOf("APPROVE", "REQUEST_CHANGES", "COMMENT")),
                "score" to Schema.integer(description = "Code quality score from 1 to 10"),
                "summary" to Schema.string(description = "Concise executive PR review summary"),
                "findings" to Schema.array(
                    items = Schema.string(),
                    description = "Specific review comments referencing files or lines"
                )
            )
        )
    }

    private val testSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "Summary of unit tests created and edge cases checked"),
                "testFilePath" to Schema.string(description = "Suggested repository path for the unit test file, e.g. app/src/test/java/.../FooTest.kt"),
                "testCode" to Schema.string(description = "Complete runnable unit test source code with imports, no markdown fences"),
                "casesCovered" to Schema.array(
                    items = Schema.string(),
                    description = "Short bullet list of test cases covered"
                )
            )
        )
    }

    private val finalResultSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string(description = "Short crisp title for the single unified deliverable"),
                "executiveSummary" to Schema.string(description = "Clear consolidated answer/solution merging the plan, Q&A conclusions, and trade-offs. Reply in the same language as the user goal."),
                "suggestedFilePath" to Schema.string(description = "Target file path if code was produced, e.g. src/AuthManager.kt or empty string if non-code"),
                "finalCode" to Schema.string(description = "Single complete production-ready code/config/YAML artifact with no markdown fences, or empty string if purely strategic"),
                "checklist" to Schema.array(
                    items = Schema.string(),
                    description = "3 to 6 concise verification / security / testing bullets"
                ),
                "nextAction" to Schema.string(description = "One concrete recommended next step")
            )
        )
    }

    private val packageSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "packageName" to Schema.string(description = "Short snake_case package name without extension, e.g. emerald_sword_addon or smart_cli"),
                "outputExtension" to Schema.string(description = "Extension without dot: py, cpp, zip, mcpack, or mcaddon"),
                "summary" to Schema.string(description = "Brief summary of generated files and how to use/import the package"),
                "subPackages" to Schema.array(
                    description = "One or more sub-packages (for .mcaddon include separate BP and RP sub-packages; for multi-pack include 2+ modules)",
                    items = Schema.obj(
                        properties = mapOf(
                            "name" to Schema.string(description = "Sub-package folder or pack name, e.g. behavior_pack, resource_pack, cpp_core, py_app"),
                            "packageType" to Schema.enumeration(listOf("BP", "RP", "PYTHON", "CPP", "GENERIC")),
                            "files" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "path" to Schema.string(description = "Relative file path inside this sub-package, e.g. manifest.json, scripts/main.js, src/main.cpp"),
                                        "content" to Schema.string(description = "Complete file contents, raw text/code with no markdown fences")
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )
    }

    private fun buildFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String? = null,
        responseSchema: Schema? = null,
        maxTokens: Int? = null
    ): GenerativeModel {
        val safeLevel = when (modelName) {
            "gemini-4-hydrogen", "gemini-3.8-flash" ->
                if (level == ThinkingLevel.MINIMAL) ThinkingLevel.LOW else level
            else -> level
        }
        val app = appContext?.let { ensureFirebaseInitialized(it) }
        val aiInstance = when {
            app != null -> Firebase.ai(app = app)
            appContext != null -> throw IllegalStateException(
                "AI tích hợp chưa khởi tạo được Firebase. Bạn hãy mở app từ AI Studio hoặc thêm key tùy chọn trong mục Cài đặt."
            )
            else -> Firebase.ai
        }
        return aiInstance.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = safeLevel
                }
                if (responseSchema != null) {
                    responseMimeType = "application/json"
                    this.responseSchema = responseSchema
                    maxOutputTokens = maxTokens ?: 8192
                }
            },
            systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let {
                content { text(it) }
            }
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T,
        primaryName: String,
        fallbackName: String = "gemini-3.5-flash-lite"
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryName) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryName timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model $primaryName transient failure; failing over", e)
        }
        return try {
            withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, fallbackName) }
        } catch (e: IllegalStateException) {
            if (e.message?.contains("FirebaseApp", ignoreCase = true) == true) {
                throw IllegalStateException(
                    "AI tích hợp chưa khởi tạo được Firebase (thiếu cấu hình). Mở bằng AI Studio hoặc thêm key tùy chọn trong Cài đặt → Nâng cao.",
                    e
                )
            }
            throw e
        }
    }

    /**
     * Executes an agent completion with smart multi-tier routing:
     * 1. Explicit custom provider module (if assigned to the agent and enabled)
     * 2. Encrypted Multi-Key Quota Pool (for text-only coding tasks when costOptimizerEnabled is ON
     *    and healthy keys exist — rotates past cooling-down/429 keys automatically!)
     * 3. Built-in Firebase AI Logic (gemini-4-hydrogen LOW -> gemini-3.5-flash-lite MINIMAL failover)
     */
    suspend fun streamAgentReply(
        provider: ProviderConfigEntity?,
        modelOverride: String,
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap>,
        costOptimizerEnabled: Boolean,
        preferPoolRotation: Boolean = true,
        onDelta: (accumulatedText: String) -> Unit
    ): Pair<String, String> {
        // Tier 1: Explicit custom provider assigned to this agent
        if (images.isEmpty() && provider != null && provider.enabled && provider.type == ProviderTypes.OPENAI_COMPATIBLE) {
            val apiKey = SecureKeyStore.decrypt(provider.encryptedApiKey)
            val chosenModel = modelOverride.ifBlank { provider.modelId }
            if (apiKey.isNotBlank()) {
                try {
                    val result = customProviderClient.chatCompletion(
                        baseUrl = provider.baseUrl,
                        apiKey = apiKey,
                        modelId = chosenModel,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt
                    )
                    onDelta(result.text)
                    return result.text to "${provider.name} ($chosenModel)"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Assigned custom provider failed; checking pool / Firebase fallback", e)
                }
            }
        }

        // Tier 2 & 3: Smart Auto-Router ranks healthy pool keys + built-in Firebase Gemini models
        val taskKind = SmartRouter.classifyTask(
            prompt = userPrompt,
            hasImages = images.isNotEmpty(),
            fileCount = if ("WORKSPACE FILE MAP" in userPrompt) 2 else 1
        )
        val healthyPool = if (images.isEmpty() && preferPoolRotation && quotaPoolManager != null) {
            quotaPoolManager.getOrderedCandidates()
        } else {
            emptyList()
        }

        val ranked = SmartRouter.rankCandidates(
            poolEntries = healthyPool,
            taskKind = taskKind,
            hasImages = images.isNotEmpty(),
            costOptimizerEnabled = costOptimizerEnabled
        )

        // Try top-scoring custom pool entries first if they outscore or tie Firebase models
        val topFirebaseScore = ranked.firstOrNull { it.isFirebase }?.score ?: 0
        val winningPoolCandidates = ranked
            .filter { !it.isFirebase && it.poolEntry != null && (costOptimizerEnabled || it.score >= topFirebaseScore) }
            .take(3)

        for (cand in winningPoolCandidates) {
            val entry = cand.poolEntry ?: continue
            currentCoroutineContext().ensureActive()
            val decryptedKey = SecureKeyStore.decrypt(entry.encryptedApiKey)
            try {
                val res = customProviderClient.chatCompletion(
                    baseUrl = entry.baseUrl,
                    apiKey = decryptedKey,
                    modelId = entry.modelId,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt
                )
                val tok = res.totalTokensReported.takeIf { it > 0 } ?: estimateTokens(userPrompt + res.text)
                quotaPoolManager?.recordSuccess(entry, tok, res.latencyMs)
                onDelta(res.text)
                return res.text to "${entry.modelId} · ${cand.score}pt"
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProviderHttpException) {
                Log.w(TAG, "SmartRouter key ${entry.label} HTTP ${e.statusCode}; rotating", e)
                quotaPoolManager?.recordFailure(entry, e.statusCode, e.message)
            } catch (e: Exception) {
                Log.w(TAG, "SmartRouter key ${entry.label} failed; rotating", e)
                quotaPoolManager?.recordFailure(entry, null, e.localizedMessage ?: "Network error")
            }
        }

        // Built-in Firebase AI Logic (picks highest-scoring Gemini model automatically)
        val bestFirebase = ranked.firstOrNull { it.isFirebase }
        val selectedModelName = when {
            modelOverride.isNotBlank() && isSupportedGeminiModel(modelOverride) -> modelOverride
            bestFirebase != null -> bestFirebase.modelId
            provider != null && isSupportedGeminiModel(provider.modelId) -> provider.modelId
            costOptimizerEnabled -> "gemini-3.5-flash-lite"
            else -> "gemini-4-hydrogen"
        }
        val selectedScore = bestFirebase?.score ?: 90

        val primaryThinking = if (selectedModelName == "gemini-3.5-flash-lite") {
            ThinkingLevel.MINIMAL
        } else {
            ThinkingLevel.LOW
        }

        val primary = buildFirebaseModel(
            modelName = selectedModelName,
            level = primaryThinking,
            systemInstructionText = systemPrompt
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemPrompt
        )

        val promptContent: Content = content {
            images.forEach { bitmap -> image(bitmap) }
            text(userPrompt)
        }

        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = selectedModelName,
            block = { model, usedName ->
                val sb = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onDelta(sb.toString())
                    }
                }
                val final = sb.toString()
                if (final.isBlank()) {
                    throw IllegalStateException("Model returned an empty response.")
                }
                final to "$usedName · ${selectedScore}pt"
            }
        )
    }

    suspend fun generateStructuredPatch(
        filePath: String,
        sourceCode: String,
        mode: String, // "DEBUG" or "OPTIMIZE"
        extraInstructions: String = "",
        images: List<Bitmap> = emptyList()
    ): StructuredPatchResult {
        val systemText = "You are ForgeMesh Auto-Patcher, a principal engineer specializing in automated bug detection, root-cause fixes, and safe code optimization. Think carefully about edge cases, concurrency, null-safety, and types. Return complete, compilable patched code with no markdown fences in patchedCode."
        val primary = buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemText,
            responseSchema = patchSchema,
            maxTokens = 8192
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemText,
            responseSchema = patchSchema,
            maxTokens = 8192
        )

        val goalText = if (mode.equals("OPTIMIZE", ignoreCase = true)) {
            "Analyze the source file for performance, memory, concurrency, and readability optimizations. Produce an optimized patched file."
        } else {
            "Find all bugs, null-safety hazards, crashes, logic defects, and security issues. Fix them directly in the patched code."
        }

        val prompt = content {
            images.forEach { image(it) }
            text(
                buildString {
                    appendLine(goalText)
                    if (extraInstructions.isNotBlank()) {
                        appendLine("Additional context: $extraInstructions")
                    }
                    appendLine("File path: $filePath")
                    appendLine("Source code:")
                    append(sourceCode)
                }
            )
        }

        val (jsonText, usedModel) = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to usedName
            }
        )

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI returned empty JSON patch response.")
        }

        val json = JSONObject(jsonText)
        val bugsArr = json.optJSONArray("bugs")
        val findings = buildList {
            if (bugsArr != null) {
                for (i in 0 until bugsArr.length()) {
                    val obj = bugsArr.optJSONObject(i) ?: continue
                    add(
                        StructuredBugFinding(
                            severity = obj.optString("severity", "MEDIUM"),
                            line = obj.optString("line", "?"),
                            issue = obj.optString("issue", ""),
                            fix = obj.optString("fix", "")
                        )
                    )
                }
            }
        }
        val estTokens = estimateTokens(sourceCode + jsonText)
        return StructuredPatchResult(
            summary = json.optString("summary", "Patch generated."),
            bugs = findings,
            patchedCode = json.optString("patchedCode", sourceCode),
            branchName = json.optString("branchName", "fix/ai-patch"),
            commitMessage = json.optString("commitMessage", "fix: apply ForgeMesh AI patch to $filePath"),
            prTitle = json.optString("prTitle", "AI Fix: $filePath"),
            prBody = json.optString("prBody", "Automated fix generated by ForgeMesh."),
            modelUsed = usedModel,
            estimatedTokens = estTokens
        )
    }

    suspend fun reviewPullRequestDiff(
        prTitle: String,
        prBody: String,
        diffText: String
    ): StructuredPrReview {
        val systemText = "You are ForgeMesh Reviewer, a senior GitHub Pull Request gatekeeper. Audit diffs strictly for correctness, regressions, edge cases, security, and maintainability."
        val primary = buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemText,
            responseSchema = reviewSchema,
            maxTokens = 4096
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemText,
            responseSchema = reviewSchema,
            maxTokens = 4096
        )

        val prompt = buildString {
            appendLine("Pull Request Title: $prTitle")
            if (prBody.isNotBlank()) appendLine("PR Description: $prBody")
            appendLine("Diff:")
            append(diffText.take(24_000))
        }

        val (jsonText, usedModel) = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to usedName
            }
        )

        if (jsonText.isBlank()) throw IllegalStateException("AI returned empty PR review JSON.")
        val json = JSONObject(jsonText)
        val findingsArr = json.optJSONArray("findings")
        val findings = buildList {
            if (findingsArr != null) {
                for (i in 0 until findingsArr.length()) {
                    add(findingsArr.getString(i))
                }
            }
        }
        return StructuredPrReview(
            verdict = json.optString("verdict", "COMMENT"),
            score = json.optInt("score", 7).coerceIn(1, 10),
            summary = json.optString("summary", "Review completed."),
            findings = findings,
            modelUsed = usedModel
        )
    }

    suspend fun diagnoseCiFailure(
        workflowName: String,
        branch: String,
        failedStepsSummary: String
    ): Pair<String, String> {
        val systemText = "You are ForgeOps, an Android Gradle & GitHub Actions CI/CD specialist. Diagnose failed builds concisely with root cause and exact actionable fix steps."
        val primary = defaultPrimaryModel
        val fallback = defaultFallbackModel
        val prompt = buildString {
            appendLine(systemText)
            appendLine("Workflow: $workflowName")
            appendLine("Branch: $branch")
            appendLine("Failed jobs/steps:")
            append(failedStepsSummary)
        }
        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString().ifBlank { "No diagnosis returned." } to usedName
            }
        )
    }

    suspend fun generateUnitTests(
        filePath: String,
        sourceCode: String
    ): StructuredTestResult {
        val systemText = "You are ForgeMesh TestGen, a senior test automation engineer. Generate clean, deterministic, runnable unit tests (JUnit4 + Coroutines Test for Kotlin/Java, pytest for Python, Jest/Vitest for JS/TS) covering happy paths, boundary cases, null/empty inputs, and error branches. Return raw compilable test source in testCode with no markdown fences."
        val primary = buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemText,
            responseSchema = testSchema,
            maxTokens = 8192
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemText,
            responseSchema = testSchema,
            maxTokens = 8192
        )

        val prompt = buildString {
            appendLine("Generate comprehensive unit tests for this source file.")
            appendLine("File path: $filePath")
            appendLine("Source code:")
            append(sourceCode.take(24_000))
        }

        val (jsonText, usedModel) = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to usedName
            }
        )

        if (jsonText.isBlank()) throw IllegalStateException("AI returned empty unit test JSON.")
        val json = JSONObject(jsonText)
        val casesArr = json.optJSONArray("casesCovered")
        val cases = buildList {
            if (casesArr != null) {
                for (i in 0 until casesArr.length()) {
                    add(casesArr.getString(i))
                }
            }
        }
        val defaultTestPath = filePath.replace("/main/", "/test/").let { p ->
            when {
                p.endsWith(".kt") -> p.removeSuffix(".kt") + "Test.kt"
                p.endsWith(".java") -> p.removeSuffix(".java") + "Test.java"
                p.endsWith(".ts") -> p.removeSuffix(".ts") + ".test.ts"
                p.endsWith(".js") -> p.removeSuffix(".js") + ".test.js"
                p.endsWith(".py") -> "test_" + p.substringAfterLast("/")
                else -> p + ".test"
            }
        }
        return StructuredTestResult(
            summary = json.optString("summary", "Unit tests generated."),
            testFilePath = json.optString("testFilePath", defaultTestPath).ifBlank { defaultTestPath },
            testCode = json.optString("testCode", ""),
            casesCovered = cases,
            modelUsed = usedModel
        )
    }

    suspend fun synthesizeSingleResult(
        goal: String,
        planSummary: String,
        roomTranscript: String,
        contextFileName: String
    ): StructuredFinalResult {
        val systemText = "You are ForgeMesh Lead Synthesizer. You read a complete private autonomous debate where specialist AI agents planned, asked/answered each other, audited security, and wrote code. Collapse EVERYTHING into ONE single decisive, clean, complete, production-ready final deliverable with zero fluff or contradictions. Match the user's language (Vietnamese if the goal is in Vietnamese). Leave finalCode empty only if the task truly requires no code/config."
        val primary = buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemText,
            responseSchema = finalResultSchema,
            maxTokens = 8192
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemText,
            responseSchema = finalResultSchema,
            maxTokens = 8192
        )

        val prompt = buildString {
            appendLine("USER GOAL:")
            appendLine(goal)
            if (contextFileName.isNotBlank()) {
                appendLine()
                appendLine("TARGET FILE: $contextFileName")
            }
            if (planSummary.isNotBlank()) {
                appendLine()
                appendLine("INITIAL PLAN:")
                appendLine(planSummary.take(4000))
            }
            appendLine()
            appendLine("FULL AI-TO-AI PRIVATE ROOM TRANSCRIPT:")
            append(roomTranscript.take(26_000))
            appendLine()
            append("Produce ONE unified, final, ready-to-use result now.")
        }

        val (jsonText, usedModel) = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to usedName
            }
        )

        if (jsonText.isBlank()) throw IllegalStateException("AI returned empty synthesis JSON.")
        val json = JSONObject(jsonText)
        val arr = json.optJSONArray("checklist")
        val checklist = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
        }
        return StructuredFinalResult(
            title = json.optString("title", goal.take(48)).ifBlank { goal.take(48) },
            executiveSummary = json.optString("executiveSummary", "Completed autonomous synthesis."),
            suggestedFilePath = json.optString("suggestedFilePath", contextFileName).ifBlank { contextFileName },
            finalCode = json.optString("finalCode", ""),
            checklist = checklist,
            nextAction = json.optString("nextAction", ""),
            modelUsed = usedModel,
            estimatedTokens = estimateTokens(prompt + jsonText)
        )
    }

    suspend fun generatePackageBundle(
        goal: String,
        targetFormat: String, // PackageFormats.*
        existingCode: String = "",
        existingFilePath: String = ""
    ): StructuredPackageResult {
        val formatGuide = when (targetFormat) {
            PackageFormats.SINGLE -> "Output 1 sub-package containing 1 complete runnable source file (e.g. .py, .cpp, .kt, .js) matching the user's request. Set outputExtension to that file extension without dot."
            PackageFormats.ZIP -> "Output a clean multi-file runnable project inside 1 sub-package (include entry code, config/CMakeLists.txt/requirements.txt, and concise README.md). Set outputExtension to 'zip'."
            PackageFormats.MCPACK -> "Output 1 Minecraft Bedrock pack (packageType 'BP' or 'RP') with valid format_version 2 manifest.json, scripts/main.js (using @minecraft/server) or items/blocks/entities/texts/en_US.lang. Set outputExtension to 'mcpack'. Note: app auto-replaces UUIDs on export."
            PackageFormats.MCADDON -> "Output a complete Minecraft Bedrock Addon with TWO sub-packages: one 'BP' (Behavior Pack with manifest.json, scripts/main.js, items/entities/recipes) and one 'RP' (Resource Pack with manifest.json, texts/en_US.lang, item/texture definitions). Set outputExtension to 'mcaddon'. Note: app auto-generates & cross-links BP->RP UUIDs."
            else -> "Output a MULTI-PACKAGE bundle with 2 or more independent sub-packages (e.g. multiple .mcpack addons OR backend + frontend + cpp_lib + tests). Mark Minecraft packs as 'BP'/'RP', Python as 'PYTHON', C++ as 'CPP', others as 'GENERIC'. Set outputExtension to 'zip'."
        }

        val systemText = "You are ForgeMesh Package Builder, a principal engineer specializing in Python, C++20, multi-file ZIP projects, and Minecraft Bedrock .mcpack/.mcaddon addons. Generate complete, clean, working, syntactically valid files inside structured subPackages with ZERO placeholder ellipsis ('...'). Match the user's language for summary/README."
        val primary = buildFirebaseModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemText,
            responseSchema = packageSchema,
            maxTokens = 8192
        )
        val fallback = buildFirebaseModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemText,
            responseSchema = packageSchema,
            maxTokens = 8192
        )

        val prompt = buildString {
            appendLine("TARGET FORMAT: $targetFormat")
            appendLine("FORMAT REQUIREMENTS: $formatGuide")
            appendLine("USER REQUEST:")
            appendLine(goal)
            if (existingCode.isNotBlank()) {
                appendLine()
                appendLine("EXISTING CODE TO INCLUDE/ADAPT (${existingFilePath.ifBlank { "main.txt" }}):")
                append(existingCode.take(12_000))
            }
        }

        val (jsonText, usedModel) = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryName = "gemini-4-hydrogen",
            block = { model, usedName ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to usedName
            }
        )

        if (jsonText.isBlank()) throw IllegalStateException("AI returned empty package JSON.")
        val json = JSONObject(jsonText)
        val subArr = json.optJSONArray("subPackages")
        val subPackages = buildList {
            if (subArr != null) {
                for (i in 0 until subArr.length()) {
                    val pkgObj = subArr.optJSONObject(i) ?: continue
                    val pkgName = pkgObj.optString("name", "package_${i + 1}").ifBlank { "package_${i + 1}" }
                    val pkgType = pkgObj.optString("packageType", "GENERIC")
                    val filesArr = pkgObj.optJSONArray("files")
                    val files = buildList {
                        if (filesArr != null) {
                            for (j in 0 until filesArr.length()) {
                                val fObj = filesArr.optJSONObject(j) ?: continue
                                val path = fObj.optString("path").trim()
                                val content = fObj.optString("content")
                                if (path.isNotBlank()) {
                                    add(BundleFile(path = path, content = content))
                                }
                            }
                        }
                    }
                    if (files.isNotEmpty()) {
                        add(SubPackageBundle(name = pkgName, packageType = pkgType, files = files))
                    }
                }
            }
        }

        val fallbackExt = when (targetFormat) {
            PackageFormats.MCPACK -> "mcpack"
            PackageFormats.MCADDON -> "mcaddon"
            PackageFormats.ZIP, PackageFormats.MULTI_PACK -> "zip"
            else -> existingFilePath.substringAfterLast('.', "txt").ifBlank { "txt" }
        }

        return StructuredPackageResult(
            packageName = json.optString("packageName", "forgemesh_bundle").ifBlank { "forgemesh_bundle" },
            outputExtension = json.optString("outputExtension", fallbackExt).trimStart('.').ifBlank { fallbackExt },
            summary = json.optString("summary", "Package ready to export."),
            subPackages = subPackages,
            modelUsed = usedModel
        )
    }

    private fun isSupportedGeminiModel(name: String): Boolean =
        name in setOf("gemini-4-hydrogen", "gemini-3.5-flash-lite", "gemini-3.8-flash")

    fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(1)

    fun estimateCostUsd(provider: ProviderConfigEntity?, tokens: Int): Double {
        if (provider == null || provider.isBuiltIn) return 0.0
        val avgPer1M = (provider.inputCostPer1M + provider.outputCostPer1M) / 2.0
        return (tokens / 1_000_000.0) * avgPer1M
    }
}
