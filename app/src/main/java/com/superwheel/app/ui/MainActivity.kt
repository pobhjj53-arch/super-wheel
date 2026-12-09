package com.superwheel.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superwheel.app.data.update.InstallResult
import com.superwheel.app.data.update.ReleaseInfo
import com.superwheel.app.data.update.UpdateCheckResult
import com.superwheel.app.data.update.UpdateManager
import com.superwheel.app.trigger.WheelAccessibilityService
import com.superwheel.app.wheel.TransparentWheelActivity
import com.superwheel.app.wheelApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

internal data class UpdateUiState(
    val checking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val showDialog: Boolean = false,
    val statusNotice: String? = null,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadError: String? = null,
    val needsInstallPermission: Boolean = false
)

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var updateManager: UpdateManager
    private var updateState by mutableStateOf(UpdateUiState())
    private var downloadJob: Job? = null
    private var pendingApkFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateManager = UpdateManager(applicationContext)
        wheelApp.ensureFullCatalog()

        val preferences = wheelApp.preferences
        setContent {
            val config by wheelApp.config.collectAsState()
            val apps by wheelApp.catalog.collectAsState()
            val anchorStatus by WheelAccessibilityService.status.collectAsState()
            SuperWheelTheme {
                WheelSettingsScreen(
                    config = config,
                    apps = apps,
                    preferences = preferences,
                    anchorStatus = anchorStatus,
                    updateState = updateState,
                    onOpenAccessibility = { openExternalUrlIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onTry = {
                        startActivity(
                            TransparentWheelActivity.intent(
                                this,
                                fromAppPreview = true
                            )
                        )
                    },
                    onOpenPicker = { wheelApp.ensureFullCatalog() },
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
                    onStartDownload = { startDownload() },
                    onCancelDownload = { cancelDownload() },
                    onGrantInstallPermission = { openInstallPermissionSettings() },
                    onOpenUrl = { url -> openExternalUrl(url) }
                )
            }
        }

        checkUpdate(silent = true)
    }

    override fun onResume() {
        super.onResume()
        val pending = pendingApkFile
        if (updateState.needsInstallPermission && pending != null && updateManager.canInstallPackages()) {
            updateState = updateState.copy(needsInstallPermission = false, downloadError = null)
            tryInstall(pending)
        }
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
                        showDialog = !silent,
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

    private fun startDownload() {
        val release = updateState.availableRelease ?: return
        if (updateState.downloading) return
        val existing = pendingApkFile
        if (existing != null && existing.exists() && updateState.needsInstallPermission) {
            tryInstall(existing)
            return
        }
        downloadJob?.cancel()
        updateState = updateState.copy(
            downloading = true,
            downloadProgress = 0,
            downloadError = null,
            needsInstallPermission = false
        )
        downloadJob = scope.launch {
            try {
                val result = updateManager.downloadApk(release) { progress ->
                    scope.launch {
                        if (updateState.downloading) {
                            updateState = updateState.copy(downloadProgress = progress)
                        }
                    }
                }
                result.onSuccess { file ->
                    pendingApkFile = file
                    updateState = updateState.copy(downloading = false, downloadProgress = 100)
                    tryInstall(file)
                }.onFailure { err ->
                    updateState = updateState.copy(
                        downloading = false,
                        downloadError = err.message ?: "下载安装包失败"
                    )
                }
            } catch (_: CancellationException) {
                updateState = updateState.copy(downloading = false, downloadProgress = 0)
            }
        }
    }

    private fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        updateState = updateState.copy(downloading = false, downloadProgress = 0)
    }

    private fun tryInstall(file: File) {
        when (val result = updateManager.installApk(file)) {
            InstallResult.Started -> {
                updateState = updateState.copy(showDialog = false, needsInstallPermission = false)
            }
            InstallResult.NeedsUnknownSourcesPermission -> {
                updateState = updateState.copy(needsInstallPermission = true, downloadError = null)
            }
            is InstallResult.Failed -> {
                updateState = updateState.copy(downloadError = result.message)
            }
        }
    }

    private fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            openExternalUrlIntent(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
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
        downloadJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
