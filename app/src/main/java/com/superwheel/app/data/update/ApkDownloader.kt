package com.superwheel.app.data.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.util.UUID
import kotlin.coroutines.coroutineContext

internal class ApkDownloader(
    private val directory: File,
    private val connect: suspend (String) -> HttpURLConnection,
    private val validate: (File) -> Unit
) {
    suspend fun download(
        release: ReleaseInfo, downloadId: UUID, onProgress: (UUID, Int) -> Unit
    ): Result<File> {
        val url = release.apkUrl ?: return Result.failure(IOException("该版本未提供 APK 安装包"))
        val temporary = File(directory, "update-$downloadId.tmp")
        val archive = File(directory, "update-$downloadId.apk")
        return try {
            withContext(Dispatchers.IO) {
                downloadLock.withLock {
                    try {
                        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建更新目录")
                        cleanExpiredArchives()
                        val connection = connect(url)
                        try {
                            if (connection.responseCode != 200) throw GitHubHttp.failure(connection, "下载失败")
                            val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                            var bytes = 0L
                            var progress = 0
                            onProgress(downloadId, progress)
                            connection.inputStream.use { input ->
                                temporary.outputStream().buffered().use { output ->
                                    val buffer = ByteArray(16 * 1024)
                                    while (true) {
                                        coroutineContext.ensureActive()
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        bytes += read
                                        if (total > 0) {
                                            val next = ((bytes.toDouble() / total) * 100).toInt().coerceIn(0, 99)
                                            if (next != progress) {
                                                progress = next
                                                onProgress(downloadId, progress)
                                            }
                                        }
                                    }
                                }
                            }
                            coroutineContext.ensureActive()
                            if (total > 0 && bytes != total) throw IOException("安装包下载不完整，请重新下载")
                            if (!temporary.renameTo(archive)) throw IOException("无法保存安装包")
                            validate(archive)
                            coroutineContext.ensureActive()
                            onProgress(downloadId, 100)
                            Result.success(archive)
                        } finally {
                            connection.disconnect()
                        }
                    } catch (error: CancellationException) {
                        archive.delete()
                        throw error
                    } catch (error: Exception) {
                        archive.delete()
                        Result.failure(error)
                    } finally {
                        temporary.delete()
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // Cancellation can also arrive while the completed result is dispatched back to main.
            withContext(NonCancellable + Dispatchers.IO) { archive.delete() }
            throw cancelled
        }
    }

    private fun cleanExpiredArchives() {
        val cutoff = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L
        directory.listFiles()?.forEach { file ->
            if (file.isFile && managedName.matches(file.name) && file.lastModified() < cutoff) file.delete()
        }
    }

    companion object {
        private val downloadLock = Mutex()
        internal val managedName = Regex("update-[0-9a-f-]{36}\\.(apk|tmp)")
    }
}
