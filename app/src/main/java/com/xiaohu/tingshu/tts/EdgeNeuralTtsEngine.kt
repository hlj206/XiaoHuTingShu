package com.xiaohu.tingshu.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 内置在线拟真语音引擎（基于 Microsoft Edge Neural ReadAloud WebSocket 接口，v2 Sec-MS-GEC 协议）
 * 支持中文/英文多音色、0.5x~2.5x 语速、音调调节及音频缓存预加载。
 */
class EdgeNeuralTtsEngine(context: Context) {

    private val cacheDir = File(context.cacheDir, "neural_tts").apply { mkdirs() }
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activePlayer: MediaPlayer? = null

    private val activeWebSockets: MutableSet<WebSocket> =
        Collections.synchronizedSet(mutableSetOf<WebSocket>())

    private class HttpHandshakeException(
        val code: Int,
        val serverDate: String?,
        message: String
    ) : IllegalStateException(message)

    /**
     * 合成指定句子为本地 MP3 文件（可直接缓存供预加载复用）
     */
    suspend fun synthesizeToFile(
        text: String,
        voiceId: String,
        speechRate: Float,
        speechPitch: Float
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("空文本"))
        }

        val cacheKey = sha256Hex("$voiceId|$speechRate|$speechPitch|$cleanText").take(24)
        val outFile = File(cacheDir, "$cacheKey.mp3")
        if (outFile.exists() && outFile.length() > 256) {
            return@withContext Result.success(outFile)
        }

        runCatching {
            withTimeout(18_000L) {
                val mp3Bytes = fetchAudioBytesWithClockSkewRetry(cleanText, voiceId, speechRate, speechPitch)
                if (mp3Bytes.size < 128) {
                    throw IllegalStateException("在线语音返回音频为空")
                }
                outFile.writeBytes(mp3Bytes)
                trimCacheIfNeeded()
                outFile
            }
        }
    }

    /**
     * 播放已合成的本地 MP3 文件并挂起直到播放完毕或被取消
     */
    suspend fun playAudioFile(file: File): Result<Unit> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            stopPlayback()
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(file.absolutePath)
                    setOnCompletionListener { player ->
                        runCatching { player.release() }
                        if (activePlayer === player) activePlayer = null
                        if (cont.isActive) cont.resume(Result.success(Unit))
                    }
                    setOnErrorListener { player, what, extra ->
                        runCatching { player.release() }
                        if (activePlayer === player) activePlayer = null
                        if (cont.isActive) {
                            cont.resume(Result.failure(IllegalStateException("音频播放错误 ($what/$extra)")))
                        }
                        true
                    }
                    prepare()
                    start()
                }
                activePlayer = mp

                cont.invokeOnCancellation {
                    stopPlayback()
                }
            } catch (e: Exception) {
                stopPlayback()
                if (cont.isActive) cont.resume(Result.failure(e))
            }
        }
    }

    fun stopPlayback() {
        runCatching {
            activePlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        activePlayer = null
    }

    fun cancelNetwork() {
        val snapshot = synchronized(activeWebSockets) { activeWebSockets.toList() }
        activeWebSockets.clear()
        snapshot.forEach { runCatching { it.cancel() } }
    }

    fun stopAll() {
        cancelNetwork()
        stopPlayback()
    }

    private suspend fun fetchAudioBytesWithClockSkewRetry(
        text: String,
        voiceId: String,
        speechRate: Float,
        speechPitch: Float
    ): ByteArray {
        return try {
            fetchAudioBytesViaWebSocket(text, voiceId, speechRate, speechPitch)
        } catch (e: HttpHandshakeException) {
            if (e.code == 403 && EdgeTtsDrm.adjustClockSkewFromHttpDate(e.serverDate)) {
                fetchAudioBytesViaWebSocket(text, voiceId, speechRate, speechPitch)
            } else {
                throw e
            }
        }
    }

    private suspend fun fetchAudioBytesViaWebSocket(
        text: String,
        voiceId: String,
        speechRate: Float,
        speechPitch: Float
    ): ByteArray = suspendCancellableCoroutine { cont ->
        val connectionId = UUID.randomUUID().toString().replace("-", "")
        val wsUrl = "${EdgeTtsDrm.WSS_BASE_URL}" +
            "?TrustedClientToken=${EdgeTtsDrm.TRUSTED_CLIENT_TOKEN}" +
            "&ConnectionId=$connectionId" +
            "&Sec-MS-GEC=${EdgeTtsDrm.generateSecMsGecV2()}" +
            "&Sec-MS-GEC-Version=${EdgeTtsDrm.SEC_MS_GEC_VERSION}"

        val request = Request.Builder()
            .url(wsUrl)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("User-Agent", EdgeTtsDrm.USER_AGENT)
            .header("Accept-Encoding", "gzip, deflate, br, zstd")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "muid=${EdgeTtsDrm.generateMuid()};")
            .build()

        val audioBuffer = ByteArrayOutputStream()
        val requestId = UUID.randomUUID().toString().replace("-", "")
        val finished = AtomicBoolean(false)

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val timestamp = EdgeTtsDrm.utcTimestamp()
                val configMessage = "X-Timestamp:$timestamp\r\n" +
                    "Content-Type:application/json; charset=utf-8\r\n" +
                    "Path:speech.config\r\n\r\n" +
                    """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}""" +
                    "\r\n"
                webSocket.send(configMessage)

                val ratePercent = ((speechRate - 1.0f) * 100).toInt().coerceIn(-50, 150)
                val rateStr = if (ratePercent >= 0) "+${ratePercent}%" else "${ratePercent}%"

                val pitchHz = ((speechPitch - 1.0f) * 50).toInt().coerceIn(-25, 25)
                val pitchStr = if (pitchHz >= 0) "+${pitchHz}Hz" else "${pitchHz}Hz"

                val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
                    "<voice name='${EdgeTtsDrm.toFullVoiceName(voiceId)}'>" +
                    "<prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>" +
                    EdgeTtsDrm.sanitizeTextForSsml(text) +
                    "</prosody></voice></speak>"

                val ssmlMessage = "X-RequestId:$requestId\r\n" +
                    "Content-Type:application/ssml+xml\r\n" +
                    "X-Timestamp:${timestamp}Z\r\n" +
                    "Path:ssml\r\n\r\n" +
                    ssml
                webSocket.send(ssmlMessage)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val raw = bytes.toByteArray()
                if (raw.size > 2) {
                    val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                    val dataStart = 2 + headerLen
                    if (dataStart <= raw.size) {
                        val header = String(raw, 2, headerLen, Charsets.UTF_8)
                        if (header.contains("Path:audio") && dataStart < raw.size) {
                            audioBuffer.write(raw, dataStart, raw.size - dataStart)
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    finished.set(true)
                    activeWebSockets.remove(webSocket)
                    webSocket.close(1000, "done")
                    if (cont.isActive) {
                        cont.resume(audioBuffer.toByteArray())
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                finished.set(true)
                activeWebSockets.remove(webSocket)
                if (cont.isActive) {
                    if (response != null) {
                        cont.resumeWithException(
                            HttpHandshakeException(
                                response.code,
                                response.header("Date"),
                                "在线语音连接失败 (HTTP ${response.code}): ${t.message}"
                            )
                        )
                    } else {
                        cont.resumeWithException(
                            IllegalStateException("在线语音连接失败: ${t.message}")
                        )
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                finished.set(true)
                activeWebSockets.remove(webSocket)
                if (cont.isActive) {
                    val data = audioBuffer.toByteArray()
                    if (data.isNotEmpty()) {
                        cont.resume(data)
                    } else {
                        cont.resumeWithException(IllegalStateException("在线语音连接已关闭: $reason"))
                    }
                }
            }
        })

        activeWebSockets.add(ws)
        if (finished.get()) activeWebSockets.remove(ws)
        cont.invokeOnCancellation {
            activeWebSockets.remove(ws)
            runCatching { ws.cancel() }
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun trimCacheIfNeeded() {
        val files = cacheDir.listFiles() ?: return
        if (files.size > 40) {
            files.sortedBy { it.lastModified() }.take(files.size - 25).forEach { it.delete() }
        }
    }
}
