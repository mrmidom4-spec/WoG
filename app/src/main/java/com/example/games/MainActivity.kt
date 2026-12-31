package com.example.games

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.*
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                Games.serve(this@MainActivity, request.url)
        }
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)
        web.loadUrl("file:///android_asset/ui/index.html")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        web.evaluateJavascript("applyTheme()", null)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("onBack()") { if (it != "true") finish() }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (requestCode != 1 || resultCode != RESULT_OK) return
        Thread {
            val id = Games.install(this, uri)
            runOnUiThread {
                toast(if (id != null) "تمت إضافة اللعبة بنجاح ✅" else "الحزمة غير مطابقة")
                if (id != null) web.evaluateJavascript("onInstalled('$id')", null)
            }
        }.start()
    }

    inner class Bridge {
        @JavascriptInterface fun getGames() = Games.list(this@MainActivity)

        @JavascriptInterface fun pickGame() = runOnUiThread {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        }

        @JavascriptInterface fun play(id: String, mode: String) = runOnUiThread {
            startActivity(Intent(this@MainActivity, GameActivity::class.java)
                .putExtra("id", id).putExtra("mode", mode))
        }

        @JavascriptInterface fun deleteGame(id: String) = runOnUiThread {
            if (id.matches(Games.ID)) {
                java.io.File(Games.dir(this@MainActivity), id).deleteRecursively()
                java.io.File(filesDir, "sessions/$id.json").delete()
                WebStorage.getInstance().deleteOrigin(Games.origin(id))
            }
        }

        @JavascriptInterface fun showMessage(text: String) = runOnUiThread { toast(text) }

        @JavascriptInterface
        fun isSystemDark(): Boolean =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES

        @JavascriptInterface
        fun setBars(dark: Boolean) = runOnUiThread {
            val color = Color.parseColor(if (dark) "#151233" else "#F4F3FA")
            window.statusBarColor = color
            window.navigationBarColor = color
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (dark) 0 else
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }
}
