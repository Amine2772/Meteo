package fr.meteomeru.app.util

import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.model.AppVersionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject

/**
 * Lightweight, privacy-friendly update checker querying the public GitHub Releases API
 * (`releases/latest`). No account, no tracking, zero background polling.
 */
object AppUpdateChecker {
    private const val RELEASES_LATEST_API_URL = "https://api.github.com/repos/Amine2772/Meteo/releases/latest"
    internal const val DEFAULT_RELEASES_PAGE_URL = "https://github.com/Amine2772/Meteo/releases/latest"
    private const val MAX_RESPONSE_BYTES = 256L * 1024L
    private const val MAX_TAG_LENGTH = 32
    private const val ALLOWED_APK_PATH_PREFIX = "/Amine2772/Meteo/releases/download/"
    private val SAFE_APK_FILENAME_REGEX = Regex("^[A-Za-z0-9._-]+\\.apk$")
    private val SAFE_TAG_SEGMENT_REGEX = Regex("^[A-Za-z0-9._-]+$")
    private val STRICT_RELEASE_TAG_REGEX = Regex("^v?\\d+\\.\\d+\\.\\d+$")

    private val updateCheckClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NetworkClient.okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    sealed class UpdateCheckResult {
        data class UpToDate(val latestTag: String) : UpdateCheckResult()
        data class UpdateAvailable(
            val latestTag: String,
            val releaseUrl: String,
            val apkDownloadUrl: String?
        ) : UpdateCheckResult()
        data object Error : UpdateCheckResult()
    }

    internal fun sanitizeReleaseUrl(raw: String?): String {
        val trimmed = raw?.trim() ?: return DEFAULT_RELEASES_PAGE_URL
        if (trimmed.contains("%2f", ignoreCase = true) || trimmed.contains("%5c", ignoreCase = true)) {
            return DEFAULT_RELEASES_PAGE_URL
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return DEFAULT_RELEASES_PAGE_URL
        if (!parsed.isHttps || parsed.port != 443) return DEFAULT_RELEASES_PAGE_URL
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return DEFAULT_RELEASES_PAGE_URL
        if (parsed.query != null || parsed.fragment != null) return DEFAULT_RELEASES_PAGE_URL
        if (!parsed.host.equals("github.com", ignoreCase = true)) return DEFAULT_RELEASES_PAGE_URL
        val encodedPath = parsed.encodedPath
        if (encodedPath.contains("%2f", ignoreCase = true) || encodedPath.contains("%5c", ignoreCase = true)) {
            return DEFAULT_RELEASES_PAGE_URL
        }
        val segments = parsed.pathSegments
        val isLatestPath = segments.size == 4 &&
            segments[0] == "Amine2772" &&
            segments[1] == "Meteo" &&
            segments[2] == "releases" &&
            segments[3] == "latest"
        val isValidTagPath = segments.size == 5 &&
            segments[0] == "Amine2772" &&
            segments[1] == "Meteo" &&
            segments[2] == "releases" &&
            segments[3] == "tag" &&
            segments[4].length <= MAX_TAG_LENGTH &&
            SAFE_TAG_SEGMENT_REGEX.matches(segments[4])
        if (!isLatestPath && !isValidTagPath) return DEFAULT_RELEASES_PAGE_URL
        return parsed.toString()
    }

    internal fun sanitizeApkDownloadUrl(raw: String?, expectedTag: String? = null): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.contains("%2f", ignoreCase = true) || trimmed.contains("%5c", ignoreCase = true)) {
            return null
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || parsed.port != 443) return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        if (parsed.query != null || parsed.fragment != null) return null
        if (parsed.host.lowercase() != "github.com") return null
        val path = parsed.encodedPath
        if (path.contains("%2f", ignoreCase = true) || path.contains("%5c", ignoreCase = true)) return null
        if (!path.startsWith(ALLOWED_APK_PATH_PREFIX)) return null
        val segments = parsed.pathSegments
        if (segments.size != 6) return null
        if (segments[0] != "Amine2772" || segments[1] != "Meteo" ||
            segments[2] != "releases" || segments[3] != "download"
        ) {
            return null
        }
        val tagSegment = segments[4]
        if (!SAFE_TAG_SEGMENT_REGEX.matches(tagSegment)) return null
        if (expectedTag != null && tagSegment != expectedTag.trim()) return null
        val filename = segments[5]
        if (filename == ".apk" || filename.contains("..") || !SAFE_APK_FILENAME_REGEX.matches(filename)) {
            return null
        }
        return parsed.toString()
    }

    private fun stripSingleLeadingV(raw: String): String =
        if (raw.startsWith('v') || raw.startsWith('V')) raw.substring(1) else raw

    internal fun isValidReleaseTag(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.length in 1..MAX_TAG_LENGTH && STRICT_RELEASE_TAG_REGEX.matches(trimmed)
    }

    internal fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 64) return null
        val withoutBuild = stripSingleLeadingV(trimmed).substringBefore("+")
        val cleaned = withoutBuild.substringBefore("-")
        val parts = cleaned.split(".")
        if (parts.size < 2 || parts.size > 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = if (parts.size == 3) (parts[2].toIntOrNull() ?: return null) else 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return Triple(major, minor, patch)
    }

    internal fun isPrereleaseTag(raw: String): Boolean {
        val withoutBuild = stripSingleLeadingV(raw.trim()).substringBefore("+")
        return withoutBuild.contains("-")
    }

    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        if (isPrereleaseTag(latestTag)) return false
        val latest = parseSemVer(latestTag) ?: return false
        val current = parseSemVer(currentVersion) ?: return false
        return when {
            latest.first != current.first -> latest.first > current.first
            latest.second != current.second -> latest.second > current.second
            else -> latest.third > current.third
        }
    }

    suspend fun checkLatestRelease(
        currentVersion: String = AppVersionInfo.currentVersionName
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(RELEASES_LATEST_API_URL)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MeteoMeru/$currentVersion (Android)")
                .build()

            updateCheckClient.newCall(request).let { call ->
                with(NetworkClient) { call.awaitResponse() }
            }.use { response ->
                if (!response.isSuccessful) return@withContext UpdateCheckResult.Error
                val body = NetworkClient.readResponseBodyBounded(response, MAX_RESPONSE_BYTES)
                    ?: return@withContext UpdateCheckResult.Error
                val json = JSONObject(body)
                if (json.optBoolean("prerelease", false) || json.optBoolean("draft", false)) {
                    return@withContext UpdateCheckResult.UpToDate(latestTag = currentVersion)
                }
                val tagName = json.optString("tag_name").trim()
                if (!isValidReleaseTag(tagName)) return@withContext UpdateCheckResult.Error
                val htmlUrl = sanitizeReleaseUrl(json.optString("html_url"))

                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val validated = sanitizeApkDownloadUrl(
                                raw = asset.optString("browser_download_url"),
                                expectedTag = tagName
                            )
                            if (validated != null) {
                                apkUrl = validated
                                break
                            }
                        }
                    }
                }

                if (isNewerVersion(tagName, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(
                        latestTag = tagName,
                        releaseUrl = htmlUrl,
                        apkDownloadUrl = apkUrl
                    )
                } else {
                    UpdateCheckResult.UpToDate(latestTag = tagName)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            UpdateCheckResult.Error
        }
    }
}
