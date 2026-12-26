package com.xiaohu.tingshu.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.xiaohu.tingshu.MainActivity
import com.xiaohu.tingshu.R
import com.xiaohu.tingshu.XiaoHuApp

class AudioPlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "xiaohu_tts_playback"
        private const val NOTIFICATION_ID = 1001

        private const val ACTION_UPDATE = "com.xiaohu.tingshu.action.UPDATE"
        private const val ACTION_PLAY_PAUSE = "com.xiaohu.tingshu.action.PLAY_PAUSE"
        private const val ACTION_PREV = "com.xiaohu.tingshu.action.PREV"
        private const val ACTION_NEXT = "com.xiaohu.tingshu.action.NEXT"
        private const val ACTION_STOP = "com.xiaohu.tingshu.action.STOP"

        fun startOrUpdate(context: Context, state: TtsPlaybackState) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra("title", state.bookTitle)
                putExtra("chapter", state.chapterTitle)
                putExtra("isPlaying", state.isPlaying)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun updateNotification(context: Context, state: TtsPlaybackState) {
            if (state.bookId <= 0) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureChannel(nm)
            nm.notify(NOTIFICATION_ID, buildNotification(context, state.bookTitle, state.chapterTitle, state.isPlaying))
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, AudioPlaybackService::class.java))
            }
        }

        private fun ensureChannel(nm: NotificationManager) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "小虎听书后台朗读",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "控制语音听书播放与暂停"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }

        private fun buildNotification(
            context: Context,
            title: String,
            chapter: String,
            isPlaying: Boolean
        ): Notification {
            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            fun serviceActionIntent(action: String, reqCode: Int): PendingIntent {
                val i = Intent(context, AudioPlaybackService::class.java).apply { this.action = action }
                return PendingIntent.getService(
                    context,
                    reqCode,
                    i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title.ifBlank { "小虎听书" })
                .setContentText(chapter.ifBlank { if (isPlaying) "正在语音朗读…" else "已暂停" })
                .setContentIntent(openAppIntent)
                .setOngoing(isPlaying)
                .setOnlyAlertOnce(true)
                .addAction(
                    android.R.drawable.ic_media_previous,
                    "上一句",
                    serviceActionIntent(ACTION_PREV, 1)
                )
                .addAction(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "暂停" else "播放",
                    serviceActionIntent(ACTION_PLAY_PAUSE, 2)
                )
                .addAction(
                    android.R.drawable.ic_media_next,
                    "下一句",
                    serviceActionIntent(ACTION_NEXT, 3)
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "关闭",
                    serviceActionIntent(ACTION_STOP, 4)
                )
                .setStyle(
                    androidx.media.app.NotificationCompat.MediaStyle()
                        .setShowActionsInCompactView(0, 1, 2)
                )
                .build()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(nm)

        val app = application as XiaoHuApp
        val ttsManager = app.ttsManager

        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                if (ttsManager.state.value.isPlaying) {
                    ttsManager.pause()
                } else {
                    ttsManager.resumeIfLoaded()
                }
            }
            ACTION_PREV -> ttsManager.previousSentence()
            ACTION_NEXT -> ttsManager.nextSentence()
            ACTION_STOP -> {
                ttsManager.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val st = ttsManager.state.value
                val title = intent?.getStringExtra("title") ?: st.bookTitle
                val chapter = intent?.getStringExtra("chapter") ?: st.chapterTitle
                val isPlaying = intent?.getBooleanExtra("isPlaying", st.isPlaying) ?: st.isPlaying
                startForeground(NOTIFICATION_ID, buildNotification(this, title, chapter, isPlaying))
            }
        }
        return START_STICKY
    }
}
