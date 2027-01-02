package com.xiaohu.tingshu.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY isPinned DESC, lastReadAt DESC, addedAt DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Delete
    suspend fun deleteBook(book: BookEntity)

    @Query(
        """
        UPDATE books SET
            currentChapterIndex = :chapterIndex,
            currentSentenceIndex = :sentenceIndex,
            currentScrollIndex = :scrollIndex,
            currentScrollOffset = :scrollOffset,
            readingProgress = :progress,
            lastReadAt = :lastReadAt
        WHERE id = :bookId
        """
    )
    suspend fun updateReadingProgress(
        bookId: Long,
        chapterIndex: Int,
        sentenceIndex: Int,
        scrollIndex: Int,
        scrollOffset: Int,
        progress: Float,
        lastReadAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE books SET
            currentPdfPage = :pdfPage,
            pdfViewMode = :pdfViewMode,
            readingProgress = :progress,
            lastReadAt = :lastReadAt
        WHERE id = :bookId
        """
    )
    suspend fun updatePdfProgress(
        bookId: Long,
        pdfPage: Int,
        pdfViewMode: String,
        progress: Float,
        lastReadAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE books SET isPinned = :pinned WHERE id = :bookId")
    suspend fun updatePinned(bookId: Long, pinned: Boolean)

    @Query("UPDATE books SET totalReadingSeconds = totalReadingSeconds + :deltaSeconds WHERE id = :bookId")
    suspend fun addReadingSeconds(bookId: Long, deltaSeconds: Long)

    // 章节
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("SELECT id, bookId, chapterIndex, title, pageNumber FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChapterSummaries(bookId: Long): List<ChapterSummary>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND chapterIndex = :chapterIndex LIMIT 1")
    suspend fun getChapter(bookId: Long, chapterIndex: Int): ChapterEntity?

    @Query("SELECT COUNT(*) FROM chapters WHERE bookId = :bookId")
    suspend fun getChapterCount(bookId: Long): Int

    // 书签
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    // 批注
    @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY chapterIndex ASC, sentenceIndex ASC, createdAt DESC")
    fun observeAnnotations(bookId: Long): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY chapterIndex ASC, sentenceIndex ASC, createdAt ASC")
    suspend fun getAnnotationsForBook(bookId: Long): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnnotation(annotation: AnnotationEntity): Long

    @Update
    suspend fun updateAnnotation(annotation: AnnotationEntity)

    @Delete
    suspend fun deleteAnnotation(annotation: AnnotationEntity)
}
