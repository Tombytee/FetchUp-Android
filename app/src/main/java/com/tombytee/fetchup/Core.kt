package com.tombytee.fetchup

import android.os.Build
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

const val OWN_REPO = "Tombytee/FetchUp-Android"

data class Asset(val id: Long, val name: String, val url: String, val size: Long, val count: Int, val sha: String?)
data class Release(val tag: String, val notes: String, val pre: Boolean, val date: String, val assets: List<Asset>)

fun parseRepo(input: String): String? {
    val path = input.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("github.com/")
    val p = path.split('/', '?', '#').filter { it.isNotBlank() }
    if (p.size < 2) return null
    return "${p[0]}/${p[1].removeSuffix(".git")}".takeIf { Regex("[A-Za-z0-9-]+/[\\w.-]+").matches(it) }
}

fun fetchText(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    c.setRequestProperty("User-Agent", "FetchUp")
    if ("api.github.com" in url) c.setRequestProperty("Accept", "application/vnd.github+json")
    try {
        when (val code = c.responseCode) {
            200 -> return c.inputStream.bufferedReader().use { it.readText() }
            404 -> error("Repository not found. Check the name and that it is public.")
            403, 429 -> error("GitHub rate limit reached. Try again later.")
            else -> error("GitHub request failed (HTTP $code)")
        }
    } catch (e: java.io.IOException) {
        error("Could not reach GitHub. Check your internet connection.")
    } finally { c.disconnect() }
}

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

fun releases(repo: String): List<Release> =
    JSONArray(fetchText("https://api.github.com/repos/$repo/releases?per_page=30")).objects()
        .filter { !it.optBoolean("draft") }
        .map { r ->
            Release(r.getString("tag_name"), if (r.isNull("body")) "" else r.optString("body"),
                r.optBoolean("prerelease"), r.optString("published_at").take(10),
                r.getJSONArray("assets").objects().map { a ->
                    Asset(a.getLong("id"), a.getString("name"), a.getString("browser_download_url"),
                        a.getLong("size"), a.optInt("download_count"),
                        a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
                })
        }

fun abiOf(name: String): String? {
    val n = name.lowercase()
    return when {
        "arm64" in n || "aarch64" in n -> "arm64-v8a"
        "armeabi" in n || "armv7" in n || "arm32" in n || Regex("[-_.]arm[-_.]").containsMatchIn(n) -> "armeabi-v7a"
        "x86_64" in n || "x86-64" in n || "x64" in n -> "x86_64"
        "x86" in n -> "x86"
        "universal" in n -> "universal"
        else -> null
    }
}

/** Higher is better; non-APK files score 0. */
fun score(name: String): Int {
    if (!name.endsWith(".apk", true)) return 0
    return when (val abi = abiOf(name)) {
        "universal" -> 80
        null -> 70
        else -> Build.SUPPORTED_ABIS.indexOf(abi).let { if (it < 0) 10 else 100 - it }
    }
}

fun sizeText(b: Long) = when {
    b >= 1L shl 30 -> "%.2f GB".format(b / 1073741824.0)
    b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
    else -> "${b / 1024} KB"
}

fun newer(remote: String, local: String): Boolean {
    fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(remote)
    val b = parts(local)
    for (i in 0 until maxOf(a.size, b.size)) {
        val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}

/** Returns null when up to date. An update without a published checksum is rejected. */
fun checkUpdate(): Pair<Release, Asset>? {
    val r = releases(OWN_REPO).firstOrNull { !it.pre } ?: return null
    if (!newer(r.tag, BuildConfig.VERSION_NAME)) return null
    val apk = r.assets.firstOrNull { it.name.endsWith(".apk") } ?: error("Update has no APK")
    val sums = r.assets.firstOrNull { it.name == "SHA256SUMS.txt" } ?: error("Update has no checksum file")
    val line = fetchText(sums.url).lines().firstOrNull { it.trim().endsWith(apk.name) } ?: error("Checksum missing for APK")
    return r to apk.copy(sha = line.trim().substringBefore(' '))
}
