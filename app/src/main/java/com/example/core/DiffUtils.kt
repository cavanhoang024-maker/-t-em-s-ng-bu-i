package com.example.core

enum class DiffLineType { CONTEXT, ADDED, REMOVED }

data class DiffLine(
    val type: DiffLineType,
    val oldLineNum: Int?,
    val newLineNum: Int?,
    val text: String
)

data class DiffStats(
    val additions: Int,
    val deletions: Int,
    val lines: List<DiffLine>
)

object DiffUtils {
    fun computeDiff(original: String, modified: String): DiffStats {
        val a = if (original.isEmpty()) emptyList() else original.lines()
        val b = if (modified.isEmpty()) emptyList() else modified.lines()

        // Cap DP matrix for very large files to keep UI instant and memory low
        if (a.size * b.size > 400_000) {
            return computeSimpleFallback(a, b)
        }

        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        var adds = 0
        var dels = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    out.add(DiffLine(DiffLineType.CONTEXT, i + 1, j + 1, a[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, a[i]))
                    dels++
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffLineType.ADDED, null, j + 1, b[j]))
                    adds++
                    j++
                }
            }
        }
        while (i < n) {
            out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, a[i]))
            dels++
            i++
        }
        while (j < m) {
            out.add(DiffLine(DiffLineType.ADDED, null, j + 1, b[j]))
            adds++
            j++
        }
        return DiffStats(adds, dels, out)
    }

    private fun computeSimpleFallback(a: List<String>, b: List<String>): DiffStats {
        val out = mutableListOf<DiffLine>()
        var adds = 0
        var dels = 0
        val maxLen = maxOf(a.size, b.size)
        for (idx in 0 until maxLen) {
            val oa = a.getOrNull(idx)
            val nb = b.getOrNull(idx)
            when {
                oa == nb && oa != null -> out.add(DiffLine(DiffLineType.CONTEXT, idx + 1, idx + 1, oa))
                else -> {
                    if (oa != null) {
                        out.add(DiffLine(DiffLineType.REMOVED, idx + 1, null, oa))
                        dels++
                    }
                    if (nb != null) {
                        out.add(DiffLine(DiffLineType.ADDED, null, idx + 1, nb))
                        adds++
                    }
                }
            }
        }
        return DiffStats(adds, dels, out)
    }

    fun compactContext(diff: DiffStats, contextRadius: Int = 2): List<DiffLine> {
        val changedIndices = diff.lines.withIndex()
            .filter { it.value.type != DiffLineType.CONTEXT }
            .map { it.index }
        if (changedIndices.isEmpty()) return diff.lines.take(40)
        val keep = BooleanArray(diff.lines.size)
        for (idx in changedIndices) {
            val from = (idx - contextRadius).coerceAtLeast(0)
            val to = (idx + contextRadius).coerceAtMost(diff.lines.lastIndex)
            for (k in from..to) keep[k] = true
        }
        return diff.lines.filterIndexed { index, _ -> keep[index] }
    }
}
