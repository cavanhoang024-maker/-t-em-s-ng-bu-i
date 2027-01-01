package com.example.core

import com.example.data.local.AgentModuleEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ProviderTypes
import org.json.JSONArray
import org.json.JSONObject

data class ImportedModuleBackup(
    val agents: List<AgentModuleEntity>,
    val providerTemplates: List<ProviderConfigEntity>
)

/**
 * Exports and imports modular AI agent configurations and non-secret provider templates.
 * SECURITY: Strictly strips all API keys and GitHub tokens — zero secrets are ever serialized.
 */
object ModuleConfigBackup {
    private const val SCHEMA_VERSION = 1

    fun exportJson(
        agents: List<AgentModuleEntity>,
        providers: List<ProviderConfigEntity>
    ): String {
        val root = JSONObject()
        root.put("app", "ForgeMesh")
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("secretsIncluded", false)

        val agentsArr = JSONArray()
        agents.forEach { a ->
            agentsArr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("roleLabel", a.roleLabel)
                    .put("iconKey", a.iconKey)
                    .put("accentColor", a.accentColor)
                    .put("systemPrompt", a.systemPrompt)
                    .put("providerId", a.providerId)
                    .put("modelOverride", a.modelOverride)
                    .put("enabled", a.enabled)
                    .put("orderIndex", a.orderIndex)
            )
        }
        root.put("agents", agentsArr)

        // Only non-secret custom provider templates (API key intentionally omitted)
        val provArr = JSONArray()
        providers.filter { !it.isBuiltIn }.forEach { p ->
            provArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("type", p.type)
                    .put("baseUrl", p.baseUrl)
                    .put("modelId", p.modelId)
                    .put("inputCostPer1M", p.inputCostPer1M)
                    .put("outputCostPer1M", p.outputCostPer1M)
                    .put("enabled", p.enabled)
                    .put("priority", p.priority)
            )
        }
        root.put("providerTemplates", provArr)
        return root.toString(2)
    }

    fun importJson(rawJson: String): ImportedModuleBackup {
        val root = JSONObject(rawJson)
        val agents = buildList {
            val arr = root.optJSONArray("agents") ?: return@buildList
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                add(
                    AgentModuleEntity(
                        id = id,
                        name = name,
                        roleLabel = obj.optString("roleLabel", "Specialist"),
                        iconKey = obj.optString("iconKey", "code"),
                        accentColor = obj.optString("accentColor", "cyan"),
                        systemPrompt = obj.optString("systemPrompt", ""),
                        providerId = obj.optString("providerId", "firebase_gemini_hydrogen"),
                        modelOverride = obj.optString("modelOverride", ""),
                        enabled = obj.optBoolean("enabled", true),
                        orderIndex = obj.optInt("orderIndex", i)
                    )
                )
            }
        }

        val providerTemplates = buildList {
            val arr = root.optJSONArray("providerTemplates") ?: return@buildList
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val baseUrl = obj.optString("baseUrl").trim()
                if (!baseUrl.startsWith("https://")) continue
                add(
                    ProviderConfigEntity(
                        id = id,
                        name = obj.optString("name", "Imported Provider"),
                        type = obj.optString("type", ProviderTypes.OPENAI_COMPATIBLE),
                        baseUrl = baseUrl,
                        modelId = obj.optString("modelId", ""),
                        encryptedApiKey = "", // Never import plaintext keys
                        inputCostPer1M = obj.optDouble("inputCostPer1M", 0.0),
                        outputCostPer1M = obj.optDouble("outputCostPer1M", 0.0),
                        enabled = false, // Require user to attach key before enabling
                        isBuiltIn = false,
                        priority = obj.optInt("priority", 10)
                    )
                )
            }
        }

        return ImportedModuleBackup(agents = agents, providerTemplates = providerTemplates)
    }
}
