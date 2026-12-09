package com.superwheel.app.data.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.superwheel.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.util.UUID

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data object NoRelease : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface InstallResult {
    data object Started : InstallResult
    data object NeedsUnknownSourcesPermission : InstallResult
    data class Failed(val message: String) : InstallResult
}

class UpdateManager(private val context: Context) {
    private val updatesDir get() = File(context.cacheDir, "updates")
    private val http = GitHubHttp()

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val apiUrl = "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
        try {
            val connection = http.open(apiUrl, accept = "application/vnd.github+json")
            try {
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val body = connection.inputStream.bufferedReader().use { it.readText() }
                        val release = ReleaseParser.parseLatestRelease(body)
                            ?: return@withContext UpdateCheckResult.Error("解析更新信息失败")
                        if (VersionComparator.isNewer(release.tagName, BuildConfig.VERSION_NAME)) {
                            UpdateCheckResult.UpdateAvailable(release)
                        } else {
                            UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                        }
                    }
                    HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.NoRelease
                    else -> throw GitHubHttp.failure(connection, "检查更新失败")
                }
            } finally {
                connection.disconnect()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: UpdateRequestException) {
            UpdateCheckResult.Error(error.message.orEmpty())
        } catch (_: IOException) {
            UpdateCheckResult.Error("网络连接失败，请检查网络后重试")
        } catch (_: Exception) {
            UpdateCheckResult.Error("检查更新失败，请稍后重试")
        }
    }

    suspend fun downloadApk(release: ReleaseInfo, downloadId: UUID, onProgress: (UUID, Int) -> Unit): Result<File> =
        ApkDownloader(updatesDir, { http.open(it) }, ::validateApk).download(release, downloadId, onProgress)

    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    suspend fun installApk(apkFile: File): InstallResult {
        val validationError = withContext(Dispatchers.IO) {
            when {
                !isManagedApk(apkFile) || !apkFile.isFile -> "安装包文件不存在，请重新下载"
                else -> try {
                    validateApk(apkFile)
                    null
                } catch (error: IOException) {
                    apkFile.delete()
                    error.message ?: "安装包无效，请重新下载"
                }
            }
        }
        if (validationError != null) return InstallResult.Failed(validationError)
        if (!canInstallPackages()) return InstallResult.NeedsUnknownSourcesPermission
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            InstallResult.Started
        } catch (_: Exception) {
            InstallResult.Failed("无法调起系统安装器")
        }
    }

    private fun isManagedApk(file: File): Boolean =
        file.parentFile == updatesDir && file.extension == "apk" && ApkDownloader.managedName.matches(file.name)

    private fun validateApk(file: File) {
        val info = try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        } catch (_: RuntimeException) {
            null
        } ?: throw UpdateRequestException("安装包无效，请重新下载")
        validateUpdateIdentity(info.packageName, PackageInfoCompat.getLongVersionCode(info))
    }

    companion object {
        val REPOSITORY_URL: String
            get() = "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}"
    }
}

internal fun validateUpdateIdentity(packageName: String, versionCode: Long) {
    if (packageName != BuildConfig.APPLICATION_ID) throw UpdateRequestException("安装包不是超级轮盘")
    if (versionCode <= BuildConfig.VERSION_CODE) throw UpdateRequestException("安装包版本不高于当前版本")
}
