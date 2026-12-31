package net.kdt.pojavlaunch.emcl

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 让 OptiFine 在 Pojav 的 Forge 启动环境中可用。
 *
 * OptiFine 的 Patcher 需要 base 里的混淆类（在 client-*-slim.jar）以及 OSHI/JNA 依赖；
 * 直接把这些 jar 当 Forge library 会触发模块包冲突，因此改为加入 -Xbootclasspath/a。
 * 仅在检测到 mods 下存在 OptiFine_*.jar 时修改 Forge 版本 JSON。
 */
object EmclOptiFine {
    private val DEPS = listOf(
        "oshi-core-6.4.0.jar",
        "jna-5.13.0.jar",
        "jna-platform-5.13.0.jar",
        "slf4j-api-2.0.9.jar"
    )

    fun prepare(context: Context, versionId: String) {
        try {
            val root = File(context.getExternalFilesDir(null), ".minecraft")
            val mods = File(root, "mods")
            val hasOptiFine = mods.listFiles()?.any {
                it.isFile && it.name.startsWith("OptiFine_", ignoreCase = true) && it.name.endsWith(".jar", ignoreCase = true)
            } == true
            if (!hasOptiFine) return

            val jsonFile = File(root, "versions/$versionId/$versionId.json")
            if (!jsonFile.isFile) return

            var slim: File? = null
            File(root, "libraries/net/minecraft/client").listFiles()?.forEach { dir ->
                if (!dir.isDirectory) return@forEach
                dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith("-slim.jar") }?.let {
                    if (slim == null) slim = it
                }
            }
            val slimJar = slim ?: return

            val depDir = File(root, "libraries/emcl-optifine").apply { mkdirs() }
            val depFiles = DEPS.map { name ->
                val target = File(depDir, name)
                if (!target.isFile || target.length() == 0L) {
                    context.assets.open("optifine-deps/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                target
            }

            val bootArg = "-Xbootclasspath/a:" + (listOf(slimJar.absolutePath) + depFiles.map { it.absolutePath }).joinToString(":")
            val obj = JSONObject(jsonFile.readText(Charsets.UTF_8))
            val args = obj.optJSONObject("arguments") ?: JSONObject().also { obj.put("arguments", it) }
            val oldJvm = args.optJSONArray("jvm") ?: JSONArray()
            val newJvm = JSONArray()
            newJvm.put(bootArg)
            for (i in 0 until oldJvm.length()) {
                val value = oldJvm.optString(i)
                if (value.contains("bootclasspath", ignoreCase = true) &&
                    (value.contains("slim.jar") || value.contains("emcl-optifine"))) continue
                newJvm.put(value)
            }
            args.put("jvm", newJvm)
            jsonFile.writeText(obj.toString(2), Charsets.UTF_8)
        } catch (_: Exception) {
            // OptiFine 兼容失败不应阻止普通 Forge 启动
        }
    }
}
