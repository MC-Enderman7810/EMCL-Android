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

        val entry = EmclAccounts.selected(activity)
        EmclAccounts.select(activity, entry.id)
        val account = when (entry.type) {
            "microsoft" -> MinecraftAccount.load(entry.name)?.takeIf { it.isMicrosoft }
                ?: throw RuntimeException("微软账户 ${entry.name} 的登录缓存缺失，请重新登录")
            "thirdparty" -> MinecraftAccount.load(entry.name)?.takeIf { it.accessToken != "0" }
                ?: throw RuntimeException("第三方账户 ${entry.name} 的登录缓存缺失，请重新登录")
            else -> MinecraftAccount().apply {
                username = entry.name
                accessToken = "0"
                clientToken = "0"
                profileId = "00000000-0000-0000-0000-000000000000"
                selectedVersion = versionId
                isMicrosoft = false
            }
        }
        account.apply { selectedVersion = versionId }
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
        val requiredJava = versionInfo.javaVersion?.let { jv ->
            when {
                jv.component.equals("jre-legacy", ignoreCase = true) -> 8
                jv.majorVersion > 0 -> jv.majorVersion
                else -> 8
            }
        } ?: 8
        try {
            var last = ""
            EmclRuntime.ensure(activity, requiredJava) { msg ->
                if (msg != last && (msg.startsWith("正在") || msg.startsWith("Java"))) {
                    last = msg
                    Tools.runOnUiThread {
                        android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (e: Exception) {
            throw RuntimeException("Java $requiredJava 运行时准备失败：${e.message}")
        }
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
        return kotlin.runCatching { EmclRuntime.anyJava17Or21(activity) }.getOrDefault(false)
    }
}
