package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.core.BundleFile
import com.example.core.PackageFormats
import com.example.core.SubPackageBundle
import com.example.ui.components.CodeBlockCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.viewmodel.AutoRoomUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackageBuilderSheet(
    state: AutoRoomUiState,
    initialGoal: String,
    hasActiveRoomCode: Boolean,
    recommendedFileName: String,
    onSelectFormat: (String) -> Unit,
    onUpdateName: (String) -> Unit,
    onGenerateWithAi: (String) -> Unit,
    onWrapCurrentCode: () -> Unit,
    onAddSubPackage: (name: String, type: String) -> Unit,
    onRemoveSubPackage: (id: String) -> Unit,
    onAddFile: (packageId: String, path: String, content: String) -> Unit,
    onRemoveFile: (packageId: String, path: String) -> Unit,
    onExportMaster: (fileName: String) -> Unit,
    onExportSubPackage: (pkg: SubPackageBundle) -> Unit,
    onExportSingleFile: (file: BundleFile) -> Unit,
    onDismiss: () -> Unit
) {
    var promptDraft by remember(initialGoal) { mutableStateOf(initialGoal) }
    var expandedPkgId by remember { mutableStateOf<String?>(null) }
    var previewFile by remember { mutableStateOf<BundleFile?>(null) }
    var showAddPkgDialog by remember { mutableStateOf(false) }
    var addFileTargetPkgId by remember { mutableStateOf<String?>(null) }

    val formats = listOf(
        PackageFormats.SINGLE to "File đơn",
        PackageFormats.ZIP to ".zip",
        PackageFormats.MCPACK to ".mcpack",
        PackageFormats.MCADDON to ".mcaddon",
        PackageFormats.MULTI_PACK to "Đa gói"
    )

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = ForgeEmerald)
                Text("Bộ đóng gói đa định dạng", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StatusPill(
                    label = "${state.subPackages.size} gói",
                    color = ForgeCyan
                )
            }

            // Format selector chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                formats.forEach { (key, label) ->
                    FilterChip(
                        selected = state.packageFormat == key,
                        onClick = { onSelectFormat(key) },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForgeEmerald.copy(alpha = 0.16f),
                            selectedLabelColor = ForgeEmerald
                        ),
                        modifier = Modifier.testTag("pkg_format_${key.lowercase()}")
                    )
                }
            }

            if (state.packageFormat == PackageFormats.MCPACK || state.packageFormat == PackageFormats.MCADDON) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ForgeAmber.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, ForgeAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (state.packageFormat == PackageFormats.MCADDON) {
                            "Minecraft Bedrock Addon: tự tạo & liên kết chéo UUID giữa Behavior Pack (BP) và Resource Pack (RP), nén chuẩn .mcaddon."
                        } else {
                            "Minecraft Bedrock Pack: tự kiểm tra manifest.json (format_version 2) và gắn UUID thật khi xuất .mcpack."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ForgeAmber,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            OutlinedTextField(
                value = state.packageName,
                onValueChange = onUpdateName,
                label = { Text("Tên file / bộ gói (không cần đuôi)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = promptDraft,
                onValueChange = { promptDraft = it },
                label = { Text("Mô tả thứ cần tạo (Python, C++, dự án ZIP, Addon Minecraft...)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pkg_prompt_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onGenerateWithAi(promptDraft) },
                    enabled = promptDraft.isNotBlank() && !state.isBuildingPackage,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeEmerald, contentColor = Color(0xFF042218)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pkg_generate_ai_button")
                ) {
                    if (state.isBuildingPackage) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF042218))
                        Spacer(Modifier.width(6.dp))
                        Text("Đang tạo...")
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tạo bằng AI")
                    }
                }
                if (hasActiveRoomCode) {
                    OutlinedButton(
                        onClick = onWrapCurrentCode,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Gói code hiện tại", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (state.packageSummary.isNotBlank()) {
                Text(state.packageSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Sub-packages header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Danh sách gói con", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { showAddPkgDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Thêm gói")
                }
            }

            if (state.subPackages.isEmpty()) {
                Text(
                    "Chưa có gói nào. Nhấn \"Tạo bằng AI\", \"Gói code hiện tại\", hoặc \"+ Thêm gói\" để tự tạo nhiều gói.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.subPackages.forEach { pkg ->
                    val expanded = expandedPkgId == pkg.id || state.subPackages.size == 1
                    val typeColor = when (pkg.packageType.uppercase()) {
                        "BP" -> ForgeAmber
                        "RP" -> ForgeCyan
                        "PYTHON" -> ForgeEmerald
                        "CPP" -> ForgeViolet
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.clickable {
                                    expandedPkgId = if (expandedPkgId == pkg.id) null else pkg.id
                                }
                            ) {
                                Icon(
                                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (expanded) "Collapse" else "Expand",
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(pkg.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusPill("${pkg.packageType} · ${pkg.files.size}", typeColor)
                                IconButton(onClick = { onExportSubPackage(pkg) }, enabled = pkg.files.isNotEmpty()) {
                                    Icon(Icons.Outlined.Download, contentDescription = "Export sub-package", tint = ForgeCyan, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRemoveSubPackage(pkg.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove sub-package", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }

                            if (expanded) {
                                pkg.files.forEach { file ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { previewFile = file }
                                            .padding(start = 6.dp)
                                    ) {
                                        Icon(Icons.Outlined.Description, contentDescription = null, tint = ForgeCyan, modifier = Modifier.size(15.dp))
                                        Text(
                                            "${file.path} (${file.content.lines().size}L)",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { onExportSingleFile(file) }) {
                                            Icon(Icons.Outlined.Download, contentDescription = "Save file", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onRemoveFile(pkg.id, file.path) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete file", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                TextButton(onClick = { addFileTargetPkgId = pkg.id }) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Thêm file vào ${pkg.name}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onExportMaster(recommendedFileName) },
                enabled = state.subPackages.any { it.files.isNotEmpty() },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeCyan, contentColor = Color(0xFF041D2A)),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pkg_export_master_button")
            ) {
                Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Xuất file: $recommendedFileName")
            }
        }
    }

    if (showAddPkgDialog) {
        var name by remember { mutableStateOf("custom_pack") }
        var type by remember { mutableStateOf("GENERIC") }
        AlertDialog(
            onDismissRequest = { showAddPkgDialog = false },
            title = { Text("Thêm gói con mới") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên gói") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("GENERIC", "BP", "RP", "PYTHON", "CPP").forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddSubPackage(name, type)
                    showAddPkgDialog = false
                }) { Text("Thêm") }
            },
            dismissButton = { TextButton(onClick = { showAddPkgDialog = false }) { Text("Huỷ") } }
        )
    }

    val targetPkg = addFileTargetPkgId
    if (targetPkg != null) {
        var path by remember { mutableStateOf("scripts/main.js") }
        var content by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addFileTargetPkgId = null },
            title = { Text("Thêm file thủ công") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text("Đường dẫn (vd: main.py, src/app.cpp)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Nội dung file") }, textStyle = CodeTextStyle, minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddFile(targetPkg, path, content)
                        addFileTargetPkgId = null
                    },
                    enabled = path.isNotBlank()
                ) { Text("Lưu file") }
            },
            dismissButton = { TextButton(onClick = { addFileTargetPkgId = null }) { Text("Huỷ") } }
        )
    }

    val viewing = previewFile
    if (viewing != null) {
        AlertDialog(
            onDismissRequest = { previewFile = null },
            title = { Text(viewing.path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    CodeBlockCard(code = viewing.content, title = viewing.path, maxPreviewLines = 160)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onExportSingleFile(viewing)
                    previewFile = null
                }) { Text("Lưu file này") }
            },
            dismissButton = { TextButton(onClick = { previewFile = null }) { Text("Đóng") } }
        )
    }
}
