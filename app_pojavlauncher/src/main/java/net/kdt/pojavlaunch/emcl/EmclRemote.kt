package net.kdt.pojavlaunch.emcl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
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
    val notes: List<String>
)

object EmclRemote {
    private const val BASE = "https://www.emcl.life"

    suspend fun announcements(): List<EmclAnnouncement> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(getText("$BASE/announcements.json"))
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
            val json = JSONObject(getText("$BASE/android-update.json"))
            val notes = json.optJSONArray("notes")
            EmclUpdate(
                version = json.optString("version"),
                url = json.optString("url", "$BASE/download.html"),
                notes = if (notes == null) emptyList() else (0 until notes.length())
                    .map { notes.optString(it) }
                    .filter { it.isNotBlank() }
            )
        }.getOrNull()?.takeIf { it.version.isNotBlank() }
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
