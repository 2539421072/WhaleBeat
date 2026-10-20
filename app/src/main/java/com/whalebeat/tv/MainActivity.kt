package com.whalebeat.tv

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.whalebeat.tv.api.ApiServer
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.ui.WhaleBeatApp
import com.whalebeat.tv.ui.theme.WhaleBeatTheme

class MainActivity : ComponentActivity() {

    private lateinit var playerManager: PlayerManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val api = KuGouClient(applicationContext)
        playerManager = PlayerManager(applicationContext, api)
        ApiServer.start(applicationContext)
        ApiServer.attach(api, playerManager)
        com.whalebeat.tv.ui.theme.AppTheme.isDark =
            getSharedPreferences("whale_settings", 0).getBoolean("dark_theme", false)

        setContent {
            WhaleBeatTheme {
                WhaleBeatApp(playerManager = playerManager)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK,
                -> {
                    playerManager.togglePlayPause()
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    playerManager.togglePlayPause()
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    playerManager.togglePlayPause()
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    playerManager.next()
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    playerManager.previous()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        if (isFinishing) {
            playerManager.release()
        }
        super.onDestroy()
    }
}
