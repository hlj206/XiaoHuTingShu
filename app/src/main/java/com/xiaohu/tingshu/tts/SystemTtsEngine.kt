package com.xiaohu.tingshu.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

class SystemTtsEngine(context: Context) {

    private var tts: TextToSpeech? = null
    private val readyDeferred = CompletableDeferred<Boolean>()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.SIMPLIFIED_CHINESE
                readyDeferred.complete(true)
            } else {
                readyDeferred.complete(false)
            }
        }
    }

    suspend fun awaitReady(): Boolean = readyDeferred.await()

    fun getAvailableVoices(): List<VoiceOption> {
        val engine = tts ?: return emptyList()
        val voices: Set<Voice> = runCatching { engine.voices }.getOrNull() ?: return emptyList()
        return voices
            .filter { !it.isNetworkConnectionRequired }
            .filter { it.locale.language in setOf("zh", "en") }
            .sortedWith(compareByDescending<Voice> { it.locale.language == "zh" }.thenBy { it.name })
            .take(15)
            .map { v ->
                val langLabel = if (v.locale.language == "zh") "中文" else "英文"
                VoiceOption(
                    id = v.name,
                    displayName = "${v.locale.displayName} ($langLabel)",
                    description = v.name,
                    engineType = TtsEngineType.SYSTEM_OFFLINE
                )
            }
    }

    suspend fun speakAndWait(
        text: String,
        speechRate: Float,
        speechPitch: Float,
        voiceName: String,
        volumePercent: Int = 100
    ): Result<Unit> {
        if (!awaitReady()) {
            return Result.failure(IllegalStateException("手机系统 TTS 引擎初始化失败，请检查系统文字转语音设置"))
        }
        val engine = tts ?: return Result.failure(IllegalStateException("TTS 未就绪"))

        engine.setSpeechRate(speechRate.coerceIn(0.5f, 2.5f))
        engine.setPitch(speechPitch.coerceIn(0.5f, 1.5f))

        if (voiceName.isNotBlank()) {
            runCatching {
                engine.voices?.firstOrNull { it.name == voiceName }?.let { engine.voice = it }
            }
        } else {
            runCatching { engine.language = Locale.SIMPLIFIED_CHINESE }
        }

        val volumeFloat = (volumePercent / 100f).coerceIn(0f, 1f)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFloat)
        }

        val utteranceId = UUID.randomUUID().toString()
        return suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit

                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.success(Unit))
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("系统语音播报出错")))
                    }
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("系统语音播报失败（错误码 $errorCode）")))
                    }
                }
            })

            cont.invokeOnCancellation {
                runCatching { engine.stop() }
            }

            val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (res != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(Result.failure(IllegalStateException("系统 TTS 无法启动朗读")))
            }
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
