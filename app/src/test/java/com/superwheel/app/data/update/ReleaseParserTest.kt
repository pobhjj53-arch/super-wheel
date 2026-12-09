package com.superwheel.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseParserTest {
    @Test
    fun prefersOfficialApkOverEarlierGenericAssets() {
        val release = ReleaseParser.parseLatestRelease("""
            {"tag_name":"v1.2.0","assets":[
              {"name":"generic.apk","browser_download_url":"https://github.com/generic.apk","size":3},
              {"name":"SuperWheel-v1.2.0.apk","browser_download_url":"https://github.com/SuperWheel-v1.2.0.apk","size":42}
            ]}
        """.trimIndent())
        assertEquals("SuperWheel-v1.2.0.apk", release?.apkName)
        assertEquals(42L, release?.apkSizeBytes)
    }
    @Test
    fun parsesReleaseAndSelectsFirstApkAsset() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "name": "超级轮盘 v1.1.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/pobhjj53-arch/super-wheel/releases/tag/v1.1.0",
              "body": "1. 原生桌面入口优化\n2. 性能提升",
              "assets": [
                {
                  "name": "checksums.sha256",
                  "size": 256,
                  "browser_download_url": "https://github.com/pobhjj53-arch/super-wheel/releases/download/v1.1.0/checksums.sha256"
                },
                {
                  "name": "super-wheel-v1.1.0.apk",
                  "size": 4512000,
                  "browser_download_url": "https://github.com/pobhjj53-arch/super-wheel/releases/download/v1.1.0/super-wheel-v1.1.0.apk"
                },
                {
                  "name": "super-wheel-v1.1.0-debug.apk",
                  "size": 5200000,
                  "browser_download_url": "https://github.com/pobhjj53-arch/super-wheel/releases/download/v1.1.0/super-wheel-v1.1.0-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val release = ReleaseParser.parseLatestRelease(json)
        assertNotNull(release)
        requireNotNull(release)
        assertEquals("v1.1.0", release.tagName)
        assertEquals("超级轮盘 v1.1.0", release.name)
        assertEquals("1. 原生桌面入口优化\n2. 性能提升", release.body)
        assertEquals("https://github.com/pobhjj53-arch/super-wheel/releases/tag/v1.1.0", release.htmlUrl)
        assertEquals("super-wheel-v1.1.0.apk", release.apkName)
        assertEquals(
            "https://github.com/pobhjj53-arch/super-wheel/releases/download/v1.1.0/super-wheel-v1.1.0.apk",
            release.apkUrl
        )
        assertEquals(4512000L, release.apkSizeBytes)
    }

    @Test
    fun handlesReleaseWithoutApkAssetAndFallsBackNameToTag() {
        val json = """
            {
              "tag_name": "v1.0.2",
              "name": "",
              "draft": false,
              "html_url": "https://github.com/pobhjj53-arch/super-wheel/releases/tag/v1.0.2",
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 120,
                  "browser_download_url": "https://example.com/notes.txt"
                }
              ]
            }
        """.trimIndent()

        val release = ReleaseParser.parseLatestRelease(json)
        assertNotNull(release)
        requireNotNull(release)
        assertEquals("v1.0.2", release.tagName)
        assertEquals("v1.0.2", release.name)
        assertNull(release.apkUrl)
        assertNull(release.apkName)
        assertEquals(0L, release.apkSizeBytes)
    }

    @Test
    fun matchesApkExtensionCaseInsensitivelyAndSkipsDraftsOrInvalidJson() {
        val uppercaseApk = """
            {
              "tag_name": "v1.2.0",
              "assets": [
                {
                  "name": "SuperWheel.APK",
                  "size": 1024,
                  "browser_download_url": "https://example.com/SuperWheel.APK"
                }
              ]
            }
        """.trimIndent()
        val parsed = ReleaseParser.parseLatestRelease(uppercaseApk)
        assertNotNull(parsed)
        assertEquals("SuperWheel.APK", parsed?.apkName)

        assertNull(ReleaseParser.parseLatestRelease("""{"tag_name":"v1.3.0","draft":true}"""))
        assertNull(ReleaseParser.parseLatestRelease("""{"name":"no tag"}"""))
        assertNull(ReleaseParser.parseLatestRelease("""not valid json"""))
    }
}
