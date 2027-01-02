package com.xiaohu.tingshu.data.prefs

import android.content.Context
import com.xiaohu.tingshu.data.model.ReaderTheme
import com.xiaohu.tingshu.tts.TtsEngineType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReaderSettings(
    val theme: ReaderTheme = ReaderTheme.DAY,
    val fontSizeSp: Float = 19f,
    val lineHeightMultiplier: Float = 1.65f,
    val horizontalPaddingDp: Int = 20,
    val autoScrollSpeedPxPerSec: Float = 65f, // 15f..260f
    val ttsEngineType: TtsEngineType = TtsEngineType.ONLINE_NEURAL,
    val onlineVoiceId: String = "zh-CN-XiaoxiaoNeural",
    val systemVoiceName: String = "",
    val speechRate: Float = 1.0f, // 0.5f..2.5f
    val speechPitch: Float = 1.0f, // 0.5f..1.5f
    val volumeBoostPercent: Int = 160, // 0..200%，100为原声满音量，>100启用响度增益放大
    val coexistWithMusic: Boolean = true, // 与其他音乐软件混音共存，互不打断
    val bluetoothPriorityControl: Boolean = true, // 蓝牙耳机播放/切歌键优先控制小虎听书
    val bluetoothVolumeForBook: Boolean = true, // 蓝牙/音量键优先调节小虎听书独立音量
    val lockScreenEnabled: Boolean = true, // 息屏点亮自动显示锁屏听书与批注页
    val isGridShelf: Boolean = true
)

class ReaderPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("xiaohu_reader_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ReaderSettings> = _settings.asStateFlow()

    private fun load(): ReaderSettings {
        val themeName = prefs.getString("theme", ReaderTheme.DAY.name) ?: ReaderTheme.DAY.name
        val theme = runCatching { ReaderTheme.valueOf(themeName) }.getOrDefault(ReaderTheme.DAY)

        val engineName = prefs.getString("tts_engine", TtsEngineType.ONLINE_NEURAL.name)
            ?: TtsEngineType.ONLINE_NEURAL.name
        val engine = runCatching { TtsEngineType.valueOf(engineName) }
            .getOrDefault(TtsEngineType.ONLINE_NEURAL)

        return ReaderSettings(
            theme = theme,
            fontSizeSp = prefs.getFloat("font_size", 19f).coerceIn(13f, 32f),
            lineHeightMultiplier = prefs.getFloat("line_height", 1.65f).coerceIn(1.2f, 2.4f),
            horizontalPaddingDp = prefs.getInt("h_padding", 20).coerceIn(8, 40),
            autoScrollSpeedPxPerSec = prefs.getFloat("auto_scroll_speed", 65f).coerceIn(15f, 260f),
            ttsEngineType = engine,
            onlineVoiceId = prefs.getString("online_voice", "zh-CN-XiaoxiaoNeural") ?: "zh-CN-XiaoxiaoNeural",
            systemVoiceName = prefs.getString("system_voice", "") ?: "",
            speechRate = prefs.getFloat("speech_rate", 1.0f).coerceIn(0.5f, 2.5f),
            speechPitch = prefs.getFloat("speech_pitch", 1.0f).coerceIn(0.5f, 1.5f),
            volumeBoostPercent = prefs.getInt("volume_boost_percent", 160).coerceIn(0, 200),
            coexistWithMusic = prefs.getBoolean("coexist_with_music", true),
            bluetoothPriorityControl = prefs.getBoolean("bluetooth_priority_control", true),
            bluetoothVolumeForBook = prefs.getBoolean("bluetooth_volume_for_book", true),
            lockScreenEnabled = prefs.getBoolean("lock_screen_enabled", true),
            isGridShelf = prefs.getBoolean("grid_shelf", true)
        )
    }

    fun update(transform: (ReaderSettings) -> ReaderSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit()
            .putString("theme", updated.theme.name)
            .putFloat("font_size", updated.fontSizeSp)
            .putFloat("line_height", updated.lineHeightMultiplier)
            .putInt("h_padding", updated.horizontalPaddingDp)
            .putFloat("auto_scroll_speed", updated.autoScrollSpeedPxPerSec)
            .putString("tts_engine", updated.ttsEngineType.name)
            .putString("online_voice", updated.onlineVoiceId)
            .putString("system_voice", updated.systemVoiceName)
            .putFloat("speech_rate", updated.speechRate)
            .putFloat("speech_pitch", updated.speechPitch)
            .putInt("volume_boost_percent", updated.volumeBoostPercent)
            .putBoolean("coexist_with_music", updated.coexistWithMusic)
            .putBoolean("bluetooth_priority_control", updated.bluetoothPriorityControl)
            .putBoolean("bluetooth_volume_for_book", updated.bluetoothVolumeForBook)
            .putBoolean("lock_screen_enabled", updated.lockScreenEnabled)
            .putBoolean("grid_shelf", updated.isGridShelf)
            .apply()
    }
}
