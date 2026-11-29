package net.kdt.pojavlaunch.emcl

import android.content.Context

/** EMCL 离线账户设置。微软/第三方登录后续接入。 */
object EmclAccount {
    private const val PREFS = "emcl_account"
    private const val KEY_NAME = "offline_name"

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
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, clean)
            .apply()
    }
}
