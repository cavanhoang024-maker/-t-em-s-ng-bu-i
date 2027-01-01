package com.example.data.ai

import android.graphics.Bitmap
import com.example.data.local.AgentModuleDao
import com.example.data.local.AgentModuleEntity
import com.example.data.local.AutoRoomDao
import com.example.data.local.AutoRoomEntity
import com.example.data.local.AutoRoomMessageEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ProviderDao
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID

data class AutoRoomStreamState(
    val roomId: String,
    val phase: String, // PLAN, QA_ASK, QA_ANSWER, WORK, AUDIT, SYNTHESIS
    val roundNumber: Int,
    val senderName: String,
    val senderRole: String,
    val accentColor: String,
    val targetName: String,
    val modelLabel: String,
    val text: String
)

/**
 * Fully autonomous multi-agent room engine.
 * Given a single goal, AI agents privately:
 *   1. PLAN: Decompose goal, assumptions, and open technical questions.
 *   2. QA DEBATE (N rounds): Agents ask each other hard questions & answer directly
 *      (including local zero-quota SecurityScanner findings fed into SecAuditor).
 *   3. EXECUTE: Coder writes the complete consolidated artifact addressing every Q&A point.
 *   4. SYNTHESIZE: Collapses the entire private room into ONE single unified final result.
 */
