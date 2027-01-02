package com.xiaohu.tingshu.tts

enum class TtsEngineType(val displayName: String, val subtitle: String) {
    ONLINE_NEURAL("在线拟真语音", "微软神经语音 · 真人质感"),
    SYSTEM_OFFLINE("系统离线 TTS", "免流量 · 手机内置语音包")
}

data class VoiceOption(
    val id: String,
    val displayName: String,
    val description: String,
    val engineType: TtsEngineType
)

object OnlineVoices {
    val presets: List<VoiceOption> = listOf(
        VoiceOption("zh-CN-XiaoxiaoNeural", "晓晓（温柔女声）", "自然温暖 · 适合小说散文", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-CN-YunxiNeural", "云希（阳光男声）", "清朗流畅 · 适合悬疑传记", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-CN-YunjianNeural", "云健（磁性播音）", "沉稳大气 · 适合历史武侠", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-CN-XiaoyiNeural", "晓伊（甜美少女）", "轻快灵动 · 适合轻松读物", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-CN-YunyangNeural", "云扬（新闻播报）", "字正腔圆 · 适合社科知识", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-CN-liaoning-XiaobeiNeural", "晓北（东北女声）", "幽默亲切 · 轻松听书", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("zh-TW-HsiaoChenNeural", "晓臻（台湾女声）", "柔和舒缓 · 温润听感", TtsEngineType.ONLINE_NEURAL),
        VoiceOption("en-US-AriaNeural", "Aria（美式女声）", "英文原版书籍推荐", TtsEngineType.ONLINE_NEURAL)
    )
}

enum class SleepTimerOption(val label: String, val minutes: Int) {
    OFF("关闭", 0),
    MIN_15("15 分钟", 15),
    MIN_30("30 分钟", 30),
    MIN_60("60 分钟", 60),
    END_OF_CHAPTER("读完本章", -1)
}

data class SentenceSegment(
    val index: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int
)

data class TtsPlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val bookId: Long = -1L,
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val sentenceIndex: Int = 0,
    val totalSentences: Int = 0,
    val currentSentenceText: String = "",
    val nextSentenceText: String = "",
    val engineType: TtsEngineType = TtsEngineType.ONLINE_NEURAL,
    val voiceId: String = "zh-CN-XiaoxiaoNeural",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val volumeBoostPercent: Int = 160,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int = 0,
    val statusMessage: String? = null
)
