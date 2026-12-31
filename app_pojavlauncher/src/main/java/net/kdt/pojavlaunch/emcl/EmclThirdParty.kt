package net.kdt.pojavlaunch.emcl

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.value.MinecraftAccount
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** 第三方 Yggdrasil / authlib-injector 账户登录。 */
object EmclThirdParty {
    private const val PREFS = "emcl_account"
    private const val KEY_SERVER = "third_party_server"
    private const val KEY_ACCOUNT = "third_party_name"

    fun server(context: Context): String? =
        prefs(context).getString(KEY_SERVER, null)?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun accountName(context: Context): String? =
        prefs(context).getString(KEY_ACCOUNT, null)?.takeIf { it.isNotBlank() }

    fun setAccount(context: Context, server: String?, name: String?) {
        prefs(context).edit().apply {
            if (server.isNullOrBlank()) remove(KEY_SERVER) else putString(KEY_SERVER, server.trim().trimEnd('/'))
            if (name.isNullOrBlank()) remove(KEY_ACCOUNT) else putString(KEY_ACCOUNT, name)
        }.apply()
    }

    suspend fun login(context: Context, server: String, username: String, password: String): MinecraftAccount =
        withContext(Dispatchers.IO) {
            val base = server.trim().trimEnd('/')
            if (!base.startsWith("http://") && !base.startsWith("https://")) {
                throw IllegalArgumentException("服务器地址必须以 http:// 或 https:// 开头")
            }
            val clientToken = UUID.randomUUID().toString()
            val payload = JSONObject().apply {
                put(
                    "agent",
                    JSONObject().apply {
                        put("name", "Minecraft")
                        put("version", 1)
                    }
                )
                put("username", username)
                put("password", password)
                put("clientToken", clientToken)
                put("requestUser", false)
            }
            val response = JSONObject(post("$base/authserver/authenticate", payload.toString()))
            val accessToken = response.optString("accessToken")
            val profile = response.optJSONObject("selectedProfile")
            if (accessToken.isBlank() || profile == null) {
                throw RuntimeException("登录响应缺少 accessToken 或角色")
            }
            val name = profile.optString("name")
            val id = profile.optString("id")
            if (name.isBlank() || id.isBlank()) throw RuntimeException("登录响应缺少角色名称或 UUID")

            Tools.initStorageConstants(context.applicationContext)
            val account = MinecraftAccount().apply {
                this.username = name
                this.accessToken = accessToken
                this.clientToken = response.optString("clientToken", clientToken)
                this.profileId = id
                this.isMicrosoft = false
                this.selectedVersion = "1.20.1"
            }
            account.save()
            EmclAccounts.addThirdParty(context, base, name)
            EmclAccount.setMicrosoftName(context, null)
            EmclThirdParty.setAccount(context, base, name)
            account
        }

    fun authlibJar(context: Context): File {
        val target = File(context.getExternalFilesDir(null), "authlib-injector.jar")
        if (!target.exists()) {
            target.parentFile?.mkdirs()
            context.assets.open("authlib-injector.jar").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return target
    }

    private fun post(url: String, body: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "EMCL-Android/1.0")
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).optString("errorMessage") }.getOrNull()
                throw RuntimeException(message?.takeIf { it.isNotBlank() } ?: "HTTP $code")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
