package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.ModuleConfigBackup
import com.example.core.SecureKeyStore
import com.example.data.local.AgentModuleEntity
import com.example.data.local.ApiKeyPoolEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ProviderTypes
import com.example.data.local.UserPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ModulesUiState(
    val isVerifyingGitHub: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class ModulesViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(ModulesUiState())
    val uiState: StateFlow<ModulesUiState> = _uiState.asStateFlow()

    val prefs: StateFlow<UserPrefs> = container.prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    val providers: StateFlow<List<ProviderConfigEntity>> = container.database.providerDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keyPool: StateFlow<List<ApiKeyPoolEntity>> = container.database.apiKeyPoolDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val agents: StateFlow<List<AgentModuleEntity>> = container.database.agentModuleDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun connectGitHubToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter a valid GitHub Personal Access Token.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingGitHub = true, errorMessage = null) }
            container.gitHubRepository.verifyUser(trimmed)
                .onSuccess { user ->
                    container.prefs.saveGitHubAuth(
                        token = trimmed,
                        username = user.login,
                        avatarUrl = user.avatarUrl.orEmpty()
                    )
                    _uiState.update {
                        it.copy(
                            isVerifyingGitHub = false,
                            statusMessage = "Connected GitHub account @${user.login}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isVerifyingGitHub = false,
                            errorMessage = err.localizedMessage ?: "GitHub token verification failed."
                        )
                    }
                }
        }
    }

    fun disconnectGitHub() {
        viewModelScope.launch {
            container.prefs.clearGitHubAuth()
            _uiState.update { it.copy(statusMessage = "Disconnected GitHub token.") }
        }
    }

    fun toggleCostOptimizer(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setCostOptimizer(enabled) }
    }

    fun toggleDarkTheme(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setDarkTheme(enabled) }
    }

    fun bulkImportPoolKeys(
        rawKeysText: String,
        labelPrefix: String,
        providerName: String,
        baseUrl: String,
        modelId: String,
        isFreeTier: Boolean,
        dailyLimit: Int
    ) {
        if (rawKeysText.isBlank() || baseUrl.isBlank() || modelId.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Paste at least one key plus HTTPS base URL and model ID.") }
            return
        }
        viewModelScope.launch {
            runCatching {
                container.quotaPoolManager.bulkImportKeys(
                    rawInput = rawKeysText,
                    labelPrefix = labelPrefix,
                    providerName = providerName,
                    baseUrl = baseUrl,
                    modelId = modelId,
                    isFreeTier = isFreeTier,
                    dailyQuotaLimit = dailyLimit
                )
            }.onSuccess { count ->
                if (count > 0) {
                    _uiState.update { it.copy(statusMessage = "Encrypted & added $count key(s) to rotation pool.") }
                } else {
                    _uiState.update { it.copy(errorMessage = "No valid keys detected (one key per line).") }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to import keys.") }
            }
        }
    }

    fun togglePoolKey(entry: ApiKeyPoolEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.database.apiKeyPoolDao().upsert(entry.copy(enabled = enabled))
        }
    }

    fun resetKeyCooldown(entry: ApiKeyPoolEntity) {
        viewModelScope.launch {
            container.database.apiKeyPoolDao().resetCooldown(entry.id)
            _uiState.update { it.copy(statusMessage = "Reset cooldown for ${entry.label}") }
        }
    }

    fun resetAllCooldowns() {
        viewModelScope.launch {
            container.database.apiKeyPoolDao().resetAllCooldowns()
            _uiState.update { it.copy(statusMessage = "Reset all key cooldowns.") }
        }
    }

    fun deletePoolKey(entry: ApiKeyPoolEntity) {
        viewModelScope.launch {
            container.database.apiKeyPoolDao().delete(entry)
            _uiState.update { it.copy(statusMessage = "Removed ${entry.label}") }
        }
    }

    fun saveCustomProvider(
        name: String,
        baseUrl: String,
        modelId: String,
        rawApiKey: String,
        inputCostPer1M: Double,
        outputCostPer1M: Double
    ) {
        if (name.isBlank() || baseUrl.isBlank() || modelId.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Provider name, HTTPS base URL, and model ID are required.") }
            return
        }
        if (!baseUrl.trim().startsWith("https://")) {
            _uiState.update { it.copy(errorMessage = "Endpoint base URL must start with https://") }
            return
        }
        viewModelScope.launch {
            container.database.providerDao().upsert(
                ProviderConfigEntity(
                    id = "prov_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    type = ProviderTypes.OPENAI_COMPATIBLE,
                    baseUrl = baseUrl.trim(),
                    modelId = modelId.trim(),
                    encryptedApiKey = SecureKeyStore.encrypt(rawApiKey.trim()),
                    inputCostPer1M = inputCostPer1M.coerceAtLeast(0.0),
                    outputCostPer1M = outputCostPer1M.coerceAtLeast(0.0),
                    enabled = true,
                    isBuiltIn = false,
                    priority = 10
                )
            )
            _uiState.update { it.copy(statusMessage = "Added provider module: ${name.trim()}") }
        }
    }

    fun toggleProvider(provider: ProviderConfigEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.database.providerDao().upsert(provider.copy(enabled = enabled))
        }
    }

    fun deleteProvider(provider: ProviderConfigEntity) {
        if (provider.isBuiltIn) return
        viewModelScope.launch {
            container.database.providerDao().delete(provider)
            _uiState.update { it.copy(statusMessage = "Removed ${provider.name}") }
        }
    }

    fun toggleAgent(agent: AgentModuleEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.database.agentModuleDao().upsert(agent.copy(enabled = enabled))
        }
    }

    fun saveAgent(agent: AgentModuleEntity) {
        if (agent.name.isBlank() || agent.roleLabel.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Agent name and role are required.") }
            return
        }
        viewModelScope.launch {
            container.database.agentModuleDao().upsert(agent)
            _uiState.update { it.copy(statusMessage = "Saved module: ${agent.name}") }
        }
    }

    fun deleteAgent(agent: AgentModuleEntity) {
        viewModelScope.launch {
            container.database.agentModuleDao().delete(agent)
        }
    }

    fun resetTelemetry() {
        viewModelScope.launch {
            container.database.agentModuleDao().resetAllUsage()
            _uiState.update { it.copy(statusMessage = "Reset token & cost telemetry counters.") }
        }
    }

    fun exportBackupJson(): String =
        ModuleConfigBackup.exportJson(
            agents = agents.value,
            providers = providers.value
        )

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            runCatching {
                val parsed = ModuleConfigBackup.importJson(rawJson)
                parsed.agents.forEach { container.database.agentModuleDao().upsert(it) }
                parsed.providerTemplates.forEach { container.database.providerDao().upsert(it) }
                parsed
            }.onSuccess { parsed ->
                _uiState.update {
                    it.copy(
                        statusMessage = "Imported ${parsed.agents.size} agent(s) & ${parsed.providerTemplates.size} provider template(s) (no secrets)."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = "Invalid backup JSON: ${err.localizedMessage}")
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }
}
