package com.example.data.ai

data class LocalSecurityFinding(
    val severity: String, // "CRITICAL", "HIGH", "MEDIUM"
    val rule: String,
    val lineNumber: Int,
    val snippet: String,
    val recommendation: String
)

/**
 * Zero-quota, instant on-device static scanner for common leaked secrets and risky code patterns.
 * Runs locally before optional AI deep-audit to save tokens and catch leaks immediately.
 */
object SecurityScanner {
    private data class Rule(
        val name: String,
        val severity: String,
        val regex: Regex,
        val recommendation: String
    )

    private val RULES = listOf(
        Rule(
            name = "GitHub Token Leak",
            severity = "CRITICAL",
            regex = Regex("""\b(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})\b"""),
            recommendation = "Revoke token immediately and load from Secrets/Keystore at runtime."
        ),
        Rule(
            name = "Google / Gemini API Key",
            severity = "CRITICAL",
            regex = Regex("""\b(AIza[0-9A-Za-z\-_]{20,}|AQ\.[0-9A-Za-z\-_]{20,})\b"""),
            recommendation = "Remove hardcoded key, rotate in Cloud Console, use Firebase AI Logic or BuildConfig."
        ),
        Rule(
            name = "AWS Access Key",
            severity = "CRITICAL",
            regex = Regex("""\bAKIA[0-9A-Z]{16}\b"""),
            recommendation = "Rotate AWS key and use temporary IAM credentials."
        ),
        Rule(
            name = "Hardcoded Secret / Password",
            severity = "HIGH",
            regex = Regex("""(?i)\b(password|passwd|api_?key|secret_?key|auth_?token)\s*=\s*"[^"]{6,}""""),
            recommendation = "Inject secrets via BuildConfig, encrypted Keystore, or user runtime entry."
        ),
        Rule(
            name = "Cleartext HTTP Endpoint",
            severity = "MEDIUM",
            regex = Regex("""http://(?!localhost|127\.0\.0\.1|10\.0\.2\.2)[A-Za-z0-9.\-]+"""),
            recommendation = "Switch to https:// to prevent MITM interception."
        ),
        Rule(
            name = "SQL String Concatenation",
            severity = "HIGH",
            regex = Regex("""(?i)(SELECT|INSERT|UPDATE|DELETE)\s+.{0,40}(\+|\$\{)"""),
            recommendation = "Use parameterized Room queries or bound SQL placeholders."
        ),
        Rule(
            name = "WebView JS / File Risk",
            severity = "HIGH",
            regex = Regex("""(allowFileAccessFromFileURLs\s*=\s*true|allowUniversalAccessFromFileURLs\s*=\s*true)"""),
            recommendation = "Disable universal file access in WebView settings."
        ),
        Rule(
            name = "Dangerous Install Permission",
            severity = "HIGH",
            regex = Regex("""REQUEST_INSTALL_PACKAGES"""),
            recommendation = "Avoid REQUEST_INSTALL_PACKAGES to stay Play Creator Program compliant."
        )
    )

    fun scan(content: String): List<LocalSecurityFinding> {
        val findings = mutableListOf<LocalSecurityFinding>()
        content.lineSequence().forEachIndexed { idx, line ->
            RULES.forEach { rule ->
                if (rule.regex.containsMatchIn(line)) {
                    findings += LocalSecurityFinding(
                        severity = rule.severity,
                        rule = rule.name,
                        lineNumber = idx + 1,
                        snippet = line.trim().take(88),
                        recommendation = rule.recommendation
                    )
                }
            }
        }
        return findings
    }
}
