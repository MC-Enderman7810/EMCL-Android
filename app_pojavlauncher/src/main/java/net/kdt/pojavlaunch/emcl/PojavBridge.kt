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
        EmclOptiFine.prepare(activity, versionId)

        val savedMicrosoft = EmclAccount.microsoftName(activity)?.let { MinecraftAccount.load(it) }
        val savedThirdParty = EmclThirdParty.accountName(activity)?.let { MinecraftAccount.load(it) }
        val account = when {
            savedThirdParty != null && savedThirdParty.accessToken != "0" -> {
                savedThirdParty.apply { selectedVersion = versionId }
            }
            savedMicrosoft != null && savedMicrosoft.isMicrosoft -> {
                savedMicrosoft.apply { selectedVersion = versionId }
            }
            else -> MinecraftAccount().apply {
            username = EmclAccount.name(activity)
            accessToken = "0"
            clientToken = "0"
            profileId = "00000000-0000-0000-0000-000000000000"
            selectedVersion = versionId
            isMicrosoft = false
            }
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

        unpackComponents(activity)
        prepareNatives()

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

    private fun unpackComponents(activity: AppCompatActivity) {
        val assets = activity.assets
        val root = Tools.DIR_GAME_HOME ?: return
        for (component in listOf("caciocavallo", "caciocavallo17", "lwjgl3")) {
            val target = java.io.File(root, component)
            target.mkdirs()
            val names = assets.list("components/$component") ?: continue
            for (name in names) {
                runCatching {
                    Tools.copyAssetFile(
                        activity,
                        "components/$component/$name",
                        target.absolutePath,
                        false
                    )
                }
            }
        }
        runCatching { Tools.copyAssetFile(activity, "authlib-injector.jar", root, true) }
        for (name in listOf("emcl-launcher.jar", "jna.jar")) {
            runCatching {
                Tools.copyAssetFile(
                    activity,
                    "components/lwjgl3/$name",
                    java.io.File(root, "lwjgl3").absolutePath,
                    true
                )
            }
        }
        runCatching { Tools.copyAssetFile(activity, "default.json", Tools.CTRLMAP_PATH, false) }
        runCatching { Tools.copyAssetFile(activity, "options.txt", Tools.DIR_GAME_NEW, false) }
        runCatching { Tools.copyAssetFile(activity, "resolv.conf", Tools.DIR_DATA, false) }
    }

    private fun prepareNatives() {
        val root = Tools.DIR_DATA ?: return
        val src = java.io.File(Tools.NATIVE_LIB_DIR)
        val dst = java.io.File(root, "natives")
        dst.mkdirs()
        val copies = mapOf(
            "liblwjgl.so" to "liblwjgl64.so",
            "libopenal.so" to "libopenal64.so"
        )
        for ((from, to) in copies) {
            val input = java.io.File(src, from)
            val output = java.io.File(dst, to)
            if (input.exists() && !output.exists()) {
                runCatching { input.copyTo(output, overwrite = true) }
            }
        }
    }

    fun javaRuntimePresent(activity: AppCompatActivity): Boolean {
        Tools.initStorageConstants(activity)
        val runtimes = java.io.File(Tools.MULTIRT_HOME ?: return false)
        return runtimes.exists() && runtimes.listFiles()?.any { it.isDirectory } == true
    }
}
