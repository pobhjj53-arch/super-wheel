package com.superwheel.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.superwheel.app.data.update.InstallResult
import com.superwheel.app.data.update.ReleaseInfo
import com.superwheel.app.data.update.UpdateCheckResult
import com.superwheel.app.data.update.UpdateManager
import com.superwheel.app.trigger.WheelAccessibilityService
import com.superwheel.app.wheel.TransparentWheelActivity
import com.superwheel.app.wheelApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

internal data class UpdateUiState(
    val checking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val showDialog: Boolean = false,
    val statusNotice: String? = null,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadError: String? = null
)

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var updateManager: UpdateManager
    private var updateState by mutableStateOf(UpdateUiState())
    private var pickerVisible by mutableStateOf(false)
    private var installing by mutableStateOf(false)
    private var downloadJob: Job? = null
    private var activeDownloadId: UUID? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateManager = UpdateManager(applicationContext)

        val preferences = wheelApp.preferences
        setContent {
            val config by wheelApp.config.collectAsState()
            val apps by wheelApp.pinnedCatalog.collectAsState()
            val pickerCatalog by wheelApp.pickerCatalog.collectAsState()
            val anchorStatus by WheelAccessibilityService.status.collectAsState()
            var pendingApkPath by rememberSaveable { mutableStateOf<String?>(null) }
            val permissionSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                val path = pendingApkPath
                if (path != null && updateManager.canInstallPackages()) {
                    scope.launch { tryInstall(File(path)) { pendingApkPath = it } }
                }
            }
            SuperWheelTheme {
                WheelSettingsScreen(
                    config = config,
                    apps = apps,
                    pickerCatalog = pickerCatalog,
                    pickerVisible = pickerVisible,
                    preferences = preferences,
                    anchorStatus = anchorStatus,
                    updateState = if (pendingApkPath == null) updateState else updateState.copy(showDialog = false),
                    onOpenAccessibility = { openExternalUrlIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onTry = {
                        startActivity(
                            TransparentWheelActivity.intent(
                                this,
                                fromAppPreview = true
                            )
                        )
                    },
                    onOpenPicker = {
                        wheelApp.openPicker()
                        pickerVisible = true
                    },
                    onClosePicker = ::closePicker,
                    loadPickerIcon = wheelApp::pickerIcon,
                    onCheckUpdate = { checkUpdate(silent = false) },
                    onOpenUpdateDialog = {
                        if (updateState.availableRelease != null) {
                            updateState = updateState.copy(showDialog = true, downloadError = null)
                        } else {
                            checkUpdate(silent = false)
                        }
                    },
                    onDismissUpdateDialog = {
                        if (!updateState.downloading) {
                            updateState = updateState.copy(showDialog = false, downloadError = null)
                        }
                    },
                    onStartDownload = { startDownload { pendingApkPath = it } },
                    onCancelDownload = { cancelDownload() },
                    onOpenUrl = { url -> openExternalUrl(url) }
                )
                if (pendingApkPath != null) {
                    InstallPermissionDialog(
                        installing = installing,
                        onGrant = {
                            val path = pendingApkPath
                            if (path != null && updateManager.canInstallPackages()) {
                                scope.launch { tryInstall(File(path)) { pendingApkPath = it } }
                            } else {
                                try {
                                    permissionSettings.launch(
                                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                                    )
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(this, "未找到安装授权设置页面", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onLater = {
                            pendingApkPath = null
                            updateState = updateState.copy(showDialog = false, downloadError = null)
                        }
                    )
                }
            }
        }

        checkUpdate(silent = true)
    }

    private fun closePicker() {
        pickerVisible = false
        wheelApp.closePicker()
    }

    override fun onStop() {
        closePicker()
        super.onStop()
    }

    private fun checkUpdate(silent: Boolean) {
        if (updateState.checking) return
        updateState = updateState.copy(
            checking = true,
            statusNotice = if (silent) updateState.statusNotice else null
        )
        scope.launch {
            when (val result = updateManager.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    updateState = updateState.copy(
                        checking = false,
                        availableRelease = result.release,
                        showDialog = updateState.showDialog || !silent,
                        statusNotice = null
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    updateState = updateState.copy(
                        checking = false,
                        availableRelease = null,
                        statusNotice = if (silent) null else "当前已是最新版本 v${result.currentVersion}"
                    )
                }
                UpdateCheckResult.NoRelease -> {
                    updateState = updateState.copy(
                        checking = false,
                        statusNotice = if (silent) null else "仓库暂无已发布版本"
                    )
                }
                is UpdateCheckResult.Error -> {
                    updateState = updateState.copy(
                        checking = false,
                        statusNotice = if (silent) null else result.message
                    )
                }
            }
        }
    }

    private fun startDownload(setPendingPath: (String?) -> Unit) {
        val release = updateState.availableRelease ?: return
        if (updateState.downloading) return
        val previous = downloadJob
        val downloadId = UUID.randomUUID()
        activeDownloadId = downloadId
        updateState = updateState.copy(
            downloading = true,
            downloadProgress = 0,
            downloadError = null
        )
        downloadJob = scope.launch {
            previous?.join()
            val result = updateManager.downloadApk(release, downloadId) { id, progress ->
                scope.launch {
                    if (activeDownloadId == id) {
                        updateState = updateState.copy(downloadProgress = progress)
                    }
                }
            }
            if (activeDownloadId != downloadId) return@launch
            result.onSuccess { file ->
                updateState = updateState.copy(downloadProgress = 100)
                tryInstall(file, setPendingPath)
            }.onFailure { error ->
                updateState = updateState.copy(downloadError = error.message ?: "下载安装包失败")
            }
            activeDownloadId = null
            updateState = updateState.copy(downloading = false)
        }
    }

    private fun cancelDownload() {
        if (activeDownloadId == null) return
        activeDownloadId = null
        downloadJob?.cancel()
        updateState = updateState.copy(downloading = false, downloadProgress = 0)
    }

    private suspend fun tryInstall(file: File, setPendingPath: (String?) -> Unit) {
        if (installing) return
        installing = true
        val result = try {
            updateManager.installApk(file)
        } finally {
            installing = false
        }
        when (result) {
            InstallResult.Started -> {
                setPendingPath(null)
                updateState = updateState.copy(showDialog = false)
            }
            InstallResult.NeedsUnknownSourcesPermission -> {
                setPendingPath(file.absolutePath)
                updateState = updateState.copy(downloadError = null)
            }
            is InstallResult.Failed -> {
                setPendingPath(null)
                updateState = updateState.copy(downloadError = result.message)
                if (!updateState.showDialog || updateState.availableRelease == null) {
                    Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openExternalUrl(url: String) {
        val target = url.ifBlank { UpdateManager.REPOSITORY_URL }
        openExternalUrlIntent(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
    }

    private fun openExternalUrlIntent(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "未找到可用的浏览器或设置页面", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        activeDownloadId = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
