package com.snapmacro

import com.snapmacro.data.remote.AppUpdateManager
import com.snapmacro.data.remote.AppUpdateState
import com.snapmacro.data.remote.SemVerComparator
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class AppUpdateManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("bitelog_ota_test").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `semVerComparator compares semantic versions numerically`() {
        assertTrue(SemVerComparator.isNewer("v1.2.0", "1.1.0"))
        assertTrue(SemVerComparator.isNewer("v1.10.0", "1.2.0"))
        assertTrue(SemVerComparator.isNewer("2.0.0", "1.9.9"))
        assertFalse(SemVerComparator.isNewer("v1.2.0", "1.2.0"))
        assertFalse(SemVerComparator.isNewer("v1.1.9", "1.2.0"))
        assertFalse(SemVerComparator.isNewer("not-a-version", "1.2.0"))
    }

    @Test
    fun `checkForUpdate detects newer apk release downloads and verifies sha256`() = runTest {
        val fakeApkBytes = "PK\u0003\u0004fake-bitelog-apk-payload".toByteArray()
        val expectedSha256 = MessageDigest.getInstance("SHA-256")
            .digest(fakeApkBytes)
            .joinToString("") { "%02x".format(it) }

        val downloadUrl = server.url("/downloads/BiteLog-v1.3.0.apk").toString()
        val releaseJson = """
            {
              "tag_name": "v1.3.0",
              "name": "BiteLog v1.3.0",
              "body": "## Highlights\n- Faster capture",
              "html_url": "https://github.com/flaviojmendes/snap-macro/releases/tag/v1.3.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "BiteLog-v1.3.0.apk",
                  "browser_download_url": "$downloadUrl",
                  "size": ${fakeApkBytes.size},
                  "content_type": "application/vnd.android.package-archive",
                  "digest": "sha256:$expectedSha256"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(fakeApkBytes)),
        )

        val manager = AppUpdateManager(
            httpClient = OkHttpClient(),
            updatesDir = tempDir,
            currentVersionName = "1.2.0",
            latestReleaseApiUrl = server.url("/repos/flaviojmendes/snap-macro/releases/latest").toString(),
        )

        manager.checkForUpdate(force = true)
        val available = manager.state.value as AppUpdateState.Available
        assertEquals("v1.3.0", available.info.tagName)
        assertEquals("1.3.0", available.info.versionName)
        assertEquals(expectedSha256, available.info.expectedSha256)

        manager.downloadUpdate(available.info)
        val ready = manager.state.value as AppUpdateState.ReadyToInstall
        assertTrue(ready.apkFile.exists())
        assertEquals(fakeApkBytes.size.toLong(), ready.apkFile.length())
    }

    @Test
    fun `downloadUpdate rejects corrupted apk when sha256 mismatches`() = runTest {
        val downloadUrl = server.url("/downloads/BiteLog-v1.3.0.apk").toString()
        val wrongHash = "0".repeat(64)
        val releaseJson = """
            {
              "tag_name": "v1.3.0",
              "name": "BiteLog v1.3.0",
              "body": "Notes",
              "html_url": "https://github.com/flaviojmendes/snap-macro/releases/tag/v1.3.0",
              "assets": [
                {
                  "name": "BiteLog-v1.3.0.apk",
                  "browser_download_url": "$downloadUrl",
                  "size": 10,
                  "digest": "sha256:$wrongHash"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))
        server.enqueue(MockResponse().setResponseCode(200).setBody("tampered!!"))

        val manager = AppUpdateManager(
            httpClient = OkHttpClient(),
            updatesDir = tempDir,
            currentVersionName = "1.2.0",
            latestReleaseApiUrl = server.url("/latest").toString(),
        )

        manager.checkForUpdate(force = true)
        val available = manager.state.value as AppUpdateState.Available
        manager.downloadUpdate(available.info)

        val error = manager.state.value as AppUpdateState.Error
        assertTrue(error.message.contains("SHA-256"))
        assertEquals(0, tempDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `checkForUpdate reports UpToDate when remote matches current version`() = runTest {
        val releaseJson = """
            {
              "tag_name": "v1.2.0",
              "name": "BiteLog v1.2.0",
              "assets": [
                {
                  "name": "BiteLog-v1.2.0.apk",
                  "browser_download_url": "https://example.com/BiteLog-v1.2.0.apk",
                  "size": 1024
                }
              ]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))

        val manager = AppUpdateManager(
            httpClient = OkHttpClient(),
            updatesDir = tempDir,
            currentVersionName = "1.2.0",
            latestReleaseApiUrl = server.url("/latest").toString(),
        )

        manager.checkForUpdate(force = true)
        val state = manager.state.value as AppUpdateState.UpToDate
        assertEquals("1.2.0", state.currentVersion)
    }
}
