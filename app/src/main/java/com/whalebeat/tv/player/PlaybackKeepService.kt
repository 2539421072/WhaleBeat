package com.whalebeat.tv.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.whalebeat.tv.MainActivity

/**
 * 后台播放保活服务。
 *
 * 工程里的 [PlayerManager] 只是 Activity 持有的一个 ExoPlayer，没有任何前台服务。
 * 用户在退出面板里选「后台播放」时启动这个媒体前台服务：系统会把它当作正在播放的
 * 媒体任务，App 退到桌面后进程不会被立刻回收，通知栏里也留一条可点回 App 的通知。
 *
 * 服务本身不碰播放器（ExoPlayer 仍归 PlayerManager / Activity），只负责保活和通知。
 */
class PlaybackKeepService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "WhaleBeat"
        val artist = intent?.getStringExtra(EXTRA_ARTIST).orEmpty()
        ensureChannel()
        val notification = buildNotification(title, artist)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "后台播放", NotificationManager.IMPORTANCE_LOW).apply {
                description = "退到桌面继续放歌时的保活通知"
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(title: String, artist: String): Notification {
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist.ifBlank { "正在后台播放" })
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.whalebeat.tv.action.STOP_KEEP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val CHANNEL_ID = "whale_playback"
        private const val NOTIF_ID = 4101

        /** 启动保活（必须在 Activity 处于前台时调用）。 */
        fun start(context: Context, title: String?, artist: String?) {
            val intent = Intent(context, PlaybackKeepService::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_ARTIST, artist)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackKeepService::class.java))
        }
    }
}
