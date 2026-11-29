package net.kdt.pojavlaunch.emcl

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import net.kdt.pojavlaunch.MainActivity as PojavGameActivity
import net.kdt.pojavlaunch.NewJREUtil
import net.kdt.pojavlaunch.PojavProfile
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.value.MinecraftAccount
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile
import java.util.UUID

/** 准备 Pojav 内核的账户、版本 Profile 和 Java 运行时，然后启动游戏 Activity。 */
object PojavBridge {
    fun launch(activity: AppCompatActivity, versionId: String) {
        LauncherPreferences.loadPreferences(activity)
        Tools.initStorageConstants(activity)

        val account = MinecraftAccount().apply {
            username = "Player"
            accessToken = "0"
            clientToken = "0"
            profileId = "00000000-0000-0000-0000-000000000000"
            selectedVersion = versionId
            isMicrosoft = false
        }
        account.save()
        PojavProfile.setCurrentProfile(activity, account.username)

        LauncherProfiles.load()
        val profile = MinecraftProfile().apply {
            name = "EMCL"
            lastVersionId = versionId
            gameDir = null
        }
        val key = UUID.randomUUID().toString()
        LauncherProfiles.mainProfileJson.profiles[key] = profile
        LauncherProfiles.write()
        LauncherPreferences.DEFAULT_PREF.edit()
            .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, key)
            .apply()

        val versionInfo = Tools.getVersionInfo(versionId)
        if (!NewJREUtil.installNewJreIfNeeded(activity, versionInfo)) {
            throw RuntimeException("缺少兼容的 Java 运行时")
        }

        activity.runOnUiThread {
            val intent = Intent(activity, PojavGameActivity::class.java).apply {
                putExtra(PojavGameActivity.INTENT_MINECRAFT_VERSION, versionId)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            activity.startActivity(intent)
        }
    }

    fun javaRuntimePresent(): Boolean {
        val runtimes = java.io.File(Tools.MULTIRT_HOME ?: return false)
        return runtimes.exists() && runtimes.listFiles()?.any { it.isDirectory } == true
    }
}
