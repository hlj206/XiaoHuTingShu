package com.xiaohu.tingshu.tts

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Edge 在线朗读服务的 DRM / 协议工具（纯 JVM，无 Android 依赖）。
 * 对标 rany2/edge-tts 的 v2 Sec-MS-GEC 令牌算法。
 * 所有 32 位无符号运算均使用 Long 并在每步按 0xFFFFFFFF 掩码。
 */
object EdgeTtsDrm {
    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
    const val CHROMIUM_MAJOR_VERSION = "143"
    const val SEC_MS_GEC_VERSION = "2-143.0.3650.75"
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0"
    const val WSS_BASE_URL =
        "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"

    private const val MASK = 0xFFFFFFFFL
    private const val WIN_EPOCH = 11644473600L

    // ---------------- 时钟偏移 ----------------

    @Volatile
    var clockSkewSeconds: Double = 0.0

    fun getUnixTimestampSeconds(): Double = System.currentTimeMillis() / 1000.0 + clockSkewSeconds

    /** 用服务器返回的 HTTP Date 头校正本地时钟偏移，成功返回 true。 */
    fun adjustClockSkewFromHttpDate(serverDateHeader: String?): Boolean {
        if (serverDateHeader.isNullOrBlank()) return false
        return try {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("GMT")
            val serverSec = fmt.parse(serverDateHeader.trim())!!.time / 1000.0
            clockSkewSeconds += serverSec - getUnixTimestampSeconds()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun generateMuid(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.toHexUpper()
    }

    // ---------------- Sec-MS-GEC v2 ----------------

    private val SHA256_INITIAL = longArrayOf(
        0x6A09E667L, 0xBB67AE85L, 0x3C6EF372L, 0xA54FF53AL,
        0x510E527FL, 0x9B05688CL, 0x1F83D9ABL, 0x5BE0CD19L
    )
    private val SHA256_STATE = longArrayOf(
        0xFD9FBEA2L, 0x91243CE7L, 0xBE499094L, 0xCD2E1E0AL,
        0x6C006F49L, 0x04BD35ABL, 0xFEB0A7E4L, 0x03EFFBD2L
    )
    private val SHA256_SCHEDULE = longArrayOf(
        0xEB24BF9EL, 0x1558691FL, 0xA0C09EE2L, 0x0CFA32BAL,
        0xA622EE8CL, 0xD1DD9491L, 0xC0DD25A0L, 0xF9E70AB6L,
        0xF0C31573L, 0x7058CE4EL, 0x7188E606L, 0x00E5AB33L,
        0xD258B060L, 0x72766564L
    )
    private val SHA256_ROUND_CONSTANTS = longArrayOf(
        0x428A2F98L, 0x71374491L, 0xB5C0FBCFL, 0xE9B5DBA5L, 0x3956C25BL, 0x59F111F1L, 0x923F82A4L, 0xAB1C5ED5L,
        0xD807AA98L, 0x12835B01L, 0x243185BEL, 0x550C7DC3L, 0x72BE5D74L, 0x80DEB1FEL, 0x9BDC06A7L, 0xC19BF174L,
        0xE49B69C1L, 0xEFBE4786L, 0x0FC19DC6L, 0x240CA1CCL, 0x2DE92C6FL, 0x4A7484AAL, 0x5CB0A9DCL, 0x76F988DAL,
        0x983E5152L, 0xA831C66DL, 0xB00327C8L, 0xBF597FC7L, 0xC6E00BF3L, 0xD5A79147L, 0x06CA6351L, 0x14292967L,
        0x27B70A85L, 0x2E1B2138L, 0x4D2C6DFCL, 0x53380D13L, 0x650A7354L, 0x766A0ABBL, 0x81C2C92EL, 0x92722C85L,
        0xA2BFE8A1L, 0xA81A664BL, 0xC24B8B70L, 0xC76C51A3L, 0xD192E819L, 0xD6990624L, 0xF40E3585L, 0x106AA070L,
        0x19A4C116L, 0x1E376C08L, 0x2748774CL, 0x34B0BCB5L, 0x391C0CB3L, 0x4ED8AA4AL, 0x5B9CCA4FL, 0x682E6FF3L,
        0x748F82EEL, 0x78A5636FL, 0x84C87814L, 0x8CC70208L, 0x90BEFFFAL, 0xA4506CEBL, 0xBEF9A3F7L, 0xC67178F2L
    )
    private const val SHA256_ADJUSTMENT = 0xC9DC06A7L
    private val SHA256_BLOCK_CONSTANTS: LongArray = SHA256_ROUND_CONSTANTS.copyOf().also { it[14] = SHA256_ADJUSTMENT }
    private const val SHA256_SIGMA0_ADJUSTMENT = 0x059C0B80L
    private const val SHA256_SIGMA1_ADJUSTMENT = 0x000B92C0L

    private val CS64_COEFFICIENTS = arrayOf(
        longArrayOf(0xE82E91B1L, 0xB32700D0L),
        longArrayOf(0x44DE24C6L, 0x88DFF51DL),
        longArrayOf(0x3BEB65BCL, 0x29514038L),
        longArrayOf(0xC89C5933L, 0xB328CBDFL),
        longArrayOf(0x8D1EC211L, 0xD405B4D5L),
        longArrayOf(0x314EF5D5L, 0x26E55F3CL),
        longArrayOf(0xE92491B1L, 0x607801C6L),
        longArrayOf(0xF0A5B9D5L, 0x82B2C1FBL),
        longArrayOf(0x06064CF3L, 0xFA51A3DAL),
        longArrayOf(0xDA79FA60L, 0x207CC464L),
        longArrayOf(0xBED20560L, 0x3C3C74F3L),
        longArrayOf(0x89F9C9F8L, 0xD2D14B61L),
        longArrayOf(0x35FA38C6L, 0xBB04A2C1L),
        longArrayOf(0xCB49E3C6L, 0xC5626167L)
    )
    private const val CS64_FACTOR = 0x82893933L
    private const val CS64_ADJUSTMENT0 = 0xF2F90B1AL
    private const val CS64_ADJUSTMENT1 = 0x0B1A0000L

    private fun rol16(v: Long): Long {
        val x = v and MASK
        return ((x shl 16) or (x ushr 16)) and MASK
    }

    private fun ror(x: Long, n: Int): Long = ((x ushr n) or (x shl (32 - n))) and MASK

    private fun sigma0(v: Long): Long =
        ((v ushr 7) xor (v shl 25) xor (v ushr 18) xor (v shl 14) xor (v ushr 3)) and MASK

    private fun sigma1(v: Long): Long =
        ((v ushr 17) xor (v shl 15) xor (v ushr 19) xor (v shl 13) xor (v ushr 10)) and MASK

    private fun wordsLe4Even(data: ByteArray): LongArray {
        val padded = data.copyOf(((data.size + 3) / 4) * 4)
        if (padded.isEmpty()) return LongArray(0)
        var count = padded.size / 4
        if (count % 2 == 1) count += 1
        val words = LongArray(count)
        for (i in 0 until padded.size / 4) {
            val b = i * 4
            words[i] = (padded[b].toLong() and 0xFF) or
                ((padded[b + 1].toLong() and 0xFF) shl 8) or
                ((padded[b + 2].toLong() and 0xFF) shl 16) or
                ((padded[b + 3].toLong() and 0xFF) shl 24)
        }
        return words
    }

    private fun sha256Rounds(state: LongArray, words: LongArray, firstRound: Int): LongArray {
        var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
        var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
        val consts = if (firstRound == 14) SHA256_BLOCK_CONSTANTS else SHA256_ROUND_CONSTANTS
        for (i in firstRound until 64) {
            val s1 = ror(e, 6) xor ror(e, 11) xor ror(e, 25)
            val ch = g xor (e and (f xor g))
            val t1 = (h + s1 + ch + consts[i] + words[i]) and MASK
            val s0 = ror(a, 2) xor ror(a, 13) xor ror(a, 22)
            val maj = (a and b) or (c and (a or b))
            val t2 = (s0 + maj) and MASK
            h = g; g = f; f = e
            e = (d + t1) and MASK
            d = c; c = b; b = a
            a = (t1 + t2) and MASK
        }
        return longArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expandSchedule(words: LongArray, firstWord: Int) {
        for (index in firstWord until 64) {
            val x = words[index - 2]
            val y = words[index - 15]
            words[index] = (sigma1(x) + words[index - 7] + sigma0(y) + words[index - 16]) and MASK
        }
    }

    private fun sha256Init(data7: ByteArray): LongArray {
        val words = LongArray(64)
        words[14] = ((data7[0].toLong() and 0xFF) shl 16) or
            ((data7[1].toLong() and 0xFF) shl 8) or
            (data7[2].toLong() and 0xFF)
        words[15] = ((data7[3].toLong() and 0xFF) shl 24) or
            ((data7[4].toLong() and 0xFF) shl 16) or
            ((data7[5].toLong() and 0xFF) shl 8) or
            (data7[6].toLong() and 0xFF)
        for (index in 16 until 30) {
            var value = SHA256_SCHEDULE[index - 16]
            if (index - 2 >= 14) {
                value += if (index == 16) {
                    sigma1(words[index - 2]) xor SHA256_SIGMA1_ADJUSTMENT
                } else {
                    sigma1(words[index - 2])
                }
            }
            if (index - 7 >= 14) {
                value += words[index - 7]
            }
            if (index - 15 >= 14) {
                value += if (index == 29) {
                    sigma0(words[index - 15]) xor SHA256_SIGMA0_ADJUSTMENT
                } else {
                    sigma0(words[index - 15])
                }
            }
            words[index] = value and MASK
        }
        words[30] = (sigma1(words[28]) + words[23] + sigma0(words[15]) + words[14] +
            SHA256_ADJUSTMENT - SHA256_ROUND_CONSTANTS[14]) and MASK
        expandSchedule(words, 31)
        val working = sha256Rounds(SHA256_STATE, words, 14)
        return LongArray(8) { (SHA256_INITIAL[it] + working[it]) and MASK }
    }

    private fun sha256Digest(data: ByteArray): ByteArray {
        require(data.size >= 7) { "Token salt must contain at least seven bytes" }
        val length = 57 + data.size
        val padCount = (((55 - length) % 64) + 64) % 64
        val body = data.copyOfRange(7, data.size)
        val padded = ByteArray(body.size + 1 + padCount + 8)
        System.arraycopy(body, 0, padded, 0, body.size)
        padded[body.size] = 0x80.toByte()
        val bitLen = length.toLong() * 8L
        for (i in 0 until 8) {
            padded[padded.size - 1 - i] = ((bitLen ushr (8 * i)) and 0xFF).toByte()
        }
        var state = sha256Init(data.copyOfRange(0, 7))
        var offset = 0
        while (offset < padded.size) {
            val words = LongArray(64)
            for (i in 0 until 16) {
                val b = offset + i * 4
                words[i] = ((padded[b].toLong() and 0xFF) shl 24) or
                    ((padded[b + 1].toLong() and 0xFF) shl 16) or
                    ((padded[b + 2].toLong() and 0xFF) shl 8) or
                    (padded[b + 3].toLong() and 0xFF)
            }
            expandSchedule(words, 16)
            val working = sha256Rounds(state, words, 0)
            state = LongArray(8) { (state[it] + working[it]) and MASK }
            offset += 64
        }
        val out = ByteArray(32)
        for (i in 0 until 8) {
            out[i * 4] = ((state[i] ushr 24) and 0xFF).toByte()
            out[i * 4 + 1] = ((state[i] ushr 16) and 0xFF).toByte()
            out[i * 4 + 2] = ((state[i] ushr 8) and 0xFF).toByte()
            out[i * 4 + 3] = (state[i] and 0xFF).toByte()
        }
        return out
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): LongArray {
        fun le32(arr: ByteArray, off: Int): Long =
            (arr[off].toLong() and 0xFF) or
                ((arr[off + 1].toLong() and 0xFF) shl 8) or
                ((arr[off + 2].toLong() and 0xFF) shl 16) or
                ((arr[off + 3].toLong() and 0xFF) shl 24)

        val keyA = le32(digest, 0) or 1L
        val keyB = le32(digest, 4) or 1L
        val factors = longArrayOf((keyA * CS64_FACTOR) and MASK, (keyB * CS64_FACTOR) and MASK)
        val terms = ArrayList<Long>()
        val offsets = ArrayList<Long>()
        for ((index, pair) in CS64_COEFFICIENTS.withIndex()) {
            terms.add((pair[0] * factors[index % 2]) and MASK)
            offsets.add(pair[1])
        }
        val words = wordsLe4Even(byteArrayOf(0) + data)
        for ((index, word) in words.withIndex()) {
            var term = word * (if (index % 2 == 0) keyA else keyB)
            var offset = rol16(word) * (if (index % 2 == 0) 0xEF0569FBL else 0xC31713DBL)
            if (index == 0) {
                term += CS64_ADJUSTMENT0 * factors[0]
                offset += CS64_ADJUSTMENT1
            }
            terms.add(term and MASK)
            offsets.add(offset and MASK)
        }
        var swapAcc = 0L
        var swapLast = 0L
        var state = 0L
        var acc = 0L
        var index = 0
        while (index < terms.size) {
            val x = terms[index]
            val y = terms[index + 1]
            var t = rol16((offsets[index] + x) and MASK)
            var q = (t * 0x76F50F34L) and MASK
            swapAcc += ((rol16(q) * 0xC3EFEA97L) + q) and MASK
            t = rol16((offsets[index + 1] + y) and MASK)
            q = (t * 0x1881CE3CL) and MASK
            swapLast = ((rol16(q) * 0x35BD1EC9L) + q) and MASK
            swapAcc = (swapAcc + swapLast) and MASK

            state = (state * keyA + x) and MASK
            state = (rol16(state) * 0xCF98B111L) and MASK
            state = (rol16(state) * 0x87085B9FL) and MASK
            state = (rol16(state) * 0x12CEB96DL) and MASK
            state = (rol16(state) * 0x257E1D83L) and MASK
            acc += state
            t = (state * keyB + y) and MASK
            t = (rol16(t) * 0xA27416F5L) and MASK
            t = (rol16(t) * 0xD38396FFL) and MASK
            state = (rol16((rol16(t) * 0x7C932B89L) and MASK) * 0xBFA49F69L) and MASK
            acc = (acc + state) and MASK
            index += 2
        }
        return longArrayOf((swapLast xor state) and MASK, (swapAcc xor acc) and MASK)
    }

    private fun le32Bytes(v: Long): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 24) and 0xFF).toByte()
    )

