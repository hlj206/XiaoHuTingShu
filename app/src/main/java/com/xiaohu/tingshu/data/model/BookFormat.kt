package com.xiaohu.tingshu.data.model

enum class BookFormat(val label: String, val extensions: List<String>) {
    TXT("TXT", listOf("txt", "text")),
    PDF("PDF", listOf("pdf")),
    EPUB("EPUB", listOf("epub"));

    companion object {
        fun fromExtension(ext: String): BookFormat? {
            val lower = ext.trim().lowercase().removePrefix(".")
            return entries.firstOrNull { lower in it.extensions }
        }

        fun fromFileName(name: String): BookFormat? {
            val idx = name.lastIndexOf('.')
            if (idx < 0 || idx == name.lastIndex) return null
            return fromExtension(name.substring(idx + 1))
        }
    }
}

enum class PdfViewMode(val label: String) {
    TEXT_REFLOW("文本重排"),
    ORIGINAL_PAGE("原版页面")
}

enum class ReaderTheme(
    val displayName: String,
    val bgColor: Long,
    val textColor: Long,
    val secondaryTextColor: Long,
    val surfaceColor: Long,
    val highlightBgColor: Long,
    val isDark: Boolean
) {
    DAY(
        displayName = "日间",
        bgColor = 0xFFFAF9F6,
        textColor = 0xFF1F2329,
        secondaryTextColor = 0xFF6B7280,
        surfaceColor = 0xFFFFFFFF,
        highlightBgColor = 0xFFFFE5B4,
        isDark = false
    ),
    PARCHMENT(
        displayName = "羊皮纸",
        bgColor = 0xFFF4ECD8,
        textColor = 0xFF3B2F23,
        secondaryTextColor = 0xFF7A6855,
        surfaceColor = 0xFFEDE2C8,
        highlightBgColor = 0xFFE9C98B,
        isDark = false
    ),
    EYE_CARE(
        displayName = "护眼绿",
        bgColor = 0xFFE3EDCD,
        textColor = 0xFF233322,
        secondaryTextColor = 0xFF536B52,
        surfaceColor = 0xFFD8E6BC,
        highlightBgColor = 0xFFC1DCA1,
        isDark = false
    ),
    NIGHT(
        displayName = "夜间",
        bgColor = 0xFF16181D,
        textColor = 0xFFD4D8E0,
        secondaryTextColor = 0xFF8B92A0,
        surfaceColor = 0xFF21242C,
        highlightBgColor = 0xFF4B371C,
        isDark = true
    )
}
