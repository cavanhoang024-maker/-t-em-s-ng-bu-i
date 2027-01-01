package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.BundleFile
import com.example.core.PackageBundler
import com.example.core.PackageFormats
import com.example.core.SubPackageBundle
import com.example.data.ai.AutoRoomStreamState
import com.example.data.ai.LocalSecurityFinding
import com.example.data.ai.SecurityScanner
import com.example.data.local.AutoRoomEntity
import com.example.data.local.AutoRoomMessageEntity
import com.example.data.local.UserPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AutoRoomViewModel"

data class AutoRoomUiState(
    val activeRoomId: String? = null,
    val selectedMaxRounds: Int = 3,
    val attachedFileName: String = "",
    val attachedFileContent: String = "",
    val attachedImages: List<AttachedImage> = emptyList(),
    val isRunning: Boolean = false,
    val isPushingPr: Boolean = false,
    val streaming: AutoRoomStreamState? = null,
    val securityFindings: List<LocalSecurityFinding> = emptyList(),
    val hasScannedResult: Boolean = false,
    val showPackageSheet: Boolean = false,
    val isBuildingPackage: Boolean = false,
    val packageFormat: String = PackageFormats.MCADDON,
    val packageName: String = "forgemesh_bundle",
    val packageSummary: String = "",
    val packageOutputExt: String = "mcaddon",
    val subPackages: List<SubPackageBundle> = emptyList(),
    val statusBanner: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class AutoRoomViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(AutoRoomUiState())
    val uiState: StateFlow<AutoRoomUiState> = _uiState.asStateFlow()

    val prefs: StateFlow<UserPrefs> = container.prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    val rooms: StateFlow<List<AutoRoomEntity>> = container.database.autoRoomDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activeRoomIdFlow = MutableStateFlow<String?>(null)

    val activeRoom: StateFlow<AutoRoomEntity?> = activeRoomIdFlow
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(null)
            else container.database.autoRoomDao().observeRoom(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeMessages: StateFlow<List<AutoRoomMessageEntity>> = activeRoomIdFlow
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(emptyList())
            else container.database.autoRoomDao().observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeJob: Job? = null

    fun selectRoom(roomId: String?) {
        activeRoomIdFlow.value = roomId
        _uiState.update {
            it.copy(
                activeRoomId = roomId,
                errorMessage = null,
                securityFindings = emptyList(),
                hasScannedResult = false
            )
        }
    }

    fun setMaxRounds(rounds: Int) {
        _uiState.update { it.copy(selectedMaxRounds = rounds.coerceIn(1, 4)) }
    }

    fun attachFile(name: String, content: String) {
        _uiState.update {
            it.copy(
                attachedFileName = name,
                attachedFileContent = content.take(40_000),
                statusBanner = "Đã đính kèm $name"
            )
        }
    }

    fun clearAttachedFile() {
        _uiState.update { it.copy(attachedFileName = "", attachedFileContent = "") }
    }

    fun attachImage(label: String, bitmap: Bitmap) {
        _uiState.update {
            it.copy(
                attachedImages = (it.attachedImages + AttachedImage(label = label, bitmap = bitmap)).takeLast(2),
                statusBanner = "Đã đính kèm ảnh: $label"
            )
        }
    }

    fun removeImage(id: String) {
        _uiState.update { it.copy(attachedImages = it.attachedImages.filterNot { img -> img.id == id }) }
    }

    fun startAutonomousRun(goalInput: String) {
        val goal = goalInput.trim()
        if (goal.isEmpty() || _uiState.value.isRunning) return

        val roomId = "room_${UUID.randomUUID().toString().take(8)}"
        val currentState = _uiState.value
        val newRoom = AutoRoomEntity(
            id = roomId,
            goal = goal,
            status = "PLANNING",
            phaseLabel = "Khởi động phòng AI…",
            maxRounds = currentState.selectedMaxRounds,
            repoFullName = prefs.value.selectedRepoFullName,
            branchName = prefs.value.selectedBranch,
            contextFileName = currentState.attachedFileName,
            contextFileContent = currentState.attachedFileContent
        )
        val imgs = currentState.attachedImages.map { it.bitmap }

        activeRoomIdFlow.value = roomId
        _uiState.update {
            it.copy(
                activeRoomId = roomId,
                isRunning = true,
                streaming = null,
                errorMessage = null,
                statusBanner = null,
                securityFindings = emptyList(),
                hasScannedResult = false
            )
        }

        activeJob = viewModelScope.launch {
            container.database.autoRoomDao().upsertRoom(newRoom)
            try {
                container.autoRoomEngine.runAutonomousRoom(
                    room = newRoom,
                    images = imgs,
                    costOptimizerEnabled = prefs.value.costOptimizerEnabled,
                    onStream = { streamState ->
                        _uiState.update { it.copy(streaming = streamState) }
                    }
                )
                _uiState.update {
                    it.copy(
                        statusBanner = "Hoàn tất tự động! Đã chốt 1 kết quả duy nhất."
                    )
                }
            } catch (e: CancellationException) {
                val existing = container.database.autoRoomDao().getRoom(roomId)
                if (existing != null && existing.status != "DONE") {
                    container.database.autoRoomDao().upsertRoom(
                        existing.copy(
                            status = "STOPPED",
                            phaseLabel = "Đã tạm dừng bởi người dùng",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                _uiState.update { it.copy(statusBanner = "Đã dừng phòng AI.") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Autonomous room failed", e)
                val friendly = friendlyError(e)
                val existing = container.database.autoRoomDao().getRoom(roomId)
                if (existing != null) {
                    container.database.autoRoomDao().upsertRoom(
                        existing.copy(
                            status = "ERROR",
                            phaseLabel = "Lỗi thực thi",
                            errorMessage = friendly,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                _uiState.update {
                    it.copy(errorMessage = friendly)
                }
            } finally {
                _uiState.update { it.copy(isRunning = false, streaming = null) }
            }
        }
    }

    fun stopCurrentRun() {
        activeJob?.cancel()
        activeJob = null
    }

    fun deleteRoom(roomId: String) {
        if (_uiState.value.activeRoomId == roomId && _uiState.value.isRunning) {
            stopCurrentRun()
        }
        viewModelScope.launch {
            container.database.autoRoomDao().deleteMessagesForRoom(roomId)
            container.database.autoRoomDao().deleteRoom(roomId)
            if (_uiState.value.activeRoomId == roomId) {
                selectRoom(null)
            }
        }
    }

    fun scanFinalCode() {
        val code = activeRoom.value?.finalCode.orEmpty()
        if (code.isBlank()) return
        val hits = SecurityScanner.scan(code)
        _uiState.update {
            it.copy(
                securityFindings = hits,
                hasScannedResult = true,
                statusBanner = if (hits.isEmpty()) "Code an toàn (0 cảnh báo)." else "Phát hiện ${hits.size} cảnh báo bảo mật!"
            )
        }
    }

    fun shipFinalResultAsPr() {
        val room = activeRoom.value ?: return
        if (room.finalCode.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Kết quả này chưa có file code để mở PR.") }
            return
        }
        val repo = prefs.value.selectedRepoFullName.ifBlank { room.repoFullName }
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Hãy kết nối 1 GitHub repository trong tab Code trước.") }
            return
        }
        val branch = "auto/${room.id.takeLast(6)}"
        val path = room.finalFilePath.ifBlank { "AutoResult.kt" }
        val base = prefs.value.selectedBranch.ifBlank { "main" }

        viewModelScope.launch {
            _uiState.update { it.copy(isPushingPr = true, errorMessage = null) }
            container.gitHubRepository.createBranchCommitAndPr(
                token = prefs.value.githubToken,
                fullName = repo,
                baseBranch = base,
                newBranch = branch,
                filePath = path,
                newContent = room.finalCode,
                commitMessage = "feat: ${room.finalTitle.take(60)}",
                prTitle = room.finalTitle.ifBlank { "ForgeMesh Auto-Room Deliverable" },
                prBody = buildString {
                    appendLine(room.finalSummary)
                    if (room.finalChecklist.isNotBlank()) {
                        appendLine()
                        appendLine("### Checklist")
                        room.finalChecklist.lines().filter { it.isNotBlank() }.forEach {
                            appendLine("- [ ] $it")
                        }
                    }
                    appendLine()
                    append("_Tạo tự động bởi ForgeMesh Auto-Room (${room.maxRounds} vòng AI tự hỏi-đáp)_")
                }
            ).onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isPushingPr = false,
                        statusBanner = "Đã mở PR #${res.pullRequest.number} trên ${res.branchName}!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPushingPr = false,
                        errorMessage = err.localizedMessage ?: "Không thể mở Pull Request."
                    )
                }
            }
        }
    }

    fun openPackageSheet(initialFormat: String? = null) {
        val room = activeRoom.value
        _uiState.update { s ->
            val fmt = initialFormat ?: s.packageFormat
            val ext = defaultExtFor(fmt, room?.finalFilePath.orEmpty())
            val suggestedName = room?.finalTitle?.takeIf { it.isNotBlank() }
                ?.let { PackageBundler.sanitizeBaseName(it, s.packageName) }
                ?: s.packageName
            s.copy(
                showPackageSheet = true,
                packageFormat = fmt,
                packageOutputExt = ext,
                packageName = suggestedName
            )
        }
    }

    fun dismissPackageSheet() {
        _uiState.update { it.copy(showPackageSheet = false) }
    }

    fun selectPackageFormat(format: String) {
        val room = activeRoom.value
        _uiState.update {
            it.copy(
                packageFormat = format,
                packageOutputExt = defaultExtFor(format, room?.finalFilePath.orEmpty())
            )
        }
    }

    fun updatePackageName(name: String) {
        _uiState.update { it.copy(packageName = name) }
    }

    fun wrapCurrentRoomCodeIntoPackage() {
        val room = activeRoom.value ?: return
        if (room.finalCode.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Chưa có code kết quả để đóng gói nhanh.") }
            return
        }
        val path = room.finalFilePath.ifBlank { "main.txt" }
        val ext = path.substringAfterLast('.', "txt").lowercase()
        val pkgType = when {
            ext == "py" -> "PYTHON"
            ext in setOf("cpp", "cc", "h", "hpp") -> "CPP"
            _uiState.value.packageFormat == PackageFormats.MCPACK -> "BP"
            _uiState.value.packageFormat == PackageFormats.MCADDON -> "BP"
            else -> "GENERIC"
        }
        val pkg = SubPackageBundle(
            name = PackageBundler.sanitizeBaseName(room.finalTitle, "bundle"),
            packageType = pkgType,
            files = listOf(BundleFile(path, room.finalCode))
        )
        _uiState.update {
            it.copy(
                subPackages = listOf(pkg),
                packageSummary = "Đóng gói nhanh từ kết quả hiện tại (${path}).",
                statusBanner = "Đã thêm $path vào bộ đóng gói."
            )
        }
    }

    fun generatePackageWithAi(promptInput: String) {
        val goal = promptInput.trim()
        if (goal.isEmpty() || _uiState.value.isBuildingPackage) return
        val fmt = _uiState.value.packageFormat
        val room = activeRoom.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBuildingPackage = true, errorMessage = null) }
            try {
                val res = container.aiEngine.generatePackageBundle(
                    goal = goal,
                    targetFormat = fmt,
                    existingCode = room?.finalCode.orEmpty(),
                    existingFilePath = room?.finalFilePath.orEmpty()
                )
                val safeExt = when (fmt) {
                    PackageFormats.MCPACK -> "mcpack"
                    PackageFormats.MCADDON -> "mcaddon"
                    PackageFormats.ZIP, PackageFormats.MULTI_PACK -> "zip"
                    else -> res.outputExtension.ifBlank { "txt" }
                }
                _uiState.update {
                    it.copy(
                        isBuildingPackage = false,
                        packageName = PackageBundler.sanitizeBaseName(res.packageName, it.packageName),
                        packageOutputExt = safeExt,
                        packageSummary = "${res.summary} (${res.modelUsed})",
                        subPackages = res.subPackages,
                        statusBanner = "Đã tạo ${res.subPackages.size} gói (${res.subPackages.sumOf { p -> p.files.size }} file)."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Package generation failed", e)
                _uiState.update {
                    it.copy(
                        isBuildingPackage = false,
                        errorMessage = e.localizedMessage ?: "Không thể tạo bộ gói bằng AI."
                    )
                }
            }
        }
    }

    fun addSubPackage(name: String, type: String) {
        val cleanName = name.trim().ifBlank { "pack_${_uiState.value.subPackages.size + 1}" }
        _uiState.update {
            it.copy(
                subPackages = it.subPackages + SubPackageBundle(
                    name = cleanName,
                    packageType = type,
                    files = emptyList()
                )
            )
        }
    }

    fun removeSubPackage(packageId: String) {
        _uiState.update {
            it.copy(subPackages = it.subPackages.filterNot { p -> p.id == packageId })
        }
    }

    fun addFileToSubPackage(packageId: String, filePath: String, content: String) {
        val clean = PackageBundler.sanitizeEntryPath(filePath)
        _uiState.update { s ->
            s.copy(
                subPackages = s.subPackages.map { pkg ->
                    if (pkg.id == packageId) {
                        val next = pkg.files.filterNot { it.path == clean } + BundleFile(clean, content)
                        pkg.copy(files = next)
                    } else pkg
                }
            )
        }
    }

    fun removeFileFromSubPackage(packageId: String, filePath: String) {
        _uiState.update { s ->
            s.copy(
                subPackages = s.subPackages.map { pkg ->
                    if (pkg.id == packageId) pkg.copy(files = pkg.files.filterNot { it.path == filePath })
                    else pkg
                }
            )
        }
    }

    fun exportMasterPackage(fileName: String, outputStream: OutputStream?) {
        if (outputStream == null) {
            _uiState.update { it.copy(errorMessage = "Không thể mở file đích để lưu.") }
            return
        }
        val state = _uiState.value
        val pkgs = state.subPackages.filter { it.files.isNotEmpty() }
        if (pkgs.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Bộ gói đang trống. Hãy tạo hoặc thêm file trước.") }
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    when (state.packageFormat) {
                        PackageFormats.SINGLE -> {
                            val firstFile = pkgs.first().files.first()
                            PackageBundler.writeSingleFile(firstFile.content, outputStream)
                        }
                        PackageFormats.ZIP -> {
                            val allFiles = if (pkgs.size == 1) pkgs.first().files else pkgs.flatMap { p ->
                                p.files.map { f -> BundleFile("${PackageBundler.sanitizeBaseName(p.name)}/${f.path}", f.content) }
                            }
                            PackageBundler.writeZipStream(allFiles, outputStream)
                        }
                        PackageFormats.MCPACK -> {
                            val first = pkgs.first()
                            PackageBundler.writeMcPackStream(
                                files = first.files,
                                packName = state.packageName.ifBlank { first.name },
                                description = state.packageSummary.ifBlank { "Built with ForgeMesh" },
                                packType = if (first.packageType.equals("RP", true)) "RP" else "BP",
                                target = outputStream
                            )
                        }
                        PackageFormats.MCADDON -> {
                            PackageBundler.writeMcAddonStream(
                                subPackages = pkgs,
                                addonName = state.packageName,
                                description = state.packageSummary.ifBlank { "Built with ForgeMesh" },
                                target = outputStream
                            )
                        }
                        else -> {
                            PackageBundler.writeMultiPackageZipStream(
                                subPackages = pkgs,
                                description = state.packageSummary.ifBlank { "Built with ForgeMesh" },
                                target = outputStream
                            )
                        }
                    }
                }
            }.onSuccess { bytes ->
                val kb = "%.1f".format(bytes / 1024.0)
                _uiState.update { it.copy(statusBanner = "Đã xuất thành công: $fileName ($kb KB)") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "Lỗi xuất file: ${err.localizedMessage}") }
            }
        }
    }

    fun exportSubPackage(pkg: SubPackageBundle, fileName: String, outputStream: OutputStream?) {
        if (outputStream == null || pkg.files.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (pkg.packageType.equals("BP", true) || pkg.packageType.equals("RP", true)) {
                        PackageBundler.writeMcPackStream(
                            files = pkg.files,
                            packName = pkg.name,
                            description = _uiState.value.packageSummary.ifBlank { "Built with ForgeMesh" },
                            packType = pkg.packageType,
                            target = outputStream
                        )
                    } else {
                        PackageBundler.writeZipStream(pkg.files, outputStream)
                    }
                }
            }.onSuccess { bytes ->
                _uiState.update { it.copy(statusBanner = "Đã xuất gói $fileName (${"%.1f".format(bytes / 1024.0)} KB)") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage) }
            }
        }
    }

    fun exportRawTextFile(fileName: String, content: String, outputStream: OutputStream?) {
        if (outputStream == null) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PackageBundler.writeSingleFile(content, outputStream)
                }
            }.onSuccess { bytes ->
                _uiState.update { it.copy(statusBanner = "Đã lưu $fileName (${"%.1f".format(bytes / 1024.0)} KB)") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage) }
            }
        }
    }

    fun recommendedExportFileName(): String {
        val state = _uiState.value
        val base = PackageBundler.sanitizeBaseName(state.packageName, "forgemesh_bundle")
        return when (state.packageFormat) {
            PackageFormats.SINGLE -> state.subPackages.firstOrNull()?.files?.firstOrNull()?.path?.substringAfterLast('/')
                ?: "$base.${state.packageOutputExt.ifBlank { "txt" }}"
            PackageFormats.MCPACK -> "$base.mcpack"
            PackageFormats.MCADDON -> "$base.mcaddon"
            else -> "$base.zip"
        }
    }

    private fun defaultExtFor(format: String, existingPath: String): String = when (format) {
        PackageFormats.MCPACK -> "mcpack"
        PackageFormats.MCADDON -> "mcaddon"
        PackageFormats.ZIP, PackageFormats.MULTI_PACK -> "zip"
        else -> existingPath.substringAfterLast('.', "py").ifBlank { "py" }
    }

    val isFirebaseReady: Boolean
        get() = container.isFirebaseReady()

    private fun friendlyError(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.contains("FirebaseApp", ignoreCase = true) ->
                "AI tích hợp chưa khởi tạo được Firebase. Bạn hãy mở app từ AI Studio hoặc thêm key tùy chọn trong Cài đặt → Nâng cao."
            msg.contains("403", ignoreCase = true) || msg.contains("app check", ignoreCase = true) ->
                "Lỗi xác thực App Check (403) khi dùng APK debug cài ngoài. Hãy chạy trong AI Studio, dùng bản release, hoặc thêm key tùy chọn trong Cài đặt."
            msg.isNotBlank() -> msg
            else -> "Không thể chạy phòng AI tự động."
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }
}