class AutoRoomEngine(
    private val aiEngine: AiEngine,
    private val agentDao: AgentModuleDao,
    private val providerDao: ProviderDao,
    private val autoRoomDao: AutoRoomDao
) {
    suspend fun runAutonomousRoom(
        room: AutoRoomEntity,
        images: List<Bitmap>,
        costOptimizerEnabled: Boolean,
        onStream: (AutoRoomStreamState?) -> Unit
    ): AutoRoomEntity {
        val allProviders = providerDao.getAll().associateBy { it.id }
        val allAgents = agentDao.getEnabled().ifEmpty { agentDao.getEnabled() }
        val byId = allAgents.associateBy { it.id }

        val architect = byId["agent_architect"] ?: allAgents.first()
        val debugger = byId["agent_debugger"] ?: architect
        val security = byId["agent_security"] ?: debugger
        val coder = byId["agent_coder"] ?: architect
        val reviewer = byId["agent_reviewer"] ?: architect
        val testGen = byId["agent_testgen"] ?: reviewer

        val transcript = StringBuilder()
        var activeRoom = room.copy(
            status = "PLANNING",
            phaseLabel = "Phase 1/4 · Lập kế hoạch",
            currentRound = 0,
            errorMessage = "",
            updatedAt = System.currentTimeMillis()
        )
        autoRoomDao.upsertRoom(activeRoom)

        val localSecurityNote = if (room.contextFileContent.isNotBlank()) {
            val hits = SecurityScanner.scan(room.contextFileContent)
            if (hits.isNotEmpty()) {
                "LOCAL STATIC SECURITY SCAN (${hits.size} hit(s)):\n" +
                    hits.take(6).joinToString("\n") { "- [${it.severity}] L${it.lineNumber} ${it.rule}: ${it.recommendation}" }
            } else {
                "LOCAL STATIC SECURITY SCAN: Clean (0 secret/unsafe pattern hits)."
            }
        } else ""

        val fileContextBlock = if (room.contextFileContent.isNotBlank()) {
            "\nATTACHED FILE: ${room.contextFileName}\n```\n${room.contextFileContent.take(10_000)}\n```"
        } else ""

        var tokensSum = room.totalTokens

        // ---------------- PHASE 1: PLANNING ----------------
        currentCoroutineContext().ensureActive()
        val planPrompt = buildString {
            appendLine("USER GOAL: ${room.goal}")
            if (fileContextBlock.isNotBlank()) appendLine(fileContextBlock)
            if (localSecurityNote.isNotBlank()) {
                appendLine()
                appendLine(localSecurityNote)
            }
            appendLine()
            appendLine("You are leading an AUTONOMOUS AI PRIVATE ROOM (the user will NOT interrupt — only read the final unified result).")
            appendLine("Create a crisp, numbered execution plan (3-5 steps) and list 2-3 hard open technical questions that @${debugger.name}, @${security.name}, @${testGen.name}, and @${coder.name} MUST debate and solve.")
            appendLine("Match the user's language.")
        }
        val (planText, planTok) = runAgentTurn(
            roomId = room.id,
            phase = "PLAN",
            roundNumber = 1,
            agent = architect,
            targetName = "${coder.name}, ${debugger.name}",
            provider = allProviders[architect.providerId],
            prompt = planPrompt,
            images = images,
            costOptimizerEnabled = false,
            onStream = onStream
        )
        tokensSum += planTok
        transcript.appendLine("[PLAN · ${architect.name}]:\n${planText.take(2400)}\n")

        activeRoom = activeRoom.copy(
            planSummary = planText.take(2500),
            status = "DEBATING",
            phaseLabel = "Phase 2/4 · AI tự hỏi & đáp",
            totalTokens = tokensSum,
            updatedAt = System.currentTimeMillis()
        )
        autoRoomDao.upsertRoom(activeRoom)

        // ---------------- PHASE 2: AUTONOMOUS Q&A DEBATE ----------------
        val qaPairs: List<Triple<AgentModuleEntity, AgentModuleEntity, String>> = listOf(
            Triple(
                debugger,
                coder,
                "Find the riskiest edge cases, bugs, race conditions, or hidden assumptions in the plan & code. Ask @${coder.name} 2 sharp, specific technical questions to prevent failures."
            ),
            Triple(
                security,
                coder,
                "Audit the goal, plan, and code for OWASP flaws, leaked secrets, auth/crypto mistakes, or Play policy issues. ${if (localSecurityNote.isNotBlank()) "Reference the static scan above." else ""} Ask @${coder.name} 2 concrete security questions."
            ),
            Triple(
                testGen,
                reviewer,
                "Design the minimal high-impact test strategy (unit, boundary, error recovery) and ask @${reviewer.name} 2 sharp questions about acceptance criteria or regression risks before sign-off."
            ),
            Triple(
                architect,
                coder,
                "Challenge @${coder.name} on modularity, performance, and API simplicity — ask 1-2 final trade-off questions so the final deliverable is minimal and rock-solid."
            )
        )

        val rounds = room.maxRounds.coerceIn(1, qaPairs.size)
        for (r in 1..rounds) {
            currentCoroutineContext().ensureActive()
            val (asker, responder, askInstruction) = qaPairs[r - 1]
            activeRoom = activeRoom.copy(
                currentRound = r,
                phaseLabel = "Phase 2/4 · Hỏi-đáp vòng $r/$rounds",
                updatedAt = System.currentTimeMillis()
            )
            autoRoomDao.upsertRoom(activeRoom)

            // Agent A asks Agent B
            val askPrompt = buildString {
                appendLine("GOAL: ${room.goal}")
                if (fileContextBlock.isNotBlank() && r <= 2) appendLine(fileContextBlock.take(4500))
                if (localSecurityNote.isNotBlank() && asker.id == security.id) {
                    appendLine()
                    appendLine(localSecurityNote)
                }
                appendLine()
                appendLine("ROOM DISCUSSION SO FAR:")
                appendLine(transcript.toString().takeLast(12_000))
                appendLine()
                appendLine("PRIVATE AI-TO-AI Q&A (Round $r/$rounds): $askInstruction")
                appendLine("Be concise (bullet points). Address @${responder.name} directly. Match the user's language.")
            }
            val (askText, askTok) = runAgentTurn(
                roomId = room.id,
                phase = "QA_ASK",
                roundNumber = r,
                agent = asker,
                targetName = responder.name,
                provider = allProviders[asker.providerId],
                prompt = askPrompt,
                images = emptyList(),
                costOptimizerEnabled = costOptimizerEnabled,
                onStream = onStream
            )
            tokensSum += askTok
            transcript.appendLine("[R$r QUESTION · ${asker.name} -> @${responder.name}]:\n${askText.take(1600)}\n")

            currentCoroutineContext().ensureActive()

            // Agent B answers Agent A directly
            val answerPrompt = buildString {
                appendLine("GOAL: ${room.goal}")
                appendLine()
                appendLine("ROOM DISCUSSION SO FAR:")
                appendLine(transcript.toString().takeLast(14_000))
                appendLine()
                appendLine("@${asker.name} just asked you specific questions above.")
                appendLine("Answer EVERY question directly, decisively, and concisely with concrete design choices or short code fixes. Match the user's language.")
            }
            val (answerText, ansTok) = runAgentTurn(
                roomId = room.id,
                phase = "QA_ANSWER",
                roundNumber = r,
                agent = responder,
                targetName = asker.name,
                provider = allProviders[responder.providerId],
                prompt = answerPrompt,
                images = emptyList(),
                costOptimizerEnabled = costOptimizerEnabled && responder.id != coder.id,
                onStream = onStream
            )
            tokensSum += ansTok
            transcript.appendLine("[R$r ANSWER · ${responder.name} -> @${asker.name}]:\n${answerText.take(1800)}\n")

            activeRoom = activeRoom.copy(totalTokens = tokensSum, updatedAt = System.currentTimeMillis())
            autoRoomDao.upsertRoom(activeRoom)
        }

        // ---------------- PHASE 3: FINAL CONSOLIDATED EXECUTION ----------------
        currentCoroutineContext().ensureActive()
        activeRoom = activeRoom.copy(
            status = "EXECUTING",
            phaseLabel = "Phase 3/4 · Thực thi & chốt code",
            updatedAt = System.currentTimeMillis()
        )
        autoRoomDao.upsertRoom(activeRoom)

        val workPrompt = buildString {
            appendLine("GOAL: ${room.goal}")
            if (fileContextBlock.isNotBlank()) appendLine(fileContextBlock)
            appendLine()
            appendLine("FULL PLAN & AI-TO-AI Q&A CONCLUSIONS:")
            appendLine(transcript.toString().takeLast(18_000))
            appendLine()
            appendLine("Now execute the final implementation resolving every single question, security issue, edge case, and test requirement agreed above.")
            appendLine("If the goal involves code/config/YAML, output ONE complete, clean, production-ready code block. Match the user's language for explanations.")
        }
        val (workText, workTok) = runAgentTurn(
            roomId = room.id,
            phase = "WORK",
            roundNumber = rounds,
            agent = coder,
            targetName = reviewer.name,
            provider = allProviders[coder.providerId],
            prompt = workPrompt,
            images = emptyList(),
            costOptimizerEnabled = false,
            onStream = onStream
        )
        tokensSum += workTok
        transcript.appendLine("[EXECUTION · ${coder.name}]:\n${workText.take(6000)}\n")

        // Quick automated security & review audit pass
        currentCoroutineContext().ensureActive()
        val auditPrompt = buildString {
            appendLine("GOAL: ${room.goal}")
            appendLine("FINAL IMPLEMENTATION BY @${coder.name}:")
            appendLine(workText.take(8000))
            appendLine()
            appendLine("Perform a brief final QA/security gate check (max 4 bullets). Flag any remaining blocker or confirm READY. Match the user's language.")
        }
        val (auditText, auditTok) = runAgentTurn(
            roomId = room.id,
            phase = "AUDIT",
            roundNumber = rounds,
            agent = reviewer,
            targetName = "Synthesizer",
            provider = allProviders[reviewer.providerId],
            prompt = auditPrompt,
            images = emptyList(),
            costOptimizerEnabled = costOptimizerEnabled,
            onStream = onStream
        )
        tokensSum += auditTok
        transcript.appendLine("[FINAL AUDIT · ${reviewer.name}]:\n${auditText.take(1500)}\n")

        // ---------------- PHASE 4: SYNTHESIZE 1 SINGLE FINAL RESULT ----------------
        currentCoroutineContext().ensureActive()
        activeRoom = activeRoom.copy(
            status = "SYNTHESIZING",
            phaseLabel = "Phase 4/4 · Tổng hợp 1 kết quả duy nhất",
            totalTokens = tokensSum,
            updatedAt = System.currentTimeMillis()
        )
        autoRoomDao.upsertRoom(activeRoom)

        onStream(
            AutoRoomStreamState(
                roomId = room.id,
                phase = "SYNTHESIS",
                roundNumber = rounds,
                senderName = "Synthesizer",
                senderRole = "Final Deliverable",
                accentColor = "emerald",
                targetName = "You",
                modelLabel = "gemini-4-hydrogen",
                text = "Đang hợp nhất toàn bộ kế hoạch, hỏi-đáp, phản biện và code thành 1 kết quả duy nhất…"
            )
        )

        val finalRes = aiEngine.synthesizeSingleResult(
            goal = room.goal,
            planSummary = planText,
            roomTranscript = transcript.toString(),
            contextFileName = room.contextFileName
        )
        tokensSum += finalRes.estimatedTokens

        autoRoomDao.insertMessage(
            AutoRoomMessageEntity(
                id = UUID.randomUUID().toString(),
                roomId = room.id,
                phase = "SYNTHESIS",
                roundNumber = rounds,
                senderAgentId = "synthesizer",
                senderName = "Synthesizer",
                senderRole = "1 Kết quả duy nhất",
                accentColor = "emerald",
                targetName = "You",
                modelLabel = finalRes.modelUsed,
                content = finalRes.executiveSummary,
                estimatedTokens = finalRes.estimatedTokens
            )
        )

        val finished = activeRoom.copy(
            status = "DONE",
            phaseLabel = "Hoàn tất · 1 kết quả duy nhất",
            finalTitle = finalRes.title,
            finalSummary = finalRes.executiveSummary,
            finalCode = finalRes.finalCode,
            finalFilePath = finalRes.suggestedFilePath,
            finalChecklist = finalRes.checklist.joinToString("\n"),
            finalNextAction = finalRes.nextAction,
            totalTokens = tokensSum,
            updatedAt = System.currentTimeMillis()
        )
        autoRoomDao.upsertRoom(finished)
        onStream(null)
        return finished
    }

    private suspend fun runAgentTurn(
        roomId: String,
        phase: String,
        roundNumber: Int,
        agent: AgentModuleEntity,
        targetName: String,
        provider: ProviderConfigEntity?,
        prompt: String,
        images: List<Bitmap>,
        costOptimizerEnabled: Boolean,
        onStream: (AutoRoomStreamState?) -> Unit
    ): Pair<String, Int> {
        val initialModel = agent.modelOverride.ifBlank { provider?.modelId ?: "gemini-4-hydrogen" }
        onStream(
            AutoRoomStreamState(
                roomId = roomId,
                phase = phase,
                roundNumber = roundNumber,
                senderName = agent.name,
                senderRole = agent.roleLabel,
                accentColor = agent.accentColor,
                targetName = targetName,
                modelLabel = initialModel,
                text = ""
            )
        )

        val (reply, modelUsed) = aiEngine.streamAgentReply(
            provider = provider,
            modelOverride = agent.modelOverride,
            systemPrompt = agent.systemPrompt,
            userPrompt = prompt,
            images = images,
            costOptimizerEnabled = costOptimizerEnabled,
            preferPoolRotation = true,
            onDelta = { partial ->
                onStream(
                    AutoRoomStreamState(
                        roomId = roomId,
                        phase = phase,
                        roundNumber = roundNumber,
                        senderName = agent.name,
                        senderRole = agent.roleLabel,
                        accentColor = agent.accentColor,
                        targetName = targetName,
                        modelLabel = initialModel,
                        text = partial
                    )
                )
            }
        )

        val tok = aiEngine.estimateTokens(prompt + reply)
        val cost = aiEngine.estimateCostUsd(provider, tok)
        agentDao.recordUsage(agent.id, tok.toLong(), cost)

        autoRoomDao.insertMessage(
            AutoRoomMessageEntity(
                id = UUID.randomUUID().toString(),
                roomId = roomId,
                phase = phase,
                roundNumber = roundNumber,
                senderAgentId = agent.id,
                senderName = agent.name,
                senderRole = agent.roleLabel,
                accentColor = agent.accentColor,
                targetName = targetName,
                modelLabel = modelUsed,
                content = reply,
                estimatedTokens = tok
            )
        )
        return reply to tok
    }
}
