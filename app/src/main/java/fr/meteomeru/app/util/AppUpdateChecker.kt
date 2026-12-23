package fr.meteomeru.app.util

import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.model.AppVersionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val ALLOWED_APK_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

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
        val parsed = raw?.trim()?.toHttpUrlOrNull() ?: return DEFAULT_RELEASES_PAGE_URL
        if (!parsed.isHttps || parsed.port != 443) return DEFAULT_RELEASES_PAGE_URL
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return DEFAULT_RELEASES_PAGE_URL
        if (!parsed.host.equals("github.com", ignoreCase = true)) return DEFAULT_RELEASES_PAGE_URL
        if (!parsed.encodedPath.startsWith("/Amine2772/Meteo/releases/")) return DEFAULT_RELEASES_PAGE_URL
        return parsed.toString()
    }

    internal fun sanitizeApkDownloadUrl(raw: String?): String? {
        val parsed = raw?.trim()?.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || parsed.port != 443) return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        val host = parsed.host.lowercase()
        if (host !in ALLOWED_APK_HOSTS) return null
        if (host == "github.com" && !parsed.encodedPath.startsWith("/Amine2772/Meteo/releases/download/")) {
            return null
        }
        return parsed.toString()
    }

    internal fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val withoutBuild = raw.trim().removePrefix("v").removePrefix("V").substringBefore("+")
        val cleaned = withoutBuild.substringBefore("-")
        val parts = cleaned.split(".")
        if (parts.size < 2 || parts.size > 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return Triple(major, minor, patch)
    }

    internal fun isPrereleaseTag(raw: String): Boolean {
        val withoutBuild = raw.trim().removePrefix("v").removePrefix("V").substringBefore("+")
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
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MeteoMeru/$currentVersion (Android)")
                .build()

            NetworkClient.okHttpClient.newCall(request).let { call ->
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
                if (tagName.isBlank()) return@withContext UpdateCheckResult.Error
                val htmlUrl = sanitizeReleaseUrl(json.optString("html_url"))

                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val validated = sanitizeApkDownloadUrl(asset.optString("browser_download_url"))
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
