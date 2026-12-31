package net.kdt.pojavlaunch.emcl

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val UA = "EMCL-Android/1.4.0"

private fun getText(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 30000
    conn.setRequestProperty("User-Agent", UA)
    try {
        if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

private fun downloadFile(url: String, target: File) {
    if (target.exists() && target.length() > 0) return
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.part")
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 60000
    conn.instanceFollowRedirects = true
    conn.setRequestProperty("User-Agent", UA)
    try {
        if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
        conn.inputStream.use { input ->
            FileOutputStream(tmp).use { output -> input.copyTo(output) }
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    } finally {
        conn.disconnect()
    }
}

private fun downloadAsset(hash: String, target: File) {
    if (target.exists() && target.length() > 0) return
    val path = "${hash.take(2)}/$hash"
    val mirrors = listOf(
        "https://resources.download.minecraft.net/$path",
        "https://bmclapi2.bangbang93.com/assets/$path"
    )
    var last: Exception? = null
    for (url in mirrors) {
        try {
            downloadFile(url, target)
            return
        } catch (error: Exception) {
            last = error
        }
    }
    throw last ?: RuntimeException("资源下载失败")
}

/**
 * 下载版本 JSON、客户端 jar、libraries 和 assets 索引。
 * 资源对象体积较大，当前只保存 assets 索引；完整资源下载留给后续阶段。
 */
suspend fun installVersion(
    context: Context,
    versionId: String,
    onProgress: (String) -> Unit
): File = withContext(Dispatchers.IO) {
    val root = File(context.getExternalFilesDir(null), ".minecraft")
    val versionDir = File(root, "versions/$versionId")
    versionDir.mkdirs()

    onProgress("获取 $versionId 的版本 JSON…")
    val jsonText = runCatching { getText("https://api.emcl.life/api/android/version/${java.net.URLEncoder.encode(versionId, "UTF-8")}/json") }
        .getOrElse { getText("https://bmclapi2.bangbang93.com/version/$versionId/json") }
    val json = JSONObject(jsonText)
    File(versionDir, "$versionId.json").writeText(jsonText, Charsets.UTF_8)

    val downloads = json.optJSONObject("downloads")
    val client = downloads?.optJSONObject("client")
    val clientUrl = client?.optString("url").orEmpty()
    if (clientUrl.isEmpty()) throw RuntimeException("版本 JSON 没有客户端下载地址")

    onProgress("下载客户端 $versionId.jar…")
    downloadFile(clientUrl, File(versionDir, "$versionId.jar"))

    val libraries = json.optJSONArray("libraries")
    val total = libraries?.length() ?: 0
    if (libraries != null) {
        for (i in 0 until libraries.length()) {
            val lib = libraries.optJSONObject(i) ?: continue
            if (lib.optString("name").startsWith("org.lwjgl")) continue
            val artifact = lib.optJSONObject("downloads")?.optJSONObject("artifact") ?: continue
            val path = artifact.optString("path")
            val url = artifact.optString("url")
            if (path.isEmpty() || url.isEmpty()) continue
            onProgress("下载依赖 ${i + 1}/$total…")
            downloadFile(url, File(root, "libraries/$path"))
        }
    }

    val assetIndex = json.optJSONObject("assetIndex")
    val assetUrl = assetIndex?.optString("url").orEmpty()
    val assetId = assetIndex?.optString("id").orEmpty()
    if (assetUrl.isNotEmpty() && assetId.isNotEmpty()) {
        onProgress("下载资源索引…")
        val indexFile = File(root, "assets/indexes/$assetId.json")
        downloadFile(assetUrl, indexFile)
        runCatching {
            val objects = JSONObject(indexFile.readText(Charsets.UTF_8)).optJSONObject("objects")
            if (objects != null) {
                val keys = objects.keys().asSequence().toList()
                val pending = keys.mapNotNull { key ->
                    val entry = objects.optJSONObject(key) ?: return@mapNotNull null
                    val hash = entry.optString("hash")
                    if (hash.length < 2) null else hash
                }
                var done = 0
                pending.chunked(24).forEach { batch ->
                    coroutineScope {
                        batch.map { hash ->
                            async {
                                val target = File(root, "assets/objects/${hash.take(2)}/$hash")
                                downloadAsset(hash, target)
                            }
                        }.awaitAll()
                    }
                    done += batch.size
                    onProgress("下载资源对象 $done/${pending.size}…")
                }
            }
        }
    }

    val jv = json.optJSONObject("javaVersion")
    val requiredJava = when {
        jv == null -> 8
        jv.optString("component").equals("jre-legacy", ignoreCase = true) -> 8
        jv.optInt("majorVersion", 0) > 0 -> jv.optInt("majorVersion", 0)
        else -> 8
    }
    onProgress("检查 Java $requiredJava 运行时…")
    try {
        EmclRuntime.ensure(context, requiredJava) { msg -> onProgress(msg) }
    } catch (e: Exception) {
        throw RuntimeException("版本文件已下载，但 Java $requiredJava 运行时下载失败：${e.message}")
    }

    onProgress("写入版本清单…")
    File(versionDir, "$versionId.json").writeText(jsonText, Charsets.UTF_8)
    onProgress("安装完成：客户端、依赖与 Java 运行时已就绪")
    versionDir
}

fun installedVersionIds(context: Context): Set<String> {
    val dir = File(context.getExternalFilesDir(null), ".minecraft/versions")
    return dir.listFiles { f -> f.isDirectory && File(f, "${f.name}.json").exists() }
        ?.map { it.name }?.toSet() ?: emptySet()
}
