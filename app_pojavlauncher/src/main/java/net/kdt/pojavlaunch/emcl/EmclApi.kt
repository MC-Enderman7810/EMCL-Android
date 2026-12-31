package net.kdt.pojavlaunch.emcl

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ModHit(
    val id: String,
    val slug: String,
    val title: String,
    val author: String,
    val description: String,
    val downloads: Long,
    val categories: List<String>
)

data class GameVersion(
    val id: String,
    val type: String,
    val releaseTime: String
)

private const val USER_AGENT = "EMCL-Android/1.4.0 (https://www.emcl.life)"
private const val EMCL_API = "https://api.emcl.life"
private const val EMCL_WWW = "https://www.emcl.life"

private suspend fun request(url: String): String = withContext(Dispatchers.IO) {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 20000
    conn.requestMethod = "GET"
    conn.setRequestProperty("User-Agent", USER_AGENT)
    conn.setRequestProperty("Accept", "application/json")
    try {
        val code = conn.responseCode
        if (code !in 200..299) {
            throw RuntimeException("HTTP $code")
        }
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

suspend fun searchMods(query: String, limit: Int = 20, offset: Int = 0): List<ModHit> {
    val q = URLEncoder.encode(query.ifBlank { "sodium" }, "UTF-8")
    val raw = request(
        "https://api.modrinth.com/v2/search?query=$q&limit=$limit&offset=$offset&index=relevance"
    )
    val root = JSONObject(raw)
    val hits = root.optJSONArray("hits") ?: JSONArray()
    val out = ArrayList<ModHit>(hits.length())
    for (i in 0 until hits.length()) {
        val o = hits.optJSONObject(i) ?: continue
        val categories = ArrayList<String>()
        val arr = o.optJSONArray("categories")
        if (arr != null) {
            for (j in 0 until minOf(arr.length(), 3)) {
                categories.add(arr.optString(j))
            }
        }
        out.add(
            ModHit(
                id = o.optString("project_id"),
                slug = o.optString("slug"),
                title = o.optString("title", "未命名"),
                author = o.optString("author", "未知作者"),
                description = o.optString("description", ""),
                downloads = o.optLong("downloads", 0),
                categories = categories
            )
        )
    }
    return out
}

suspend fun installMod(context: Context, hit: ModHit): File = withContext(Dispatchers.IO) {
    val versionsRaw = request("https://api.modrinth.com/v2/project/${hit.id}/version")
    val versions = JSONArray(versionsRaw)
    if (versions.length() == 0) {
        throw RuntimeException("没有可用版本")
    }
    var fileUrl = ""
    var fileName = ""
    for (i in 0 until versions.length()) {
        val v = versions.optJSONObject(i) ?: continue
        val files = v.optJSONArray("files") ?: continue
        for (j in 0 until files.length()) {
            val f = files.optJSONObject(j) ?: continue
            if (f.optBoolean("primary", false) || j == 0) {
                fileUrl = f.optString("url")
                fileName = f.optString("filename")
                if (fileUrl.isNotEmpty()) break
            }
        }
        if (fileUrl.isNotEmpty()) break
    }
    if (fileUrl.isEmpty()) throw RuntimeException("没有找到下载文件")
    if (fileName.isEmpty()) fileName = "${hit.slug}.jar"

    val dir = File(context.getExternalFilesDir(null), ".minecraft/mods")
    if (!dir.exists()) dir.mkdirs()
    val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    val target = File(dir, safeName)

    val conn = URL(fileUrl).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 60000
    conn.setRequestProperty("User-Agent", USER_AGENT)
    conn.instanceFollowRedirects = true
    try {
        if (conn.responseCode !in 200..299) throw RuntimeException("下载失败 HTTP ${conn.responseCode}")
        conn.inputStream.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
    } finally {
        conn.disconnect()
    }
    target
}

/**
 * Downloads Fabric API for the selected Minecraft version. Existing fabric-api*.jar files are skipped.
 * Mirrors the Windows launcher behaviour: one API jar inside the instance mods folder.
 */
suspend fun installFabricApi(context: Context, minecraftVersion: String): File = withContext(Dispatchers.IO) {
    val dir = File(context.getExternalFilesDir(null), ".minecraft/mods").apply { mkdirs() }
    val existing = dir.listFiles { f -> f.isFile && f.name.matches(Regex("fabric-api.*\\.jar", RegexOption.IGNORE_CASE)) }
    if (!existing.isNullOrEmpty()) return@withContext existing.first()

    val encodedGame = URLEncoder.encode("[\"$minecraftVersion\"]", "UTF-8")
    val encodedLoader = URLEncoder.encode("[\"fabric\"]", "UTF-8")
    val raw = request("https://api.modrinth.com/v2/project/fabric-api/version?game_versions=$encodedGame&loaders=$encodedLoader")
    val versions = JSONArray(raw)
    if (versions.length() == 0) throw RuntimeException("没有适配 $minecraftVersion 的 Fabric API")

    var fileUrl = ""
    var fileName = ""
    for (i in 0 until versions.length()) {
        val files = versions.optJSONObject(i)?.optJSONArray("files") ?: continue
        for (j in 0 until files.length()) {
            val f = files.optJSONObject(j) ?: continue
            if (f.optBoolean("primary", false) || j == 0) {
                fileUrl = f.optString("url")
                fileName = f.optString("filename")
                if (fileUrl.isNotEmpty()) break
            }
        }
        if (fileUrl.isNotEmpty()) break
    }
    if (fileUrl.isEmpty()) throw RuntimeException("Fabric API 没有可用下载文件")
    if (fileName.isEmpty()) fileName = "fabric-api.jar"
    val target = File(dir, fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
    val conn = URL(fileUrl).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 60000
    conn.instanceFollowRedirects = true
    conn.setRequestProperty("User-Agent", USER_AGENT)
    try {
        if (conn.responseCode !in 200..299) throw RuntimeException("Fabric API 下载失败 HTTP ${conn.responseCode}")
        conn.inputStream.use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
    } finally {
        conn.disconnect()
    }
    target
}

fun installedModFiles(context: Context): List<File> {
    val dir = File(context.getExternalFilesDir(null), ".minecraft/mods")
    return dir.listFiles { f -> f.isFile && (f.name.endsWith(".jar") || f.name.endsWith(".jar.disabled")) }
        ?.sortedBy { it.name } ?: emptyList()
}

suspend fun fetchGameVersions(): List<GameVersion> {
    // 新版优先直连 api.emcl.life；接口不可用时回退 BMCLAPI 镜像。
    val urls = listOf(
        "$EMCL_API/api/android/versions",
        "https://bmclapi2.bangbang93.com/mc/game/version_manifest_v2.json"
    )
    var last: Exception? = null
    var raw: String? = null
    for (u in urls) {
        try {
            raw = request(u)
            break
        } catch (e: Exception) {
            last = e
        }
    }
    if (raw == null) throw last ?: RuntimeException("版本清单加载失败")
    val versions = JSONObject(raw).optJSONArray("versions") ?: JSONArray()
    val out = ArrayList<GameVersion>(versions.length())
    for (i in 0 until versions.length()) {
        val o = versions.optJSONObject(i) ?: continue
        val id = o.optString("id")
        if (id.isBlank()) continue
        out.add(
            GameVersion(
                id = id,
                type = o.optString("type"),
                releaseTime = o.optString("releaseTime")
            )
        )
    }
    if (out.isEmpty()) throw RuntimeException("版本清单为空")
    return out
}

suspend fun downloadVersionJson(context: Context, id: String): File = withContext(Dispatchers.IO) {
    val raw = runCatching { request("$EMCL_API/api/android/version/${URLEncoder.encode(id, "UTF-8")}/json") }
        .getOrElse { request("https://bmclapi2.bangbang93.com/version/$id/json") }
    val dir = File(context.getExternalFilesDir(null), ".minecraft/versions/$id")
    dir.mkdirs()
    val target = File(dir, "$id.json")
    target.writeText(raw, Charsets.UTF_8)
    target
}
