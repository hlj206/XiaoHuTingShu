package com.xiaohu.tingshu.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.VolumeProviderCompat
import androidx.media.session.MediaButtonReceiver
import com.xiaohu.tingshu.MainActivity
import com.xiaohu.tingshu.R
import com.xiaohu.tingshu.XiaoHuApp
import com.xiaohu.tingshu.ui.lockscreen.LockScreenActivity

class AudioPlaybackService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private var volumeProvider: VolumeProviderCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                val app = application as? XiaoHuApp ?: return
                val isPlaying = app.ttsManager.state.value.isPlaying
                val lockEnabled = app.preferences.settings.value.lockScreenEnabled
                if (isPlaying && lockEnabled) {
                    val lockIntent = Intent(context, LockScreenActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                    runCatching { startActivity(lockIntent) }
                }
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "xiaohu_tts_playback"
        private const val NOTIFICATION_ID = 1001

        private const val ACTION_UPDATE = "com.xiaohu.tingshu.action.UPDATE"
        private const val ACTION_PLAY_PAUSE = "com.xiaohu.tingshu.action.PLAY_PAUSE"
        private const val ACTION_PREV = "com.xiaohu.tingshu.action.PREV"
        private const val ACTION_NEXT = "com.xiaohu.tingshu.action.NEXT"
        private const val ACTION_BOOKMARK = "com.xiaohu.tingshu.action.BOOKMARK"
        private const val ACTION_STOP = "com.xiaohu.tingshu.action.STOP"
        private const val ACTION_SYNC_VOLUME = "com.xiaohu.tingshu.action.SYNC_VOLUME"

        fun startOrUpdate(context: Context, state: TtsPlaybackState) {
            if (state.bookId <= 0) return
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra("title", state.bookTitle)
                putExtra("chapter", state.chapterTitle)
                putExtra("sentence", state.currentSentenceText)
                putExtra("isPlaying", state.isPlaying)
                putExtra("volumePercent", state.volumeBoostPercent)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun syncSessionVolume(context: Context, volumePercent: Int) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_SYNC_VOLUME
                putExtra("volumePercent", volumePercent)
            }
            runCatching { context.startService(intent) }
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
                    description = "控制语音听书播放、暂停、切句与快捷书签"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        initMediaSession()
        registerScreenReceiver()
    }

    override fun onDestroy() {
        releaseWakeLock()
        unregisterScreenReceiver()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun initMediaSession() {
        val app = application as XiaoHuApp
        val ttsManager = app.ttsManager
        val session = MediaSessionCompat(this, "XiaoHuTingShuSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    ttsManager.resumeIfLoaded()
                }

                override fun onPause() {
                    ttsManager.pause()
                }

                override fun onSkipToNext() {
                    ttsManager.nextSentence()
                }

                override fun onSkipToPrevious() {
                    ttsManager.previousSentence()
                }

                override fun onStop() {
                    ttsManager.stop()
                }
            })
        }
        mediaSession = session
        applySessionVolumeRouting()
    }

    /**
     * 配置蓝牙/媒体会话的音量路由：
     * 开启“蓝牙音量键优先调节听书音量”时，使用自定义 VolumeProviderCompat 映射到 0%~200% 独立音量；
     * 关闭时切回系统标准 STREAM_MUSIC 媒体音量。
     */
    private fun applySessionVolumeRouting() {
        val app = application as XiaoHuApp
        val settings = app.preferences.settings.value
        val session = mediaSession ?: return

        if (settings.bluetoothVolumeForBook) {
            val currentStep = (settings.volumeBoostPercent / 10).coerceIn(0, 20)
            val provider = object : VolumeProviderCompat(VOLUME_CONTROL_ABSOLUTE, 20, currentStep) {
                override fun onSetVolumeTo(volume: Int) {
                    val step = volume.coerceIn(0, 20)
                    currentVolume = step
                    app.ttsManager.setVolumeBoostPercent(step * 10)
                }

                override fun onAdjustVolume(direction: Int) {
                    val delta = when {
                        direction > 0 -> 1
                        direction < 0 -> -1
                        else -> 0
                    }
                    if (delta != 0) {
                        val nextStep = (currentVolume + delta).coerceIn(0, 20)
                        currentVolume = nextStep
                        app.ttsManager.setVolumeBoostPercent(nextStep * 10)
                    }
                }
            }
            volumeProvider = provider
            session.setPlaybackToRemote(provider)
        } else {
            volumeProvider = null
            session.setPlaybackToLocal(AudioManager.STREAM_MUSIC)
        }
    }

    private fun updateMediaSessionState(state: TtsPlaybackState) {
        val app = application as XiaoHuApp
        val settings = app.preferences.settings.value
        val session = mediaSession ?: return

        applySessionVolumeRouting()

        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_STOP

        val playbackState = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(
                if (state.isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                state.speechRate
            )
            .build()

        val metadata = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, state.bookTitle.ifBlank { "小虎听书" })
            .putString(
                MediaMetadataCompat.METADATA_KEY_ARTIST,
                state.currentSentenceText.ifBlank { state.chapterTitle }
            )
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, state.chapterTitle)
            .build()

        session.setPlaybackState(playbackState)
        session.setMetadata(metadata)

        // 开启蓝牙优先控制时，在播放期间保持 MediaSession 处于最高活跃优先级，确保蓝牙按键优先归小虎听书
        if (settings.bluetoothPriorityControl) {
            if (state.isPlaying) {
                session.isActive = true
            }
        } else {
            session.isActive = false
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "XiaoHuTingShu::TtsWakeLock").apply {
            setReferenceCounted(false)
            // 最长 3 小时兜底释放，避免极端异常耗电
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenOffReceiver) }
        screenReceiverRegistered = false
    }

    private fun buildNotification(
        title: String,
        chapter: String,
        sentence: String,
        isPlaying: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun serviceActionIntent(action: String, reqCode: Int): PendingIntent {
            val i = Intent(this, AudioPlaybackService::class.java).apply { this.action = action }
            return PendingIntent.getService(
                this,
                reqCode,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val mediaStyle = androidx.media.app.NotificationCompat.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { mediaStyle.setMediaSession(it) }

        val contentText = sentence.ifBlank { chapter.ifBlank { if (isPlaying) "正在语音朗读…" else "已暂停" } }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${title.ifBlank { "小虎听书" }} · $chapter")
            .setContentText(contentText)
            .setStyle(mediaStyle)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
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
                android.R.drawable.btn_star_big_off,
                "书签",
                serviceActionIntent(ACTION_BOOKMARK, 4)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "关闭",
                serviceActionIntent(ACTION_STOP, 5)
            )
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 优先让 MediaButtonReceiver 分发蓝牙耳机按键事件给 mediaSession
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            mediaSession?.let { MediaButtonReceiver.handleIntent(it, intent) }
            return START_STICKY
        }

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
            ACTION_BOOKMARK -> {
                ttsManager.quickAddBookmark { ok ->
                    if (ok) {
                        Toast.makeText(this, "已添加当前句为书签", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            ACTION_SYNC_VOLUME -> {
                val vol = intent.getIntExtra("volumePercent", app.preferences.settings.value.volumeBoostPercent)
                volumeProvider?.currentVolume = (vol / 10).coerceIn(0, 20)
            }
            ACTION_STOP -> {
                ttsManager.stop()
                releaseWakeLock()
                mediaSession?.isActive = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val st = ttsManager.state.value
                val title = intent?.getStringExtra("title") ?: st.bookTitle
                val chapter = intent?.getStringExtra("chapter") ?: st.chapterTitle
                val sentence = intent?.getStringExtra("sentence") ?: st.currentSentenceText
                val isPlaying = intent?.getBooleanExtra("isPlaying", st.isPlaying) ?: st.isPlaying

                if (isPlaying) acquireWakeLock() else releaseWakeLock()
                updateMediaSessionState(st)
                startForeground(NOTIFICATION_ID, buildNotification(title, chapter, sentence, isPlaying))
            }
        }
        return START_STICKY
    }
}
