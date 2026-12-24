package com.whalebeat.tv

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.whalebeat.tv.api.ApiServer
import com.whalebeat.tv.data.KuGouClient
import com.whalebeat.tv.player.MvPlayerController
import com.whalebeat.tv.player.PlayerManager
import com.whalebeat.tv.ui.WhaleBeatApp
import com.whalebeat.tv.ui.theme.WhaleBeatTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var playerManager: PlayerManager

    /**
     * MV 页在前台时指向它自己的播放器。遥控器/耳机的媒体键必须跟着走，
     * 否则在 MV 页按暂停会去暂停「已经停了的歌」。
     */
    private var mvPlayer: MvPlayerController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // 尽早装上：崩溃日志要能抓到 setContent 之后的一切问题。
        CrashLogger.install(applicationContext)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val api = KuGouClient(applicationContext)
        playerManager = PlayerManager(applicationContext, api)
        val settings = getSharedPreferences("whale_settings", 0)
        com.whalebeat.tv.ui.theme.AppTheme.isDark = settings.getBoolean("dark_theme", false)
        com.whalebeat.tv.ui.theme.AppTheme.fontScale = settings.getFloat("font_scale", 1.15f)
        com.whalebeat.tv.ui.theme.AppTheme.reducedMotion = settings.getBoolean("reduced_motion", false)
        com.whalebeat.tv.ui.theme.AppTheme.lyricBlur = settings.getInt("lyric_blur", 96)
        com.whalebeat.tv.ui.theme.AppTheme.petEnabled = settings.getBoolean("pet_enabled", true)
        com.whalebeat.tv.ui.theme.AppTheme.apiEnabled = settings.getBoolean("api_enabled", true)
        com.whalebeat.tv.ui.theme.AppTheme.mvKtvFirst = settings.getBoolean("mv_ktv_first", false)
        com.whalebeat.tv.ui.theme.AppTheme.lyricOffsetMs = settings.getLong("ktv_lyric_offset", 0L)
        com.whalebeat.tv.ui.theme.AppTheme.ktvLyricScale = settings.getFloat("ktv_lyric_scale", 1f)
        com.whalebeat.tv.ui.theme.AppTheme.backgroundPath =
            settings.getString("custom_bg", null)?.takeIf { java.io.File(it).exists() }

        // Bind first, listen only if the switch is on: the socket is what costs
        // resources, not the wiring.
        ApiServer.attach(api, playerManager)
        if (com.whalebeat.tv.ui.theme.AppTheme.apiEnabled) {
            ApiServer.start(applicationContext)
        }

        setContent {
            WhaleBeatTheme {
                WhaleBeatApp(
                    playerManager = playerManager,
                    onMvPlayer = { mvPlayer = it },
                )
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val mv = mvPlayer
            if (mv != null) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_HEADSETHOOK,
                    KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE,
                    -> {
                        mv.togglePlayPause()
                        return true
                    }

                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        mv.next()
                        return true
                    }

                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        mv.previous()
                        return true
                    }
                }
            }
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

    private var pendingAfterPermission: (() -> Unit)? = null
    private var permissionWait: Job? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { finishAfterPermission() }

    private fun finishAfterPermission() {
        val action = pendingAfterPermission ?: return
        pendingAfterPermission = null
        permissionWait?.cancel()
        permissionWait = null
        action()
    }

    /**
     * 需要通知权限（Android 13+）时先弹系统授权框，用户选完再执行 [action]。
     *
     * 之前是「先请求权限、紧接着就退到桌面」，授权框还没来得及显示就被一起带走，
     * 结果通知权限永远是拒绝的。现在等授权框返回；系统不弹框或 6 秒内没结果也照常执行，
     * 绝不把「后台播放」卡住。
     */
    fun withNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
            return
        }
        pendingAfterPermission = action
        permissionWait = lifecycleScope.launch {
            delay(6_000)
            finishAfterPermission()
        }
        runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}