    private fun ByteArray.toHexUpper(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) sb.append(String.format(Locale.US, "%02X", b.toInt() and 0xFF))
        return sb.toString()
    }

    fun generateSecMsGecV2(unixTimestampSeconds: Double? = null): String {
        var t = (unixTimestampSeconds ?: getUnixTimestampSeconds()) + WIN_EPOCH.toDouble()
        t -= t % 300.0
        val ticks = t.toLong() * 10_000_000L
        val data = (ticks.toString() + TRUSTED_CLIENT_TOKEN).toByteArray(Charsets.US_ASCII)
        val digest = sha256Digest(data)
        val cs = cs64Digest(data, digest)
        val cs64Hex = (le32Bytes(cs[0]) + le32Bytes(cs[1])).toHexUpper()
        return cs64Hex + "-" + digest.toHexUpper()
    }

    // ---------------- 协议辅助 ----------------

    private const val FULL_VOICE_PREFIX = "Microsoft Server Speech Text to Speech Voice"
    private val VOICE_REGEX = Regex("^([a-z]{2,}(?:-[A-Z][a-z]{3})?)-([A-Z]{2,})-(.+Neural)$")

    fun toFullVoiceName(voiceId: String): String {
        if (voiceId.startsWith(FULL_VOICE_PREFIX)) return voiceId
        val m = VOICE_REGEX.matchEntire(voiceId) ?: return voiceId
        val lang = m.groupValues[1]
        var region = m.groupValues[2]
        var name = m.groupValues[3]
        val dash = name.indexOf('-')
        if (dash != -1) {
            region = region + "-" + name.substring(0, dash)
            name = name.substring(dash + 1)
        }
        return "$FULL_VOICE_PREFIX ($lang-$region, $name)"
    }

    fun sanitizeTextForSsml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            val code = ch.code
            val bad = code in 0..8 || code == 11 || code == 12 || code in 14..31
            when {
                bad -> sb.append(' ')
                ch == '&' -> sb.append("&amp;")
                ch == '<' -> sb.append("&lt;")
                ch == '>' -> sb.append("&gt;")
                ch == '"' -> sb.append("&quot;")
                ch == '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val DAYS = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun utcTimestamp(): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
        return String.format(
            Locale.US,
            "%s %s %02d %04d %02d:%02d:%02d GMT+0000 (Coordinated Universal Time)",
            DAYS[cal.get(Calendar.DAY_OF_WEEK) - 1],
            MONTHS[cal.get(Calendar.MONTH)],
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.YEAR),
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND)
        )
    }
}
