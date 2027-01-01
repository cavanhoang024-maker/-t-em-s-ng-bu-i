package com.example.data.ai

import com.example.data.local.ContextFileEntity

/**
 * High-signal code context builder inspired by modern coding agents.
 * Extracts file maps, key symbols/signatures, trims excess boilerplate within a token budget,
 * and parses autonomous @Agent handoff mentions between collaborating AI modules.
 */
object ContextEngine {
    private val SYMBOL_REGEX = Regex(
        """^\s*(?:(?:public|private|internal|protected|open|abstract|sealed|data|suspend|override|export|async|static)\s+)*(?:class|interface|object|fun|function|def|const\s+\w+\s*=\s*\(|type|enum|struct|impl)\s+([A-Za-z_][A-Za-z0-9_]*)"""
    )

    private val MENTION_REGEX = Regex("@([A-Za-z][A-Za-z0-9_]{2,20})")

    /**
     * Builds a token-budgeted multi-file context block containing a repo symbol index
     * followed by full/relevant file contents.
     */
    fun buildMultiFileContext(
        files: List<ContextFileEntity>,
        maxTotalChars: Int = 22_000
    ): String {
        if (files.isEmpty()) return ""
        val sb = StringBuilder()

        // 1. Compact Symbol Index Map (cheap tokens, massive comprehension boost!)
        sb.appendLine("WORKSPACE FILE MAP (${files.size} file(s)):")
        files.forEach { file ->
            val symbols = extractSymbols(file.content).take(12)
            val symText = if (symbols.isNotEmpty()) " | symbols: ${symbols.joinToString(", ")}" else ""
            sb.appendLine("• ${file.fileName} (${file.lineCount} lines$symText)")
        }
        sb.appendLine()

        // 2. Fair budget distribution across attached files
        val perFileBudget = (maxTotalChars / files.size.coerceAtLeast(1)).coerceIn(3_000, 14_000)
        files.forEach { file ->
            sb.appendLine("--- FILE: ${file.fileName} ---")
            if (file.content.length <= perFileBudget) {
                sb.appendLine(file.content)
            } else {
                val head = file.content.take((perFileBudget * 0.65).toInt())
                val tail = file.content.takeLast((perFileBudget * 0.30).toInt())
                sb.appendLine(head)
                sb.appendLine("\n... [middle truncated for quota optimization; ${file.lineCount} total lines] ...\n")
                sb.appendLine(tail)
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun extractSymbols(code: String): List<String> =
        code.lineSequence()
            .mapNotNull { line -> SYMBOL_REGEX.find(line)?.groupValues?.getOrNull(1) }
            .distinct()
            .toList()

    /**
     * Detects which teammate agent an AI message explicitly addresses (e.g., "@Coder", "@Reviewer").
     */
    fun detectMentionedTarget(
        text: String,
        knownAgentNames: List<String>,
        selfName: String
    ): String {
        val lookup = knownAgentNames
            .filter { !it.equals(selfName, ignoreCase = true) }
            .associateBy { it.lowercase() }
        val matches = MENTION_REGEX.findAll(text)
            .mapNotNull { m -> lookup[m.groupValues[1].lowercase()] }
            .toList()
        return matches.lastOrNull().orEmpty()
    }

    fun needsRevisionFromReviewer(reviewText: String): Boolean {
        val upper = reviewText.uppercase()
        return "REVISE" in upper ||
            "REQUEST_CHANGES" in upper ||
            "CHANGES REQUESTED" in upper ||
            "FIX REQUIRED" in upper
    }

    /**
     * Compresses older conversation turns into a crisp rolling memory summary so agents
     * retain architectural decisions and known bugs across long coding sessions.
     */
    fun condenseRollingMemory(
        existingMemory: String,
        latestRoundSummary: String,
        maxChars: Int = 1_600
    ): String {
        val merged = buildString {
            if (existingMemory.isNotBlank()) appendLine(existingMemory.trim())
            if (latestRoundSummary.isNotBlank()) append(latestRoundSummary.trim())
        }
        return if (merged.length <= maxChars) {
            merged
        } else {
            merged.takeLast(maxChars).substringAfter('\n', merged.takeLast(maxChars))
        }
    }
}
