package com.whalebeat.tv

import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Minimal native MV surface used by the LAN API.
 *
 * It accepts a direct video URL (MP4 / HLS / WebM) and lets the platform
 * MediaPlayer/VideoView decode it. If the caller only has an MV page URL,
 * the WebView fallback opens that page instead.
 */
class MvPlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }

        val video = VideoView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            val controller = MediaController(this@MvPlayerActivity)
            controller.setAnchorView(this)
            setMediaController(controller)
            setOnPreparedListener { it.start() }
            setOnCompletionListener { finish() }
            setOnErrorListener { _, _, _ ->
                openWebFallback(url)
                true
            }
            setVideoURI(Uri.parse(url))
        }
        root.addView(video)

        val caption = TextView(this).apply {
            text = title.ifBlank { "MV" }
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            setPadding(36, 24, 36, 24)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.START }
        }
        root.addView(caption)
        setContentView(root)

        if (url.isBlank()) {
            openWebFallback(url)
            return
        }
        root.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) {
                finish()
                true
            } else false
        }
    }

    private fun openWebFallback(url: String) {
        if (url.isBlank()) { finish(); return }
        val web = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            loadUrl(url)
        }
        setContentView(web)
    }

    companion object {
        const val EXTRA_URL = "mv_url"
        const val EXTRA_TITLE = "mv_title"
    }
}
