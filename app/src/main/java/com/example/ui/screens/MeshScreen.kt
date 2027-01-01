package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AgentModuleEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.CodePatchEntity
import com.example.ui.components.AgentAvatarBadge
import com.example.ui.components.DiffViewerCard
import com.example.ui.components.RichAgentText
import com.example.ui.components.StatusPill
import com.example.ui.components.agentIcon
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.theme.agentAccentColor
import com.example.ui.viewmodel.MeshViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeshScreen(
    viewModel: MeshViewModel,
    onNavigateToCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val contextFiles by viewModel.contextFiles.collectAsStateWithLifecycle()
    val keyPool by viewModel.keyPool.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var showSessionMenu by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val enabledAgents = remember(agents) { agents.filter { it.enabled } }
    val activePoolCount = remember(keyPool) { keyPool.count { it.enabled && it.status == "ACTIVE" } }
    val currentSession = remember(sessions, state.currentSessionId) {
        sessions.firstOrNull { it.id == state.currentSessionId }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }?.let { bmp ->
                    val scaled = if (bmp.width > 1280 || bmp.height > 1280) {
                        val ratio = 1280f / maxOf(bmp.width, bmp.height)
                        android.graphics.Bitmap.createScaledBitmap(
                            bmp,
                            (bmp.width * ratio).toInt().coerceAtLeast(1),
                            (bmp.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                    } else bmp
                    viewModel.attachImage("screenshot.png", scaled)
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                var displayName = "code.txt"
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && idx >= 0) {
                        displayName = cursor.getString(idx) ?: displayName
                    }
                }
                val content = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                if (content.isNotBlank()) {
                    viewModel.attachFile(displayName, content)
                }
            }
        }
    }

    LaunchedEffect(messages.size, state.streamingAgent?.text?.length) {
        val total = messages.size + if (state.streamingAgent != null) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clickable { showSessionMenu = true }
                                .testTag("session_switcher_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Forum,
                                    contentDescription = "Switch session",
                                    tint = ForgeEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = currentSession?.title ?: "Main Workspace",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showSessionMenu,
                            onDismissRequest = { showSessionMenu = false }
                        ) {
                            sessions.forEach { sess ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                sess.title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (sessions.size > 1) {
                                                IconButton(
                                                    onClick = {
                                                        viewModel.deleteSession(sess.id)
                                                        showSessionMenu = false
                                                    }
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Delete session",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        viewModel.selectSession(sess.id)
                                        showSessionMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    if (!currentSession?.memorySummary.isNullOrBlank()) {
                        IconButton(onClick = { showMemoryDialog = true }) {
                            Icon(
                                Icons.Outlined.Psychology,
                                contentDescription = "View session memory",
                                tint = ForgeViolet,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (prefs.selectedRepoFullName.isNotBlank()) {
                        StatusPill(
                            label = prefs.selectedRepoFullName.substringAfter('/'),
                            color = ForgeCyan
                        )
                    }

                    IconButton(
                        onClick = { viewModel.createNewSession() },
                        modifier = Modifier.testTag("new_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "New session",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Active Agent Roster + Auto-Refine (2-Round Debate) Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = state.autoRefineEnabled,
                        onClick = { viewModel.toggleAutoRefine() },
                        label = { Text("Auto-Refine 2R", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Loop,
                                contentDescription = null,
                                tint = if (state.autoRefineEnabled) ForgeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForgeEmerald.copy(alpha = 0.14f),
                            selectedLabelColor = ForgeEmerald
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = state.autoRefineEnabled,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            selectedBorderColor = ForgeEmerald.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.testTag("auto_refine_toggle")
                    )

                    enabledAgents.forEach { agent ->
                        val active = state.selectedAgentIds.isEmpty() || agent.id in state.selectedAgentIds
                        val accent = agentAccentColor(agent.accentColor)
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.toggleAgentSelection(agent.id) },
                            label = { Text(agent.name, style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = agentIcon(agent.iconKey),
                                    contentDescription = null,
                                    tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.14f),
                                selectedLabelColor = accent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                selectedBorderColor = accent.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }
        }

        // Error or Status Banner
        AnimatedVisibility(visible = state.errorMessage != null || state.statusBanner != null) {
            val isError = state.errorMessage != null
            Surface(
                color = if (isError) MaterialTheme.colorScheme.errorContainer else ForgeEmerald.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.errorMessage ?: state.statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.onErrorContainer else ForgeEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.clearMessages() }) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Dismiss",
                            tint = if (isError) MaterialTheme.colorScheme.onErrorContainer else ForgeEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Feed or Empty Hero
        if (messages.isEmpty() && state.streamingAgent == null) {
            MeshEmptyHero(
                enabledAgents = enabledAgents,
                activePoolCount = activePoolCount,
                onPickPrompt = { inputText = it },
                onAttachFile = { filePicker.launch(arrayOf("text/*", "application/json", "application/xml", "*/*")) },
                onOpenCode = onNavigateToCode,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageCard(
                        message = msg,
                        agents = agents,
                        onOpenPatch = { patchId -> viewModel.openPatchById(patchId) }
                    )
                }

                val streaming = state.streamingAgent
                if (streaming != null) {
                    item(key = "streaming_agent") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                agentAccentColor(streaming.accentColor).copy(alpha = 0.55f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = agentAccentColor(streaming.accentColor)
                                    )
                                    Text(
                                        text = streaming.agentName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = agentAccentColor(streaming.accentColor)
                                    )
                                    StatusPill(
                                        label = "R${streaming.roundNumber} · ${streaming.stepIndex}/${streaming.totalSteps}",
                                        color = agentAccentColor(streaming.accentColor)
                                    )
                                    if (streaming.handoffTarget.isNotBlank()) {
                                        StatusPill("→ @${streaming.handoffTarget}", ForgeViolet)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = streaming.modelLabel.substringBefore(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                if (streaming.text.isBlank()) {
                                    Text(
                                        text = "Analyzing files & messaging teammates…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    RichAgentText(rawText = streaming.text)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.isRunning && state.streamingAgent == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = ForgeEmerald
            )
        }

        // Composer Dock
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                // Multi-file Context Queue + Images + Auto-Patch Buttons
                AnimatedVisibility(
                    visible = contextFiles.isNotEmpty() || state.attachedImages.isNotEmpty()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        contextFiles.forEach { file ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ForgeCyan.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Description,
                                        contentDescription = null,
                                        tint = ForgeCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "${file.fileName} (${file.lineCount}L)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ForgeCyan,
                                        maxLines = 1
                                    )
                                    IconButton(onClick = { viewModel.removeContextFile(file.id) }) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Remove ${file.fileName}",
                                            tint = ForgeCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        state.attachedImages.forEach { img ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ForgeViolet.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ForgeViolet.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 4.dp)
                                ) {
                                    Image(
                                        bitmap = img.bitmap.asImageBitmap(),
                                        contentDescription = img.label,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Image",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ForgeViolet
                                    )
                                    IconButton(onClick = { viewModel.removeImage(img.id) }) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Remove image",
                                            tint = ForgeViolet,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (contextFiles.isNotEmpty() && !state.isRunning) {
                            OutlinedButton(
                                onClick = { viewModel.runAutoPatch("DEBUG", inputText) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                border = BorderStroke(1.dp, ForgeAmber),
                                modifier = Modifier.testTag("mesh_autopatch_debug_button")
                            ) {
                                Icon(Icons.Outlined.BugReport, contentDescription = null, tint = ForgeAmber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto-Debug Patch", color = ForgeAmber, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { viewModel.runAutoPatch("OPTIMIZE", inputText) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                border = BorderStroke(1.dp, ForgeEmerald)
                            ) {
                                Icon(Icons.Outlined.Speed, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Optimize", color = ForgeEmerald, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/json", "application/xml", "*/*")) },
                        modifier = Modifier.testTag("attach_file_button")
                    ) {
                        Icon(
                            Icons.Outlined.AttachFile,
                            contentDescription = "Attach code file to workspace",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("attach_image_button")
                    ) {
                        Icon(
                            Icons.Outlined.Image,
                            contentDescription = "Attach screenshot or diagram",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                "Ask agents to code, debug, or debate…",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForgeEmerald,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mesh_prompt_input")
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (inputText.isNotBlank() && !state.isRunning) ForgeEmerald else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val text = inputText
                                inputText = ""
                                viewModel.sendRoundtable(text)
                            },
                            enabled = inputText.isNotBlank() && !state.isRunning,
                            modifier = Modifier.testTag("mesh_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send to agent roundtable",
                                tint = if (inputText.isNotBlank() && !state.isRunning) Color(0xFF042218) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showMemoryDialog = false },
            title = { Text("Rolling Session Memory") },
            text = {
                Text(
                    currentSession?.memorySummary.orEmpty().ifBlank { "No summary recorded yet." },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showMemoryDialog = false }) { Text("Close") }
            }
        )
    }

    val patchSheet = state.activePatchSheet
    if (patchSheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissPatchSheet() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PatchShipSheetContent(
                patch = patchSheet,
                defaultRepo = prefs.selectedRepoFullName,
                isPushing = state.isPushingPr,
                onPushPr = { repo, branch, commitMsg, prTitle ->
                    viewModel.pushPatchToGitHubPr(patchSheet, repo, branch, commitMsg, prTitle)
                },
                onClose = { viewModel.dismissPatchSheet() }
            )
        }
    }
}

@Composable
private fun MeshEmptyHero(
    enabledAgents: List<AgentModuleEntity>,
    activePoolCount: Int,
    onPickPrompt: (String) -> Unit,
    onAttachFile: () -> Unit,
    onOpenCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_pipeline_banner_1798787774933)
    } else null

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.25f)
            ) {
                AsyncImage(
                    model = R.drawable.img_pipeline_banner_1798787774933,
                    contentDescription = "ForgeMesh multi-agent network",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xEE0B0F14),
                                    Color(0x990B0F14),
                                    Color(0x220B0F14)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(16.dp)
                ) {
                    StatusPill("SMART AUTO-ROUTER", ForgeEmerald)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "ForgeMesh",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "${enabledAgents.size} modules • ${if (activePoolCount > 0) "$activePoolCount pool keys" else "Firebase Gemini"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFBBD0E4)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onAttachFile,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.5f))
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Files", color = ForgeCyan, style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = onOpenCode,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218))
            ) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Repo", style = MaterialTheme.typography.labelLarge)
            }
        }

        val starters = listOf(
            Triple("Auto-debug & patch", "Find bugs, race conditions, and null-safety crashes in this code, then refine the patch.", ForgeAmber),
            Triple("Multi-file refactor", "Map attached files with FileScout and propose a clean minimal refactor.", ForgeCyan),
            Triple("APK CI/CD workflow", "Create an optimized GitHub Actions build-apk.yml with Gradle cache and artifact upload.", ForgeEmerald)
        )

        starters.forEach { (title, prompt, color) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickPrompt(prompt) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageCard(
    message: ChatMessageEntity,
    agents: List<AgentModuleEntity>,
    onOpenPatch: (String) -> Unit
) {
    if (message.senderType == "USER") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
                color = ForgeEmerald.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(0.86f)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (message.attachmentSummary.isNotBlank()) {
                        StatusPill(message.attachmentSummary, ForgeCyan)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    } else {
        val accent = agentAccentColor(message.accentColor)
        val iconKey = agents.firstOrNull { it.id == message.agentId }?.iconKey ?: "code"
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgentAvatarBadge(iconKey = iconKey, accentKey = message.accentColor, sizeDp = 30)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = message.agentName.ifBlank { "Agent" },
                                style = MaterialTheme.typography.titleSmall,
                                color = accent
                            )
                            if (message.roundNumber > 1) {
                                StatusPill("R${message.roundNumber}", ForgeAmber)
                            }
                            if (message.targetAgentName.isNotBlank()) {
                                StatusPill("→ @${message.targetAgentName}", ForgeViolet)
                            }
                        }
                        Text(
                            text = message.agentRole,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (message.modelLabel.isNotBlank()) {
                        StatusPill(
                            label = message.modelLabel.substringBefore(" "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                RichAgentText(rawText = message.content)

                if (message.linkedPatchId != null) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onOpenPatch(message.linkedPatchId) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForgeAmber,
                            contentColor = Color(0xFF1F1600)
                        ),
                        modifier = Modifier.testTag("inspect_patch_diff_button")
                    ) {
                        Icon(Icons.Outlined.Difference, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inspect Diff & Create PR")
                    }
                }

                if (message.estimatedTokens > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = buildString {
                            append("~${message.estimatedTokens} tokens")
                            if (message.modelLabel.isNotBlank()) {
                                append(" • ${message.modelLabel}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun PatchShipSheetContent(
    patch: CodePatchEntity,
    defaultRepo: String,
    isPushing: Boolean,
    onPushPr: (repo: String, branch: String, commitMsg: String, prTitle: String) -> Unit,
    onClose: () -> Unit
) {
    var repo by remember(patch.id) { mutableStateOf(patch.repoFullName.ifBlank { defaultRepo }) }
    var branch by remember(patch.id) { mutableStateOf(patch.targetBranch.ifBlank { "fix/ai-patch" }) }
    var commitMsg by remember(patch.id) { mutableStateOf(patch.commitMessage) }
    var prTitle by remember(patch.id) { mutableStateOf(patch.prTitle) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-Patch Diff & PR", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            StatusPill(
                label = patch.status,
                color = if (patch.status == "PR_OPEN") ForgeEmerald else ForgeAmber
            )
        }
        Text(patch.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        DiffViewerCard(
            originalCode = patch.originalCode,
            patchedCode = patch.patchedCode,
            filePath = patch.filePath
        )

        if (patch.prNumber != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ForgeEmerald.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "PR #${patch.prNumber} opened on branch ${patch.targetBranch}",
                        style = MaterialTheme.typography.titleSmall,
                        color = ForgeEmerald
                    )
                    if (!patch.prUrl.isNullOrBlank()) {
                        Text(patch.prUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Done") }
        } else {
            OutlinedTextField(value = repo, onValueChange = { repo = it }, label = { Text("GitHub Repo (owner/repo)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = branch, onValueChange = { branch = it }, label = { Text("New Branch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = commitMsg, onValueChange = { commitMsg = it }, label = { Text("Commit Message") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = prTitle, onValueChange = { prTitle = it }, label = { Text("Pull Request Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { onPushPr(repo, branch, commitMsg, prTitle) },
                enabled = !isPushing && repo.isNotBlank() && branch.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("push_patch_pr_button")
            ) {
                if (isPushing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color(0xFF042218))
                } else {
                    Text("Create Branch, Commit & Open PR")
                }
            }
        }
    }
}
