package com.xiaohu.tingshu.tts

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class EdgeTtsDrmTest {

    @Test
    fun goldenVectors_matchReferenceImplementation() {
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            EdgeTtsDrm.generateSecMsGecV2(1700000000.0)
        )
        assertEquals(
            "54404AFE67C9B44A-E72E51D8B4F5F75E9A96B7E20D7877227455BC310433BD30C817CD54A1D9313E",
            EdgeTtsDrm.generateSecMsGecV2(1735689600.0)
        )
        assertEquals(
            "1EBC37F48BA52D5C-5E4290FB43C66DB9C0F27ECCA82C4E444A7C25E5828A93FA715A2E9CC94CF864",
            EdgeTtsDrm.generateSecMsGecV2(1798285800.0)
        )
    }

    @Test
    fun toFullVoiceName_coversAllPresets() {
        val p = "Microsoft Server Speech Text to Speech Voice"
        assertEquals("$p (zh-CN, XiaoxiaoNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-XiaoxiaoNeural"))
        assertEquals("$p (zh-CN, YunxiNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-YunxiNeural"))
        assertEquals("$p (zh-CN, YunjianNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-YunjianNeural"))
        assertEquals("$p (zh-CN, XiaoyiNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-XiaoyiNeural"))
        assertEquals("$p (zh-CN, YunyangNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-YunyangNeural"))
        assertEquals("$p (zh-CN-liaoning, XiaobeiNeural)", EdgeTtsDrm.toFullVoiceName("zh-CN-liaoning-XiaobeiNeural"))
        assertEquals("$p (zh-TW, HsiaoChenNeural)", EdgeTtsDrm.toFullVoiceName("zh-TW-HsiaoChenNeural"))
        assertEquals("$p (en-US, AriaNeural)", EdgeTtsDrm.toFullVoiceName("en-US-AriaNeural"))
        assertEquals("$p (en-US, AriaNeural)", EdgeTtsDrm.toFullVoiceName("$p (en-US, AriaNeural)"))
    }

    @Test
    fun sanitizeTextForSsml_removesControlCharsAndEscapes() {
        val out = EdgeTtsDrm.sanitizeTextForSsml("a\u0000b\u000Bc\u001Fd&<>\"'")
        assertEquals("a b c d&amp;&lt;&gt;&quot;&apos;", out)
    }

    @Test
    fun adjustClockSkew_parsesHttpDate() {
        try {
            EdgeTtsDrm.clockSkewSeconds = 0.0
            assertTrue(EdgeTtsDrm.adjustClockSkewFromHttpDate("Sat, 26 Dec 2026 11:47:56 GMT"))
            assertFalse(EdgeTtsDrm.adjustClockSkewFromHttpDate("not a date"))
            assertFalse(EdgeTtsDrm.adjustClockSkewFromHttpDate(null))
        } finally {
            EdgeTtsDrm.clockSkewSeconds = 0.0
        }
    }

    @Test
    fun liveSynthesis_xiaoxiaoAndXiaobei() {
        for (voice in listOf("zh-CN-XiaoxiaoNeural", "zh-CN-liaoning-XiaobeiNeural")) {
            val mp3 = synthesize("你好，欢迎使用小虎听书。", voice)
            assertTrue("$voice 返回音频过小: ${mp3.size}", mp3.size > 2000)
            val b0 = mp3[0].toInt() and 0xFF
            val b1 = mp3[1].toInt() and 0xFF
            assertTrue("$voice 缺少 MP3 同步头", b0 == 0xFF && (b1 and 0xE0) == 0xE0)
        }
    }

    private fun synthesize(text: String, voice: String): ByteArray {
        val client = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        val url = "${EdgeTtsDrm.WSS_BASE_URL}?TrustedClientToken=${EdgeTtsDrm.TRUSTED_CLIENT_TOKEN}" +
            "&ConnectionId=${UUID.randomUUID().toString().replace("-", "")}" +
            "&Sec-MS-GEC=${EdgeTtsDrm.generateSecMsGecV2()}" +
            "&Sec-MS-GEC-Version=${EdgeTtsDrm.SEC_MS_GEC_VERSION}"
        val request = Request.Builder().url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("User-Agent", EdgeTtsDrm.USER_AGENT)
            .header("Accept-Encoding", "gzip, deflate, br, zstd")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "muid=${EdgeTtsDrm.generateMuid()};")
            .build()
        val buffer = ByteArrayOutputStream()
        val latch = CountDownLatch(1)
        var error: String? = null
        client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val ts = EdgeTtsDrm.utcTimestamp()
                webSocket.send(
                    "X-Timestamp:$ts\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
                        """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}""" + "\r\n"
                )
                val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
                    "<voice name='${EdgeTtsDrm.toFullVoiceName(voice)}'>" +
                    "<prosody pitch='+0Hz' rate='+0%' volume='+0%'>${EdgeTtsDrm.sanitizeTextForSsml(text)}</prosody></voice></speak>"
                webSocket.send(
                    "X-RequestId:${UUID.randomUUID().toString().replace("-", "")}\r\n" +
                        "Content-Type:application/ssml+xml\r\nX-Timestamp:${ts}Z\r\nPath:ssml\r\n\r\n$ssml"
                )
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val raw = bytes.toByteArray()
                if (raw.size > 2) {
                    val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                    val start = 2 + headerLen
                    if (start <= raw.size && String(raw, 2, headerLen, Charsets.UTF_8).contains("Path:audio")) {
                        buffer.write(raw, start, raw.size - start)
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    webSocket.close(1000, "done")
                    latch.countDown()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                error = "HTTP ${response?.code}: ${t.message}"
                latch.countDown()
            }
        })
        assertTrue("合成超时", latch.await(25, TimeUnit.SECONDS))
        assertEquals("连接失败: $error", null, error)
        return buffer.toByteArray()
    }
}
