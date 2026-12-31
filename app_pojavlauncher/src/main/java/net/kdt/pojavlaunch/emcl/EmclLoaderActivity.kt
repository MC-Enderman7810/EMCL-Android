package net.kdt.pojavlaunch.emcl

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.fragments.ForgeInstallFragment

/**
 * EMCL 的 Forge / OptiFine 安装入口。
 * 复用 Pojav 的 Forge 版本列表与安装器（JavaGUILauncherActivity），
 * 但不再把用户丢进 Pojav 的旧 MainMenu（WIKI / DISCORD / PLAY）。
 */
class EmclLoaderActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tools.initStorageConstants(applicationContext)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(android.R.id.content, ForgeInstallFragment(), ForgeInstallFragment.TAG)
                .commit()
        }
    }
}
