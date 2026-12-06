package com.youssef.floatingworkspace

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Real Android Picture-in-Picture host used by the browser module. */
class PipActivity : Activity() {
    companion object {
        fun start(ctx: Context, url: String) {
            val i = Intent(ctx, PipActivity::class.java)
                .putExtra("url", url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(i)
            } catch (e: Exception) {
                Ui.toastShort(ctx, "Picture-in-Picture is unavailable")
            }
        }
    }

    private var web: WebView? = null
    private var url: String = "https://duckduckgo.com"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        url = intent.getStringExtra("url") ?: url
        val p = Palette.current()
        val root = FrameLayout(this)
        root.setBackgroundColor(p.bg)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl(this@PipActivity.url)
        }
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(p.surface)
        val pipBtn = Ui.btn(this, "Picture-in-Picture", p.accent, p.bg, p) { enterPip() }
        bar.addView(pipBtn)
        bar.addView(Ui.wspace(this, 8))
        bar.addView(Ui.btn(this, "Close", Color.TRANSPARENT, p.text, p) { finish() })
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52f), Gravity.BOTTOM))
        setContentView(root)
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < 26) {
            Ui.toastShort(this, "Picture-in-Picture needs Android 8 or newer")
            return
        }
        try {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        } catch (e: Exception) {
            Ui.toastShort(this, "Picture-in-Picture was refused by the system")
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        enterPip()
    }
}
