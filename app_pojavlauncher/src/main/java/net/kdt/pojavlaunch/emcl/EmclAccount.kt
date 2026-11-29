package net.kdt.pojavlaunch.emcl

import android.content.Context

/** EMCL 账户设置：离线账户 + 微软账户。 */
object EmclAccount {
    private const val PREFS = "emcl_account"
    private const val KEY_NAME = "offline_name"
    private const val KEY_MS_NAME = "microsoft_name"

    fun name(context: Context): String {
        val value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_NAME, "Player")
            .orEmpty()
            .trim()
        return value.ifEmpty { "Player" }
    }

    fun setName(context: Context, name: String) {
        val clean = name.trim().ifEmpty { "Player" }
        prefs(context).edit().putString(KEY_NAME, clean).apply()
    }

    fun microsoftName(context: Context): String? =
        prefs(context).getString(KEY_MS_NAME, null)?.takeIf { it.isNotBlank() }

    fun setMicrosoftName(context: Context, name: String?) {
        prefs(context).edit().apply {
            if (name.isNullOrBlank()) remove(KEY_MS_NAME) else putString(KEY_MS_NAME, name)
        }.apply()
    }

    fun displayName(context: Context): String =
        microsoftName(context) ?: EmclThirdParty.accountName(context) ?: name(context)

    fun isMicrosoft(context: Context): Boolean = microsoftName(context) != null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
