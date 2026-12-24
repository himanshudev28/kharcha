package com.kharcha.app.update

import com.kharcha.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A published release. CI tags it "v1.0.N" and builds it with versionCode 1 + N. */
data class UpdateInfo(
    val build: Int,
    val notes: String,
    val url: String,
    val size: Long,
    /** Lower-case hex from GitHub's asset digest; a release without one is never offered. */
    val sha256: String,
) {
    val version: String get() = "1.0.$build"
    val isNewer: Boolean get() = isNewerBuild(build, BuildConfig.VERSION_CODE)
}

fun buildFromTag(tag: String): Int? = Regex("""v1\.0\.(\d{1,9})""").matchEntire(tag)?.groupValues?.get(1)?.toInt()

/** "sha256:<64 hex>" → the lower-case hex, anything else → null. */
fun sha256FromDigest(digest: String): String? =
    Regex("""sha256:([0-9a-fA-F]{64})""").matchEntire(digest)?.groupValues?.get(1)?.lowercase()

fun isNewerBuild(build: Int, installedVersionCode: Int): Boolean = 1 + build > installedVersionCode

sealed interface CheckResult {
    data class Available(val info: UpdateInfo) : CheckResult
    data object UpToDate : CheckResult
    data class Error(val msg: String) : CheckResult
}

/** The only request the app makes on its own: GitHub's public latest-release record. Nothing about the user is sent. */
object UpdateChecker {
    const val USER_AGENT = "Kharcha-Android"
    const val TIMEOUT_MS = 15_000

    suspend fun check(): CheckResult = withContext(Dispatchers.IO) {
        // Debug builds have a different applicationId, so a release APK can't update them.
        if (BuildConfig.DEBUG) return@withContext CheckResult.Error("Updates are off in debug builds")
        try {
            val conn = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", USER_AGENT)
                when (val code = conn.responseCode) {
                    200 -> parse(conn.inputStream.bufferedReader().use { it.readText() })
                    404 -> CheckResult.UpToDate // nothing published yet
                    403, 429 -> CheckResult.Error("GitHub is busy. Try again in an hour.")
                    else -> CheckResult.Error("GitHub replied with error $code")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            CheckResult.Error("Couldn't reach GitHub. Check your connection.")
        } catch (_: Exception) {
            CheckResult.Error("Couldn't read the release details")
        }
    }

    private fun parse(body: String): CheckResult {
        val json = JSONObject(body)
        val build = buildFromTag(json.getString("tag_name")) ?: return CheckResult.Error("Unknown release version")
        if (!isNewerBuild(build, BuildConfig.VERSION_CODE)) return CheckResult.UpToDate
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") }
            ?: return CheckResult.Error("The latest release has no APK yet")
        val url = apk.getString("browser_download_url")
        if (!url.startsWith("https://")) return CheckResult.Error("Unsafe download link")
        val sha256 = sha256FromDigest(apk.optString("digest"))
            ?: return CheckResult.Error("This release can't be verified — not installing")
        return CheckResult.Available(
            UpdateInfo(
                build = build,
                notes = if (json.isNull("body")) "" else json.optString("body").trim().take(2_000),
                url = url,
                size = apk.optLong("size"),
                sha256 = sha256,
            ),
        )
    }
}
