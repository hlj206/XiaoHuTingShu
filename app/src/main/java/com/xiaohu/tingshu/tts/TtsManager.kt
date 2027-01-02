package com.xiaohu.tingshu.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.xiaohu.tingshu.data.prefs.ReaderPreferences
import com.xiaohu.tingshu.data.repository.BookRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class TtsManager(
    private val context: Context,
    private val repository: BookRepository,
    private val preferences: ReaderPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val systemEngine = SystemTtsEngine(context)
    private val onlineEngine = EdgeNeuralTtsEngine(context)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(
        TtsPlaybackState(
            engineType = preferences.settings.value.ttsEngineType,
            voiceId = currentVoiceIdFor(preferences.settings.value.ttsEngineType),
            speechRate = preferences.settings.value.speechRate,
            speechPitch = preferences.settings.value.speechPitch,
            volumeBoostPercent = preferences.settings.value.volumeBoostPercent
        )
    )
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    private var playJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var currentSegments: List<SentenceSegment> = emptyList()
    private var currentTotalChapters: Int = 1

    private var focusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // 仅在用户主动关闭“与音乐共存”时才响应外部焦点丢失；默认共存模式下完全不受音乐软件影响
        if (!preferences.settings.value.coexistWithMusic) {
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                pause()
            }
        }
    }

    private fun currentVoiceIdFor(type: TtsEngineType): String {
        val s = preferences.settings.value
        return if (type == TtsEngineType.ONLINE_NEURAL) s.onlineVoiceId else s.systemVoiceName
    }

    fun getSystemVoices(): List<VoiceOption> = systemEngine.getAvailableVoices()

    fun startReading(
        bookId: Long,
        bookTitle: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterContent: String,
        totalChapters: Int,
        startSentenceIndex: Int = 0
    ) {
        val segments = SentenceSplitter.split(chapterContent)
        if (segments.isEmpty()) {
            _state.update { it.copy(statusMessage = "当前章节没有可朗读的文字内容") }
            return
        }

        currentSegments = segments
        currentTotalChapters = totalChapters
        val safeStart = startSentenceIndex.coerceIn(0, segments.lastIndex)

        val settings = preferences.settings.value
        _state.update {
            it.copy(
                bookId = bookId,
                bookTitle = bookTitle,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sentenceIndex = safeStart,
                totalSentences = segments.size,
                currentSentenceText = segments[safeStart].text,
                nextSentenceText = segments.getOrNull(safeStart + 1)?.text.orEmpty(),
                engineType = settings.ttsEngineType,
                voiceId = currentVoiceIdFor(settings.ttsEngineType),
                speechRate = settings.speechRate,
                speechPitch = settings.speechPitch,
                volumeBoostPercent = settings.volumeBoostPercent,
                statusMessage = null
            )
        }

        launchPlaybackLoop(safeStart)
    }

    fun togglePlayPause(
        bookId: Long,
        bookTitle: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterContent: String,
        totalChapters: Int,
        fallbackSentenceIndex: Int = 0
    ) {
        val cur = _state.value
        if (cur.isPlaying && cur.bookId == bookId) {
            pause()
        } else if (!cur.isPlaying && cur.bookId == bookId && cur.chapterIndex == chapterIndex && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(cur.sentenceIndex.coerceIn(0, currentSegments.lastIndex))
        } else {
            startReading(bookId, bookTitle, chapterIndex, chapterTitle, chapterContent, totalChapters, fallbackSentenceIndex)
        }
    }

    fun resumeIfLoaded() {
        val cur = _state.value
        if (!cur.isPlaying && cur.bookId > 0 && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(cur.sentenceIndex.coerceIn(0, currentSegments.lastIndex))
        }
    }

    fun pause() {
        playJob?.cancel()
        playJob = null
        systemEngine.stop()
        onlineEngine.stopAll()
        abandonAudioFocus()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
        AudioPlaybackService.startOrUpdate(context, _state.value)
    }

    fun stop() {
        pause()
        cancelSleepTimer()
        AudioPlaybackService.stopService(context)
    }

    fun nextSentence() {
        val cur = _state.value
        if (currentSegments.isEmpty()) return
        val next = cur.sentenceIndex + 1
        if (next < currentSegments.size) {
            if (cur.isPlaying) {
                launchPlaybackLoop(next)
            } else {
                _state.update {
                    it.copy(
                        sentenceIndex = next,
                        currentSentenceText = currentSegments[next].text,
                        nextSentenceText = currentSegments.getOrNull(next + 1)?.text.orEmpty()
                    )
                }
                AudioPlaybackService.startOrUpdate(context, _state.value)
            }
        } else {
            scope.launch { advanceToChapter(cur.chapterIndex + 1, autoPlay = cur.isPlaying) }
        }
    }

    fun previousSentence() {
        val cur = _state.value
        if (currentSegments.isEmpty()) return
        val prev = (cur.sentenceIndex - 1).coerceAtLeast(0)
        if (cur.isPlaying) {
            launchPlaybackLoop(prev)
        } else {
            _state.update {
                it.copy(
                    sentenceIndex = prev,
                    currentSentenceText = currentSegments[prev].text,
                    nextSentenceText = currentSegments.getOrNull(prev + 1)?.text.orEmpty()
                )
            }
            AudioPlaybackService.startOrUpdate(context, _state.value)
        }
    }

    fun setEngineType(type: TtsEngineType) {
        preferences.update { it.copy(ttsEngineType = type) }
        val voiceId = currentVoiceIdFor(type)
        val wasPlaying = _state.value.isPlaying
        val idx = _state.value.sentenceIndex
        _state.update { it.copy(engineType = type, voiceId = voiceId, statusMessage = null) }
        if (wasPlaying && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(idx.coerceIn(0, currentSegments.lastIndex))
        }
    }

    fun setVoice(option: VoiceOption) {
        preferences.update {
            if (option.engineType == TtsEngineType.ONLINE_NEURAL) {
                it.copy(ttsEngineType = TtsEngineType.ONLINE_NEURAL, onlineVoiceId = option.id)
            } else {
                it.copy(ttsEngineType = TtsEngineType.SYSTEM_OFFLINE, systemVoiceName = option.id)
            }
        }
        val wasPlaying = _state.value.isPlaying
        val idx = _state.value.sentenceIndex
        _state.update {
            it.copy(engineType = option.engineType, voiceId = option.id, statusMessage = null)
        }
        if (wasPlaying && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(idx.coerceIn(0, currentSegments.lastIndex))
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = ((rate * 10).toInt() / 10f).coerceIn(0.5f, 2.5f)
        preferences.update { it.copy(speechRate = clamped) }
        val wasPlaying = _state.value.isPlaying
        val idx = _state.value.sentenceIndex
        _state.update { it.copy(speechRate = clamped) }
        if (wasPlaying && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(idx.coerceIn(0, currentSegments.lastIndex))
        }
    }

    fun setSpeechPitch(pitch: Float) {
        val clamped = ((pitch * 10).toInt() / 10f).coerceIn(0.5f, 1.5f)
        preferences.update { it.copy(speechPitch = clamped) }
        val wasPlaying = _state.value.isPlaying
        val idx = _state.value.sentenceIndex
        _state.update { it.copy(speechPitch = clamped) }
        if (wasPlaying && currentSegments.isNotEmpty()) {
            launchPlaybackLoop(idx.coerceIn(0, currentSegments.lastIndex))
        }
    }

    /**
     * 设置小虎听书独立音量与响度增益（0..200%），立即生效于正在播报的音频
     */
    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(0, 200)
        preferences.update { it.copy(volumeBoostPercent = clamped) }
        _state.update { it.copy(volumeBoostPercent = clamped) }
        onlineEngine.applyVolumePercent(clamped)
        if (_state.value.bookId > 0) {
            AudioPlaybackService.syncSessionVolume(context, clamped)
        }
    }

    /**
     * 供蓝牙耳机/音量键按步进调节（每步 10%）
     */
    fun adjustVolumeByStep(deltaStep: Int) {
        val next = (_state.value.volumeBoostPercent + deltaStep * 10).coerceIn(0, 200)
        setVolumeBoostPercent(next)
    }

    fun setCoexistWithMusic(enabled: Boolean) {
        preferences.update { it.copy(coexistWithMusic = enabled) }
        if (enabled) {
            abandonAudioFocus()
        } else if (_state.value.isPlaying) {
            requestAudioFocus()
        }
    }

    fun setBluetoothControlPrefs(priorityControl: Boolean? = null, volumeForBook: Boolean? = null) {
        preferences.update {
            it.copy(
                bluetoothPriorityControl = priorityControl ?: it.bluetoothPriorityControl,
                bluetoothVolumeForBook = volumeForBook ?: it.bluetoothVolumeForBook
            )
        }
        if (_state.value.bookId > 0) {
            AudioPlaybackService.startOrUpdate(context, _state.value)
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        cancelSleepTimer()
        _state.update {
            it.copy(
                sleepTimerOption = option,
                sleepTimerRemainingSec = if (option.minutes > 0) option.minutes * 60 else 0
            )
        }
        if (option.minutes > 0) {
            sleepTimerJob = scope.launch {
                var remaining = option.minutes * 60
                while (remaining > 0 && isActive) {
                    delay(1000L)
                    remaining--
                    _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                }
                if (isActive) {
                    pause()
                    _state.update {
                        it.copy(
                            sleepTimerOption = SleepTimerOption.OFF,
                            sleepTimerRemainingSec = 0,
                            statusMessage = "定时关闭已触发，已暂停听书"
                        )
                    }
                }
            }
        }
    }

    /**
     * 快捷将当前正在朗读的句子保存为书签（供锁屏页与通知栏调用）
     */
    fun quickAddBookmark(onDone: ((Boolean) -> Unit)? = null) {
        val cur = _state.value
        if (cur.bookId <= 0 || cur.currentSentenceText.isBlank()) {
            onDone?.invoke(false)
            return
        }
        scope.launch {
            repository.addBookmark(
                bookId = cur.bookId,
                chapterIndex = cur.chapterIndex,
                chapterTitle = cur.chapterTitle,
                sentenceIndex = cur.sentenceIndex,
                snippet = cur.currentSentenceText
            )
            onDone?.invoke(true)
        }
    }

    private fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
    }

    private fun launchPlaybackLoop(startIdx: Int) {
        playJob?.cancel()
        systemEngine.stop()
        onlineEngine.stopAll()

        // 仅在关闭混音共存时才申请系统音频焦点；默认共存模式下绝不打断音乐软件，也不被音乐软件打断
        if (!preferences.settings.value.coexistWithMusic) {
            requestAudioFocus()
        }
        _state.update { it.copy(isPlaying = true, statusMessage = null) }
        AudioPlaybackService.startOrUpdate(context, _state.value)

        playJob = scope.launch {
            var idx = startIdx
            var prefetchedNext: Pair<Int, Deferred<Result<File>>>? = null

            while (isActive && idx < currentSegments.size) {
                val segment = currentSegments[idx]

                // 过滤纯标点/无有效字符的句子，避免触发在线语音空音频误判失败
                if (!EdgeNeuralTtsEngine.hasSpeakableContent(segment.text)) {
                    idx++
                    continue
                }

                val settings = preferences.settings.value
                val engineType = _state.value.engineType
                val voiceId = _state.value.voiceId
                val rate = settings.speechRate
                val pitch = settings.speechPitch
                val volPercent = settings.volumeBoostPercent
                val nextText = currentSegments.getOrNull(idx + 1)?.text.orEmpty()

                _state.update {
                    it.copy(
                        isPlaying = true,
                        sentenceIndex = idx,
                        currentSentenceText = segment.text,
                        nextSentenceText = nextText,
                        volumeBoostPercent = volPercent,
                        isBuffering = engineType == TtsEngineType.ONLINE_NEURAL
                    )
                }
                AudioPlaybackService.startOrUpdate(context, _state.value)

                // 保存进度到数据库
                val bookId = _state.value.bookId
                val chIdx = _state.value.chapterIndex
                scope.launch(Dispatchers.IO) {
                    repository.updateReadingProgress(
                        bookId = bookId,
                        chapterIndex = chIdx,
                        sentenceIndex = idx,
                        scrollIndex = 0,
                        scrollOffset = 0,
                        totalChapters = currentTotalChapters
                    )
                }

                if (engineType == TtsEngineType.ONLINE_NEURAL) {
                    val audioResult: Result<File> = if (prefetchedNext?.first == idx) {
                        val prefetched = prefetchedNext.second.await()
                        // 若后台预加载因瞬间网络抖动失败，当前句再即时补拉一次
                        if (prefetched.isSuccess) prefetched
                        else onlineEngine.synthesizeToFile(segment.text, voiceId, rate, pitch)
                    } else {
                        onlineEngine.synthesizeToFile(segment.text, voiceId, rate, pitch)
                    }

                    // 立即预加载下一有效句，减少句间停顿
                    val nextSpeakableIdx = findNextSpeakableIndex(idx + 1)
                    prefetchedNext = if (nextSpeakableIdx != null) {
                        val nextSeg = currentSegments[nextSpeakableIdx]
                        nextSpeakableIdx to async(Dispatchers.IO) {
                            onlineEngine.synthesizeToFile(nextSeg.text, voiceId, rate, pitch)
                        }
                    } else {
                        null
                    }

                    if (audioResult.isSuccess) {
                        _state.update { it.copy(isBuffering = false, statusMessage = null) }
                        val playRes = onlineEngine.playAudioFile(
                            file = audioResult.getOrThrow(),
                            volumePercent = preferences.settings.value.volumeBoostPercent
                        )
                        if (playRes.isFailure && isActive) {
                            _state.update { it.copy(statusMessage = playRes.exceptionOrNull()?.message) }
                        }
                    } else {
                        _state.update { it.copy(isBuffering = false) }
                        val failure = audioResult.exceptionOrNull()
                        Log.w("TtsManager", "在线拟真语音单句合成失败 (voice=$voiceId)，本句临时过渡，下一句继续使用在线语音", failure)
                        val rawMsg = failure?.message.orEmpty()
                        val shortReason = when {
                            rawMsg.contains("HTTP 403") -> "鉴权校验失败"
                            rawMsg.contains("imeout", ignoreCase = true) || rawMsg.contains("imed out", ignoreCase = true) -> "网络超时"
                            rawMsg.contains("UnknownHost") || rawMsg.contains("Unable to resolve") -> "网络暂不可达"
                            rawMsg.isNotBlank() -> rawMsg.take(24)
                            else -> "网络波动"
                        }
                        // 永不改写用户的 engineType！仅当前句临时离线过渡，下一句照常使用在线拟真语音
                        _state.update {
                            it.copy(statusMessage = "网络波动（$shortReason），本句临时过渡，下句自动恢复拟真语音")
                        }
                        systemEngine.speakAndWait(
                            text = segment.text,
                            speechRate = rate,
                            speechPitch = pitch,
                            voiceName = preferences.settings.value.systemVoiceName,
                            volumePercent = preferences.settings.value.volumeBoostPercent.coerceAtMost(100)
                        )
                    }
                } else {
                    _state.update { it.copy(isBuffering = false) }
                    val res = systemEngine.speakAndWait(
                        text = segment.text,
                        speechRate = rate,
                        speechPitch = pitch,
                        voiceName = voiceId,
                        volumePercent = volPercent.coerceAtMost(100)
                    )
                    if (res.isFailure && isActive) {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                statusMessage = res.exceptionOrNull()?.message ?: "离线语音播放失败"
                            )
                        }
                        break
                    }
                }

                idx++
            }

            // 本章朗读完毕
            if (isActive && idx >= currentSegments.size) {
                if (_state.value.sleepTimerOption == SleepTimerOption.END_OF_CHAPTER) {
                    pause()
                    _state.update {
                        it.copy(
                            sleepTimerOption = SleepTimerOption.OFF,
                            statusMessage = "本章已朗读完毕，定时关闭已停止"
                        )
                    }
                } else {
                    advanceToChapter(_state.value.chapterIndex + 1, autoPlay = true)
                }
            }
        }
    }

    private fun findNextSpeakableIndex(fromIdx: Int): Int? {
        for (i in fromIdx until currentSegments.size) {
            if (EdgeNeuralTtsEngine.hasSpeakableContent(currentSegments[i].text)) {
                return i
            }
        }
        return null
    }

    private suspend fun advanceToChapter(nextChapterIndex: Int, autoPlay: Boolean) {
        val bookId = _state.value.bookId
        if (bookId <= 0 || nextChapterIndex >= currentTotalChapters) {
            pause()
            _state.update { it.copy(statusMessage = "全书已朗读完毕") }
            return
        }
        val nextChapter = repository.getChapter(bookId, nextChapterIndex)
        if (nextChapter == null) {
            pause()
            return
        }
        if (autoPlay) {
            startReading(
                bookId = bookId,
                bookTitle = _state.value.bookTitle,
                chapterIndex = nextChapterIndex,
                chapterTitle = nextChapter.title,
                chapterContent = nextChapter.content,
                totalChapters = currentTotalChapters,
                startSentenceIndex = 0
            )
        } else {
            val segs = SentenceSplitter.split(nextChapter.content)
            currentSegments = segs
            _state.update {
                it.copy(
                    chapterIndex = nextChapterIndex,
                    chapterTitle = nextChapter.title,
                    sentenceIndex = 0,
                    totalSentences = segs.size,
                    currentSentenceText = segs.firstOrNull()?.text.orEmpty(),
                    nextSentenceText = segs.getOrNull(1)?.text.orEmpty()
                )
            }
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }
}
