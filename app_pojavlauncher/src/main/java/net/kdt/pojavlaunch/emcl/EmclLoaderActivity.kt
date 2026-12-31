package net.kdt.pojavlaunch.emcl

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.fragments.ForgeInstallFragment
import java.io.File

/**
 * EMCL 的 Forge / OptiFine 安装入口。
 * 复用 Pojav 的 Forge 版本列表与安装器（JavaGUILauncherActivity），
 * 但不再把用户丢进 Pojav 的旧 MainMenu（WIKI / DISCORD / PLAY）。
 */
class EmclLoaderActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tools.initStorageConstants(applicationContext)
        // Pojav 的 Forge 安装器通过 -javaagent 加载 forge_installer.jar；首次使用前必须把内置 agent 解包到数据目录。
        runCatching {
            val agentDir = File(Tools.DIR_DATA, "forge_installer").apply { mkdirs() }
            Tools.copyAssetFile(
                this,
                "components/forge_installer/forge_installer.jar",
                agentDir.absolutePath,
                false
            )
        }
        // Forge 安装器默认启用 Java 沙箱，需要 pro-grade.jar 与 java_sandbox.policy 位于 DIR_DATA/security。
        runCatching {
            val securityDir = File(Tools.DIR_DATA, "security").apply { mkdirs() }
            assets.list("components/security")?.forEach { name ->
                runCatching {
                    Tools.copyAssetFile(
                        this,
                        "components/security/$name",
                        securityDir.absolutePath,
                        false
                    )
                }
            }
        }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(android.R.id.content, ForgeInstallFragment(), ForgeInstallFragment.TAG)
                .commit()
        }
    }
}
