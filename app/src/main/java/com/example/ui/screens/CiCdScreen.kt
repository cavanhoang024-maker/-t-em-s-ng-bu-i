package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.remote.GitHubArtifact
import com.example.data.remote.GitHubWorkflowRun
import com.example.ui.components.CodeBlockCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCoral
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.viewmodel.GitHubViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CiCdScreen(
    viewModel: GitHubViewModel,
    onNavigateToCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    var tabIndex by remember { mutableIntStateOf(0) }
    var showNewIssueDialog by remember { mutableStateOf(false) }
    var showNewReleaseDialog by remember { mutableStateOf(false) }
    var pendingArtifact by remember { mutableStateOf<GitHubArtifact?>(null) }

    val saveArtifactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val art = pendingArtifact
        if (uri != null && art != null) {
            val stream = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            viewModel.downloadArtifact(art, stream)
        }
        pendingArtifact = null
    }

    LaunchedEffect(prefs.selectedRepoFullName) {
        if (prefs.selectedRepoFullName.isNotBlank()) {
            viewModel.refreshCiCd(prefs.selectedRepoFullName)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("CI/CD & Pull Requests", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = prefs.selectedRepoFullName.ifBlank { "No repository connected" },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (prefs.selectedRepoFullName.isNotBlank()) ForgeCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { viewModel.refreshCiCd() },
                        enabled = prefs.selectedRepoFullName.isNotBlank(),
                        modifier = Modifier.testTag("cicd_refresh_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh CI/CD")
                    }
                }

                SecondaryTabRow(selectedTabIndex = tabIndex) {
                    Tab(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        text = { Text("PRs (${state.pullRequests.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("tab_pull_requests")
                    )
                    Tab(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        text = { Text("Builds (${state.workflowRuns.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("tab_apk_builds")
                    )
                    Tab(
                        selected = tabIndex == 2,
                        onClick = { tabIndex = 2 },
                        text = { Text("Issues (${state.issues.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("tab_issues")
                    )
                    Tab(
                        selected = tabIndex == 3,
                        onClick = { tabIndex = 3 },
                        text = { Text("Releases (${state.releases.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("tab_releases")
                    )
                }
            }
        }

        if (state.isLoading || state.isDownloadingArtifact) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ForgeEmerald)
        }

        AnimatedVisibility(visible = state.errorMessage != null || state.statusMessage != null) {
            val isError = state.errorMessage != null
            Surface(
                color = if (isError) MaterialTheme.colorScheme.errorContainer else ForgeEmerald.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                ) {
                    Text(
                        text = state.errorMessage ?: state.statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.onErrorContainer else ForgeEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.clearMessages() }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (prefs.selectedRepoFullName.isBlank()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Outlined.RocketLaunch, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Select a GitHub Repository", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Connect a repo in the Code tab to review/merge Pull Requests, add automated build-apk.yml workflows, and trigger APK builds via GitHub Actions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onNavigateToCode,
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Go to Code Tab")
                }
            }
        } else if (tabIndex == 0) {
            // Pull Requests List
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.pullRequests.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Outlined.MergeType, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No Open Pull Requests", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Use Auto-Patch in Mesh or Code tab to create a branch, commit a fix, and open a PR automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(state.pullRequests, key = { it.id }) { pr ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectPullRequest(pr) }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill("#${pr.number}", ForgeCyan)
                                    Text(
                                        text = pr.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text(
                                    text = "${pr.head.ref}  →  ${pr.base.ref}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ForgeViolet
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "by @${pr.user?.login ?: "dev"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.weight(1f))
                                    StatusPill("TAP TO REVIEW & MERGE", ForgeEmerald)
                                }
                            }
                        }
                    }
                }
            }
        } else if (tabIndex == 1) {
            // APK Builds & GitHub Actions Tab
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // One-tap Automated APK Workflow Installer Card
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ForgeEmerald.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Android, contentDescription = null, tint = ForgeEmerald)
                                Text("Automated APK Build Pipeline", style = MaterialTheme.typography.titleMedium, color = ForgeEmerald)
                            }
                            Text(
                                "Commit a ready-to-run .github/workflows/build-apk.yml with JDK 17, Gradle caching, assembleDebug, and artifact upload.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { viewModel.installApkWorkflowYaml() },
                                enabled = !state.isLoading,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                                modifier = Modifier.testTag("install_apk_workflow_button")
                            ) {
                                Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Commit build-apk.yml to ${prefs.selectedBranch}")
                            }
                        }
                    }
                }

                // Available Workflows
                if (state.workflows.isNotEmpty()) {
                    item { SectionHeader("Workflows", "Trigger on-demand APK builds") }
                    items(state.workflows, key = { it.id }) { wf ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(wf.name, style = MaterialTheme.typography.titleSmall)
                                    Text(wf.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = { viewModel.triggerApkWorkflow(wf, prefs.selectedBranch) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ForgeCyan, contentColor = Color(0xFF041D2A)),
                                    modifier = Modifier.testTag("trigger_workflow_button")
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Build")
                                }
                            }
                        }
                    }
                }

                // Recent Runs
                item { SectionHeader("Recent Runs", "Tap a run to inspect jobs, diagnose errors, or view APKs") }
                if (state.workflowRuns.isEmpty()) {
                    item {
                        Text(
                            "No GitHub Actions runs recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(state.workflowRuns, key = { it.id }) { run ->
                        val statusColor = when {
                            run.conclusion == "success" -> ForgeEmerald
                            run.conclusion == "failure" -> ForgeCoral
                            run.status == "in_progress" -> ForgeCyan
                            else -> ForgeAmber
                        }
                        val statusLabel = (run.conclusion ?: run.status).uppercase()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (state.selectedRunId == run.id) statusColor else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.inspectWorkflowRun(run) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill(statusLabel, statusColor)
                                    Text(
                                        text = run.displayTitle ?: run.name ?: "Run #${run.runNumber}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text(
                                    text = "#${run.runNumber} • ${run.headBranch} • ${run.headSha.take(7)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (state.selectedRunId == run.id) {
                                    RunDetailsPanel(
                                        run = run,
                                        state = state,
                                        onDiagnose = { viewModel.diagnoseRunFailure(run) },
                                        onDownloadArtifact = { art ->
                                            pendingArtifact = art
                                            saveArtifactLauncher.launch("${art.name}.zip")
                                        },
                                        onOpenBrowser = { url ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (tabIndex == 2) {
            // GitHub Issues Tab
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader("Issues", "Track bugs, audits & tasks", modifier = Modifier.weight(1f))
                        Button(
                            onClick = { showNewIssueDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("new_issue_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                }
                if (state.issues.isEmpty()) {
                    item {
                        Text(
                            "No issues yet for this repository.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(state.issues, key = { it.id }) { issue ->
                        val isOpen = issue.state == "open"
                        val iColor = if (isOpen) ForgeEmerald else ForgeViolet
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        imageVector = if (isOpen) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                                        contentDescription = issue.state,
                                        tint = iColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        "#${issue.number} ${issue.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!issue.body.isNullOrBlank()) {
                                    Text(
                                        issue.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(issue.state.uppercase(), iColor)
                                    Spacer(Modifier.weight(1f))
                                    OutlinedButton(
                                        onClick = { viewModel.toggleIssueState(issue) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(if (isOpen) "Close" else "Reopen", style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (!issue.htmlUrl.isNullOrBlank()) {
                                        IconButton(onClick = {
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(issue.htmlUrl))) }
                                        }) {
                                            Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Open issue in browser", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // GitHub Releases Tab
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader("Releases", "Publish tags & grab APK assets", modifier = Modifier.weight(1f))
                        Button(
                            onClick = { showNewReleaseDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeCyan, contentColor = Color(0xFF041D2A)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("new_release_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Release")
                        }
                    }
                }
                if (state.releases.isEmpty()) {
                    item {
                        Text(
                            "No releases published yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(state.releases, key = { it.id }) { rel ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(18.dp))
                                    Text(
                                        rel.name?.ifBlank { rel.tagName } ?: rel.tagName,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(rel.tagName, if (rel.prerelease) ForgeAmber else ForgeEmerald)
                                }
                                if (!rel.body.isNullOrBlank()) {
                                    Text(
                                        rel.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                rel.assets.forEach { asset ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "${asset.name} (${"%.1f".format(asset.size / (1024.0 * 1024.0))} MB)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ForgeEmerald,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!asset.browserDownloadUrl.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(asset.browserDownloadUrl)))
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Get", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                if (!rel.htmlUrl.isNullOrBlank()) {
                                    TextButton(onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.htmlUrl))) }
                                    }) {
                                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Open on GitHub")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Selected PR Review & Merge Modal Sheet
    val pr = state.selectedPr
    if (pr != null) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.clearSelectedPr() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("PR #${pr.number}", ForgeCyan)
                    Text(pr.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                }
                Text("${pr.head.ref} → ${pr.base.ref}", style = MaterialTheme.typography.labelMedium, color = ForgeViolet)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.runAiPrReview() },
                        enabled = !state.isReviewingPr,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeViolet, contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("run_ai_pr_review_button")
                    ) {
                        if (state.isReviewingPr) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Outlined.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("AI Code Review")
                        }
                    }
                    Button(
                        onClick = { viewModel.mergePullRequest(pr, "squash") },
                        enabled = !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("merge_pr_button")
                    ) {
                        Icon(Icons.Outlined.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Merge")
                    }
                }

                // AI Review Result Card
                val rev = state.prReviewResult
                if (rev != null) {
                    val vColor = when (rev.verdict) {
                        "APPROVE" -> ForgeEmerald
                        "REQUEST_CHANGES" -> ForgeCoral
                        else -> ForgeAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = vColor.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, vColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill("${rev.verdict} • ${rev.score}/10", vColor)
                                Spacer(Modifier.weight(1f))
                                Text(rev.modelUsed, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(rev.summary, style = MaterialTheme.typography.bodySmall)
                            rev.findings.forEach { f ->
                                Text("• $f", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(
                                onClick = { viewModel.postAiReviewToGitHub() },
                                border = BorderStroke(1.dp, vColor)
                            ) {
                                Text("Post Review to GitHub", color = vColor)
                            }
                        }
                    }
                }

                // Changed Files Patches
                if (state.selectedPrFiles.isNotEmpty()) {
                    SectionHeader("Changed Files (${state.selectedPrFiles.size})")
                    state.selectedPrFiles.take(8).forEach { file ->
                        CodeBlockCard(
                            code = file.patch ?: "(binary or large file diff)",
                            title = "${file.filename} (+${file.additions}/-${file.deletions})",
                            showLineNumbers = false,
                            maxPreviewLines = 80
                        )
                    }
                }
            }
        }
    }
    // Create Issue Dialog
    if (showNewIssueDialog) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewIssueDialog = false },
            title = { Text("New GitHub Issue") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Description") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createIssue(title, body)
                        showNewIssueDialog = false
                    },
                    enabled = title.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218))
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewIssueDialog = false }) { Text("Cancel") } }
        )
    }

    // Create Release Dialog
    if (showNewReleaseDialog) {
        var tag by remember { mutableStateOf("v1.0.0") }
        var name by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var prerelease by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNewReleaseDialog = false },
            title = { Text("Publish Release") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag (e.g. v1.0.0)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Release title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release notes") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                    FilterChip(selected = prerelease, onClick = { prerelease = !prerelease }, label = { Text("Pre-release") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createRelease(tag, name, notes, prerelease)
                        showNewReleaseDialog = false
                    },
                    enabled = tag.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeCyan, contentColor = Color(0xFF041D2A))
                ) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showNewReleaseDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RunDetailsPanel(
    run: GitHubWorkflowRun,
    state: com.example.ui.viewmodel.GitHubUiState,
    onDiagnose: () -> Unit,
    onDownloadArtifact: (GitHubArtifact) -> Unit,
    onOpenBrowser: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.selectedRunJobs.isNotEmpty()) {
            state.selectedRunJobs.forEach { job ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Job: ${job.name} (${job.conclusion ?: job.status})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    job.steps.filter { it.conclusion == "failure" }.forEach { step ->
                        Text(
                            "  ✕ Step #${step.number}: ${step.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ForgeCoral
                        )
                    }
                }
            }
        }

        if (state.selectedRunArtifacts.isNotEmpty()) {
            Text("Build Artifacts (APK)", style = MaterialTheme.typography.labelMedium, color = ForgeEmerald)
            state.selectedRunArtifacts.forEach { art ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(16.dp))
                    Text(
                        "${art.name} (${"%.1f".format(art.sizeInBytes / (1024.0 * 1024.0))} MB)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { onDownloadArtifact(art) },
                        enabled = !art.expired && !state.isDownloadingArtifact,
                        border = BorderStroke(1.dp, ForgeEmerald),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("download_artifact_zip_button")
                    ) {
                        Text(if (art.expired) "Expired" else "Save ZIP", color = ForgeEmerald, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (run.conclusion == "failure") {
                OutlinedButton(
                    onClick = onDiagnose,
                    enabled = !state.isDiagnosingCi,
                    border = BorderStroke(1.dp, ForgeAmber),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (state.isDiagnosingCi) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ForgeAmber)
                    } else {
                        Icon(Icons.Outlined.BugReport, contentDescription = null, tint = ForgeAmber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Diagnose", color = ForgeAmber, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (!run.htmlUrl.isNullOrBlank()) {
                OutlinedButton(
                    onClick = { onOpenBrowser(run.htmlUrl) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("GitHub Logs", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (!state.ciDiagnosis.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ForgeAmber.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, ForgeAmber.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = state.ciDiagnosis,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}
