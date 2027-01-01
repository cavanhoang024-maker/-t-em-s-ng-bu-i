package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.SecureKeyStore
import com.example.data.ai.ProviderPreset
import com.example.data.ai.ProviderPresets
import com.example.data.ai.SmartRouter
import com.example.data.ai.TaskKind
import com.example.data.local.AgentModuleEntity
import com.example.data.local.ApiKeyPoolEntity
import com.example.data.local.KeyStatus
import com.example.data.local.ProviderConfigEntity
import com.example.ui.components.AgentAvatarBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCoral
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.viewmodel.ModulesViewModel
import java.util.UUID

@Composable
fun ModulesScreen(
    viewModel: ModulesViewModel,
    isFirebaseReady: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val keyPool by viewModel.keyPool.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = viewModel.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()?.let { raw ->
                viewModel.importBackupJson(raw)
            }
        }
    }

    var patDraft by remember { mutableStateOf("") }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var showBulkImportDialog by remember { mutableStateOf(false) }
    var selectedPresetForBulk by remember { mutableStateOf<ProviderPreset?>(null) }
    var editingAgent by remember { mutableStateOf<AgentModuleEntity?>(null) }

    // Collapse advanced developer controls so Settings stays calm & scannable
    var expandAdvanced by remember { mutableStateOf(false) }
    var expandPool by remember { mutableStateOf(false) }
    var expandAgents by remember { mutableStateOf(false) }
    var expandProviders by remember { mutableStateOf(false) }

    val activePool = remember(keyPool) { keyPool.filter { it.enabled && it.status == KeyStatus.ACTIVE } }
    val topPick = remember(activePool, prefs.costOptimizerEnabled) {
        SmartRouter.rankCandidates(
            poolEntries = activePool,
            taskKind = TaskKind.DEEP_CODING,
            hasImages = false,
            costOptimizerEnabled = prefs.costOptimizerEnabled
        ).firstOrNull()
    }
    val totalTokens = remember(agents) { agents.sumOf { it.totalTokensUsed } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cài đặt", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (totalTokens > 0) {
                    StatusPill("$totalTokens tok", ForgeAmber)
                }
            }
        }

        item {
            AnimatedVisibility(visible = state.errorMessage != null || state.statusMessage != null) {
                val isError = state.errorMessage != null
                Surface(
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else ForgeEmerald.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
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
        }

        // 1. Built-in Keyless AI Status Card
        item {
            val statusColor = if (isFirebaseReady) ForgeEmerald else ForgeAmber
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = statusColor.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = statusColor, modifier = Modifier.size(20.dp))
                        Text("AI tích hợp sẵn", style = MaterialTheme.typography.titleMedium, color = statusColor, modifier = Modifier.weight(1f))
                        StatusPill(
                            label = if (isFirebaseReady) "Không cần API key" else "Cần cấu hình",
                            color = statusColor
                        )
                    }
                    Text(
                        text = if (isFirebaseReady) {
                            "Dùng sẵn Gemini qua Firebase AI Logic — không cần nhập API key vẫn chat và viết code được." +
                                (topPick?.let { "\nĐang ưu tiên: ${it.modelId}" } ?: "")
                        } else {
                            "Firebase chưa khởi tạo được trên bản cài này. Mở trong AI Studio hoặc thêm key tùy chọn ở mục Tùy chỉnh nâng cao bên dưới."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tự tối ưu tốc độ & hạn mức", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = prefs.costOptimizerEnabled, onCheckedChange = { viewModel.toggleCostOptimizer(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Giao diện tối", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = prefs.darkTheme, onCheckedChange = { viewModel.toggleDarkTheme(it) })
                    }
                }
            }
        }

        // 2. Compact GitHub Connection Card
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.AccountTree, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(18.dp))
                        Text("GitHub", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        StatusPill(
                            label = if (prefs.githubUsername.isNotBlank()) "@${prefs.githubUsername}" else "Tùy chọn",
                            color = if (prefs.githubUsername.isNotBlank()) ForgeEmerald else ForgeCyan
                        )
                    }
                    if (prefs.githubUsername.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (prefs.githubAvatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = prefs.githubAvatarUrl,
                                    contentDescription = "GitHub avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape)
                                )
                            }
                            Text(
                                "Encrypted PAT (${SecureKeyStore.maskKey(prefs.githubToken)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.disconnectGitHub() }) {
                                Icon(Icons.Outlined.Logout, contentDescription = "Disconnect", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = patDraft,
                                onValueChange = { patDraft = it },
                                placeholder = { Text("ghp_... / github_pat_...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("github_pat_input")
                            )
                            Button(
                                onClick = {
                                    viewModel.connectGitHubToken(patDraft)
                                    patDraft = ""
                                },
                                enabled = !state.isVerifyingGitHub && patDraft.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                                modifier = Modifier.height(50.dp).testTag("connect_github_button")
                            ) {
                                if (state.isVerifyingGitHub) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF042218))
                                else Text("Link")
                            }
                        }
                    }
                }
            }
        }

        // 3. Single Collapsed Advanced Settings Toggle
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandAdvanced = !expandAdvanced }
                    .testTag("toggle_advanced_settings")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (expandAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expandAdvanced) "Thu gọn" else "Mở rộng",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text("Tùy chỉnh nâng cao", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(
                        "Key API · Module · Sao lưu",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (expandAdvanced) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { exportBackupLauncher.launch("forgemesh-modules-backup.json") },
                        modifier = Modifier.weight(1f).testTag("export_modules_backup_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Xuất JSON")
                    }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f).testTag("import_modules_backup_button")
                    ) {
                        Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nhập JSON")
                    }
                    IconButton(onClick = { viewModel.resetTelemetry() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Đặt lại thống kê", modifier = Modifier.size(18.dp))
                    }
                }
            }

            item {
                CompactSectionToggle(
                    title = "Key API tùy chọn",
                    badge = "${activePool.size}/${keyPool.size}",
                    badgeColor = ForgeCyan,
                    expanded = expandPool,
                    onToggle = { expandPool = !expandPool },
                    actionLabel = "Thêm",
                    actionIcon = Icons.Outlined.PlaylistAdd,
                    onAction = {
                        selectedPresetForBulk = ProviderPresets.ALL.first()
                        showBulkImportDialog = true
                    }
                )
            }
        }

        if (expandAdvanced && expandPool) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProviderPresets.ALL.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                selectedPresetForBulk = preset
                                showBulkImportDialog = true
                            },
                            label = { Text(preset.title.substringAfter("· ").trim(), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            if (keyPool.isEmpty()) {
                item {
                    Text(
                        "Tap Import to paste keys (1/line, AES-GCM encrypted). Auto-rotates on 429.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            } else {
                items(keyPool, key = { it.id }) { entry ->
                    KeyPoolCard(
                        entry = entry,
                        onToggle = { enabled -> viewModel.togglePoolKey(entry, enabled) },
                        onReset = { viewModel.resetKeyCooldown(entry) },
                        onDelete = { viewModel.deletePoolKey(entry) }
                    )
                }
            }
        }

        if (expandAdvanced) {
            item {
                CompactSectionToggle(
                    title = "Module AI chuyên biệt",
                    badge = "${agents.count { it.enabled }}/${agents.size}",
                    badgeColor = ForgeEmerald,
                    expanded = expandAgents,
                    onToggle = { expandAgents = !expandAgents },
                    actionLabel = "Mới",
                    actionIcon = Icons.Outlined.Add,
                    onAction = {
                        editingAgent = AgentModuleEntity(
                            id = "agent_${UUID.randomUUID().toString().take(8)}",
                            name = "",
                            roleLabel = "Specialist",
                            iconKey = "code",
                            accentColor = "cyan",
                            systemPrompt = "You are a specialized software engineering agent collaborating in ForgeMesh.",
                            providerId = providers.firstOrNull()?.id ?: "firebase_gemini_hydrogen",
                            enabled = true,
                            orderIndex = agents.size
                        )
                    }
                )
            }
        }

        if (expandAdvanced && expandAgents) {
            items(agents, key = { it.id }) { agent ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { editingAgent = agent }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AgentAvatarBadge(iconKey = agent.iconKey, accentKey = agent.accentColor, sizeDp = 30)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(agent.name, style = MaterialTheme.typography.titleSmall)
                            Text(agent.roleLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { editingAgent = agent }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit agent", modifier = Modifier.size(18.dp))
                        }
                        Switch(checked = agent.enabled, onCheckedChange = { viewModel.toggleAgent(agent, it) })
                    }
                }
            }
        }

        if (expandAdvanced) {
            item {
                CompactSectionToggle(
                    title = "Nhà cung cấp & Model",
                    badge = "${providers.size}",
                    badgeColor = ForgeViolet,
                    expanded = expandProviders,
                    onToggle = { expandProviders = !expandProviders },
                    actionLabel = "Thêm",
                    actionIcon = Icons.Outlined.Add,
                    onAction = { showAddProviderDialog = true }
                )
            }
        }

        if (expandAdvanced && expandProviders) {
            items(providers, key = { it.id }) { provider ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (provider.isBuiltIn) Icons.Outlined.AutoAwesome else Icons.Outlined.Key,
                            contentDescription = null,
                            tint = if (provider.isBuiltIn) ForgeEmerald else ForgeViolet,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (provider.isBuiltIn) provider.modelId else "${provider.modelId} • ${SecureKeyStore.maskKey(SecureKeyStore.decrypt(provider.encryptedApiKey))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!provider.isBuiltIn) {
                            IconButton(onClick = { viewModel.deleteProvider(provider) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                        Switch(
                            checked = provider.enabled,
                            onCheckedChange = { viewModel.toggleProvider(provider, it) },
                            enabled = !provider.isBuiltIn
                        )
                    }
                }
            }
        }
    }

    if (showBulkImportDialog) {
        BulkImportKeysDialog(
            preset = selectedPresetForBulk,
            onDismiss = { showBulkImportDialog = false },
            onImport = { raw, label, providerName, url, model, isFree, dailyLimit ->
                viewModel.bulkImportPoolKeys(raw, label, providerName, url, model, isFree, dailyLimit)
                showBulkImportDialog = false
                expandPool = true
            }
        )
    }

    if (showAddProviderDialog) {
        AddProviderDialog(
            onDismiss = { showAddProviderDialog = false },
            onSave = { name, url, model, key, inCost, outCost ->
                viewModel.saveCustomProvider(name, url, model, key, inCost, outCost)
                showAddProviderDialog = false
                expandProviders = true
            }
        )
    }

    val agentDraft = editingAgent
    if (agentDraft != null) {
        EditAgentDialog(
            initial = agentDraft,
            providers = providers,
            onDismiss = { editingAgent = null },
            onDelete = if (agents.any { it.id == agentDraft.id } && !agentDraft.id.startsWith("agent_architect")) {
                {
                    viewModel.deleteAgent(agentDraft)
                    editingAgent = null
                }
            } else null,
            onSave = { updated ->
                viewModel.saveAgent(updated)
                editingAgent = null
                expandAgents = true
            }
        )
    }
}

