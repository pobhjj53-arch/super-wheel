package com.superwheel.app.data.update

import com.superwheel.app.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class UpdateDownloadTest {
    @get:Rule val directory = TemporaryFolder()
    private val url = "https://github.com/release.apk"
    private val release = ReleaseInfo("v1.3.0", "", "", "", url, "SuperWheel-v1.3.0.apk", 3)

    @Test
    fun cancelledTransferFinishesCleanupBeforeImmediateRetryAndKeepsBothIdsDistinct(): Unit = runBlocking {
        val calls = AtomicInteger()
        val received = CompletableDeferred<Unit>()
        val releaseRead = CountDownLatch(1)
        val firstId = UUID.randomUUID()
        val secondId = UUID.randomUUID()
        val progress = mutableListOf<Pair<UUID, Int>>()
        val payload = byteArrayOf(4, 5, 6)
        val downloader = ApkDownloader(directory.root, {
            if (calls.getAndIncrement() == 0) {
                val stream = object : InputStream() {
                    override fun read() = error("Use block reads")
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        received.complete(Unit)
                        check(releaseRead.await(5, TimeUnit.SECONDS))
                        return -1
                    }
                }
                FakeConnection(URL(url), 200, content = stream)
            } else {
                assertFalse(directory.root.resolve("update-$firstId.tmp").exists())
                FakeConnection(URL(url), 200, content = payload.inputStream())
            }
        }, validate = {})
        val first = async { downloader.download(release, firstId) { id, percent -> progress += id to percent } }
        received.await()
        assertTrue(directory.root.resolve("update-$firstId.tmp").isFile)
        first.cancel()
        val second = async { downloader.download(release, secondId) { id, percent -> progress += id to percent } }
        releaseRead.countDown()
        first.cancelAndJoin()
        val archive = second.await().getOrThrow()
        assertEquals("update-$secondId.apk", archive.name)
        assertArrayEquals(payload, archive.readBytes())
        assertEquals(listOf(archive.name), directory.root.list()!!.toList())
        assertEquals(listOf(0), progress.filter { it.first == firstId }.map { it.second })
        assertEquals(listOf(0, 99, 100), progress.filter { it.first == secondId }.map { it.second })
    }

    @Test
    fun invalidArchiveIsDeletedBeforeSuccessCanBeReported(): Unit = runBlocking {
        val progress = mutableListOf<Int>()
        val downloader = ApkDownloader(directory.root, {
            FakeConnection(URL(url), 200, content = byteArrayOf(1, 2, 3).inputStream())
        }, validate = { validateUpdateIdentity("wrong.package", Long.MAX_VALUE) })
        val result = downloader.download(release, UUID.randomUUID()) { _, percent -> progress.add(percent) }
        assertTrue(result.isFailure)
        assertFalse(100 in progress)
        assertTrue(directory.root.list()!!.isEmpty())
    }

    @Test
    fun incompleteBodyIsDiscardedBeforeArchiveValidation(): Unit = runBlocking {
        val downloader = ApkDownloader(directory.root, {
            FakeConnection(URL(url), 200, content = byteArrayOf(1, 2).inputStream())
        }, validate = { error("Incomplete APK must not be parsed") })
        val result = downloader.download(release, UUID.randomUUID()) { _, _ -> }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("不完整"))
        assertTrue(directory.root.list()!!.isEmpty())
    }

    @Test
    fun validatesArchivePackageAndLongVersionCode() {
        assertThrows(IOException::class.java) { validateUpdateIdentity("other.app", Long.MAX_VALUE) }
        assertThrows(IOException::class.java) { validateUpdateIdentity(BuildConfig.APPLICATION_ID, BuildConfig.VERSION_CODE.toLong()) }
        assertThrows(IOException::class.java) { validateUpdateIdentity(BuildConfig.APPLICATION_ID, BuildConfig.VERSION_CODE - 1L) }
        validateUpdateIdentity(BuildConfig.APPLICATION_ID, Int.MAX_VALUE + 1L)
    }

    @Test
    fun followsExactlyFiveTrustedRedirectsAndClosesEachHop(): Unit = runBlocking {
        val connections = mutableListOf<FakeConnection>()
        val statuses = listOf(301, 302, 303, 307, 308, 200)
        val http = GitHubHttp { current ->
            val hop = connections.size
            val location = if (hop == 1) "https://release-assets.githubusercontent.com/release" else "/hop-$hop"
            FakeConnection(current, statuses[hop], headers = mapOf("Location" to location)).also { connections += it }
        }
        val final = http.open(url)
        assertEquals("release-assets.githubusercontent.com", final.url.host)
        assertEquals(6, connections.size)
        assertTrue(connections.none { it.instanceFollowRedirects })
        assertTrue(connections.dropLast(1).all { it.disconnected })
        assertFalse(connections.last().disconnected)
        final.disconnect()
    }

    @Test
    fun rejectsDowngradeUntrustedHostAndExcessRedirectsBeforeConnecting() {
        for (destination in listOf("http://github.com/file", "https://github.com.example.org/file",
            "https://fakegithubusercontent.com/file", "https://github.com@other.example/file")) {
            val connections = mutableListOf<FakeConnection>()
            val http = GitHubHttp { current ->
                FakeConnection(current, 302, headers = mapOf("Location" to destination)).also { connections += it }
            }
            assertThrows(IOException::class.java) { runBlocking { http.open(url) } }
            assertEquals(1, connections.size)
            assertTrue(connections.single().disconnected)
        }
        val calls = AtomicInteger()
        val looping = GitHubHttp { current ->
            calls.incrementAndGet()
            FakeConnection(current, 302, headers = mapOf("Location" to "/another"))
        }
        assertThrows(IOException::class.java) { runBlocking { looping.open(url) } }
        assertEquals(6, calls.get())
    }

    @Test
    fun distinguishesRateLimitedAndForbiddenResponses() {
        fun failure(status: Int, headers: Map<String, String> = emptyMap()) =
            GitHubHttp.failure(FakeConnection(URL(url), status, headers = headers), "下载失败").message.orEmpty()
        assertTrue(failure(403, mapOf("X-RateLimit-Remaining" to "0")).contains("请求限额"))
        assertTrue(failure(403).contains("拒绝访问"))
        assertTrue(failure(429).contains("过于频繁"))
    }

    private class FakeConnection(
        url: URL,
        private val status: Int,
        private val headers: Map<String, String> = emptyMap(),
        private val content: InputStream = byteArrayOf().inputStream()
    ) : HttpURLConnection(url) {
        var disconnected = false
            private set
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = headers[name]
        override fun getInputStream() = content
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun connect() = Unit
    }
}
