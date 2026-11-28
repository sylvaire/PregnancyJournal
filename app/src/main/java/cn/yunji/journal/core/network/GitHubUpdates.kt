package cn.yunji.journal.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal object GitHubUpdates {
    const val releasesPage = "https://github.com/sylvaire/PregnancyJournal/releases"
    private const val endpoint = "https://api.github.com/repos/sylvaire/PregnancyJournal/releases/latest"
    private val versionPattern = Regex("""v?([0-9]+)\.([0-9]+)\.([0-9]+)""")
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    data class Update(val version: String, val downloadUrl: String?)

    suspend fun check(currentVersion: String): Update? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub release check: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Missing GitHub release response")
            parseRelease(body.string(), currentVersion)
        }
    }

    fun parseRelease(body: String, currentVersion: String): Update? {
        val release = JSONObject(body)
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
        val tag = release.getString("tag_name")
        val remote = versionParts(tag)
        val current = versionParts(currentVersion.substringBefore('-'))
        val difference = remote.zip(current).firstOrNull { (published, installed) -> published != installed }
        if (difference == null || difference.first < difference.second) return null

        val assets = release.getJSONArray("assets")
        val fileName = "PregnancyJournal-$tag-app-release.apk"
        val download = "$releasesPage/download/$tag/$fileName"
        val available = (0 until assets.length()).any { index ->
            val asset = assets.getJSONObject(index)
            asset.optString("name") == fileName && asset.optString("state") == "uploaded" &&
                asset.optLong("size") > 0 && asset.optString("browser_download_url") == download
        }
        return Update(tag.removePrefix("v"), download.takeIf { available })
    }

    private fun versionParts(version: String): List<Int> =
        requireNotNull(versionPattern.matchEntire(version)) { "Invalid version" }
            .groupValues.drop(1).map(String::toInt)
}
