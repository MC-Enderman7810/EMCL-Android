package net.kdt.pojavlaunch.emcl

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class EmclAnnouncement(
    val title: String,
    val body: String,
    val url: String
)

data class EmclUpdate(
    val version: String,
    val url: String,
    val notes: List<String>,
    val downloadUrl: String
)

object EmclRemote {
    private const val BASE = "https://www.emcl.life"
    private const val API = "https://api.emcl.life"

    suspend fun announcements(): List<EmclAnnouncement> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(getText("$API/api/announcements"))
            val items = json.optJSONArray("announcements") ?: return@runCatching emptyList()
            (0 until items.length()).mapNotNull { i ->
                val o = items.optJSONObject(i) ?: return@mapNotNull null
                EmclAnnouncement(
                    title = o.optString("title"),
                    body = o.optString("body"),
                    url = o.optString("url", "$BASE/announcements.html")
                )
            }.filter { it.title.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    suspend fun latestUpdate(): EmclUpdate? = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(getText("$API/api/android/update"))
            val notes = json.optJSONArray("notes")
            EmclUpdate(
                version = json.optString("version"),
                url = json.optString("url", "$BASE/download.html"),
                notes = if (notes == null) emptyList() else (0 until notes.length())
                    .map { notes.optString(it) }
                    .filter { it.isNotBlank() },
                downloadUrl = json.optString("downloadUrl")
            )
        }.getOrNull()?.takeIf { it.version.isNotBlank() }
    }

    suspend fun downloadUpdate(context: Context, update: EmclUpdate): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "EMCL-Android-${update.version}.apk")
        val conn = URL(update.downloadUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 120000
        conn.setRequestProperty("User-Agent", "EMCL-Android/1.0")
        try {
            conn.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
        target
    }

    fun installUpdate(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun getText(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "EMCL-Android/1.0")
        return try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
