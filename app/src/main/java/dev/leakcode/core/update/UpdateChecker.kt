package dev.leakcode.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

data class UpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseUrl: String,
    val notes: String,
    val publishedAt: String,
    val apkUrl: String?,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val info: UpdateInfo) : UpdateCheckResult
    data class UpToDate(val info: UpdateInfo) : UpdateCheckResult
    data class Failure(val message: String) : UpdateCheckResult
}

/**
 * Checks LeakCode's own public GitHub release feed for a newer version. It
 * never downloads or installs an APK automatically; the user opens the release
 * page and verifies the asset from GitHub.
 */
object UpdateChecker {
    const val RELEASES_API = "https://api.github.com/repos/larplaw/LeakCode/releases/latest"
    const val RELEASES_PAGE = "https://github.com/larplaw/LeakCode/releases/latest"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Compares dotted numeric versions, ignoring a leading v and build suffix. */
    fun compareVersions(left: String, right: String): Int {
        val a = numericParts(left)
        val b = numericParts(right)
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean {
        if (current.isBlank()) return candidate.isNotBlank()
        if (candidate.isBlank()) return false
        return compareVersions(candidate, current) > 0
    }

    private fun numericParts(version: String): List<Int> {
        val clean = version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        return clean.split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    fun parseRelease(body: String, currentVersion: String): UpdateInfo? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val tag = root.string("tag_name")?.trim().orEmpty()
        val latest = tag.removePrefix("v").removePrefix("V")
        if (latest.isBlank()) return null
        val url = root.string("html_url")?.trim().orEmpty().ifBlank { RELEASES_PAGE }
        val assets = root["assets"] as? kotlinx.serialization.json.JsonArray
        val apk = assets?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { asset ->
                val name = asset.string("name").orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            }
            ?.string("browser_download_url")
        return UpdateInfo(
            currentVersion = currentVersion.trim().removePrefix("v"),
            latestVersion = latest,
            releaseUrl = url,
            notes = root.string("body").orEmpty(),
            publishedAt = root.string("published_at").orEmpty(),
            apkUrl = apk,
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    suspend fun check(
        client: OkHttpClient,
        currentVersion: String,
        apiUrl: String = RELEASES_API,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LeakCode-UpdateCheck")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Failure(
                        "GitHub returned HTTP ${response.code}",
                    )
                }
                val info = parseRelease(body, currentVersion)
                    ?: return@withContext UpdateCheckResult.Failure("Could not parse the release feed")
                if (isNewer(info.latestVersion, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(info)
                }
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Failure(t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName)
        }
    }
}
