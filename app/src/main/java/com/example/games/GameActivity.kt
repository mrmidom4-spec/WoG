package com.example.games

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.*

class GameActivity : Activity() {
    private lateinit var web: WebView
    private var mode = "offline"
    private var room = ""
    private var maxPlayers = 2
    private lateinit var store: Session
    private val net by lazy {
        Net(applicationContext, store) { e ->
            runOnUiThread {
                if (!isDestroyed) web.evaluateJavascript("window.onWoG && onWoG($e)", null)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")!!
        mode = intent.getStringExtra("mode")!!
        val manifest = Games.manifest(this, id)
        room = "$id@${manifest.getString("version")}"
        store = Session(this, id, room)
        maxPlayers = manifest.getJSONObject("players").getInt("max")
        requestedOrientation = when (manifest.optString("orientation")) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                Games.serve(this@GameActivity, request.url)
                    ?: WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.url.host != "$id.wog.invalid"
        }
        web.addJavascriptInterface(GameBridge(), "WoG")
        setContentView(web)
        web.loadUrl("${Games.origin(id)}/index.html")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        @Suppress("DEPRECATION")
        if (hasFocus) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onPause() { web.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onDestroy() { net.close(); web.destroy(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        AlertDialog.Builder(this).setMessage("الخروج من اللعبة؟")
            .setPositiveButton("نعم") { _, _ -> finish() }
            .setNegativeButton("لا", null).show()
    }

    inner class GameBridge {
        @JavascriptInterface fun getMode() = mode
        @JavascriptInterface fun host() = net.host(room, maxPlayers)
        @JavascriptInterface fun join() = net.join(room)
        @JavascriptInterface fun send(to: Int, data: String) = net.send(to, data)
        @JavascriptInterface fun leave() = net.close()
        @JavascriptInterface fun saveState(state: String) = net.save(state)
        @JavascriptInterface fun getSavedState() = store.load()?.optString("state") ?: ""
        @JavascriptInterface fun endSession() = store.delete()
        @JavascriptInterface fun exitGame() = runOnUiThread { finish() }
    }
}
