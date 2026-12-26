package com.xiaohu.tingshu.parser

import com.xiaohu.tingshu.data.model.BookFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object TxtParser {

    private val CHAPTER_REGEX = Regex(
        """^\s*(第[零一二三四五六七八九十百千万两0-9]+[章节卷回部篇集节][^\n]{0,40}|Chapter\s+\d+[^\n]{0,40}|CHAPTER\s+\d+[^\n]{0,40}|序言|序章|楔子|前言|引子|尾声|后记|番外[^\n]{0,30})\s*$""",
        RegexOption.MULTILINE
    )

    private const val MAX_SINGLE_CHAPTER_CHARS = 15000

    fun parse(file: File, fallbackTitle: String): ParsedBook {
        val bytes = file.readBytes()
        val charset = detectCharset(bytes)
        val rawText = String(bytes, charset)
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val title = fallbackTitle.substringBeforeLast('.').ifBlank { file.nameWithoutExtension }
        val chapters = splitChapters(rawText)

        return ParsedBook(
            title = title,
            author = "本地文档",
            format = BookFormat.TXT,
            chapters = chapters.ifEmpty {
                listOf(ParsedChapter(title = "正文", content = rawText.ifBlank { "（空文档）" }))
            }
        )
    }

    private fun detectCharset(bytes: ByteArray): Charset {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return Charsets.UTF_8
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        }

        // 校验前 64KB 是否为合法 UTF-8
        val sampleLen = minOf(bytes.size, 65536)
        val utf8Valid = try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, 0, sampleLen))
            true
        } catch (_: Exception) {
            false
        }

        return if (utf8Valid) {
            Charsets.UTF_8
        } else {
            runCatching { Charset.forName("GB18030") }
                .getOrElse { runCatching { Charset.forName("GBK") }.getOrDefault(Charsets.UTF_8) }
        }
    }

    private fun splitChapters(text: String): List<ParsedChapter> {
        val matches = CHAPTER_REGEX.findAll(text).toList()
        if (matches.size >= 2) {
            val result = mutableListOf<ParsedChapter>()
            val firstStart = matches.first().range.first
            if (firstStart > 80) {
                val preface = text.substring(0, firstStart).trim()
                if (preface.isNotBlank()) {
                    result.addAll(chunkIfTooLong("前言", preface))
                }
            }
            for (i in matches.indices) {
                val m = matches[i]
                val title = m.value.trim()
                val start = m.range.last + 1
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
                val content = if (start < end) text.substring(start, end).trim() else ""
                if (content.isNotBlank()) {
                    result.addAll(chunkIfTooLong(title, content))
                }
            }
            if (result.isNotEmpty()) return result
        }

        // 未匹配到明显章节时，按合理字数切片，保证流畅渲染与朗读
        return chunkByLength(text.trim())
    }

    private fun chunkIfTooLong(title: String, content: String): List<ParsedChapter> {
        if (content.length <= MAX_SINGLE_CHAPTER_CHARS) {
            return listOf(ParsedChapter(title = title, content = content))
        }
        val chunks = mutableListOf<ParsedChapter>()
        var offset = 0
        var part = 1
        while (offset < content.length) {
            var end = minOf(offset + MAX_SINGLE_CHAPTER_CHARS, content.length)
            if (end < content.length) {
                val nl = content.lastIndexOf('\n', end)
                if (nl > offset + MAX_SINGLE_CHAPTER_CHARS / 2) {
                    end = nl
                }
            }
            val sub = content.substring(offset, end).trim()
            if (sub.isNotBlank()) {
                val partTitle = if (part == 1) title else "$title（续$part）"
                chunks.add(ParsedChapter(title = partTitle, content = sub))
                part++
            }
            offset = end
        }
        return chunks
    }

    private fun chunkByLength(text: String): List<ParsedChapter> {
        if (text.isBlank()) return emptyList()
        val chunkSize = 8000
        if (text.length <= chunkSize) {
            return listOf(ParsedChapter(title = "正文", content = text))
        }
        val result = mutableListOf<ParsedChapter>()
        var offset = 0
        var index = 1
        while (offset < text.length) {
            var end = minOf(offset + chunkSize, text.length)
            if (end < text.length) {
                val nl = text.lastIndexOf('\n', end)
                if (nl > offset + chunkSize / 2) {
                    end = nl
                }
            }
            val sub = text.substring(offset, end).trim()
            if (sub.isNotBlank()) {
                result.add(ParsedChapter(title = "第 $index 节", content = sub))
                index++
            }
            offset = end
        }
        return result
    }
}
