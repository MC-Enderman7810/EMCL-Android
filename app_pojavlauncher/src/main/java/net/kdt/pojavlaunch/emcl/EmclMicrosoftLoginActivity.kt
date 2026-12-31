package net.kdt.pojavlaunch.emcl

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.listener.DoneListener
import net.kdt.pojavlaunch.authenticator.listener.ErrorListener
import net.kdt.pojavlaunch.authenticator.listener.ProgressListener
import net.kdt.pojavlaunch.authenticator.microsoft.MicrosoftBackgroundLogin
import net.kdt.pojavlaunch.value.MinecraftAccount

/** 微软账户登录：在 WebView 中完成 Microsoft OAuth，再换取 Minecraft token。 */
class EmclMicrosoftLoginActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_USERNAME = "username"
        private const val REDIRECT = "https://login.live.com/oauth20_desktop.srf"
    }

    private lateinit var webview: WebView
    private lateinit var status: TextView
    private var started = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tools.initStorageConstants(applicationContext)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        status = TextView(this).apply {
            text = "正在打开 Microsoft 登录…（构建 1.4.0-fix2）"
            textSize = 13f
            setPadding(32, 24, 32, 18)
            setTextColor(Color.rgb(28, 52, 80))
        }
        webview = WebView(this)
        root.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(webview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

        webview.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            userAgentString = userAgentString + " EMCL-Android/1.0"
        }
        webview.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                if (handleUrl(url)) return true
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (handleUrl(url)) return
                status.text = "请在 Microsoft 页面完成登录"
            }
        }

        CookieManager.getInstance().removeAllCookies {
            webview.clearCache(true)
            webview.clearFormData()
            webview.loadUrl(
                "https://login.live.com/oauth20_authorize.srf" +
                    "?client_id=00000000402b5328" +
                    "&response_type=code" +
                    "&scope=service%3A%3Auser.auth.xboxlive.com%3A%3AMBI_SSL" +
                    "&redirect_uri=" + Uri.encode(REDIRECT)
            )
        }
    }

    private fun handleUrl(url: String): Boolean {
        if (started) return true
        if (!url.startsWith(REDIRECT) && !url.contains("oauth20_desktop.srf")) return false
        val uri = Uri.parse(url)
        val code = uri.getQueryParameter("code")
        val error = uri.getQueryParameter("error")
        if (code.isNullOrBlank()) {
            if (!error.isNullOrBlank()) {
                Toast.makeText(this, "Microsoft 登录取消：$error", Toast.LENGTH_LONG).show()
                finish()
                return true
            }
            return false
        }
        started = true
        webview.visibility = android.view.View.GONE
        status.text = "登录成功，正在获取 Minecraft 账户…"
        performLogin(code)
        return true
    }

    private fun performLogin(code: String) {
        MicrosoftBackgroundLogin(false, code).performLogin(
            ProgressListener { step ->
                status.text = when (step) {
                    1 -> "正在获取 Microsoft token…"
                    2 -> "正在验证 Xbox Live…"
                    3 -> "正在验证 XSTS…"
                    4 -> "正在获取 Minecraft token…"
                    else -> "正在读取 Minecraft 档案…"
                }
            },
            DoneListener { account: MinecraftAccount ->
                EmclThirdParty.setAccount(this, null, null)
                EmclAccount.setMicrosoftName(this, account.username)
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_USERNAME, account.username))
                Toast.makeText(this, "已登录：${account.username}", Toast.LENGTH_SHORT).show()
                finish()
            },
            ErrorListener { error ->
                status.text = "登录失败：${error.message ?: error.javaClass.simpleName}"
                Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
                setResult(Activity.RESULT_CANCELED)
                webview.visibility = android.view.View.VISIBLE
                started = false
            }
        )
    }

    override fun onBackPressed() {
        if (::webview.isInitialized && webview.canGoBack()) {
            webview.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
