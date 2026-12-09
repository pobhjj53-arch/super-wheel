package com.superwheel.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.superwheel.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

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
    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val apiUrl = "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SuperWheel-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = connection.responseCode
            when (code) {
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
                else -> UpdateCheckResult.Error("服务器返回状态码 $code")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            UpdateCheckResult.Error("网络连接失败，请检查网络后重试")
        } catch (_: Exception) {
            UpdateCheckResult.Error("检查更新失败，请稍后重试")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun downloadApk(
        release: ReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val apkUrl = release.apkUrl
            ?: return@withContext Result.failure(IllegalStateException("该版本未提供 APK 安装包"))

        val dir = updatesDir
        cleanupOldUpdates(dir)

        val safeName = sanitizeFileName(release.apkName ?: "super-wheel-${release.tagName}.apk")
        val targetFile = File(dir, safeName)
        val tempFile = File(dir, "$safeName.tmp")

        var connection: HttpURLConnection? = null
        try {
            connection = openWithRedirects(apkUrl)
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IOException("下载失败（HTTP $code）"))
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastPercent = -1
            onProgress(0)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val percent = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(100)
            Result.success(targetFile)
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun installApk(apkFile: File): InstallResult {
        if (!apkFile.exists()) {
            return InstallResult.Failed("安装包文件不存在，请重新下载")
        }
        if (!canInstallPackages()) {
            return InstallResult.NeedsUnknownSourcesPermission
        }
        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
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

    private fun openWithRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", "SuperWheel-Android/${BuildConfig.VERSION_NAME}")
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("重定向地址无效")
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("重定向次数过多")
    }

    private fun cleanupOldUpdates(dir: File) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
    }

    companion object {
        private const val TIMEOUT_MS = 10_000
        val REPOSITORY_URL: String
            get() = "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}"
    }
}
