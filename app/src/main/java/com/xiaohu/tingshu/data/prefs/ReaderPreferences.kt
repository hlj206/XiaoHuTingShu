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
            .putBoolean("grid_shelf", updated.isGridShelf)
            .apply()
    }
}
