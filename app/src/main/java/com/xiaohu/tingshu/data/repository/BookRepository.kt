package com.xiaohu.tingshu.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.xiaohu.tingshu.data.local.AnnotationEntity
import com.xiaohu.tingshu.data.local.AppDatabase
import com.xiaohu.tingshu.data.local.BookEntity
import com.xiaohu.tingshu.data.local.BookmarkEntity
import com.xiaohu.tingshu.data.local.ChapterEntity
import com.xiaohu.tingshu.data.local.ChapterSummary
import com.xiaohu.tingshu.data.model.BookFormat
import com.xiaohu.tingshu.data.model.PdfViewMode
import com.xiaohu.tingshu.parser.DiscoveredBookLink
import com.xiaohu.tingshu.parser.EpubParser
import com.xiaohu.tingshu.parser.PdfParser
import com.xiaohu.tingshu.parser.TxtParser
import com.xiaohu.tingshu.parser.WebBookImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class BookRepository(private val context: Context) {

    private val dao = AppDatabase.getInstance(context).bookDao()
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    private val coverPalette = listOf(
        0xFFD97757L, 0xFF4A6FA5L, 0xFF52796FL,
        0xFF8D6A9FL, 0xFFB56576L, 0xFF3D5A80L,
        0xFF6B705CL, 0xFFC07A3EL
    )

    fun observeAllBooks(): Flow<List<BookEntity>> = dao.observeAllBooks()

    fun observeBook(bookId: Long): Flow<BookEntity?> = dao.observeBook(bookId)

    suspend fun getBook(bookId: Long): BookEntity? = withContext(Dispatchers.IO) {
        dao.getBookById(bookId)
    }

    suspend fun getChapterSummaries(bookId: Long): List<ChapterSummary> = withContext(Dispatchers.IO) {
        dao.getChapterSummaries(bookId)
    }

    suspend fun getChapter(bookId: Long, chapterIndex: Int): ChapterEntity? = withContext(Dispatchers.IO) {
        dao.getChapter(bookId, chapterIndex)
    }

    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>> = dao.observeBookmarks(bookId)

    suspend fun addBookmark(
        bookId: Long,
        chapterIndex: Int,
        chapterTitle: String,
        sentenceIndex: Int,
        snippet: String
    ) = withContext(Dispatchers.IO) {
        dao.insertBookmark(
            BookmarkEntity(
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sentenceIndex = sentenceIndex,
                snippet = snippet.take(120)
            )
        )
    }

    suspend fun deleteBookmark(bookmark: BookmarkEntity) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(bookmark)
    }

    // 批注管理
    fun observeAnnotations(bookId: Long): Flow<List<AnnotationEntity>> = dao.observeAnnotations(bookId)

    suspend fun getAnnotationsForBook(bookId: Long): List<AnnotationEntity> = withContext(Dispatchers.IO) {
        dao.getAnnotationsForBook(bookId)
    }

    suspend fun addAnnotation(
        bookId: Long,
        chapterIndex: Int,
        chapterTitle: String,
        sentenceIndex: Int,
        quoteText: String,
        noteContent: String
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.insertAnnotation(
            AnnotationEntity(
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sentenceIndex = sentenceIndex,
                quoteText = quoteText.trim(),
                noteContent = noteContent.trim(),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateAnnotation(annotation: AnnotationEntity, newNote: String) = withContext(Dispatchers.IO) {
        dao.updateAnnotation(
            annotation.copy(
                noteContent = newNote.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteAnnotation(annotation: AnnotationEntity) = withContext(Dispatchers.IO) {
        dao.deleteAnnotation(annotation)
    }

    /**
     * 将书籍全部批注格式化为 Markdown（可直接粘贴/导入 Notion、Obsidian、飞书、备忘录等）
     */
    fun formatAnnotationsAsMarkdown(bookTitle: String, annotations: List<AnnotationEntity>): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
        val sb = StringBuilder()
        sb.appendLine("# 《$bookTitle》读书批注")
        sb.appendLine()
        sb.appendLine("> 导出自「小虎听书」 · ${sdf.format(java.util.Date())} · 共 ${annotations.size} 条批注")
        sb.appendLine()
        val grouped = annotations.groupBy { it.chapterTitle }
        grouped.forEach { (chapterTitle, items) ->
            sb.appendLine("## $chapterTitle")
            sb.appendLine()
            items.forEachIndexed { idx, item ->
                sb.appendLine("${idx + 1}. **原文**：")
                sb.appendLine("   > ${item.quoteText.replace("\n", " ")}")
                sb.appendLine()
                sb.appendLine("   **批注**：${item.noteContent}")
                sb.appendLine("   *记录时间：${sdf.format(java.util.Date(item.updatedAt))}*")
                sb.appendLine()
            }
        }
        return sb.toString().trimEnd()
    }

    suspend fun updateReadingProgress(
        bookId: Long,
        chapterIndex: Int,
        sentenceIndex: Int,
        scrollIndex: Int,
        scrollOffset: Int,
        totalChapters: Int
    ) = withContext(Dispatchers.IO) {
        val progress = if (totalChapters <= 1) {
            1f
        } else {
            ((chapterIndex + 1).toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
        }
        dao.updateReadingProgress(
            bookId = bookId,
            chapterIndex = chapterIndex,
            sentenceIndex = sentenceIndex,
            scrollIndex = scrollIndex,
            scrollOffset = scrollOffset,
            progress = progress
        )
    }

    suspend fun updatePdfProgress(
        bookId: Long,
        pdfPage: Int,
        totalPdfPages: Int,
        viewMode: PdfViewMode
    ) = withContext(Dispatchers.IO) {
        val progress = if (totalPdfPages <= 1) {
            1f
        } else {
            ((pdfPage + 1).toFloat() / totalPdfPages.toFloat()).coerceIn(0f, 1f)
        }
        dao.updatePdfProgress(
            bookId = bookId,
            pdfPage = pdfPage,
            pdfViewMode = viewMode.name,
            progress = progress
        )
    }

    suspend fun togglePin(book: BookEntity) = withContext(Dispatchers.IO) {
        dao.updatePinned(book.id, !book.isPinned)
    }

    suspend fun addReadingSeconds(bookId: Long, deltaSeconds: Long) = withContext(Dispatchers.IO) {
        if (deltaSeconds > 0) dao.addReadingSeconds(bookId, deltaSeconds)
    }

    suspend fun deleteBook(book: BookEntity) = withContext(Dispatchers.IO) {
        dao.deleteBook(book)
        runCatching { File(book.filePath).delete() }
        book.coverPath?.let { runCatching { File(it).delete() } }
    }

    /**
     * 从系统文件选择器 Uri 导入 TXT / PDF / EPUB
     */
    suspend fun importFromUri(uri: Uri): Result<BookEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "导入书籍_${System.currentTimeMillis()}.txt"
            val format = BookFormat.fromFileName(displayName)
                ?: inferFormatFromMime(context.contentResolver.getType(uri))
                ?: throw IllegalArgumentException("暂不支持该文件格式，请选择 TXT、PDF 或 EPUB 文件")

            val ext = format.extensions.first()
            val targetFile = File(booksDir, "book_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("无法读取所选文件")

            parseAndSaveBook(targetFile, format, displayName, sourceUrl = null)
        }
    }

    /**
     * 从解析出的网络链接下载并导入图书
     */
    suspend fun importFromWebLink(
        link: DiscoveredBookLink,
        onProgress: (Float) -> Unit
    ): Result<BookEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val file = WebBookImporter.downloadBook(link, booksDir, onProgress).getOrThrow()
            parseAndSaveBook(
                file = file,
                format = link.format,
                displayName = "${link.title}.${link.format.extensions.first()}",
                sourceUrl = link.url
            )
        }
    }

    private suspend fun parseAndSaveBook(
        file: File,
        format: BookFormat,
        displayName: String,
        sourceUrl: String?
    ): BookEntity {
        val parsed = when (format) {
            BookFormat.TXT -> TxtParser.parse(file, displayName)
            BookFormat.PDF -> PdfParser.parse(file, coversDir, displayName)
            BookFormat.EPUB -> EpubParser.parse(file, coversDir, displayName)
        }

        val color = coverPalette[Math.abs(parsed.title.hashCode()) % coverPalette.size]
        val book = BookEntity(
            title = parsed.title,
            author = parsed.author,
            format = parsed.format.name,
            filePath = file.absolutePath,
            coverPath = parsed.coverPath,
            coverColorHex = color,
            totalChapters = parsed.chapters.size,
            totalPdfPages = parsed.totalPdfPages,
            pdfViewMode = PdfViewMode.TEXT_REFLOW.name,
            lastReadAt = System.currentTimeMillis(),
            sourceUrl = sourceUrl
        )
        val bookId = dao.insertBook(book)
        val chapterEntities = parsed.chapters.mapIndexed { idx, ch ->
            ChapterEntity(
                bookId = bookId,
                chapterIndex = idx,
                title = ch.title,
                content = ch.content,
                pageNumber = ch.pageNumber
            )
        }
        dao.insertChapters(chapterEntities)
        return book.copy(id = bookId)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun inferFormatFromMime(mime: String?): BookFormat? = when {
        mime == null -> null
        mime.contains("pdf", true) -> BookFormat.PDF
        mime.contains("epub", true) -> BookFormat.EPUB
        mime.startsWith("text/", true) -> BookFormat.TXT
        else -> null
    }
}
