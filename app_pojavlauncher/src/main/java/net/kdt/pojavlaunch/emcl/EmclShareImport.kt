package net.kdt.pojavlaunch.emcl

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/**
 * 系统“分享 / 打开方式”导入 .jar：
 * 接收 ACTION_VIEW / ACTION_SEND 的 content:// 或 file:// URI，复制到当前 EMCL mods 目录。
 * 失败时给出可读 Toast，不崩溃、不覆盖已有同名文件。
 */
object EmclShareImport {
    const val ACTION_MOD_IMPORTED = "com.emcl.launcher.MOD_IMPORTED"

    @JvmStatic
    fun handle(activity: AppCompatActivity, intent: Intent?) {
        if (intent == null) return
        val sourceUri: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
                }
            }
            else -> null
        } ?: return

        val displayName = queryDisplayName(activity, sourceUri) ?: "shared-mod.jar"
        if (!displayName.lowercase().endsWith(".jar")) {
            Toast.makeText(activity, "只支持导入 .jar 模组文件", Toast.LENGTH_LONG).show()
            return
        }
        val safeName = File(displayName).name.ifBlank { "shared-mod.jar" }

        Thread {
            try {
                val base = activity.getExternalFilesDir(null)
                    ?: throw IllegalStateException("无法访问应用存储目录")
                val modsDir = File(base, ".minecraft/mods").apply { mkdirs() }
                val target = uniqueTarget(modsDir, safeName)
                activity.contentResolver.openInputStream(sourceUri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("无法读取分享的文件")
                activity.runOnUiThread {
                    Toast.makeText(activity, "已导入模组：${target.name}", Toast.LENGTH_LONG).show()
                    activity.sendBroadcast(
                        Intent(ACTION_MOD_IMPORTED).setPackage(activity.packageName)
                    )
                }
            } catch (error: Exception) {
                activity.runOnUiThread {
                    Toast.makeText(activity, "导入失败：${error.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun queryDisplayName(activity: AppCompatActivity, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            activity.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var target = File(dir, name)
        if (!target.exists()) return target
        val base = name.removeSuffix(".jar")
        var index = 1
        while (target.exists()) {
            target = File(dir, "$base ($index).jar")
            index++
        }
        return target
    }
}
