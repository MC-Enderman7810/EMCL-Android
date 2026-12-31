package net.kdt.pojavlaunch.emcl

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 多账户存储：离线 / 微软 / 第三方 Yggdrasil 账户可以同时保存并切换。
 * 旧版单账户配置会在首次读取时自动迁移，不影响已有登录状态。
 */
data class EmclAccountEntry(
    val id: String,
    val type: String,
    val name: String,
    val server: String? = null
) {
    val label: String
        get() = when (type) {
            "microsoft" -> "微软"
            "thirdparty" -> "第三方"
            else -> "离线"
        }
    val display: String
        get() = if (type == "thirdparty" && !server.isNullOrBlank()) "$name（第三方）" else "$name（$label）"
}

object EmclAccounts {
    private const val PREFS = "emcl_accounts"
    private const val KEY_LIST = "list"
    private const val KEY_SELECTED = "selected"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<EmclAccountEntry> {
        ensureMigrated(context)
        val raw = prefs(context).getString(KEY_LIST, "[]") ?: "[]"
        val out = ArrayList<EmclAccountEntry>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val type = o.optString("type", "offline")
                val name = o.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                out.add(EmclAccountEntry(id, type, name, o.optString("server").takeIf { it.isNotBlank() }))
            }
        }
        if (out.isEmpty()) {
            val entry = EmclAccountEntry("offline:Player", "offline", "Player")
            write(context, listOf(entry), entry.id)
            return listOf(entry)
        }
        return out
    }

    fun selected(context: Context): EmclAccountEntry {
        val items = list(context)
        val id = prefs(context).getString(KEY_SELECTED, null)
        val found = items.firstOrNull { it.id == id } ?: items.first()
        if (found.id != id) prefs(context).edit().putString(KEY_SELECTED, found.id).apply()
        return found
    }

    fun displayName(context: Context): String = selected(context).name

    fun addOffline(context: Context, name: String): EmclAccountEntry {
        val clean = name.trim().ifEmpty { "Player" }
        val entry = EmclAccountEntry("offline:$clean", "offline", clean)
        upsert(context, entry)
        select(context, entry.id)
        return entry
    }

    fun addMicrosoft(context: Context, name: String): EmclAccountEntry {
        val clean = name.trim()
        val entry = EmclAccountEntry("microsoft:$clean", "microsoft", clean)
        upsert(context, entry)
        select(context, entry.id)
        return entry
    }

    fun addThirdParty(context: Context, server: String, name: String): EmclAccountEntry {
        val cleanServer = server.trim().trimEnd('/')
        val cleanName = name.trim()
        val entry = EmclAccountEntry("thirdparty:$cleanServer|$cleanName", "thirdparty", cleanName, cleanServer)
        upsert(context, entry)
        select(context, entry.id)
        return entry
    }

    fun select(context: Context, id: String) {
        val items = list(context)
        val entry = items.firstOrNull { it.id == id } ?: return
        prefs(context).edit().putString(KEY_SELECTED, entry.id).apply()
        applyLegacy(context, entry)
    }

    fun remove(context: Context, id: String) {
        val items = list(context).filter { it.id != id }.toMutableList()
        if (items.isEmpty()) {
            val fallback = EmclAccountEntry("offline:Player", "offline", "Player")
            items.add(fallback)
        }
        val wasSelected = prefs(context).getString(KEY_SELECTED, null) == id
        write(context, items, if (wasSelected) items.first().id else prefs(context).getString(KEY_SELECTED, null) ?: items.first().id)
        if (wasSelected) applyLegacy(context, items.first())
    }

    /** 把旧版单账户 prefs（offline_name / microsoft_name / third_party_server / third_party_name）迁移到账户列表。 */
    fun ensureMigrated(context: Context) {
        val p = prefs(context)
        if (p.contains(KEY_LIST)) return
        val legacy = context.applicationContext.getSharedPreferences("emcl_account", Context.MODE_PRIVATE)
        val offlineName = legacy.getString("offline_name", "Player").orEmpty().trim().ifEmpty { "Player" }
        val msName = legacy.getString("microsoft_name", null)?.trim()?.takeIf { it.isNotEmpty() }
        val tpServer = legacy.getString("third_party_server", null)?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        val tpName = legacy.getString("third_party_name", null)?.trim()?.takeIf { it.isNotEmpty() }
        val items = ArrayList<EmclAccountEntry>()
        items.add(EmclAccountEntry("offline:$offlineName", "offline", offlineName))
        if (msName != null) items.add(EmclAccountEntry("microsoft:$msName", "microsoft", msName))
        if (tpServer != null && tpName != null) {
            items.add(EmclAccountEntry("thirdparty:$tpServer|$tpName", "thirdparty", tpName, tpServer))
        }
        val selected = when {
            tpServer != null && tpName != null -> "thirdparty:$tpServer|$tpName"
            msName != null -> "microsoft:$msName"
            else -> "offline:$offlineName"
        }
        write(context, items, selected, migrate = true)
    }

    private fun upsert(context: Context, entry: EmclAccountEntry) {
        val items = list(context).filter { it.id != entry.id }.toMutableList()
        items.add(entry)
        write(context, items, prefs(context).getString(KEY_SELECTED, null))
    }

    private fun write(
        context: Context,
        items: List<EmclAccountEntry>,
        selectedId: String?,
        migrate: Boolean = false
    ) {
        val arr = JSONArray()
        for (it in items) {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("type", it.type)
                put("name", it.name)
                if (!it.server.isNullOrBlank()) put("server", it.server)
            })
        }
        val e = prefs(context).edit().putString(KEY_LIST, arr.toString())
        if (selectedId != null) e.putString(KEY_SELECTED, selectedId)
        e.apply()
        if (!migrate) {
            val chosen = items.firstOrNull { it.id == (selectedId ?: "") } ?: items.firstOrNull()
            if (chosen != null) applyLegacy(context, chosen)
        }
    }

    /** 同步 Pojav 内核使用的旧 prefs，保证 authlib-injector / 账户选择与当前账户一致。 */
    private fun applyLegacy(context: Context, entry: EmclAccountEntry) {
        EmclAccount.setMicrosoftName(context, if (entry.type == "microsoft") entry.name else null)
        when (entry.type) {
            "thirdparty" -> {
                EmclAccount.setName(context, entry.name)
                EmclThirdParty.setAccount(context, entry.server, entry.name)
            }
            "microsoft" -> {
                EmclAccount.setName(context, entry.name)
                EmclThirdParty.setAccount(context, null, null)
            }
            else -> {
                EmclAccount.setName(context, entry.name)
                EmclThirdParty.setAccount(context, null, null)
            }
        }
    }
}
