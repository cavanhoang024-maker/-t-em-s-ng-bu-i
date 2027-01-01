package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.ai.LocalSecurityFinding
import com.example.data.ai.SecurityScanner
import com.example.data.ai.StructuredPatchResult
import com.example.data.ai.StructuredPrReview
import com.example.data.ai.StructuredTestResult
import com.example.data.local.CodePatchEntity
import com.example.data.local.UserPrefs
import com.example.data.remote.GitHubArtifact
import com.example.data.remote.GitHubBranch
import com.example.data.remote.GitHubContentItem
import com.example.data.remote.GitHubIssue
import com.example.data.remote.GitHubJob
import com.example.data.remote.GitHubPrFile
import com.example.data.remote.GitHubPullRequest
import com.example.data.remote.GitHubRelease
import com.example.data.remote.GitHubRepo
import com.example.data.remote.GitHubRepository
import com.example.data.remote.GitHubWorkflow
import com.example.data.remote.GitHubWorkflowRun
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "GitHubViewModel"

data class GitHubUiState(
    val repos: List<GitHubRepo> = emptyList(),
    val branches: List<GitHubBranch> = emptyList(),
    val currentPath: String = "",
    val directoryItems: List<GitHubContentItem> = emptyList(),
    val openFilePath: String = "",
    val openFileContent: String = "",
    val scratchpadMode: Boolean = false,
    val isLoading: Boolean = false,
    val isAnalyzingCode: Boolean = false,
    val patchPreview: StructuredPatchResult? = null,
    val pullRequests: List<GitHubPullRequest> = emptyList(),
    val selectedPr: GitHubPullRequest? = null,
    val selectedPrFiles: List<GitHubPrFile> = emptyList(),
    val prReviewResult: StructuredPrReview? = null,
    val isReviewingPr: Boolean = false,
    val workflows: List<GitHubWorkflow> = emptyList(),
    val workflowRuns: List<GitHubWorkflowRun> = emptyList(),
    val selectedRunArtifacts: List<GitHubArtifact> = emptyList(),
    val selectedRunJobs: List<GitHubJob> = emptyList(),
    val selectedRunId: Long? = null,
    val ciDiagnosis: String? = null,
    val isDiagnosingCi: Boolean = false,
    val securityFindings: List<LocalSecurityFinding> = emptyList(),
    val hasRunSecurityScan: Boolean = false,
    val isGeneratingTests: Boolean = false,
    val testPreview: StructuredTestResult? = null,
    val issues: List<GitHubIssue> = emptyList(),
    val releases: List<GitHubRelease> = emptyList(),
    val isDownloadingArtifact: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class GitHubViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(GitHubUiState())
    val uiState: StateFlow<GitHubUiState> = _uiState.asStateFlow()

    val prefs: StateFlow<UserPrefs> = container.prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    fun loadMyRepos() {
        val token = prefs.value.githubToken
        if (token.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Connect your GitHub token in Modules to list repositories.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.listMyRepos(token)
                .onSuccess { repos ->
                    _uiState.update { it.copy(isLoading = false, repos = repos) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun openRepo(fullName: String, branchOverride: String? = null) {
        val clean = fullName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, scratchpadMode = false) }
            val token = prefs.value.githubToken
            container.gitHubRepository.getRepo(token, clean)
                .onSuccess { repo ->
                    val branch = branchOverride?.ifBlank { repo.defaultBranch } ?: repo.defaultBranch
                    container.prefs.setSelectedRepo(repo.fullName, branch)
                    _uiState.update {
                        it.copy(
                            currentPath = "",
                            openFilePath = "",
                            openFileContent = "",
                            patchPreview = null,
                            statusMessage = "Connected ${repo.fullName} ($branch)"
                        )
                    }
                    loadBranchesInternal(token, repo.fullName)
                    loadDirectoryInternal(token, repo.fullName, "", branch)
                    refreshCiCd(repo.fullName)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun switchBranch(branch: String) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank()) return
        viewModelScope.launch {
            container.prefs.setSelectedBranch(branch)
            _uiState.update { it.copy(isLoading = true, openFilePath = "", openFileContent = "") }
            loadDirectoryInternal(prefs.value.githubToken, repo, _uiState.value.currentPath, branch)
        }
    }

    private suspend fun loadBranchesInternal(token: String, fullName: String) {
        container.gitHubRepository.listBranches(token, fullName)
            .onSuccess { branches -> _uiState.update { it.copy(branches = branches) } }
    }

    fun navigateDirectory(path: String) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            loadDirectoryInternal(prefs.value.githubToken, repo, path, prefs.value.selectedBranch)
        }
    }

    private suspend fun loadDirectoryInternal(
        token: String,
        fullName: String,
        path: String,
        branch: String
    ) {
        container.gitHubRepository.listDirectory(token, fullName, path, branch)
            .onSuccess { items ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        currentPath = path,
                        directoryItems = items
                    )
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
    }

    fun openFile(path: String) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, patchPreview = null) }
            container.gitHubRepository.readFile(prefs.value.githubToken, repo, path, prefs.value.selectedBranch)
                .onSuccess { (item, content) ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            openFilePath = item.path,
                            openFileContent = content,
                            scratchpadMode = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun closeFile() {
        _uiState.update {
            it.copy(
                openFilePath = "",
                openFileContent = "",
                patchPreview = null,
                securityFindings = emptyList(),
                hasRunSecurityScan = false,
                testPreview = null
            )
        }
    }

    fun openScratchpad(fileName: String, code: String) {
        _uiState.update {
            it.copy(
                scratchpadMode = true,
                openFilePath = fileName.ifBlank { "Main.kt" },
                openFileContent = code,
                patchPreview = null,
                errorMessage = null
            )
        }
    }

    fun updateScratchpadCode(newCode: String) {
        _uiState.update { it.copy(openFileContent = newCode) }
    }

    fun runCodeAnalysis(mode: String) {
        val code = _uiState.value.openFileContent
        val path = _uiState.value.openFilePath.ifBlank { "Snippet.kt" }
        if (code.isBlank() || _uiState.value.isAnalyzingCode) return

        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingCode = true, errorMessage = null) }
            try {
                val res = container.aiEngine.generateStructuredPatch(
                    filePath = path,
                    sourceCode = code,
                    mode = mode
                )
                container.database.patchDao().upsert(
                    CodePatchEntity(
                        id = UUID.randomUUID().toString(),
                        repoFullName = prefs.value.selectedRepoFullName,
                        filePath = path,
                        baseBranch = prefs.value.selectedBranch,
                        targetBranch = res.branchName,
                        originalCode = code,
                        patchedCode = res.patchedCode,
                        summary = res.summary,
                        bugsSummary = res.bugs.joinToString("\n") { "[${it.severity}] ${it.line}: ${it.issue}" },
                        commitMessage = res.commitMessage,
                        prTitle = res.prTitle,
                        prBody = res.prBody,
                        status = "DRAFT"
                    )
                )
                _uiState.update {
                    it.copy(
                        isAnalyzingCode = false,
                        patchPreview = res,
                        statusMessage = "${res.bugs.size} finding(s) via ${res.modelUsed}"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Analysis timed out", e)
                _uiState.update { it.copy(isAnalyzingCode = false, errorMessage = "AI analysis timed out. Please retry.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Analysis failed", e)
                _uiState.update { it.copy(isAnalyzingCode = false, errorMessage = e.localizedMessage ?: "Code analysis failed.") }
            }
        }
    }

    fun applyPatchLocally() {
        val preview = _uiState.value.patchPreview ?: return
        _uiState.update {
            it.copy(
                openFileContent = preview.patchedCode,
                patchPreview = null,
                statusMessage = "Applied AI patch locally to editor."
            )
        }
    }

    fun clearPatchPreview() {
        _uiState.update { it.copy(patchPreview = null) }
    }

    fun shipCurrentPatchAsPr(branchName: String, commitMsg: String, prTitle: String) {
        val preview = _uiState.value.patchPreview ?: return
        val repo = prefs.value.selectedRepoFullName
        val token = prefs.value.githubToken
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Select a GitHub repository first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.createBranchCommitAndPr(
                token = token,
                fullName = repo,
                baseBranch = prefs.value.selectedBranch,
                newBranch = branchName.ifBlank { preview.branchName },
                filePath = _uiState.value.openFilePath,
                newContent = preview.patchedCode,
                commitMessage = commitMsg.ifBlank { preview.commitMessage },
                prTitle = prTitle.ifBlank { preview.prTitle },
                prBody = preview.prBody
            ).onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        openFileContent = preview.patchedCode,
                        patchPreview = null,
                        statusMessage = "PR #${res.pullRequest.number} created on ${res.branchName}"
                    )
                }
                refreshCiCd(repo)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun refreshCiCd(repoOverride: String? = null) {
        val repo = repoOverride ?: prefs.value.selectedRepoFullName
        if (repo.isBlank()) return
        val token = prefs.value.githubToken
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val prs = container.gitHubRepository.listPullRequests(token, repo, "open").getOrDefault(emptyList())
            val wfs = container.gitHubRepository.listWorkflows(token, repo).getOrDefault(emptyList())
            val runs = container.gitHubRepository.listWorkflowRuns(token, repo).getOrDefault(emptyList())
            val issues = container.gitHubRepository.listIssues(token, repo, "all").getOrDefault(emptyList())
            val releases = container.gitHubRepository.listReleases(token, repo).getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    isLoading = false,
                    pullRequests = prs,
                    workflows = wfs,
                    workflowRuns = runs,
                    issues = issues,
                    releases = releases
                )
            }
        }
    }

    fun selectPullRequest(pr: GitHubPullRequest) {
        val repo = prefs.value.selectedRepoFullName
        viewModelScope.launch {
            _uiState.update { it.copy(selectedPr = pr, selectedPrFiles = emptyList(), prReviewResult = null, isLoading = true) }
            container.gitHubRepository.listPullFiles(prefs.value.githubToken, repo, pr.number)
                .onSuccess { files -> _uiState.update { it.copy(isLoading = false, selectedPrFiles = files) } }
                .onFailure { err -> _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) } }
        }
    }

    fun clearSelectedPr() {
        _uiState.update { it.copy(selectedPr = null, selectedPrFiles = emptyList(), prReviewResult = null) }
    }

    fun runAiPrReview() {
        val pr = _uiState.value.selectedPr ?: return
        val diff = _uiState.value.selectedPrFiles.joinToString("\n\n") { f ->
            "FILE: ${f.filename} (+${f.additions}/-${f.deletions})\n${f.patch.orEmpty()}"
        }
        if (diff.isBlank()) {
            _uiState.update { it.copy(errorMessage = "No text diff available for this PR.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isReviewingPr = true, errorMessage = null) }
            try {
                val review = container.aiEngine.reviewPullRequestDiff(pr.title, pr.body.orEmpty(), diff)
                _uiState.update { it.copy(isReviewingPr = false, prReviewResult = review) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PR review failed", e)
                _uiState.update { it.copy(isReviewingPr = false, errorMessage = e.localizedMessage ?: "AI review failed.") }
            }
        }
    }

    fun postAiReviewToGitHub() {
        val pr = _uiState.value.selectedPr ?: return
        val review = _uiState.value.prReviewResult ?: return
        val repo = prefs.value.selectedRepoFullName
        val body = buildString {
            appendLine("### ForgeMesh AI Code Review (${review.score}/10 — `${review.verdict}`)")
            appendLine()
            appendLine(review.summary)
            if (review.findings.isNotEmpty()) {
                appendLine()
                appendLine("#### Findings")
                review.findings.forEach { appendLine("- $it") }
            }
            appendLine()
            append("_Reviewed via ${review.modelUsed}_")
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.postReview(
                token = prefs.value.githubToken,
                fullName = repo,
                pullNumber = pr.number,
                body = body,
                event = review.verdict
            ).onSuccess {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Posted AI review on PR #${pr.number}") }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun mergePullRequest(pr: GitHubPullRequest, method: String = "squash") {
        val repo = prefs.value.selectedRepoFullName
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.mergePullRequest(
                token = prefs.value.githubToken,
                fullName = repo,
                pullNumber = pr.number,
                commitTitle = "${pr.title} (#${pr.number})",
                method = method
            ).onSuccess { resp ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        selectedPr = null,
                        statusMessage = resp.message ?: "PR #${pr.number} merged!"
                    )
                }
                refreshCiCd(repo)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun triggerApkWorkflow(workflow: GitHubWorkflow, ref: String) {
        val repo = prefs.value.selectedRepoFullName
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.triggerWorkflow(
                token = prefs.value.githubToken,
                fullName = repo,
                workflowId = workflow.id,
                ref = ref.ifBlank { prefs.value.selectedBranch }
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Dispatched '${workflow.name}' on $ref! Refresh in a few seconds."
                    )
                }
                refreshCiCd(repo)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun installApkWorkflowYaml() {
        val repo = prefs.value.selectedRepoFullName
        val branch = prefs.value.selectedBranch
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Select a GitHub repo first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.commitFileDirectly(
                token = prefs.value.githubToken,
                fullName = repo,
                branch = branch,
                filePath = GitHubRepository.ANDROID_APK_WORKFLOW_PATH,
                content = GitHubRepository.ANDROID_APK_WORKFLOW_YAML,
                commitMessage = "ci: add automated Android APK build GitHub Actions workflow"
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Committed .github/workflows/build-apk.yml to $branch!"
                    )
                }
                refreshCiCd(repo)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun inspectWorkflowRun(run: GitHubWorkflowRun) {
        val repo = prefs.value.selectedRepoFullName
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedRunId = run.id,
                    selectedRunArtifacts = emptyList(),
                    selectedRunJobs = emptyList(),
                    ciDiagnosis = null
                )
            }
            val token = prefs.value.githubToken
            val artifacts = container.gitHubRepository.listRunArtifacts(token, repo, run.id).getOrDefault(emptyList())
            val jobs = container.gitHubRepository.listRunJobs(token, repo, run.id).getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    selectedRunArtifacts = artifacts,
                    selectedRunJobs = jobs
                )
            }
        }
    }

    fun diagnoseRunFailure(run: GitHubWorkflowRun) {
        val jobsSummary = buildString {
            _uiState.value.selectedRunJobs.forEach { job ->
                appendLine("Job: ${job.name} (${job.conclusion ?: job.status})")
                job.steps.filter { it.conclusion == "failure" || it.conclusion == "cancelled" }.forEach { st ->
                    appendLine("  - Failed step #${st.number}: ${st.name}")
                }
            }
        }.ifBlank { "Workflow run #${run.runNumber} concluded with ${run.conclusion ?: run.status}." }

        viewModelScope.launch {
            _uiState.update { it.copy(isDiagnosingCi = true, errorMessage = null) }
            try {
                val (diagnosis, model) = container.aiEngine.diagnoseCiFailure(
                    workflowName = run.name ?: "APK Build",
                    branch = run.headBranch,
                    failedStepsSummary = jobsSummary
                )
                _uiState.update {
                    it.copy(
                        isDiagnosingCi = false,
                        ciDiagnosis = "$diagnosis\n\n— Diagnosed by $model"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "CI diagnosis failed", e)
                _uiState.update { it.copy(isDiagnosingCi = false, errorMessage = e.localizedMessage) }
            }
        }
    }

    fun runLocalSecurityScan() {
        val code = _uiState.value.openFileContent
        if (code.isBlank()) return
        val findings = SecurityScanner.scan(code)
        _uiState.update {
            it.copy(
                securityFindings = findings,
                hasRunSecurityScan = true,
                statusMessage = if (findings.isEmpty()) "Security scan clean (0 issues found)." else "Found ${findings.size} security finding(s)."
            )
        }
    }

    fun clearSecurityFindings() {
        _uiState.update { it.copy(securityFindings = emptyList(), hasRunSecurityScan = false) }
    }

    fun generateTestsForOpenFile() {
        val code = _uiState.value.openFileContent
        val path = _uiState.value.openFilePath.ifBlank { "Snippet.kt" }
        if (code.isBlank() || _uiState.value.isGeneratingTests) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingTests = true, errorMessage = null) }
            try {
                val res = container.aiEngine.generateUnitTests(path, code)
                _uiState.update {
                    it.copy(
                        isGeneratingTests = false,
                        testPreview = res,
                        statusMessage = "Generated ${res.casesCovered.size} test case(s) via ${res.modelUsed}"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _uiState.update { it.copy(isGeneratingTests = false, errorMessage = "Test generation timed out.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Test generation failed", e)
                _uiState.update { it.copy(isGeneratingTests = false, errorMessage = e.localizedMessage ?: "Failed to generate tests.") }
            }
        }
    }

    fun clearTestPreview() {
        _uiState.update { it.copy(testPreview = null) }
    }

    fun commitGeneratedTestFile(testPath: String, commitMsg: String) {
        val preview = _uiState.value.testPreview ?: return
        val repo = prefs.value.selectedRepoFullName
        val branch = prefs.value.selectedBranch
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Select a GitHub repository first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.commitFileDirectly(
                token = prefs.value.githubToken,
                fullName = repo,
                branch = branch,
                filePath = testPath.ifBlank { preview.testFilePath },
                content = preview.testCode,
                commitMessage = commitMsg.ifBlank { "test: add unit tests for ${_uiState.value.openFilePath}" }
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        testPreview = null,
                        statusMessage = "Committed tests to ${testPath.ifBlank { preview.testFilePath }} on $branch"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun createIssue(title: String, body: String) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank() || title.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.createIssue(prefs.value.githubToken, repo, title, body)
                .onSuccess { issue ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = "Opened issue #${issue.number}: ${issue.title}"
                        )
                    }
                    refreshCiCd(repo)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun toggleIssueState(issue: GitHubIssue) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank()) return
        val nextState = if (issue.state == "open") "closed" else "open"
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.updateIssueState(prefs.value.githubToken, repo, issue.number, nextState)
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false, statusMessage = "Issue #${issue.number} marked $nextState.") }
                    refreshCiCd(repo)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun createRelease(tagName: String, name: String, body: String, prerelease: Boolean = false) {
        val repo = prefs.value.selectedRepoFullName
        if (repo.isBlank() || tagName.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            container.gitHubRepository.createRelease(
                token = prefs.value.githubToken,
                fullName = repo,
                tagName = tagName,
                name = name,
                body = body,
                prerelease = prerelease
            ).onSuccess { rel ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Published release ${rel.tagName}"
                    )
                }
                refreshCiCd(repo)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage) }
            }
        }
    }

    fun downloadArtifact(artifact: GitHubArtifact, outputStream: OutputStream?) {
        val url = artifact.archiveDownloadUrl
        if (url.isNullOrBlank() || outputStream == null) {
            _uiState.update { it.copy(errorMessage = "Artifact download URL unavailable.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingArtifact = true, errorMessage = null) }
            container.gitHubRepository.downloadArtifactZip(prefs.value.githubToken, url, outputStream)
                .onSuccess { bytes ->
                    val mb = "%.1f".format(bytes / (1024.0 * 1024.0))
                    _uiState.update {
                        it.copy(
                            isDownloadingArtifact = false,
                            statusMessage = "Saved ${artifact.name}.zip ($mb MB)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isDownloadingArtifact = false, errorMessage = err.localizedMessage) }
                }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }
}
