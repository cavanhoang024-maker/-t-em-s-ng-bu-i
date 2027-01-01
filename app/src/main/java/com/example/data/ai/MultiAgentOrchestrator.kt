package com.example.data.ai

import android.graphics.Bitmap
import com.example.data.local.AgentModuleDao
import com.example.data.local.AgentModuleEntity
import com.example.data.local.ChatDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.CodePatchEntity
import com.example.data.local.ContextFileDao
import com.example.data.local.PatchDao
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ProviderDao
import java.util.UUID

data class StreamingAgentState(
    val agentId: String,
    val agentName: String,
    val roleLabel: String,
    val accentColor: String,
    val modelLabel: String,
    val text: String,
    val stepIndex: Int,
    val totalSteps: Int,
    val roundNumber: Int = 1,
    val handoffTarget: String = ""
)

class MultiAgentOrchestrator(
    private val aiEngine: AiEngine,
    private val agentDao: AgentModuleDao,
    private val providerDao: ProviderDao,
    private val chatDao: ChatDao,
    private val patchDao: PatchDao,
    private val contextFileDao: ContextFileDao
) {
    /**
     * Autonomous multi-agent roundtable with:
     * - Multi-file symbol-indexed workspace context (ContextEngine)
     * - Rolling session memory summary across long conversations
     * - Explicit @Agent-to-@Agent handoffs parsed & displayed in UI
     * - Optional Round-2 Auto-Refine loop when Reviewer flags REVISE / REQUEST_CHANGES
     */
    suspend fun runRoundtable(
        sessionId: String,
        userPrompt: String,
        images: List<Bitmap>,
        selectedAgentIds: List<String>,
        costOptimizerEnabled: Boolean,
        autoRefineEnabled: Boolean,
        onStreaming: (StreamingAgentState?) -> Unit
    ) {
        val sessionFiles = contextFileDao.getForSession(sessionId)
        val allProviders = providerDao.getAll().associateBy { it.id }
        val enabledAgents = agentDao.getEnabled()
        val agentsToRun: List<AgentModuleEntity> = if (selectedAgentIds.isNotEmpty()) {
            enabledAgents.filter { it.id in selectedAgentIds }.ifEmpty { enabledAgents.take(3) }
        } else {
            SmartRouter.selectOptimalAgents(
                enabledAgents = enabledAgents,
                prompt = userPrompt,
                hasImages = images.isNotEmpty(),
                fileCount = sessionFiles.size
            )
        }

        require(agentsToRun.isNotEmpty()) {
            "Enable at least one AI agent module in the Modules tab."
        }

        val multiFileContext = ContextEngine.buildMultiFileContext(sessionFiles)
        val knownNames = agentsToRun.map { it.name }

        val attachmentNote = buildList {
            if (sessionFiles.isNotEmpty()) add("${sessionFiles.size} file(s): ${sessionFiles.joinToString(", ") { it.fileName }}")
            if (images.isNotEmpty()) add("${images.size} image(s)")
        }.joinToString(" • ")

        chatDao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                senderType = "USER",
                content = userPrompt,
                attachmentSummary = attachmentNote,
                roundNumber = 1
            )
        )

        val session = chatDao.getSession(sessionId)
        val updatedTitle = if (session == null || session.title == "New Session" || session.title == "Main Workspace") {
            userPrompt.trim().take(42).ifBlank { "Coding Roundtable" }
        } else {
            session.title
        }
        chatDao.touchSession(sessionId, updatedTitle)

        val memoryBlock = session?.memorySummary.orEmpty()
        val priorTranscript = chatDao.getMessages(sessionId)
            .takeLast(6)
            .joinToString("\n\n") { msg ->
                val who = if (msg.senderType == "USER") "USER" else "${msg.agentName} (${msg.agentRole})"
                "[$who]: ${msg.content.take(1200)}"
            }

        val roundtableBuffer = StringBuilder()
        var lastReviewerOutput = ""

        // ---- ROUND 1: Collaborative Execution ----
        agentsToRun.forEachIndexed { index, agent ->
            val provider = allProviders[agent.providerId]
            val reply = executeSingleTurn(
                sessionId = sessionId,
                agent = agent,
                provider = provider,
                knownNames = knownNames,
                userPrompt = userPrompt,
                multiFileContext = multiFileContext,
                memoryBlock = memoryBlock,
                priorTranscript = priorTranscript,
                roundtableTranscript = roundtableBuffer.toString(),
                roundNumber = 1,
                stepIndex = index + 1,
                totalSteps = agentsToRun.size,
                images = images,
                costOptimizerEnabled = costOptimizerEnabled,
                onStreaming = onStreaming
            )
            roundtableBuffer.appendLine("[R1 · ${agent.name} - ${agent.roleLabel}]: ${reply.take(2000)}")
            if (agent.id == "agent_reviewer" || agent.roleLabel.contains("Review", ignoreCase = true)) {
                lastReviewerOutput = reply
            }
        }

        // ---- ROUND 2: Autonomous Reviewer -> Coder Self-Refine Loop ----
        val coderAgent = agentsToRun.firstOrNull {
            it.id == "agent_coder" || it.roleLabel.contains("Patch", ignoreCase = true) || it.name.equals("Coder", ignoreCase = true)
        }
        val reviewerAgent = agentsToRun.firstOrNull {
            it.id == "agent_reviewer" || it.roleLabel.contains("Review", ignoreCase = true)
        }

        if (autoRefineEnabled && coderAgent != null && reviewerAgent != null &&
            ContextEngine.needsRevisionFromReviewer(lastReviewerOutput)
        ) {
            val refinedCodeReply = executeSingleTurn(
                sessionId = sessionId,
                agent = coderAgent,
                provider = allProviders[coderAgent.providerId],
                knownNames = knownNames,
                userPrompt = "AUTONOMOUS REFINEMENT ROUND: Address every issue flagged by @${reviewerAgent.name} above and output the final corrected, production-ready solution. Tag @${reviewerAgent.name} when ready.",
                multiFileContext = multiFileContext,
                memoryBlock = memoryBlock,
                priorTranscript = "",
                roundtableTranscript = roundtableBuffer.toString(),
                roundNumber = 2,
                stepIndex = 1,
                totalSteps = 2,
                images = emptyList(),
                costOptimizerEnabled = false, // Always use highest precision model for final patch refinement
                onStreaming = onStreaming
            )
            roundtableBuffer.appendLine("[R2 · ${coderAgent.name}]: ${refinedCodeReply.take(2000)}")

            executeSingleTurn(
                sessionId = sessionId,
                agent = reviewerAgent,
                provider = allProviders[reviewerAgent.providerId],
                knownNames = knownNames,
                userPrompt = "FINAL SIGN-OFF: Verify that @${coderAgent.name}'s Round-2 refinement resolved all flagged bugs. Give concise final verdict (APPROVE / COMMENT).",
                multiFileContext = "",
                memoryBlock = memoryBlock,
                priorTranscript = "",
                roundtableTranscript = roundtableBuffer.toString(),
                roundNumber = 2,
                stepIndex = 2,
                totalSteps = 2,
                images = emptyList(),
                costOptimizerEnabled = costOptimizerEnabled,
                onStreaming = onStreaming
            )
        }

        // Update rolling session memory summary for stronger long-horizon context
        val roundSummary = "Goal: ${userPrompt.take(160)} | Agents: ${knownNames.joinToString(", ")} | Files: ${sessionFiles.joinToString(", ") { it.fileName }.ifBlank { "none" }}"
        val nextMemory = ContextEngine.condenseRollingMemory(memoryBlock, roundSummary)
        chatDao.updateSessionMemory(sessionId, nextMemory)

        onStreaming(null)
    }

    private suspend fun executeSingleTurn(
        sessionId: String,
        agent: AgentModuleEntity,
        provider: ProviderConfigEntity?,
        knownNames: List<String>,
        userPrompt: String,
        multiFileContext: String,
        memoryBlock: String,
        priorTranscript: String,
        roundtableTranscript: String,
        roundNumber: Int,
        stepIndex: Int,
        totalSteps: Int,
        images: List<Bitmap>,
        costOptimizerEnabled: Boolean,
        onStreaming: (StreamingAgentState?) -> Unit
    ): String {
        val promptForAgent = buildString {
            appendLine("ROUND $roundNumber — USER REQUEST:")
            appendLine(userPrompt)
            if (memoryBlock.isNotBlank()) {
                appendLine()
                appendLine("SESSION MEMORY (earlier decisions & context):")
                appendLine(memoryBlock)
            }
            if (multiFileContext.isNotBlank()) {
                appendLine()
                appendLine(multiFileContext)
            }
            if (priorTranscript.isNotBlank()) {
                appendLine()
                appendLine("RECENT HISTORY:")
                appendLine(priorTranscript)
            }
            if (roundtableTranscript.isNotBlank()) {
                appendLine()
                appendLine("TEAMMATE MESSAGES SO FAR:")
                appendLine(roundtableTranscript)
            }
            appendLine()
            appendLine("Active teammates: ${knownNames.joinToString(", ") { "@$it" }}.")
            appendLine("Respond directly as ${agent.name} (${agent.roleLabel}). Address teammates explicitly with @Name when handing off work or requesting fixes. Be concise, precise, and avoid repeating points.")
        }

        val initialLabel = agent.modelOverride.ifBlank { provider?.modelId ?: "gemini-4-hydrogen" }
        onStreaming(
            StreamingAgentState(
                agentId = agent.id,
                agentName = agent.name,
                roleLabel = agent.roleLabel,
                accentColor = agent.accentColor,
                modelLabel = initialLabel,
                text = "",
                stepIndex = stepIndex,
                totalSteps = totalSteps,
                roundNumber = roundNumber
            )
        )

        val isHighPrecisionRole = agent.id == "agent_coder" || agent.id == "agent_debugger"
        val (replyText, modelUsed) = aiEngine.streamAgentReply(
            provider = provider,
            modelOverride = agent.modelOverride,
            systemPrompt = agent.systemPrompt,
            userPrompt = promptForAgent,
            images = images,
            costOptimizerEnabled = costOptimizerEnabled && !isHighPrecisionRole,
            preferPoolRotation = true,
            onDelta = { partial ->
                onStreaming(
                    StreamingAgentState(
                        agentId = agent.id,
                        agentName = agent.name,
                        roleLabel = agent.roleLabel,
                        accentColor = agent.accentColor,
                        modelLabel = initialLabel,
                        text = partial,
                        stepIndex = stepIndex,
                        totalSteps = totalSteps,
                        roundNumber = roundNumber,
                        handoffTarget = ContextEngine.detectMentionedTarget(partial, knownNames, agent.name)
                    )
                )
            }
        )

        val tokens = aiEngine.estimateTokens(promptForAgent + replyText)
        val cost = aiEngine.estimateCostUsd(provider, tokens)
        agentDao.recordUsage(agent.id, tokens.toLong(), cost)

        val handoff = ContextEngine.detectMentionedTarget(replyText, knownNames, agent.name)
        chatDao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                senderType = "AGENT",
                agentId = agent.id,
                agentName = agent.name,
                agentRole = agent.roleLabel,
                accentColor = agent.accentColor,
                modelLabel = modelUsed,
                content = replyText,
                targetAgentName = handoff,
                roundNumber = roundNumber,
                estimatedTokens = tokens,
                estimatedCostUsd = cost
            )
        )
        return replyText
    }

    suspend fun runAutoPatchPipeline(
        sessionId: String,
        repoFullName: String,
        baseBranch: String,
        filePath: String,
        sourceCode: String,
        mode: String,
        extraInstructions: String,
        images: List<Bitmap>
    ): CodePatchEntity {
        val result = aiEngine.generateStructuredPatch(
            filePath = filePath,
            sourceCode = sourceCode,
            mode = mode,
            extraInstructions = extraInstructions,
            images = images
        )

        val bugsText = result.bugs.joinToString("\n") { "[${it.severity}] ${it.line}: ${it.issue} → ${it.fix}" }
        val patch = CodePatchEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            repoFullName = repoFullName,
            filePath = filePath,
            baseBranch = baseBranch,
            targetBranch = result.branchName,
            originalCode = sourceCode,
            patchedCode = result.patchedCode,
            summary = result.summary,
            bugsSummary = bugsText,
            commitMessage = result.commitMessage,
            prTitle = result.prTitle,
            prBody = result.prBody,
            status = "DRAFT"
        )
        patchDao.upsert(patch)

        val msgBody = buildString {
            appendLine(result.summary)
            if (result.bugs.isNotEmpty()) {
                appendLine()
                appendLine("Findings (${result.bugs.size}):")
                result.bugs.forEach { b ->
                    appendLine("• [${b.severity}] ${b.line} — ${b.issue}")
                }
            }
            appendLine()
            appendLine("Suggested branch: `${result.branchName}`")
            append("Tap \"Inspect Diff & Create PR\" below to review changes or ship to GitHub.")
        }

        chatDao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                senderType = "AGENT",
                agentId = "agent_coder",
                agentName = if (mode == "OPTIMIZE") "Coder · Optimizer" else "Debugger → Coder",
                agentRole = "Auto-Patch Pipeline",
                accentColor = if (mode == "OPTIMIZE") "emerald" else "amber",
                modelLabel = result.modelUsed,
                content = msgBody,
                attachmentSummary = filePath,
                linkedPatchId = patch.id,
                targetAgentName = "Reviewer",
                roundNumber = 1,
                estimatedTokens = result.estimatedTokens
            )
        )
        agentDao.recordUsage("agent_coder", result.estimatedTokens.toLong(), 0.0)
        return patch
    }
}
