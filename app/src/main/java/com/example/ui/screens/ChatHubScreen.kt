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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Inventory2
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.PackageFormats
import com.example.data.local.ChatMessageEntity
import com.example.ui.components.RichAgentText
import com.example.ui.components.StatusPill
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.viewmodel.AutoRoomViewModel
import com.example.ui.viewmodel.MeshViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHubScreen(
    meshVm: MeshViewModel,
    autoVm: AutoRoomViewModel,
    onOpenCodeInProject: (fileName: String, code: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val meshState by meshVm.uiState.collectAsStateWithLifecycle()
    val sessions by meshVm.sessions.collectAsStateWithLifecycle()
    val messages by meshVm.messages.collectAsStateWithLifecycle()
    val contextFiles by meshVm.contextFiles.collectAsStateWithLifecycle()
    val keyPool by meshVm.keyPool.collectAsStateWithLifecycle()
    val prefs by meshVm.prefs.collectAsStateWithLifecycle()

    var chatMode by remember { mutableIntStateOf(0) } // 0 = Chat nhanh, 1 = Tự họp nhóm
    var inputText by remember { mutableStateOf("") }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showHistoryMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val activePoolCount = remember(keyPool) { keyPool.count { it.enabled && it.status == "ACTIVE" } }
    val aiReady = remember(meshVm.isFirebaseReady, activePoolCount) {
        meshVm.isFirebaseReady || activePoolCount > 0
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
                    meshVm.attachImage("anh.png", scaled)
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
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (content.isNotBlank()) meshVm.attachFile(displayName, content)
            }
        }
    }

    LaunchedEffect(messages.size, meshState.streamingAgent?.text?.length, chatMode) {
        if (chatMode == 0) {
            val total = messages.size + if (meshState.streamingAgent != null) 1 else 0
            if (total > 0) listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Unified Clean Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Chat AI",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        label = if (meshVm.isFirebaseReady) "Free · Không cần key" else if (activePoolCount > 0) "$activePoolCount key" else "Cần cấu hình",
                        color = if (aiReady) ForgeEmerald else ForgeAmber,
                        modifier = Modifier.clickable { onOpenSettings() }
                    )
                    Spacer(Modifier.weight(1f))

                    if (chatMode == 0) {
                        Box {
                            IconButton(
                                onClick = { showHistoryMenu = true },
                                modifier = Modifier.testTag("chat_history_button")
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = "Lịch sử chat")
                            }
                            DropdownMenu(
                                expanded = showHistoryMenu,
                                onDismissRequest = { showHistoryMenu = false }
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
                                                    IconButton(onClick = {
                                                        meshVm.deleteSession(sess.id)
                                                        showHistoryMenu = false
                                                    }) {
                                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        },
                                        onClick = {
                                            meshVm.selectSession(sess.id)
                                            showHistoryMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { meshVm.createNewSession() },
                            modifier = Modifier.testTag("new_session_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Cuộc trò chuyện mới", tint = ForgeEmerald)
                        }
                    }
                }

                // Clean 2-Way Mode Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModePill(
                        label = "Nhanh",
                        icon = Icons.Outlined.Bolt,
                        selected = chatMode == 0,
                        onClick = { chatMode = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_quick_chat")
                    )
                    ModePill(
                        label = "Tự họp nhóm",
                        icon = Icons.Outlined.AutoAwesome,
                        selected = chatMode == 1,
                        onClick = { chatMode = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_auto_team")
                    )
                }
            }
        }

        if (chatMode == 1) {
            AutoRoomScreen(
                viewModel = autoVm,
                onOpenCodeInEditor = onOpenCodeInProject,
                modifier = Modifier.weight(1f)
            )
        } else {
            // Error / Status Banner
            AnimatedVisibility(visible = meshState.errorMessage != null || meshState.statusBanner != null) {
                val isError = meshState.errorMessage != null
                Surface(
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else ForgeEmerald.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = meshState.errorMessage ?: meshState.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else ForgeEmerald,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { meshVm.clearMessages() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Đóng", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (messages.isEmpty() && meshState.streamingAgent == null) {
                QuickChatEmptyState(
                    onPickPrompt = { inputText = it },
                    onOpenPackager = {
                        chatMode = 1
                        autoVm.openPackageSheet(PackageFormats.MCADDON)
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        SimpleMessageBubble(
                            message = msg,
                            onOpenPatch = { patchId -> meshVm.openPatchById(patchId) }
                        )
                    }

                    val streaming = meshState.streamingAgent
                    if (streaming != null) {
                        item(key = "quick_streaming") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = ForgeEmerald
                                        )
                                        Text(
                                            "AI đang trả lời…",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ForgeEmerald
                                        )
                                    }
                                    if (streaming.text.isNotBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        RichAgentText(rawText = streaming.text)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (meshState.isRunning && meshState.streamingAgent == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ForgeEmerald)
            }

            // Minimal Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    AnimatedVisibility(
                        visible = contextFiles.isNotEmpty() || meshState.attachedImages.isNotEmpty()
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
                                        Icon(Icons.Outlined.Description, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(file.fileName, style = MaterialTheme.typography.labelMedium, color = ForgeCyan, maxLines = 1)
                                        IconButton(onClick = { meshVm.removeContextFile(file.id) }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Gỡ file", tint = ForgeCyan, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            meshState.attachedImages.forEach { img ->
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
                                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Ảnh", style = MaterialTheme.typography.labelMedium, color = ForgeViolet)
                                        IconButton(onClick = { meshVm.removeImage(img.id) }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Gỡ ảnh", tint = ForgeViolet, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            if (contextFiles.isNotEmpty() && !meshState.isRunning) {
                                OutlinedButton(
                                    onClick = { meshVm.runAutoPatch("DEBUG", inputText) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, ForgeAmber)
                                ) {
                                    Icon(Icons.Outlined.BugReport, contentDescription = null, tint = ForgeAmber, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sửa lỗi AI", color = ForgeAmber, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box {
                            IconButton(
                                onClick = { showPlusMenu = true },
                                modifier = Modifier.testTag("chat_plus_menu_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Thêm file, ảnh hoặc tạo gói")
                            }
                            DropdownMenu(
                                expanded = showPlusMenu,
                                onDismissRequest = { showPlusMenu = false }
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.AttachFile, contentDescription = null) },
                                    text = { Text("Đính kèm file code") },
                                    onClick = {
                                        showPlusMenu = false
                                        filePicker.launch(arrayOf("text/*", "application/json", "*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                                    text = { Text("Chọn ảnh / sơ đồ") },
                                    onClick = {
                                        showPlusMenu = false
                                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ForgeCyan) },
                                    text = { Text("Tạo gói (.py, .cpp, .zip, .mcpack)") },
                                    onClick = {
                                        showPlusMenu = false
                                        chatMode = 1
                                        autoVm.openPackageSheet(PackageFormats.MCADDON)
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "Nhắn tin hoặc hỏi về code…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(18.dp),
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
                            color = if (inputText.isNotBlank() && !meshState.isRunning) ForgeEmerald else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val text = inputText
                                    inputText = ""
                                    meshVm.sendQuickChat(text)
                                },
                                enabled = inputText.isNotBlank() && !meshState.isRunning,
                                modifier = Modifier.testTag("mesh_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Gửi tin nhắn",
                                    tint = if (inputText.isNotBlank() && !meshState.isRunning) Color(0xFF042218) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val patchSheet = meshState.activePatchSheet
    if (patchSheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { meshVm.dismissPatchSheet() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PatchShipSheetContent(
                patch = patchSheet,
                defaultRepo = prefs.selectedRepoFullName,
                isPushing = meshState.isPushingPr,
                onPushPr = { repo, branch, commitMsg, prTitle ->
                    meshVm.pushPatchToGitHubPr(patchSheet, repo, branch, commitMsg, prTitle)
                },
                onClose = { meshVm.dismissPatchSheet() }
            )
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ForgeEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) ForgeEmerald else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ForgeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) ForgeEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickChatEmptyState(
    onPickPrompt: (String) -> Unit,
    onOpenPackager: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = CircleShape,
            color = ForgeEmerald.copy(alpha = 0.14f),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Forum,
                    contentDescription = null,
                    tint = ForgeEmerald,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Text(
            text = "Sẵn sàng hỗ trợ bạn",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Chat & viết code trực tiếp bằng AI tích hợp — không cần API key.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))

        val starters = listOf(
            "Viết script Python / C++" to "Hãy viết giúp mình 1 file Python quản lý ghi chú dòng lệnh hoàn chỉnh, chạy được ngay.",
            "Sửa lỗi & giải thích code" to "Kiểm tra bug, lỗ hổng bảo mật và tối ưu đoạn code mình sẽ dán ngay sau đây.",
            "Tạo addon Minecraft" to "Hướng dẫn và tạo khung Behavior Pack + Resource Pack (.mcaddon) cơ bản cho Minecraft Bedrock."
        )
        starters.forEach { (title, prompt) ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickPrompt(prompt) }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onOpenPackager,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ForgeCyan.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Tạo file .py / .cpp / .zip / .mcpack", color = ForgeCyan)
        }
    }
}

@Composable
private fun SimpleMessageBubble(
    message: ChatMessageEntity,
    onOpenPatch: (String) -> Unit
) {
    if (message.senderType == "USER") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp),
                color = ForgeEmerald.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, ForgeEmerald.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(0.84f)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (message.attachmentSummary.isNotBlank()) {
                        StatusPill(message.attachmentSummary, ForgeCyan)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(message.content, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                RichAgentText(rawText = message.content)
                if (message.linkedPatchId != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onOpenPatch(message.linkedPatchId) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForgeAmber)
                    ) {
                        Icon(Icons.Outlined.Difference, contentDescription = null, tint = ForgeAmber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Xem bản sửa code", color = ForgeAmber)
                    }
                }
            }
        }
    }
}
