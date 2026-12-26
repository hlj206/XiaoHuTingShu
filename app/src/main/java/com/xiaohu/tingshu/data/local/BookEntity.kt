package com.xiaohu.tingshu.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "未知作者",
    val format: String, // TXT, PDF, EPUB
    val filePath: String,
    val coverPath: String? = null,
    val coverColorHex: Long = 0xFFE07A5F,
    val totalChapters: Int = 1,
    val totalPdfPages: Int = 0,
    val currentChapterIndex: Int = 0,
    val currentSentenceIndex: Int = 0,
    val currentScrollIndex: Int = 0,
    val currentScrollOffset: Int = 0,
    val currentPdfPage: Int = 0,
    val pdfViewMode: String = "TEXT_REFLOW", // TEXT_REFLOW or ORIGINAL_PAGE
    val readingProgress: Float = 0f, // 0f..1f
    val isPinned: Boolean = false,
    val lastReadAt: Long = 0L,
    val totalReadingSeconds: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val sourceUrl: String? = null
)
