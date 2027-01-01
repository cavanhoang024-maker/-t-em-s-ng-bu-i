package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.LocalSecurityFinding
import com.example.data.ai.StructuredPatchResult
import com.example.data.ai.StructuredTestResult
import com.example.ui.components.CodeBlockCard
import com.example.ui.components.DiffViewerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCoral
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.viewmodel.GitHubViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeScreen(
    viewModel: GitHubViewModel,
    onSendFileToMesh: (fileName: String, content: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    var repoInput by remember(prefs.selectedRepoFullName) { mutableStateOf(prefs.selectedRepoFullName) }
    var showBranchMenu by remember { mutableStateOf(false) }
    var showRepoPickerSheet by remember { mutableStateOf(false) }
    var showScratchpadDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Repo Connect Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Code & Auto-Debug",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (prefs.selectedRepoFullName.isNotBlank() && state.branches.isNotEmpty()) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ForgeCyan.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.4f)),
                                modifier = Modifier.clickable { showBranchMenu = true }
                            ) {
                                Text(
                                    text = prefs.selectedBranch,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ForgeCyan,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showBranchMenu,
                                onDismissRequest = { showBranchMenu = false }
                            ) {
                                state.branches.forEach { branch ->
                                    DropdownMenuItem(
                                        text = { Text(branch.name) },
                                        onClick = {
                                            viewModel.switchBranch(branch.name)
                                            showBranchMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        placeholder = { Text("owner/repository") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.AccountTree, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("repo_input_field")
                    )
                    Button(
                        onClick = { viewModel.openRepo(repoInput) },
                        enabled = repoInput.isNotBlank() && !state.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("open_repo_button")
                    ) {
                        Text("Load")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.loadMyRepos()
                            showRepoPickerSheet = true
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("My Repos", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { showScratchpadDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, ForgeAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("open_scratchpad_button")
                    ) {
                        Icon(Icons.Outlined.Code, contentDescription = null, tint = ForgeAmber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Local Scratchpad", color = ForgeAmber, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (state.isLoading || state.isAnalyzingCode || state.isGeneratingTests) {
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

        // Active File Viewer / Editor vs Directory Browser
        if (state.openFilePath.isNotBlank()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.closeFile() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to files")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.openFilePath,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.scratchpadMode) {
                            Text("Local Scratchpad (not on GitHub)", style = MaterialTheme.typography.labelSmall, color = ForgeAmber)
                        }
                    }
                    IconButton(
                        onClick = { onSendFileToMesh(state.openFilePath, state.openFileContent) },
                        modifier = Modifier.testTag("send_file_to_mesh_button")
                    ) {
                        Icon(Icons.Outlined.Forum, contentDescription = "Send to Mesh roundtable", tint = ForgeCyan)
                    }
                }

                // Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.runCodeAnalysis("DEBUG") },
                        enabled = !state.isAnalyzingCode,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeAmber, contentColor = Color(0xFF1E1600)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("find_bugs_button")
                    ) {
                        if (state.isAnalyzingCode) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF1E1600))
                        } else {
                            Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Find Bugs & Fix")
                        }
                    }
                    OutlinedButton(
                        onClick = { viewModel.runCodeAnalysis("OPTIMIZE") },
                        enabled = !state.isAnalyzingCode,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForgeEmerald),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Speed, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Optimize", color = ForgeEmerald)
                    }
                }

                // Secondary QA & Security Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.runLocalSecurityScan() },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForgeCoral.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scan_secrets_button")
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = ForgeCoral, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan Secrets", color = ForgeCoral, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { viewModel.generateTestsForOpenFile() },
                        enabled = !state.isGeneratingTests,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForgeViolet.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("generate_tests_button")
                    ) {
                        if (state.isGeneratingTests) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ForgeViolet)
                        } else {
                            Icon(Icons.Outlined.Science, contentDescription = null, tint = ForgeViolet, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Gen Tests", color = ForgeViolet, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Inline Security Scan Results
                if (state.hasRunSecurityScan) {
                    SecurityFindingsCard(
                        findings = state.securityFindings,
                        filePath = state.openFilePath,
                        canCreateIssue = !state.scratchpadMode && prefs.selectedRepoFullName.isNotBlank(),
                        onCreateIssue = { title, body -> viewModel.createIssue(title, body) },
                        onDismiss = { viewModel.clearSecurityFindings() }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    CodeBlockCard(
                        code = state.openFileContent,
                        title = state.openFilePath,
                        maxPreviewLines = 400
                    )
                }
            }
        } else if (state.directoryItems.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.currentPath.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val parent = state.currentPath.substringBeforeLast('/', "")
                                    viewModel.navigateDirectory(parent)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(".. / ${state.currentPath}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                items(state.directoryItems, key = { it.path }) { item ->
                    val isDir = item.type == "dir"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isDir) viewModel.navigateDirectory(item.path)
                                else viewModel.openFile(item.path)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isDir) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = if (isDir) ForgeAmber else ForgeCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isDir) {
                                Text(
                                    text = "${(item.size / 1024f).let { if (it < 1f) "${item.size} B" else "${"%.1f".format(it)} KB" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Empty Repository State
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Connect a GitHub Repository",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Enter any public repo (owner/repo), connect your PAT in Modules for private repos & PR commits, or open the Local Scratchpad to debug code immediately.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Repo Picker Bottom Sheet
    if (showRepoPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showRepoPickerSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionHeader("Your GitHub Repositories", "Tap to explore branches, files & Actions")
                if (state.repos.isEmpty()) {
                    Text(
                        "No repositories loaded yet. Make sure your GitHub token is connected in Modules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.repos, key = { it.id }) { repo ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        repoInput = repo.fullName
                                        viewModel.openRepo(repo.fullName, repo.defaultBranch)
                                        showRepoPickerSheet = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(repo.fullName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        if (repo.private) StatusPill("PRIVATE", ForgeViolet)
                                    }
                                    if (!repo.description.isNullOrBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(repo.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Scratchpad Dialog Sheet
    if (showScratchpadDialog) {
        var fileName by remember { mutableStateOf("Example.kt") }
        var codeDraft by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showScratchpadDialog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader("Local Scratchpad", "Paste any snippet to run AI bug hunting & diff patching")
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = codeDraft,
                    onValueChange = { codeDraft = it },
                    label = { Text("Paste source code") },
                    textStyle = CodeTextStyle,
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.openScratchpad(fileName, codeDraft)
                        showScratchpadDialog = false
                    },
                    enabled = codeDraft.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open in Debugger")
                }
            }
        }
    }

    // AI Patch Preview & Auto-PR Sheet
    val preview = state.patchPreview
    if (preview != null) {
        AiPatchPreviewSheet(
            preview = preview,
            originalCode = state.openFileContent,
            filePath = state.openFilePath,
            isScratchpad = state.scratchpadMode,
            onApplyLocal = { viewModel.applyPatchLocally() },
            onShipPr = { br, msg, title -> viewModel.shipCurrentPatchAsPr(br, msg, title) },
            onDismiss = { viewModel.clearPatchPreview() }
        )
    }

    // AI Unit Test Generator Preview Sheet
    val testPreview = state.testPreview
    if (testPreview != null) {
        GeneratedTestSheet(
            preview = testPreview,
            isScratchpad = state.scratchpadMode,
            sourceFilePath = state.openFilePath,
            onCommit = { path, msg -> viewModel.commitGeneratedTestFile(path, msg) },
            onDismiss = { viewModel.clearTestPreview() }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiPatchPreviewSheet(
    preview: StructuredPatchResult,
    originalCode: String,
    filePath: String,
    isScratchpad: Boolean,
    onApplyLocal: () -> Unit,
    onShipPr: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var branch by remember { mutableStateOf(preview.branchName) }
    var commitMsg by remember { mutableStateOf(preview.commitMessage) }
    var prTitle by remember { mutableStateOf(preview.prTitle) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI Patch Proposal", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                StatusPill(preview.modelUsed, ForgeCyan)
            }
            Text(preview.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (preview.bugs.isNotEmpty()) {
                preview.bugs.forEach { finding ->
                    val sevColor = when (finding.severity.uppercase()) {
                        "HIGH" -> ForgeCoral
                        "MEDIUM" -> ForgeAmber
                        else -> ForgeCyan
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = sevColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, sevColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(finding.severity, sevColor)
                                Text("Line / Symbol: ${finding.line}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(finding.issue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Fix: ${finding.fix}", style = MaterialTheme.typography.bodySmall, color = ForgeEmerald)
                        }
                    }
                }
            }

            DiffViewerCard(
                originalCode = originalCode,
                patchedCode = preview.patchedCode,
                filePath = filePath
            )

            OutlinedButton(
                onClick = onApplyLocal,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Apply Fix Locally in Viewer")
            }

            if (!isScratchpad) {
                OutlinedTextField(value = branch, onValueChange = { branch = it }, label = { Text("New GitHub Branch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = commitMsg, onValueChange = { commitMsg = it }, label = { Text("Commit Message") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = prTitle, onValueChange = { prTitle = it }, label = { Text("Pull Request Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { onShipPr(branch, commitMsg, prTitle) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("Branch → Commit → Open PR")
                }
            } else {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Close") }
            }
        }
    }
}

@Composable
private fun SecurityFindingsCard(
    findings: List<LocalSecurityFinding>,
    filePath: String,
    canCreateIssue: Boolean,
    onCreateIssue: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = if (findings.isEmpty()) ForgeEmerald else ForgeCoral
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    text = if (findings.isEmpty()) "Security Scan Clean" else "${findings.size} Security Finding(s)",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close security scan", modifier = Modifier.size(16.dp))
                }
            }
            if (findings.isEmpty()) {
                Text(
                    "No hardcoded tokens, cleartext endpoints, SQL concatenation, or unsafe permissions detected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                findings.take(6).forEach { f ->
                    val fColor = when (f.severity) {
                        "CRITICAL" -> ForgeCoral
                        "HIGH" -> ForgeAmber
                        else -> ForgeCyan
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill("${f.severity} L${f.lineNumber}", fColor)
                            Text(f.rule, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(f.recommendation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (canCreateIssue) {
                    OutlinedButton(
                        onClick = {
                            val title = "Security Audit: ${findings.size} finding(s) in $filePath"
                            val body = buildString {
                                appendLine("Automated ForgeMesh local security scan flagged the following items in `$filePath`:")
                                appendLine()
                                findings.forEach { f ->
                                    appendLine("- **[${f.severity}]** Line ${f.lineNumber} — ${f.rule}: ${f.recommendation}")
                                }
                            }
                            onCreateIssue(title, body)
                        },
                        border = BorderStroke(1.dp, ForgeCoral)
                    ) {
                        Text("Report as GitHub Issue", color = ForgeCoral, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeneratedTestSheet(
    preview: StructuredTestResult,
    isScratchpad: Boolean,
    sourceFilePath: String,
    onCommit: (testPath: String, commitMsg: String) -> Unit,
    onDismiss: () -> Unit
) {
    var testPath by remember { mutableStateOf(preview.testFilePath) }
    var commitMsg by remember { mutableStateOf("test: add unit tests for $sourceFilePath") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Generated Unit Tests", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                StatusPill(preview.modelUsed, ForgeViolet)
            }
            Text(preview.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (preview.casesCovered.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    preview.casesCovered.forEach { c ->
                        Text("• $c", style = MaterialTheme.typography.bodySmall, color = ForgeEmerald)
                    }
                }
            }

            CodeBlockCard(
                code = preview.testCode,
                title = testPath,
                maxPreviewLines = 180
            )

            if (!isScratchpad) {
                OutlinedTextField(
                    value = testPath,
                    onValueChange = { testPath = it },
                    label = { Text("Test file path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = commitMsg,
                    onValueChange = { commitMsg = it },
                    label = { Text("Commit message") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onCommit(testPath, commitMsg) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeViolet, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("commit_tests_button")
                ) {
                    Text("Commit Test File to Branch")
                }
            } else {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Close") }
            }
        }
    }
}
