package net.kdt.pojavlaunch.emcl

import android.content.Context
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.multirt.Runtime
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * EMCL Android Java 运行时管理器。
 *
 * 新包不再内置 Java 17 / 21，而是从 api.emcl.life 下载：
 * - 优先 `https://api.emcl.life/api/android/runtimes` 与 `/api/android/runtime/<file>`；
 * - 接口不可用时回退到 `https://www.emcl.life/android-runtimes.json` 与静态文件。
 * Java 8 仍保留在 APK 内（`components/jre` → Internal），用于 1.16 及更早版本。
 */
object EmclRuntime {
    private const val API = "https://api.emcl.life"
    private const val WWW = "https://www.emcl.life"
    private const val UA = "EMCL-Android/1.4.0"

    data class Installed(val name: String, val javaMajor: Int, val version: String)

    fun init(context: Context) {
        Tools.initStorageConstants(context.applicationContext)
    }

    fun installed(context: Context): List<Installed> {
        init(context)
        return runCatching {
            MultiRTUtils.getRuntimes().map { Installed(it.name, it.javaVersion, it.versionString ?: "") }
        }.getOrDefault(emptyList())
    }

    fun javaReadyFor(context: Context, javaMajor: Int): Boolean {
        val list = installed(context)
        if (javaMajor <= 8) return list.any { it.javaMajor >= 8 }
        return list.any { it.javaMajor >= javaMajor }
    }

    fun anyJava17Or21(context: Context): Boolean = installed(context).any { it.javaMajor >= 17 }

    /** 读取版本 JSON 需要的 Java 主版本；Forge/Fabric 等继承版本会合并 inheritsFrom。 */
    fun requiredJavaMajor(context: Context, versionId: String): Int {
        init(context)
        return runCatching {
            val info = Tools.getVersionInfo(versionId)
            val jv = info.javaVersion
            when {
                jv == null -> 8
                jv.component.equals("jre-legacy", ignoreCase = true) -> 8
                jv.majorVersion > 0 -> jv.majorVersion
                else -> 8
            }
        }.getOrDefault(17)
    }

    /**
     * 确保指定 Java 主版本可用；缺失时下载并安装。
     * 阻塞调用，请放在后台线程 / IO 协程中执行。
     * @return 实际使用的运行时名称（如 Internal-17 / Internal-21 / Internal）
     */
    fun ensure(context: Context, javaMajor: Int, onProgress: (String) -> Unit = {}): String {
        init(context)
        val installed = MultiRTUtils.getRuntimes()
        if (javaMajor <= 8) {
            if (MultiRTUtils.getExactJreName(8) != null) return MultiRTUtils.getExactJreName(8)!!
            return installBundledJava8(context, onProgress)
        }
        val targetMajor = if (javaMajor >= 18) 21 else 17
        val have = installed.filter { it.javaVersion >= targetMajor }.sortedBy { it.javaVersion }
        if (have.isNotEmpty()) return have.first().name

        onProgress("正在连接 api.emcl.life 获取 Java $targetMajor 运行时…")
        val manifest = fetchRuntimeManifest()
        val packs = manifest.optJSONArray("runtimes") ?: throw RuntimeException("运行时清单为空")
        var pack: JSONObject? = null
        for (i in 0 until packs.length()) {
            val item = packs.optJSONObject(i) ?: continue
            if (item.optInt("javaMajor", 0) == targetMajor) { pack = item; break }
        }
        if (pack == null) throw RuntimeException("api.emcl.life 未提供 Java $targetMajor 运行时")
        val name = pack.optString("name", "Internal-$targetMajor")
        val version = pack.optString("version", "emcl-$targetMajor")
        val arch = Architecture.archAsString(Tools.DEVICE_ARCHITECTURE)
        val universal = pack.optString("universal")
        val bins = pack.optJSONObject("bins")
        val bin = bins?.optString(arch).orEmpty()
        if (universal.isEmpty() || bin.isEmpty()) {
            throw RuntimeException("运行时清单不包含当前架构 $arch")
        }
        val universalUrl = pack.optString("universalUrl").ifEmpty {
            "$WWW/downloads/android/runtime/" + universal
        }
        val binUrl = pack.optJSONObject("binUrls")?.optString(arch).orEmpty().ifEmpty {
            "$WWW/downloads/android/runtime/" + bin
        }
        val hashes = pack.optJSONObject("sha256")
        val dir = File(context.cacheDir, "emcl-runtime").apply { mkdirs() }
        val universalFile = File(dir, universal)
        val binFile = File(dir, bin)
        download(universalUrl, universalFile, "正在下载 Java $targetMajor 运行时主体…", onProgress)
        verifySha(universalFile, hashes?.optString(universal))
        download(binUrl, binFile, "正在下载 Java $targetMajor 平台组件…", onProgress)
        verifySha(binFile, hashes?.optString(bin))
        onProgress("正在解压并安装 Java $targetMajor 运行时…")
        try {
            FileInputStream(universalFile).use { u ->
                FileInputStream(binFile).use { b ->
                    MultiRTUtils.installRuntimeNamedBinpack(u, b, name, version)
                }
            }
            MultiRTUtils.postPrepare(name)
            MultiRTUtils.forceReread(name)
        } finally {
            runCatching { universalFile.delete() }
            runCatching { binFile.delete() }
        }
        onProgress("Java $targetMajor 运行时已安装：$name")
        return name
    }

    private fun installBundledJava8(context: Context, onProgress: (String) -> Unit): String {
        onProgress("正在安装内置 Java 8 运行时…")
        val assets = context.assets
        val arch = Architecture.archAsString(Tools.DEVICE_ARCHITECTURE)
        val version = runCatching { Tools.read(assets.open("components/jre/version")) }.getOrDefault("emcl-jre8")
        MultiRTUtils.installRuntimeNamedBinpack(
            assets.open("components/jre/universal.tar.xz"),
            assets.open("components/jre/bin-$arch.tar.xz"),
            "Internal",
            version
        )
        MultiRTUtils.postPrepare("Internal")
        MultiRTUtils.forceReread("Internal")
        onProgress("Java 8 运行时已就绪：Internal")
        return "Internal"
    }

    private fun fetchRuntimeManifest(): JSONObject {
        var last: Exception? = null
        for (url in listOf("$API/api/android/runtimes", "$WWW/android-runtimes.json")) {
            try {
                val text = getText(url)
                val obj = JSONObject(text)
                if (obj.optJSONArray("runtimes") != null) return obj
            } catch (e: Exception) {
                last = e
            }
        }
        throw RuntimeException("无法获取运行时清单：${last?.message ?: "网络不可用"}")
    }

    private fun getText(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 25000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, target: File, label: String, onProgress: (String) -> Unit) {
        if (target.exists() && target.length() > 0) return
        val tmp = File(target.parentFile, target.name + ".part")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 120000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", UA)
        try {
            if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
            val total = conn.contentLength.toLong()
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastTick = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastTick > 512 * 1024L) {
                            lastTick = done
                            val pct = if (total > 0) " ${done * 100 / total}%" else ""
                            onProgress("$label$pct")
                        }
                    }
                }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun verifySha(file: File, expected: String?) {
        if (expected.isNullOrBlank()) return
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        val actual = md.digest().joinToString("") { "%02X".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) {
            file.delete()
            throw RuntimeException("运行时文件校验失败（SHA-256 不匹配）")
        }
    }

    fun describe(context: Context): String {
        val list = installed(context)
        if (list.isEmpty()) return "未安装（首次启动会自动下载 Java 8）"
        return list.joinToString(" · ") { "${it.name}（Java ${it.javaMajor}）" }
    }
}
