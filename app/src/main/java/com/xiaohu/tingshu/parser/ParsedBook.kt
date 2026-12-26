package com.xiaohu.tingshu.parser

import com.xiaohu.tingshu.data.model.BookFormat

data class ParsedChapter(
    val title: String,
    val content: String,
    val pageNumber: Int = 0
)

data class ParsedBook(
    val title: String,
    val author: String = "未知作者",
    val format: BookFormat,
    val chapters: List<ParsedChapter>,
    val totalPdfPages: Int = 0,
    val coverPath: String? = null
)
