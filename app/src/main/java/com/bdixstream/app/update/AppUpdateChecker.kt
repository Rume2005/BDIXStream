package com.bdixstream.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

sealed class UpdateCheckResult {
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val releasePageUrl: String
    ) : UpdateCheckResult()

    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val apkDownloadUrl: String?,
        val releasePageUrl: String
    ) : UpdateCheckResult()

    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Checks GitHub Releases for `Rume2005/Streamer` and extracts direct APK download URLs
 * from either GitHub Release assets or release notes (`apk-releases` direct link).
 */
class AppUpdateChecker(private val httpClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Streamer-Android/$currentVersion")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error(
                        "Unable to reach GitHub Releases (HTTP ${resp.code}). Check your internet connection."
                    )
                }
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) {
                    return@withContext UpdateCheckResult.Error("Empty response from GitHub Releases.")
                }

                val root = json.parseToJsonElement(raw) as? JsonObject
                    ?: return@withContext UpdateCheckResult.Error("Invalid GitHub Releases JSON.")

                val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (tagName.isBlank()) {
                    return@withContext UpdateCheckResult.Error("No release tag found on GitHub.")
                }
                val releaseName = root["name"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { tagName } ?: tagName
                val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.ifBlank { RELEASES_PAGE_URL } ?: RELEASES_PAGE_URL
                val body = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()

                val assetApkUrl = (root["assets"] as? JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    ?.mapNotNull { it["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim() }
                    ?.firstOrNull { it.endsWith(".apk", ignoreCase = true) }

                val apkUrl = assetApkUrl ?: extractApkUrlFromBody(body)

                if (compareSemVer(tagName, currentVersion) > 0) {
                    UpdateCheckResult.UpdateAvailable(
                        currentVersion = normalizeVersion(currentVersion),
                        latestVersion = normalizeVersion(tagName),
                        releaseName = releaseName,
                        releaseNotes = summarizeReleaseNotes(body),
                        apkDownloadUrl = apkUrl,
                        releasePageUrl = htmlUrl
                    )
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersion = normalizeVersion(currentVersion),
                        latestVersion = normalizeVersion(tagName),
                        releasePageUrl = htmlUrl
                    )
                }
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error(
                t.message?.takeIf { it.isNotBlank() }
                    ?: "Failed to check GitHub for updates. Check your internet connection."
            )
        }
    }

    companion object {
        const val GITHUB_REPO = "Rume2005/Streamer"
        const val REPOSITORY_URL = "https://github.com/$GITHUB_REPO"
        const val RELEASES_PAGE_URL = "$REPOSITORY_URL/releases"
        const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"

        private val APK_URL_REGEX = Regex("""https://github\.com/[^\s)"'<>]+\.apk""", RegexOption.IGNORE_CASE)

        fun normalizeVersion(version: String): String =
            version.trim().removePrefix("v").removePrefix("V")

        /**
         * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
         */
        fun compareSemVer(latest: String, current: String): Int {
            val a = parseVersionParts(latest)
            val b = parseVersionParts(current)
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val va = a.getOrElse(i) { 0 }
                val vb = b.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val cleaned = normalizeVersion(raw).substringBefore('-')
            return cleaned.split('.').map { part ->
                part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
        }

        fun extractApkUrlFromBody(body: String): String? =
            APK_URL_REGEX.find(body)?.value

        private fun summarizeReleaseNotes(body: String): String {
            val trimmed = body.trim()
            if (trimmed.isBlank()) return "New release available on GitHub."
            val cleanLines = trimmed.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("http") && !it.startsWith("[Download") }
                .take(8)
            val joined = cleanLines.joinToString("\n").ifBlank { trimmed }
            return if (joined.length > 480) joined.take(477) + "..." else joined
        }
    }
}
