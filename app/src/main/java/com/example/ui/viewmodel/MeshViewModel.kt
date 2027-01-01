package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.ai.StreamingAgentState
import com.example.data.local.AgentModuleEntity
import com.example.data.local.ApiKeyPoolEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.CodePatchEntity
import com.example.data.local.ContextFileEntity
import com.example.data.local.UserPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "MeshViewModel"

data class AttachedImage(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val bitmap: Bitmap
)

data class MeshUiState(
    val currentSessionId: String = AppContainer.DEFAULT_SESSION_ID,
    val selectedAgentIds: Set<String> = emptySet(),
    val attachedImages: List<AttachedImage> = emptyList(),
    val autoRefineEnabled: Boolean = true,
    val isRunning: Boolean = false,
    val streamingAgent: StreamingAgentState? = null,
    val activePatchSheet: CodePatchEntity? = null,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val isPushingPr: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class MeshViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(MeshUiState())
    val uiState: StateFlow<MeshUiState> = _uiState.asStateFlow()

    val prefs: StateFlow<UserPrefs> = container.prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    val agents: StateFlow<List<AgentModuleEntity>> = container.database.agentModuleDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessions: StateFlow<List<ChatSessionEntity>> = container.database.chatDao().observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keyPool: StateFlow<List<ApiKeyPoolEntity>> = container.database.apiKeyPoolDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val patches: StateFlow<List<CodePatchEntity>> = container.database.patchDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val sessionIdFlow = MutableStateFlow(AppContainer.DEFAULT_SESSION_ID)

    val messages: StateFlow<List<ChatMessageEntity>> = sessionIdFlow
        .flatMapLatest { sid -> container.database.chatDao().observeMessages(sid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contextFiles: StateFlow<List<ContextFileEntity>> = sessionIdFlow
        .flatMapLatest { sid -> container.database.contextFileDao().observeForSession(sid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectSession(sessionId: String) {
        sessionIdFlow.value = sessionId
        _uiState.update { it.copy(currentSessionId = sessionId, errorMessage = null) }
    }

    fun createNewSession() {
        val newId = "sess_${UUID.randomUUID().toString().take(8)}"
        viewModelScope.launch {
            container.database.chatDao().upsertSession(
                ChatSessionEntity(
                    id = newId,
                    title = "New Session",
                    repoFullName = prefs.value.selectedRepoFullName,
                    branchName = prefs.value.selectedBranch
                )
            )
            selectSession(newId)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            container.database.contextFileDao().clearSession(sessionId)
            container.database.chatDao().deleteMessagesForSession(sessionId)
            container.database.chatDao().deleteSession(sessionId)
            val remaining = sessions.value.firstOrNull { it.id != sessionId }
            if (remaining != null) {
                selectSession(remaining.id)
            } else {
                createNewSession()
            }
        }
    }

    fun toggleAgentSelection(agentId: String) {
        _uiState.update { state ->
            val current = state.selectedAgentIds.toMutableSet()
            if (!current.add(agentId)) current.remove(agentId)
            state.copy(selectedAgentIds = current)
        }
    }

    fun toggleAutoRefine() {
        _uiState.update { it.copy(autoRefineEnabled = !it.autoRefineEnabled) }
    }

    fun attachFile(name: String, content: String) {
        val trimmed = content.take(50_000)
        val lines = trimmed.lines().size
        val sid = _uiState.value.currentSessionId
        viewModelScope.launch {
            container.database.contextFileDao().upsert(
                ContextFileEntity(
                    id = "ctx_${UUID.randomUUID().toString().take(8)}",
                    sessionId = sid,
                    fileName = name,
                    content = trimmed,
                    lineCount = lines
                )
            )
            _uiState.update { it.copy(statusBanner = "Added $name ($lines lines) to context") }
        }
    }

    fun removeContextFile(fileId: String) {
        viewModelScope.launch {
            container.database.contextFileDao().deleteById(fileId)
        }
    }

    fun attachImage(label: String, bitmap: Bitmap) {
        _uiState.update { state ->
            val updated = (state.attachedImages + AttachedImage(label = label, bitmap = bitmap)).takeLast(3)
            state.copy(attachedImages = updated, statusBanner = "Attached image: $label")
        }
    }

    fun removeImage(id: String) {
        _uiState.update { state ->
            state.copy(attachedImages = state.attachedImages.filterNot { it.id == id })
        }
    }

    val isFirebaseReady: Boolean
        get() = container.isFirebaseReady()

    fun sendQuickChat(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isRunning) return
        val enabled = agents.value.filter { it.enabled }
        val singleId = enabled.firstOrNull { it.id == "agent_coder" }?.id
            ?: enabled.firstOrNull()?.id
        val imgs = _uiState.value.attachedImages.map { it.bitmap }
        val sid = _uiState.value.currentSessionId

        viewModelScope.launch {
            _uiState.update { it.copy(isRunning = true, errorMessage = null, streamingAgent = null) }
            try {
                container.orchestrator.runRoundtable(
                    sessionId = sid,
                    userPrompt = cleanPrompt,
                    images = imgs,
                    selectedAgentIds = listOfNotNull(singleId),
                    costOptimizerEnabled = prefs.value.costOptimizerEnabled,
                    autoRefineEnabled = false,
                    onStreaming = { streamState ->
                        _uiState.update { it.copy(streamingAgent = streamState) }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quick chat timed out", e)
                _uiState.update { it.copy(errorMessage = "Hết thời gian chờ AI phản hồi. Vui lòng thử lại.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick chat failed", e)
                _uiState.update { it.copy(errorMessage = friendlyAiError(e)) }
            } finally {
                _uiState.update { it.copy(isRunning = false, streamingAgent = null) }
            }
        }
    }

    fun sendRoundtable(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isRunning) return
        val imgs = _uiState.value.attachedImages.map { it.bitmap }
        val chosenIds = _uiState.value.selectedAgentIds.toList()
        val sid = _uiState.value.currentSessionId
        val autoRefine = _uiState.value.autoRefineEnabled

        viewModelScope.launch {
            _uiState.update { it.copy(isRunning = true, errorMessage = null, streamingAgent = null) }
            try {
                container.orchestrator.runRoundtable(
                    sessionId = sid,
                    userPrompt = cleanPrompt,
                    images = imgs,
                    selectedAgentIds = chosenIds,
                    costOptimizerEnabled = prefs.value.costOptimizerEnabled,
                    autoRefineEnabled = autoRefine,
                    onStreaming = { streamState ->
                        _uiState.update { it.copy(streamingAgent = streamState) }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Multi-agent roundtable timed out", e)
                _uiState.update { it.copy(errorMessage = "Hết thời gian chờ AI phản hồi. Vui lòng thử lại.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Roundtable failed", e)
                _uiState.update { it.copy(errorMessage = friendlyAiError(e)) }
            } finally {
                _uiState.update { it.copy(isRunning = false, streamingAgent = null) }
            }
        }
    }

    private fun friendlyAiError(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.contains("FirebaseApp", ignoreCase = true) ->
                "AI tích hợp chưa khởi tạo được Firebase. Bạn có thể mở app từ AI Studio hoặc thêm key tùy chọn ở Cài đặt → Nâng cao."
            msg.contains("403", ignoreCase = true) || msg.contains("app check", ignoreCase = true) ->
                "Lỗi xác thực App Check (403) khi dùng bản APK debug cài ngoài. Hãy dùng bản chạy trong AI Studio, bản release, hoặc thêm key tùy chọn trong Cài đặt."
            msg.isNotBlank() -> msg
            else -> "Không thể kết nối AI lúc này."
        }
    }

    fun runAutoPatch(mode: String, instructions: String) {
        val file = contextFiles.value.lastOrNull()
        if (file == null) {
            _uiState.update { it.copy(errorMessage = "Attach a source file (or open one in Code tab) to run Auto-Patch.") }
            return
        }
        if (_uiState.value.isRunning) return

        val sid = _uiState.value.currentSessionId
        val imgs = _uiState.value.attachedImages.map { it.bitmap }
        viewModelScope.launch {
            _uiState.update { it.copy(isRunning = true, errorMessage = null) }
            try {
                val patch = container.orchestrator.runAutoPatchPipeline(
                    sessionId = sid,
                    repoFullName = prefs.value.selectedRepoFullName,
                    baseBranch = prefs.value.selectedBranch,
                    filePath = file.fileName,
                    sourceCode = file.content,
                    mode = mode,
                    extraInstructions = instructions,
                    images = imgs
                )
                _uiState.update {
                    it.copy(
                        activePatchSheet = patch,
                        statusBanner = "Patch ready: ${patch.targetBranch}"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Auto-patch timed out", e)
                _uiState.update { it.copy(errorMessage = "Auto-patch timed out. Please try again.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Auto-patch failed", e)
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Auto-patch failed.") }
            } finally {
                _uiState.update { it.copy(isRunning = false) }
            }
        }
    }

    fun openPatchById(patchId: String) {
        viewModelScope.launch {
            val found = container.database.patchDao().getById(patchId)
            if (found != null) {
                _uiState.update { it.copy(activePatchSheet = found) }
            }
        }
    }

    fun dismissPatchSheet() {
        _uiState.update { it.copy(activePatchSheet = null) }
    }

    fun pushPatchToGitHubPr(
        patch: CodePatchEntity,
        repoOverride: String,
        branchOverride: String,
        commitMsgOverride: String,
        prTitleOverride: String
    ) {
        val token = prefs.value.githubToken
        val repo = repoOverride.trim().ifBlank { prefs.value.selectedRepoFullName }
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a target GitHub repo (owner/repo) first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPushingPr = true, errorMessage = null) }
            val result = container.gitHubRepository.createBranchCommitAndPr(
                token = token,
                fullName = repo,
                baseBranch = patch.baseBranch.ifBlank { prefs.value.selectedBranch },
                newBranch = branchOverride.ifBlank { patch.targetBranch },
                filePath = patch.filePath,
                newContent = patch.patchedCode,
                commitMessage = commitMsgOverride.ifBlank { patch.commitMessage },
                prTitle = prTitleOverride.ifBlank { patch.prTitle },
                prBody = buildString {
                    appendLine(patch.prBody)
                    if (patch.bugsSummary.isNotBlank()) {
                        appendLine()
                        appendLine("### Findings addressed")
                        appendLine(patch.bugsSummary)
                    }
                    appendLine()
                    append("_Automated by ForgeMesh multi-agent pipeline_")
                }
            )
            result.onSuccess { prResult ->
                val updated = patch.copy(
                    repoFullName = repo,
                    targetBranch = prResult.branchName,
                    commitMessage = commitMsgOverride.ifBlank { patch.commitMessage },
                    prTitle = prTitleOverride.ifBlank { patch.prTitle },
                    prNumber = prResult.pullRequest.number,
                    prUrl = prResult.pullRequest.htmlUrl,
                    status = "PR_OPEN"
                )
                container.database.patchDao().upsert(updated)
                _uiState.update {
                    it.copy(
                        isPushingPr = false,
                        activePatchSheet = updated,
                        statusBanner = "Opened PR #${prResult.pullRequest.number} on ${prResult.branchName}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPushingPr = false,
                        errorMessage = err.localizedMessage ?: "Failed to create Pull Request."
                    )
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusBanner = null) }
    }
}
