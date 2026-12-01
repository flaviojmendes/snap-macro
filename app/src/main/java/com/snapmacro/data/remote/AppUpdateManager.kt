package com.snapmacro.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@Serializable
private data class GitHubReleaseResponse(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String? = null,
    val digest: String? = null,
)

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val htmlUrl: String,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String) : AppUpdateState
    data class Available(val info: AppUpdateInfo) : AppUpdateState
    data class Downloading(
        val info: AppUpdateInfo,
        val progressFraction: Float?,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateState
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkFile: File,
    ) : AppUpdateState
    data class Error(
        val message: String,
        val info: AppUpdateInfo? = null,
    ) : AppUpdateState
}

object SemVerComparator {

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    fun parseNumericParts(raw: String): List<Int>? {
        val core = normalizeVersion(raw)
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (core.isBlank()) return null
        val parts = core.split('.').map { it.toIntOrNull() ?: return null }
        return parts.takeIf { it.isNotEmpty() }
    }

    fun isNewer(remoteTagOrVersion: String, currentVersion: String): Boolean {
        val remote = parseNumericParts(remoteTagOrVersion) ?: return false
        val current = parseNumericParts(currentVersion) ?: return false
        val maxLen = maxOf(remote.size, current.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}

class AppUpdateManager(
    private val httpClient: OkHttpClient,
    private val updatesDir: File,
    private val currentVersionName: String,
    private val latestReleaseApiUrl: String = DEFAULT_LATEST_RELEASE_URL,
    private val json: Json = OpenAiNutritionService.defaultJson,
    private val autoCheckIntervalMs: Long = DEFAULT_AUTO_CHECK_INTERVAL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    @Volatile
    private var lastAutoCheckAtMs: Long = 0L

    @Volatile
    private var dismissedTag: String? = null

    suspend fun checkForUpdate(force: Boolean = false) {
        val current = _state.value
        if (current is AppUpdateState.Checking || current is AppUpdateState.Downloading) return

        val now = clockMs()
        if (!force && lastAutoCheckAtMs > 0L && (now - lastAutoCheckAtMs) < autoCheckIntervalMs) {
            return
        }

        if (force) {
            dismissedTag = null
            _state.value = AppUpdateState.Checking
        }
        lastAutoCheckAtMs = now

        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(latestReleaseApiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "BiteLog/$currentVersionName")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (force) {
                            _state.value = AppUpdateState.Error(
                                message = "Could not check GitHub Releases (HTTP ${response.code}).",
                            )
                        }
                        return@withContext
                    }

                    val release = runCatching {
                        json.decodeFromString(GitHubReleaseResponse.serializer(), rawBody)
                    }.getOrElse { ex ->
                        if (force) {
                            _state.value = AppUpdateState.Error(
                                message = "Failed to parse release metadata: ${ex.message}",
                            )
                        }
                        return@withContext
                    }

                    if (release.draft || release.prerelease || release.tagName.isBlank()) {
                        if (force) {
                            _state.value = AppUpdateState.UpToDate(currentVersionName)
                        }
                        return@withContext
                    }

                    val apkAsset = release.assets.firstOrNull {
                        it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
                    }
                    if (apkAsset == null || !SemVerComparator.isNewer(release.tagName, currentVersionName)) {
                        if (force) {
                            _state.value = AppUpdateState.UpToDate(currentVersionName)
                        } else if (_state.value is AppUpdateState.Available) {
                            _state.value = AppUpdateState.Idle
                        }
                        return@withContext
                    }

                    if (!force && dismissedTag == release.tagName) {
                        return@withContext
                    }

                    val expectedSha256 = apkAsset.digest
                        ?.trim()
                        ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.lowercase()
                        ?.takeIf { it.length == 64 }

                    val info = AppUpdateInfo(
                        versionName = SemVerComparator.normalizeVersion(release.tagName),
                        tagName = release.tagName,
                        title = release.name?.takeIf { it.isNotBlank() } ?: "BiteLog ${release.tagName}",
                        releaseNotes = release.body?.trim().orEmpty(),
                        apkDownloadUrl = apkAsset.browserDownloadUrl,
                        apkFileName = apkAsset.name,
                        apkSizeBytes = apkAsset.size,
                        expectedSha256 = expectedSha256,
                        htmlUrl = release.htmlUrl,
                    )

                    _state.value = AppUpdateState.Available(info)
                }
            } catch (ex: Exception) {
                if (force) {
                    _state.value = AppUpdateState.Error(
                        message = ex.message ?: "Network error while checking for updates.",
                    )
                }
            }
        }
    }

    suspend fun downloadUpdate(info: AppUpdateInfo) {
        if (_state.value is AppUpdateState.Downloading) return

        _state.value = AppUpdateState.Downloading(
            info = info,
            progressFraction = 0f,
            downloadedBytes = 0L,
            totalBytes = info.apkSizeBytes,
        )

        withContext(Dispatchers.IO) {
            var targetFile: File? = null
            try {
                if (!updatesDir.exists()) {
                    updatesDir.mkdirs()
                }
                // Clean up older downloaded APKs
                updatesDir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
                    ?.forEach { it.delete() }

                val safeName = info.apkFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val outFile = File(updatesDir, safeName)
                targetFile = outFile

                val request = Request.Builder()
                    .url(info.apkDownloadUrl)
                    .header("User-Agent", "BiteLog/$currentVersionName")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        _state.value = AppUpdateState.Error(
                            message = "Download failed (HTTP ${response.code}).",
                            info = info,
                        )
                        return@withContext
                    }

                    val body = response.body ?: run {
                        _state.value = AppUpdateState.Error(
                            message = "Empty APK download response.",
                            info = info,
                        )
                        return@withContext
                    }

                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    var lastEmitAt = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitAt >= 120L) {
                                    lastEmitAt = now
                                    val fraction = if (totalBytes > 0L) {
                                        (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                    _state.value = AppUpdateState.Downloading(
                                        info = info,
                                        progressFraction = fraction,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    val expected = info.expectedSha256
                    if (!expected.isNullOrBlank() && !actualSha256.equals(expected, ignoreCase = true)) {
                        outFile.delete()
                        _state.value = AppUpdateState.Error(
                            message = "Downloaded APK failed SHA-256 integrity verification.",
                            info = info,
                        )
                        return@withContext
                    }

                    _state.value = AppUpdateState.ReadyToInstall(info = info, apkFile = outFile)
                }
            } catch (ex: Exception) {
                targetFile?.delete()
                _state.value = AppUpdateState.Error(
                    message = ex.message ?: "Failed to download update.",
                    info = info,
                )
            }
        }
    }

    fun dismissCurrentPrompt() {
        val current = _state.value
        val tag = when (current) {
            is AppUpdateState.Available -> current.info.tagName
            is AppUpdateState.ReadyToInstall -> current.info.tagName
            is AppUpdateState.Error -> current.info?.tagName
            else -> null
        }
        if (tag != null) {
            dismissedTag = tag
        }
        _state.value = AppUpdateState.Idle
    }

    companion object {
        const val DEFAULT_LATEST_RELEASE_URL =
            "https://api.github.com/repos/flaviojmendes/snap-macro/releases/latest"
        private const val DEFAULT_AUTO_CHECK_INTERVAL_MS = 4L * 60L * 60L * 1000L
    }
}
