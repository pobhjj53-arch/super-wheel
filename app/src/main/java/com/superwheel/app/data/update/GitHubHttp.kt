package com.superwheel.app.data.update

import com.superwheel.app.BuildConfig
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

internal class UpdateRequestException(message: String) : IOException(message)

internal class GitHubHttp(
    private val connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    suspend fun open(initialUrl: String, accept: String? = null): HttpURLConnection {
        var url = URL(initialUrl)
        repeat(MAX_REDIRECTS + 1) { hop ->
            coroutineContext.ensureActive()
            if (!isTrusted(url)) throw UpdateRequestException("更新链接必须使用受信任的 GitHub HTTPS 地址")
            val connection = connect(url)
            var keepOpen = false
            try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("User-Agent", "SuperWheel-Android/${BuildConfig.VERSION_NAME}")
                if (accept != null) connection.setRequestProperty("Accept", accept)
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        if (hop == MAX_REDIRECTS) throw UpdateRequestException("重定向次数过多")
                        val location = connection.getHeaderField("Location")
                        if (location.isNullOrBlank()) throw UpdateRequestException("重定向地址无效")
                        url = URL(url, location)
                    }
                    else -> {
                        keepOpen = true
                        return connection
                    }
                }
            } finally {
                if (!keepOpen) connection.disconnect()
            }
        }
        error("Unreachable redirect state")
    }

    companion object {
        private const val MAX_REDIRECTS = 5

        private fun isTrusted(url: URL): Boolean {
            val host = url.host.lowercase(Locale.ROOT)
            return url.protocol.equals("https", ignoreCase = true) && url.userInfo == null &&
                (url.port == -1 || url.port == 443) &&
                (host == "github.com" || host.endsWith(".github.com") || host.endsWith(".githubusercontent.com"))
        }

        fun failure(connection: HttpURLConnection, action: String): UpdateRequestException {
            val code = connection.responseCode
            val message = when {
                code == 429 -> "GitHub 请求过于频繁（HTTP 429），请稍后重试"
                code == 403 && (connection.getHeaderField("X-RateLimit-Remaining") == "0" ||
                    connection.getHeaderField("Retry-After") != null) -> "已达到 GitHub 请求限额（HTTP 403），请稍后重试"
                code == 403 -> "GitHub 拒绝访问（HTTP 403），请稍后重试"
                else -> "$action（HTTP $code）"
            }
            return UpdateRequestException(message)
        }
    }
}
