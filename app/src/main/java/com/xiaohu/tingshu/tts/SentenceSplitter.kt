package com.xiaohu.tingshu.tts

object SentenceSplitter {

    private val END_CHARS = setOf('。', '！', '？', '!', '?', '；', ';', '\n')
    private const val MAX_SEGMENT_LEN = 120

    /**
     * 将整章文本拆分为适合朗读与逐句高亮的句子列表，并记录每句在原文中的起止偏移。
     */
    fun split(text: String): List<SentenceSegment> {
        if (text.isBlank()) return emptyList()

        val segments = mutableListOf<SentenceSegment>()
        var start = 0
        var i = 0
        val n = text.length

        while (i < n) {
            val ch = text[i]
            val isEndChar = ch in END_CHARS
            val currentLen = i - start + 1

            if (isEndChar || currentLen >= MAX_SEGMENT_LEN) {
                var end = i + 1
                // 吞掉紧跟在句号/感叹号后的引号或括号
                while (end < n && text[end] in setOf('”', '’', '"', '\'', '」', '』', ')', '）', '》')) {
                    end++
                }
                val rawSlice = text.substring(start, end)
                val trimmed = rawSlice.trim()
                if (trimmed.isNotEmpty()) {
                    val leadingSpaces = rawSlice.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                    val segStart = start + leadingSpaces
                    val segEnd = segStart + trimmed.length
                    segments.add(
                        SentenceSegment(
                            index = segments.size,
                            text = trimmed,
                            startOffset = segStart,
                            endOffset = segEnd
                        )
                    )
                }
                start = end
                i = end
            } else {
                i++
            }
        }

        if (start < n) {
            val rawSlice = text.substring(start, n)
            val trimmed = rawSlice.trim()
            if (trimmed.isNotEmpty()) {
                val leadingSpaces = rawSlice.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val segStart = start + leadingSpaces
                segments.add(
                    SentenceSegment(
                        index = segments.size,
                        text = trimmed,
                        startOffset = segStart,
                        endOffset = segStart + trimmed.length
                    )
                )
            }
        }

        return segments
    }
}
