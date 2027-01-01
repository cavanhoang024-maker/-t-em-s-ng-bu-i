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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.BundleFile
import com.example.core.PackageBundler
import com.example.core.PackageFormats
import com.example.core.SubPackageBundle
import com.example.data.local.AutoRoomEntity
import com.example.data.local.AutoRoomMessageEntity
import com.example.ui.components.AgentAvatarBadge
import com.example.ui.components.CodeBlockCard
import com.example.ui.components.RichAgentText
import com.example.ui.components.StatusPill
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCoral
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.theme.agentAccentColor
import com.example.ui.viewmodel.AutoRoomViewModel

@Composable
fun AutoRoomScreen(
    viewModel: AutoRoomViewModel,
    onOpenCodeInEditor: (fileName: String, code: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val rooms by viewModel.rooms.collectAsStateWithLifecycle()
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val messages by viewModel.activeMessages.collectAsStateWithLifecycle()

    var goalDraft by remember { mutableStateOf("") }
    var showRoomMenu by remember { mutableStateOf(false) }
    var viewTab by remember { mutableIntStateOf(0) } // 0 = 1 Kết quả duy nhất, 1 = Phòng AI trao đổi
    val transcriptListState = rememberLazyListState()

    // SAF zero-permission export action state
    var pendingExportAction by remember { mutableStateOf<Pair<String, (java.io.OutputStream?) -> Unit>?>(null) }
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val action = pendingExportAction
        if (uri != null && action != null) {
            val stream = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            action.second(stream)
        }
        pendingExportAction = null
    }
    val launchSave: (String, (java.io.OutputStream?) -> Unit) -> Unit = { fileName, writer ->
        pendingExportAction = fileName to writer
        saveDocumentLauncher.launch(fileName)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                var displayName = "source.kt"
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && idx >= 0) displayName = c.getString(idx) ?: displayName
                }
                val content = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (content.isNotBlank()) viewModel.attachFile(displayName, content)
            }
        }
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
                    viewModel.attachImage("diagram.png", scaled)
                }
            }
        }
    }

    // Automatically jump to live AI room while running, and snap to unified final result when done
    LaunchedEffect(activeRoom?.id, activeRoom?.status) {
        when (activeRoom?.status) {
            "DONE" -> viewTab = 0
            "PLANNING", "DEBATING", "EXECUTING", "SYNTHESIZING" -> viewTab = 1
        }
    }

    LaunchedEffect(messages.size, state.streaming?.text?.length, viewTab) {
        if (viewTab == 1) {
            val total = messages.size + if (state.streaming != null) 1 else 0
            if (total > 0) transcriptListState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Header + Room Switcher
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clickable { showRoomMenu = true }
                                .testTag("auto_room_switcher")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(16.dp))
                                Text(
                                    text = activeRoom?.let { it.finalTitle.ifBlank { it.goal } } ?: "Phòng AI tự động",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        DropdownMenu(expanded = showRoomMenu, onDismissRequest = { showRoomMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("+ Nhiệm vụ tự động mới", color = ForgeEmerald) },
                                onClick = {
                                    viewModel.selectRoom(null)
                                    showRoomMenu = false
                                }
                            )
                            rooms.forEach { room ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                room.finalTitle.ifBlank { room.goal },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = {
                                                viewModel.deleteRoom(room.id)
                                                showRoomMenu = false
                                            }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete room", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    },
                                    onClick = {
                                        viewModel.selectRoom(room.id)
                                        showRoomMenu = false
                                    }
                                )
                            }
                        }
                    }

                    if (activeRoom != null && activeRoom!!.totalTokens > 0) {
                        StatusPill("${activeRoom!!.totalTokens} tok", ForgeAmber)
                    }

                    IconButton(
                        onClick = { viewModel.selectRoom(null) },
                        modifier = Modifier.testTag("new_auto_room_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "New autonomous room", tint = ForgeEmerald)
                    }
                }

                // Live 4-phase stepper when a room is active
                val room = activeRoom
                if (room != null) {
                    Spacer(Modifier.height(8.dp))
                    PhaseStepperRow(room = room, isRunning = state.isRunning, onStop = { viewModel.stopCurrentRun() })
                    Spacer(Modifier.height(6.dp))
                    SecondaryTabRow(selectedTabIndex = viewTab) {
                        Tab(
                            selected = viewTab == 0,
                            onClick = { viewTab = 0 },
                            text = { Text("1 Kết quả duy nhất", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("auto_tab_result")
                        )
                        Tab(
                            selected = viewTab == 1,
                            onClick = { viewTab = 1 },
                            text = { Text("Phòng AI (${messages.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("auto_tab_room")
                        )
                    }
                }
            }
        }

        if (state.isRunning || state.isPushingPr) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ForgeEmerald)
        }

        AnimatedVisibility(visible = state.errorMessage != null || state.statusBanner != null) {
            val isErr = state.errorMessage != null
            Surface(
                color = if (isErr) MaterialTheme.colorScheme.errorContainer else ForgeEmerald.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                ) {
                    Text(
                        text = state.errorMessage ?: state.statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else ForgeEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.clearMessages() }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        val currentRoom = activeRoom
        if (currentRoom == null) {
            // New Autonomous Task Launchpad
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ForgeEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("FULL AUTONOMOUS · HANDS-FREE", ForgeEmerald)
                        Text(
                            "Phòng AI tự hành",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Bạn chỉ giao 1 mục tiêu duy nhất. Các AI sẽ tự lập kế hoạch, tự hỏi – đáp – phản biện nhau trong phòng riêng, tự rà bảo mật & viết code, rồi chốt về 1 kết quả duy nhất.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("1. Kế hoạch" to ForgeCyan, "2. Hỏi-đáp" to ForgeAmber, "3. Chốt code" to ForgeViolet, "4. 1 Kết quả" to ForgeEmerald).forEach { (lbl, col) ->
                                StatusPill(lbl, col)
                            }
                        }
                    }
                }

                // Quick presets
                Text("Mục tiêu mẫu (chạm để điền nhanh)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val presets = listOf(
                    "Thiết kế & code Auth Manager" to "Thiết kế và viết AuthManager.kt an toàn (refresh token tự động, tránh race condition, không hardcode secret) kèm unit test cốt lõi.",
                    "Tối ưu hiệu năng & sửa lỗi" to "Phân tích file đính kèm, tìm toàn bộ bug/lỗ hổng bảo mật/rò rỉ bộ nhớ, tranh luận hướng sửa tốt nhất và xuất 1 bản code hoàn chỉnh.",
                    "Pipeline GitHub Actions build APK" to "Lập kế hoạch và tạo 1 file GitHub Actions build-apk.yml tối ưu cache Gradle, chạy test trước khi build APK và upload artifact tự động."
                )
                presets.forEach { (title, prompt) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { goalDraft = prompt }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Round selector
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Vòng tự hỏi-đáp:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(2, 3, 4).forEach { r ->
                        FilterChip(
                            selected = state.selectedMaxRounds == r,
                            onClick = { viewModel.setMaxRounds(r) },
                            label = { Text("${r}R") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForgeEmerald.copy(alpha = 0.16f),
                                selectedLabelColor = ForgeEmerald
                            )
                        )
                    }
                }

                // Optional context attachments
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("text/*", "application/json", "*/*")) }) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.attachedFileName.ifBlank { "Đính kèm code" })
                    }
                    OutlinedButton(onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.attachedImages.isEmpty()) "Ảnh / sơ đồ" else "${state.attachedImages.size} ảnh")
                    }
                    if (state.attachedFileName.isNotBlank()) {
                        IconButton(onClick = { viewModel.clearAttachedFile() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove file", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (state.attachedImages.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.attachedImages.forEach { img ->
                            Box {
                                Image(
                                    bitmap = img.bitmap.asImageBitmap(),
                                    contentDescription = img.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))
                                )
                                IconButton(
                                    onClick = { viewModel.removeImage(img.id) },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove image", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = goalDraft,
                    onValueChange = { goalDraft = it },
                    placeholder = { Text("Nhập 1 mục tiêu duy nhất… AI sẽ tự bàn bạc & chốt kết quả") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ForgeEmerald,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_room_goal_input")
                )

                Button(
                    onClick = {
                        val g = goalDraft
                        goalDraft = ""
                        viewModel.startAutonomousRun(g)
                    },
                    enabled = goalDraft.isNotBlank() && !state.isRunning,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("auto_room_start_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Chạy tự động hoàn toàn", fontWeight = FontWeight.SemiBold)
                }

                // Direct Multi-Format & Multi-Package Builder Entry
                OutlinedButton(
                    onClick = { viewModel.openPackageSheet(PackageFormats.MCADDON) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_package_builder_button")
                ) {
                    Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tạo File / Đa gói (.py, .cpp, .zip, .mcpack, .mcaddon)", color = ForgeCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else if (viewTab == 0) {
            // Single Unified Final Result Tab
            SingleFinalResultView(
                room = currentRoom,
                hasRepo = prefs.selectedRepoFullName.isNotBlank(),
                isPushingPr = state.isPushingPr,
                hasScanned = state.hasScannedResult,
                securityCount = state.securityFindings.size,
                onCopyAll = {
                    val bundle = buildString {
                        appendLine("# ${currentRoom.finalTitle.ifBlank { currentRoom.goal }}")
                        appendLine()
                        appendLine(currentRoom.finalSummary)
                        if (currentRoom.finalCode.isNotBlank()) {
                            appendLine()
                            appendLine("```")
                            appendLine(currentRoom.finalCode)
                            appendLine("```")
                        }
                        if (currentRoom.finalChecklist.isNotBlank()) {
                            appendLine()
                            appendLine("## Checklist")
                            currentRoom.finalChecklist.lines().filter { it.isNotBlank() }.forEach {
                                appendLine("- $it")
                            }
                        }
                    }
                    clipboard.setText(AnnotatedString(bundle))
                },
                onOpenInCode = {
                    onOpenCodeInEditor(
                        currentRoom.finalFilePath.ifBlank { "AutoResult.kt" },
                        currentRoom.finalCode
                    )
                },
                onScanCode = { viewModel.scanFinalCode() },
                onSaveSingleFile = {
                    val fileName = currentRoom.finalFilePath.substringAfterLast('/').ifBlank { "result.txt" }
                    launchSave(fileName) { stream ->
                        viewModel.exportRawTextFile(fileName, currentRoom.finalCode, stream)
                    }
                },
                onOpenPackager = {
                    viewModel.openPackageSheet()
                    if (currentRoom.finalCode.isNotBlank()) {
                        viewModel.wrapCurrentRoomCodeIntoPackage()
                    }
                },
                onShipPr = { viewModel.shipFinalResultAsPr() },
                onViewTranscript = { viewTab = 1 },
                modifier = Modifier.weight(1f)
            )
        } else {
            // Full Private AI-to-AI Transcript Tab
            LazyColumn(
                state = transcriptListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "room_goal_card") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ForgeEmerald.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusPill("MỤC TIÊU", ForgeEmerald)
                            Text(currentRoom.goal, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    AutoRoomMessageCard(msg)
                }

                val streaming = state.streaming
                if (streaming != null) {
                    item(key = "auto_streaming_card") {
                        val accent = agentAccentColor(streaming.accentColor)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
                                    Text(streaming.senderName, style = MaterialTheme.typography.titleSmall, color = accent)
                                    if (streaming.targetName.isNotBlank()) {
                                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("@${streaming.targetName}", style = MaterialTheme.typography.labelSmall, color = ForgeViolet)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    StatusPill(streaming.phase, accent)
                                }
                                if (streaming.text.isBlank()) {
                                    Text("Đang suy nghĩ & trao đổi nội bộ…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    RichAgentText(rawText = streaming.text)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showPackageSheet) {
        PackageBuilderSheet(
            state = state,
            initialGoal = activeRoom?.goal.orEmpty(),
            hasActiveRoomCode = !activeRoom?.finalCode.isNullOrBlank(),
            recommendedFileName = viewModel.recommendedExportFileName(),
            onSelectFormat = { viewModel.selectPackageFormat(it) },
            onUpdateName = { viewModel.updatePackageName(it) },
            onGenerateWithAi = { viewModel.generatePackageWithAi(it) },
            onWrapCurrentCode = { viewModel.wrapCurrentRoomCodeIntoPackage() },
            onAddSubPackage = { name, type -> viewModel.addSubPackage(name, type) },
            onRemoveSubPackage = { viewModel.removeSubPackage(it) },
            onAddFile = { pkgId, path, content -> viewModel.addFileToSubPackage(pkgId, path, content) },
            onRemoveFile = { pkgId, path -> viewModel.removeFileFromSubPackage(pkgId, path) },
            onExportMaster = { fileName ->
                launchSave(fileName) { stream ->
                    viewModel.exportMasterPackage(fileName, stream)
                }
            },
            onExportSubPackage = { pkg: SubPackageBundle ->
                val ext = if (pkg.packageType.equals("BP", true) || pkg.packageType.equals("RP", true)) "mcpack" else "zip"
                val fileName = "${PackageBundler.sanitizeBaseName(pkg.name)}.$ext"
                launchSave(fileName) { stream ->
                    viewModel.exportSubPackage(pkg, fileName, stream)
                }
            },
            onExportSingleFile = { file: BundleFile ->
                val fileName = file.path.substringAfterLast('/').ifBlank { "file.txt" }
                launchSave(fileName) { stream ->
                    viewModel.exportRawTextFile(fileName, file.content, stream)
                }
            },
            onDismiss = { viewModel.dismissPackageSheet() }
        )
    }
}

@Composable
private fun PhaseStepperRow(
    room: AutoRoomEntity,
    isRunning: Boolean,
    onStop: () -> Unit
) {
    val activeIdx = when (room.status) {
        "PLANNING" -> 0
        "DEBATING" -> 1
        "EXECUTING" -> 2
        "SYNTHESIZING" -> 3
        "DONE" -> 4
        else -> -1
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val statusColor = when (room.status) {
            "DONE" -> ForgeEmerald
            "ERROR" -> ForgeCoral
            "STOPPED" -> ForgeAmber
            else -> ForgeCyan
        }
        StatusPill(
            label = if (activeIdx in 0..3) room.phaseLabel.ifBlank { room.status } else room.status,
            color = statusColor,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.weight(1f))
        if (isRunning) {
            OutlinedButton(
                onClick = onStop,
                border = BorderStroke(1.dp, ForgeCoral),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("auto_room_stop_button")
            ) {
                Icon(Icons.Outlined.Stop, contentDescription = "Stop autonomous room", tint = ForgeCoral, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Dừng", color = ForgeCoral, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SingleFinalResultView(
    room: AutoRoomEntity,
    hasRepo: Boolean,
    isPushingPr: Boolean,
    hasScanned: Boolean,
    securityCount: Int,
    onCopyAll: () -> Unit,
    onOpenInCode: () -> Unit,
    onScanCode: () -> Unit,
    onSaveSingleFile: () -> Unit,
    onOpenPackager: () -> Unit,
    onShipPr: () -> Unit,
    onViewTranscript: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (room.status != "DONE") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (room.status == "ERROR") {
                        Text("Có lỗi trong quá trình chạy tự động", style = MaterialTheme.typography.titleMedium, color = ForgeCoral)
                        Text(room.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (room.status == "STOPPED") {
                        Text("Phòng AI đã dừng giữa chừng", style = MaterialTheme.typography.titleMedium, color = ForgeAmber)
                        Text("Bạn vẫn có thể xem toàn bộ nội dung đã trao đổi bên tab Phòng AI.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        CircularProgressIndicator(color = ForgeEmerald, modifier = Modifier.size(28.dp))
                        Text(room.phaseLabel.ifBlank { "AI đang tự làm việc…" }, style = MaterialTheme.typography.titleMedium, color = ForgeEmerald)
                        Text(
                            "Các AI đang tự hỏi – đáp và tổng hợp thành 1 kết quả duy nhất.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onViewTranscript) {
                        Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Xem phòng AI trực tiếp")
                    }
                }
            }
            return@Column
        }

        // Unified Final Deliverable Hero Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ForgeEmerald.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(18.dp))
                    StatusPill("1 KẾT QUẢ DUY NHẤT", ForgeEmerald)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onCopyAll, modifier = Modifier.testTag("auto_copy_result_button")) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy final result", tint = ForgeEmerald, modifier = Modifier.size(18.dp))
                    }
                }
                Text(room.finalTitle.ifBlank { room.goal }, style = MaterialTheme.typography.titleLarge)
                RichAgentText(rawText = room.finalSummary)
            }
        }

        if (room.finalCode.isNotBlank()) {
            CodeBlockCard(
                code = room.finalCode,
                title = room.finalFilePath.ifBlank { "FinalResult.kt" },
                maxPreviewLines = 220
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenInCode,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mở ở Code", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onScanCode,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (hasScanned && securityCount > 0) ForgeCoral else ForgeCyan)
                ) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = if (hasScanned && securityCount > 0) ForgeCoral else ForgeCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (!hasScanned) "Quét bảo mật" else if (securityCount == 0) "Sạch (0 lỗi)" else "$securityCount cảnh báo",
                        color = if (hasScanned && securityCount > 0) ForgeCoral else ForgeCyan,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveSingleFile,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auto_save_single_file_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.7f))
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = ForgeEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lưu file", color = ForgeEmerald, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onOpenPackager,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auto_open_packager_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.7f))
                ) {
                    Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Đóng gói", color = ForgeCyan, style = MaterialTheme.typography.labelMedium)
                }
            }

            if (hasRepo) {
                Button(
                    onClick = onShipPr,
                    enabled = !isPushingPr,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("auto_ship_pr_button")
                ) {
                    Icon(Icons.Outlined.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPushingPr) "Đang mở Pull Request…" else "Auto Branch → Commit → Mở PR")
                }
            }
        }

        val checklist = room.finalChecklist.lines().filter { it.isNotBlank() }
        if (checklist.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Checklist kiểm chứng", style = MaterialTheme.typography.titleSmall, color = ForgeCyan)
                    checklist.forEach { item ->
                        Text("✓ $item", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        if (room.finalNextAction.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ForgeViolet.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, ForgeViolet.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Psychology, contentDescription = null, tint = ForgeViolet, modifier = Modifier.size(18.dp))
                    Text("Bước tiếp: ${room.finalNextAction}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
        }

        OutlinedButton(
            onClick = onViewTranscript,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Xem toàn bộ cuộc trò chuyện nội bộ giữa các AI")
        }
    }
}

@Composable
private fun AutoRoomMessageCard(msg: AutoRoomMessageEntity) {
    val accent = agentAccentColor(msg.accentColor)
    val phaseLabel = when (msg.phase) {
        "PLAN" -> "KẾ HOẠCH"
        "QA_ASK" -> "HỎI · R${msg.roundNumber}"
        "QA_ANSWER" -> "TRẢ LỜI · R${msg.roundNumber}"
        "WORK" -> "THỰC THI"
        "AUDIT" -> "KIỂM DUYỆT"
        "SYNTHESIS" -> "TỔNG HỢP"
        else -> msg.phase
    }
    val phaseColor = when (msg.phase) {
        "PLAN" -> ForgeCyan
        "QA_ASK" -> ForgeAmber
        "QA_ANSWER" -> ForgeEmerald
        "AUDIT" -> ForgeCoral
        "SYNTHESIS" -> ForgeEmerald
        else -> ForgeViolet
    }
    val iconKey = when {
        msg.senderAgentId == "agent_architect" -> "architecture"
        msg.senderAgentId == "agent_debugger" -> "bug"
        msg.senderAgentId == "agent_security" -> "security"
        msg.senderAgentId == "agent_testgen" -> "test"
        msg.senderAgentId == "agent_reviewer" -> "review"
        msg.senderAgentId == "synthesizer" -> "rocket"
        else -> "code"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (msg.phase == "SYNTHESIS") ForgeEmerald.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AgentAvatarBadge(iconKey = iconKey, accentKey = msg.accentColor, sizeDp = 28)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(msg.senderName, style = MaterialTheme.typography.titleSmall, color = accent)
                        if (msg.targetName.isNotBlank()) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("@${msg.targetName}", style = MaterialTheme.typography.labelSmall, color = ForgeViolet)
                        }
                    }
                    Text(msg.senderRole, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(phaseLabel, phaseColor)
            }
            RichAgentText(rawText = msg.content)
        }
    }
}
