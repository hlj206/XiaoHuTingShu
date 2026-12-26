package com.xiaohu.tingshu.parser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.xiaohu.tingshu.data.model.BookFormat
import java.io.File
import java.io.FileOutputStream

object PdfParser {

    fun parse(file: File, coverDir: File, fallbackTitle: String): ParsedBook {
        val titleFallback = fallbackTitle.substringBeforeLast('.').ifBlank { file.nameWithoutExtension }
        val coverPath = renderFirstPageCover(file, coverDir)

        var totalPages = 0
        var pdfTitle = titleFallback
        var pdfAuthor = "PDF 文档"
        val chapters = mutableListOf<ParsedChapter>()

        PDDocument.load(file).use { doc ->
            totalPages = doc.numberOfPages
            val info = doc.documentInformation
            if (!info?.title.isNullOrBlank()) {
                pdfTitle = info.title.trim()
            }
            if (!info?.author.isNullOrBlank()) {
                pdfAuthor = info.author.trim()
            }

            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }

            // 每页或每几页提取，保留精准页码对应关系
            for (page in 1..totalPages) {
                stripper.startPage = page
                stripper.endPage = page
                val raw = runCatching { stripper.getText(doc) }.getOrDefault("")
                val cleaned = cleanPdfPageText(raw)
                val text = if (cleaned.isNotBlank()) {
                    cleaned
                } else {
                    "【第 $page 页为图片或扫描页面，可点击右上角“原版页面”查看原图】"
                }
                chapters.add(
                    ParsedChapter(
                        title = "第 $page 页",
                        content = text,
                        pageNumber = page - 1
                    )
                )
            }
        }

        if (totalPages == 0) {
            totalPages = countPagesViaRenderer(file)
        }

        return ParsedBook(
            title = pdfTitle,
            author = pdfAuthor,
            format = BookFormat.PDF,
            chapters = chapters.ifEmpty {
                listOf(ParsedChapter(title = "第 1 页", content = "未能提取到文本内容，请切换至原版页面模式阅读。", pageNumber = 0))
            },
            totalPdfPages = maxOf(totalPages, chapters.size),
            coverPath = coverPath
        )
    }

    private fun cleanPdfPageText(raw: String): String {
        return raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun countPagesViaRenderer(file: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(1)
    }

    private fun renderFirstPageCover(file: File, coverDir: File): String? {
        return runCatching {
            if (!coverDir.exists()) coverDir.mkdirs()
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val targetWidth = 420
                        val targetHeight = (targetWidth.toFloat() * page.height / page.width)
                            .toInt()
                            .coerceIn(300, 720)
                        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val outFile = File(coverDir, "cover_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(outFile).use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                        }
                        bitmap.recycle()
                        outFile.absolutePath
                    }
                }
            }
        }.getOrNull()
    }
}