@Composable
private fun CompactSectionToggle(
    title: String,
    badge: String,
    badgeColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    actionLabel: String,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(title, style = MaterialTheme.typography.titleSmall)
            StatusPill(badge, badgeColor)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onAction) {
                Icon(actionIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun KeyPoolCard(
    entry: ApiKeyPoolEntity,
    onToggle: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit
) {
    val now = System.currentTimeMillis()
    val coolingSec = ((entry.cooldownUntilMs - now) / 1000L).coerceAtLeast(0L)
    val statusColor = when {
        !entry.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        entry.status == KeyStatus.AUTH_ERROR -> ForgeCoral
        coolingSec > 0 -> ForgeAmber
        else -> ForgeEmerald
    }
    val statusLabel = when {
        !entry.enabled -> "PAUSED"
        entry.status == KeyStatus.AUTH_ERROR -> "AUTH"
        coolingSec > 0 -> "${coolingSec}s"
        else -> "OK"
    }
    val progress = if (entry.dailyQuotaLimit > 0) {
        (entry.requestsUsedToday.toFloat() / entry.dailyQuotaLimit.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(statusLabel, statusColor)
                Text(entry.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(checked = entry.enabled, onCheckedChange = onToggle)
            }
            LinearProgressIndicator(
                progress = { progress },
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${entry.modelId} • ${entry.requestsUsedToday}/${entry.dailyQuotaLimit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onReset) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reset", tint = ForgeCyan, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun BulkImportKeysDialog(
    preset: ProviderPreset?,
    onDismiss: () -> Unit,
    onImport: (raw: String, label: String, providerName: String, url: String, model: String, isFree: Boolean, dailyLimit: Int) -> Unit
) {
    var rawKeys by remember { mutableStateOf("") }
    var labelPrefix by remember(preset) { mutableStateOf(preset?.title?.substringBefore("·")?.trim() ?: "Key") }
    var baseUrl by remember(preset) { mutableStateOf(preset?.baseUrl ?: "https://openrouter.ai/api/v1") }
    var modelId by remember(preset) { mutableStateOf(preset?.defaultModel ?: "qwen/qwen3-coder:free") }
    var dailyLimit by remember(preset) { mutableStateOf((preset?.defaultDailyLimit ?: 200).toString()) }
    var isFree by remember(preset) { mutableStateOf(preset?.isFreeTier ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Encrypted Keys") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = rawKeys,
                    onValueChange = { rawKeys = it },
                    label = { Text("1 key per line") },
                    textStyle = CodeTextStyle,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = labelPrefix, onValueChange = { labelPrefix = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("HTTPS Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dailyLimit, onValueChange = { dailyLimit = it }, label = { Text("Daily Limit") }, singleLine = true, modifier = Modifier.weight(1f))
                    FilterChip(selected = isFree, onClick = { isFree = !isFree }, label = { Text("Free") })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onImport(
                        rawKeys, labelPrefix, preset?.title ?: labelPrefix,
                        baseUrl, modelId, isFree, dailyLimit.toIntOrNull() ?: 200
                    )
                },
                enabled = rawKeys.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218))
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddProviderDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Double, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("https://openrouter.ai/api/v1") }
    var modelId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var inputCost by remember { mutableStateOf("0.5") }
    var outputCost by remember { mutableStateOf("1.5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Provider") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("HTTPS Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = inputCost, onValueChange = { inputCost = it }, label = { Text("$/1M In") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = outputCost, onValueChange = { outputCost = it }, label = { Text("$/1M Out") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, baseUrl, modelId, apiKey, inputCost.toDoubleOrNull() ?: 0.0, outputCost.toDoubleOrNull() ?: 0.0) },
                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218))
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditAgentDialog(
    initial: AgentModuleEntity,
    providers: List<ProviderConfigEntity>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (AgentModuleEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var role by remember { mutableStateOf(initial.roleLabel) }
    var prompt by remember { mutableStateOf(initial.systemPrompt) }
    var selectedProviderId by remember { mutableStateOf(initial.providerId) }
    var expanded by remember { mutableStateOf(false) }
    val activeProvider = providers.firstOrNull { it.id == selectedProviderId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isBlank()) "New Agent" else "Edit ${initial.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("Role") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = activeProvider?.name ?: "Select provider",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Provider") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        providers.forEach { p ->
                            DropdownMenuItem(text = { Text(p.name) }, onClick = { selectedProviderId = p.id; expanded = false })
                        }
                    }
                }
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("Prompt") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(initial.copy(name = name.trim(), roleLabel = role.trim(), systemPrompt = prompt.trim(), providerId = selectedProviderId)) },
                colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218))
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
