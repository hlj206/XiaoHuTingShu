package com.xiaohu.tingshu.parser

import com.xiaohu.tingshu.data.model.BookFormat
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

object EpubParser {

    fun parse(file: File, coverDir: File, fallbackTitle: String): ParsedBook {
        val titleFallback = fallbackTitle.substringBeforeLast('.').ifBlank { file.nameWithoutExtension }

        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip)
            val opfEntry = opfPath?.let { zip.getEntry(it) }
                ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }

            if (opfEntry == null) {
                return parseFallbackHtmlEntries(zip, titleFallback)
            }

            val baseDir = opfEntry.name.substringBeforeLast('/', "").let {
                if (it.isEmpty()) "" else "$it/"
            }
            val opfXml = zip.getInputStream(opfEntry).bufferedReader().use { it.readText() }
            val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())

            val bookTitle = opfDoc.select("metadata > dc|title, metadata > title").firstOrNull()?.text()
                ?.takeIf { it.isNotBlank() } ?: titleFallback
            val bookAuthor = opfDoc.select("metadata > dc|creator, metadata > creator").firstOrNull()?.text()
                ?.takeIf { it.isNotBlank() } ?: "未知作者"

            // manifest id -> href
            val manifestMap = mutableMapOf<String, ManifestItem>()
            opfDoc.select("manifest > item").forEach { item ->
                val id = item.attr("id")
                val href = item.attr("href")
                val mediaType = item.attr("media-type")
                val properties = item.attr("properties")
                if (id.isNotBlank() && href.isNotBlank()) {
                    manifestMap[id] = ManifestItem(id, href, mediaType, properties)
                }
            }

            // 尝试提取封面图
            val coverPath = extractCover(zip, opfDoc, manifestMap, baseDir, coverDir)

            // 解析 NCX 标题映射
            val tocTitleMap = parseTocTitles(zip, manifestMap, baseDir)

            // 按 spine 顺序读取章节
            val spineIds = opfDoc.select("spine > itemref").mapNotNull { it.attr("idref").takeIf { s -> s.isNotBlank() } }
            val chapters = mutableListOf<ParsedChapter>()
            var chapterNum = 1

            for (idRef in spineIds) {
                val item = manifestMap[idRef] ?: continue
                val cleanHref = item.href.substringBefore('#')
                val fullPath = resolveZipPath(baseDir, cleanHref)
                val entry = zip.getEntry(fullPath) ?: continue
                val html = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                val doc = Jsoup.parse(html)

                val extractedText = extractCleanText(doc)
                if (extractedText.length < 10) continue

                val chapterTitle = tocTitleMap[cleanHref]
                    ?: tocTitleMap[fullPath]
                    ?: doc.select("h1, h2, h3, title").firstOrNull()?.text()?.trim()?.takeIf { it.isNotBlank() && it.length <= 50 }
                    ?: "第 $chapterNum 章"

                chapters.add(ParsedChapter(title = chapterTitle, content = extractedText))
                chapterNum++
            }

            if (chapters.isEmpty()) {
                return parseFallbackHtmlEntries(zip, bookTitle, bookAuthor, coverPath)
            }

            return ParsedBook(
                title = bookTitle,
                author = bookAuthor,
                format = BookFormat.EPUB,
                chapters = chapters,
                coverPath = coverPath
            )
        }
    }

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String
    )

    private fun findOpfPath(zip: ZipFile): String? {
        val container = zip.getEntry("META-INF/container.xml") ?: return null
        val xml = zip.getInputStream(container).bufferedReader().use { it.readText() }
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        return doc.select("rootfile").firstOrNull()?.attr("full-path")?.takeIf { it.isNotBlank() }
    }

    private fun extractCover(
        zip: ZipFile,
        opfDoc: org.jsoup.nodes.Document,
        manifest: Map<String, ManifestItem>,
        baseDir: String,
        coverDir: File
    ): String? {
        return runCatching {
            val coverId = opfDoc.select("metadata > meta[name=cover]").firstOrNull()?.attr("content")
            val coverItem = coverId?.let { manifest[it] }
                ?: manifest.values.firstOrNull { it.properties.contains("cover-image", ignoreCase = true) }
                ?: manifest.values.firstOrNull {
                    it.mediaType.startsWith("image/") &&
                        (it.id.contains("cover", true) || it.href.contains("cover", true))
                }
                ?: return null

            val fullPath = resolveZipPath(baseDir, coverItem.href)
            val entry = zip.getEntry(fullPath) ?: return null
            if (!coverDir.exists()) coverDir.mkdirs()
            val ext = coverItem.href.substringAfterLast('.', "jpg").lowercase()
            val outFile = File(coverDir, "epub_cover_${System.currentTimeMillis()}.$ext")
            zip.getInputStream(entry).use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            }
            outFile.absolutePath
        }.getOrNull()
    }

    private fun parseTocTitles(
        zip: ZipFile,
        manifest: Map<String, ManifestItem>,
        baseDir: String
    ): Map<String, String> {
        val map = mutableMapOf<String, String>()
        // 1. 尝试 NCX
        val ncxItem = manifest.values.firstOrNull {
            it.mediaType.contains("ncx", ignoreCase = true) || it.href.endsWith(".ncx", ignoreCase = true)
        }
        if (ncxItem != null) {
            val entry = zip.getEntry(resolveZipPath(baseDir, ncxItem.href))
            if (entry != null) {
                val xml = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                val doc = Jsoup.parse(xml, "", Parser.xmlParser())
                doc.select("navPoint").forEach { nav ->
                    val label = nav.selectFirst("navLabel > text")?.text()?.trim()
                    val src = nav.selectFirst("content")?.attr("src")?.substringBefore('#')
                    if (!label.isNullOrBlank() && !src.isNullOrBlank()) {
                        map[src] = label
                        map[resolveZipPath(baseDir, src)] = label
                    }
                }
            }
        }
        // 2. 尝试 EPUB3 nav
        val navItem = manifest.values.firstOrNull { it.properties.contains("nav", ignoreCase = true) }
        if (navItem != null) {
            val entry = zip.getEntry(resolveZipPath(baseDir, navItem.href))
            if (entry != null) {
                val html = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                val doc = Jsoup.parse(html)
                doc.select("nav a[href]").forEach { a ->
                    val label = a.text().trim()
                    val href = a.attr("href").substringBefore('#')
                    if (label.isNotBlank() && href.isNotBlank()) {
                        map.putIfAbsent(href, label)
                        map.putIfAbsent(resolveZipPath(baseDir, href), label)
                    }
                }
            }
        }
        return map
    }

    private fun extractCleanText(doc: org.jsoup.nodes.Document): String {
        doc.select("script, style, nav").remove()
        val blocks = doc.body()?.select("p, h1, h2, h3, h4, div, li, blockquote")
        val paragraphs = mutableListOf<String>()
        if (blocks != null && blocks.isNotEmpty()) {
            for (el in blocks) {
                // 避免父子嵌套重复提取
                if (el.tagName() == "div" && el.select("p, div").size > 1) continue
                val t = el.text().trim()
                if (t.isNotBlank() && (paragraphs.isEmpty() || paragraphs.last() != t)) {
                    paragraphs.add(t)
                }
            }
        }
        return if (paragraphs.isNotEmpty()) {
            paragraphs.joinToString("\n\n")
        } else {
            doc.body()?.text()?.trim().orEmpty()
        }
    }

    private fun parseFallbackHtmlEntries(
        zip: ZipFile,
        title: String,
        author: String = "未知作者",
        coverPath: String? = null
    ): ParsedBook {
        val htmlEntries = zip.entries().asSequence()
            .filter {
                !it.isDirectory && (it.name.endsWith(".xhtml", true) || it.name.endsWith(".html", true) || it.name.endsWith(".htm", true))
            }
            .sortedBy { it.name }
            .toList()

        val chapters = htmlEntries.mapIndexedNotNull { idx, entry ->
            val html = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            val doc = Jsoup.parse(html)
            val text = extractCleanText(doc)
            if (text.length < 10) null
            else ParsedChapter(
                title = doc.select("h1, h2, title").firstOrNull()?.text()?.trim()?.takeIf { it.isNotBlank() }
                    ?: "第 ${idx + 1} 章",
                content = text
            )
        }

        return ParsedBook(
            title = title,
            author = author,
            format = BookFormat.EPUB,
            chapters = chapters.ifEmpty { listOf(ParsedChapter("正文", "未能解析出 EPUB 章节内容。")) },
            coverPath = coverPath
        )
    }

    private fun resolveZipPath(baseDir: String, relative: String): String {
        val decoded = java.net.URLDecoder.decode(relative, "UTF-8")
        if (decoded.startsWith("/")) return decoded.removePrefix("/")
        val combined = "$baseDir$decoded"
        val parts = combined.split("/")
        val stack = ArrayDeque<String>()
        for (p in parts) {
            when (p) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(p)
            }
        }
        return stack.joinToString("/")
    }
}
