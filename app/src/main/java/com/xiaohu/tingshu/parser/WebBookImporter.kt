package com.xiaohu.tingshu.parser

import com.xiaohu.tingshu.data.model.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

data class DiscoveredBookLink(
    val title: String,
    val url: String,
    val format: BookFormat,
    val isWebArticleFallback: Boolean = false,
    val articleContent: String? = null
)

object WebBookImporter {

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val DIRECT_BOOK_REGEX = Regex("""\.(txt|pdf|epub)(\?.*)?$""", RegexOption.IGNORE_CASE)

    /**
     * 解析用户输入的直链或网页地址，自动发现可下载的 TXT/PDF/EPUB 图书链接。
     * 若网页本身无附件链接但包含正文文章，提供“提取当前网页正文为 TXT”兜底项。
     */
    suspend fun inspectUrl(rawUrl: String): Result<List<DiscoveredBookLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = normalizeUrl(rawUrl)
            val request = Request.Builder()
                .url(normalizedUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("请求失败（HTTP ${response.code}）")
                }

                val finalUrl = response.request.url.toString()
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val disposition = response.header("Content-Disposition").orEmpty()

                val directFormat = detectDirectFormat(finalUrl, contentType, disposition)
                if (directFormat != null) {
                    val fileName = extractFileName(finalUrl, disposition, directFormat)
                    return@runCatching listOf(
                        DiscoveredBookLink(
                            title = fileName.substringBeforeLast('.'),
                            url = finalUrl,
                            format = directFormat
                        )
                    )
                }

                // 当作 HTML 页面解析所有可下载图书链接
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) {
                    throw IllegalStateException("页面内容为空")
                }

                val doc = Jsoup.parse(html, finalUrl)
                val discovered = linkedMapOf<String, DiscoveredBookLink>()

                doc.select("a[href]").forEach { a ->
                    val absUrl = a.absUrl("href").trim()
                    if (absUrl.startsWith("http://") || absUrl.startsWith("https://")) {
                        val format = detectFormatFromUrl(absUrl)
                        if (format != null && !discovered.containsKey(absUrl)) {
                            val linkText = a.text().trim()
                            val fallbackName = extractFileName(absUrl, "", format).substringBeforeLast('.')
                            val title = if (linkText.length in 2..60 && !linkText.equals("下载", true)) {
                                linkText
                            } else {
                                fallbackName
                            }
                            discovered[absUrl] = DiscoveredBookLink(
                                title = title,
                                url = absUrl,
                                format = format
                            )
                        }
                    }
                }

                // 额外检查 HTML 文本中的裸链接
                val urlRegex = Regex("""https?://[^\s"'<>]+\.(?:txt|pdf|epub)(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
                urlRegex.findAll(html).forEach { match ->
                    val foundUrl = match.value
                    val format = detectFormatFromUrl(foundUrl)
                    if (format != null && !discovered.containsKey(foundUrl)) {
                        discovered[foundUrl] = DiscoveredBookLink(
                            title = extractFileName(foundUrl, "", format).substringBeforeLast('.'),
                            url = foundUrl,
                            format = format
                        )
                    }
                }

                val results = discovered.values.toMutableList()

                // 提取网页正文作为兜底选项（适合在线小说/长文页面直接转存听书）
                val pageTitle = doc.title().trim().ifBlank { "网页文章" }
                doc.select("script, style, nav, footer, header, aside, iframe").remove()
                val articleText = doc.select("article, main, #content, .content, .article, body")
                    .firstOrNull()
                    ?.select("p, h1, h2, h3, div")
                    ?.mapNotNull { el ->
                        if (el.tagName() == "div" && el.select("p, div").size > 1) null
                        else el.text().trim().takeIf { it.length >= 8 }
                    }
                    ?.distinct()
                    ?.joinToString("\n\n")
                    .orEmpty()

                if (articleText.length >= 120) {
                    results.add(
                        DiscoveredBookLink(
                            title = "【网页正文】$pageTitle",
                            url = finalUrl,
                            format = BookFormat.TXT,
                            isWebArticleFallback = true,
                            articleContent = articleText
                        )
                    )
                }

                if (results.isEmpty()) {
                    throw IllegalStateException("该页面未发现可下载的 TXT / PDF / EPUB 图书链接")
                }
                results
            }
        }
    }

    /**
     * 下载指定图书到本地文件，并回调 0f..1f 进度
     */
    suspend fun downloadBook(
        item: DiscoveredBookLink,
        targetDir: File,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            val safeName = item.title
                .replace(Regex("""[\\/:*?"<>|]"""), "_")
                .take(50)
                .ifBlank { "book_${System.currentTimeMillis()}" }
            val ext = item.format.extensions.first()
            val destFile = File(targetDir, "${safeName}_${System.currentTimeMillis()}.$ext")

            if (item.isWebArticleFallback && !item.articleContent.isNullOrBlank()) {
                onProgress(0.5f)
                destFile.writeText(item.articleContent, Charsets.UTF_8)
                onProgress(1f)
                return@runCatching destFile
            }

            val request = Request.Builder()
                .url(item.url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("下载失败（HTTP ${response.code}）")
                }
                val body = response.body ?: throw IllegalStateException("响应体为空")
                val totalBytes = body.contentLength()
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                onProgress((downloaded.toFloat() / totalBytes).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                onProgress(1f)
            }
            destFile
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun detectFormatFromUrl(url: String): BookFormat? {
        val match = DIRECT_BOOK_REGEX.find(url) ?: return null
        return BookFormat.fromExtension(match.groupValues[1])
    }

    private fun detectDirectFormat(url: String, contentType: String, disposition: String): BookFormat? {
        detectFormatFromUrl(url)?.let { return it }
        if (contentType.contains("application/pdf")) return BookFormat.PDF
        if (contentType.contains("application/epub")) return BookFormat.EPUB
        if (contentType.startsWith("text/plain")) return BookFormat.TXT

        val dispName = Regex("""filename\*?=(?:UTF-8'')?"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)
        if (!dispName.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(dispName, "UTF-8") }.getOrDefault(dispName)
            BookFormat.fromFileName(decoded)?.let { return it }
        }
        return null
    }

    private fun extractFileName(url: String, disposition: String, format: BookFormat): String {
        val dispName = Regex("""filename\*?=(?:UTF-8'')?"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)
        if (!dispName.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(dispName, "UTF-8") }.getOrDefault(dispName)
            if (decoded.isNotBlank()) return decoded
        }
        val pathSegment = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(pathSegment, "UTF-8") }.getOrDefault(pathSegment)
        return if (decoded.isNotBlank() && decoded.contains('.')) {
            decoded
        } else {
            "导入书籍.${format.extensions.first()}"
        }
    }
}
