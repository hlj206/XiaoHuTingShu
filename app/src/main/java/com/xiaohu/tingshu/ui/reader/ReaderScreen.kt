package com.xiaohu.tingshu.ui.reader

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.xiaohu.tingshu.data.local.AnnotationEntity
import com.xiaohu.tingshu.data.local.BookEntity
import com.xiaohu.tingshu.data.local.ChapterEntity
import com.xiaohu.tingshu.data.local.ChapterSummary
import com.xiaohu.tingshu.data.model.BookFormat
import com.xiaohu.tingshu.data.model.PdfViewMode
import com.xiaohu.tingshu.data.model.ReaderTheme
import com.xiaohu.tingshu.data.prefs.ReaderPreferences
import com.xiaohu.tingshu.data.repository.BookRepository
import com.xiaohu.tingshu.tts.OnlineVoices
import com.xiaohu.tingshu.tts.SentenceSegment
import com.xiaohu.tingshu.tts.SentenceSplitter
import com.xiaohu.tingshu.tts.SleepTimerOption
import com.xiaohu.tingshu.tts.TtsEngineType
import com.xiaohu.tingshu.tts.TtsManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private enum class ReaderPanel {
    NONE, TOC, TTS, AUTO_SCROLL, APPEARANCE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    repository: BookRepository,
    preferences: ReaderPreferences,
    ttsManager: TtsManager,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by preferences.settings.collectAsState()
    val ttsState by ttsManager.state.collectAsState()
    val bookmarks by repository.observeBookmarks(bookId).collectAsState(initial = emptyList())
    val annotations by repository.observeAnnotations(bookId).collectAsState(initial = emptyList())

    var book by remember { mutableStateOf<BookEntity?>(null) }
    var chapters by remember { mutableStateOf<List<ChapterSummary>>(emptyList()) }
    var currentChapterIndex by remember { mutableIntStateOf(0) }
    var currentChapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var sentences by remember { mutableStateOf<List<SentenceSegment>>(emptyList()) }
    var pdfViewMode by remember { mutableStateOf(PdfViewMode.TEXT_REFLOW) }
    var currentPdfPage by remember { mutableIntStateOf(0) }

    var showControls by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf(ReaderPanel.NONE) }
    var isAutoScrolling by remember { mutableStateOf(false) }
    var isTtsOptionsExpanded by remember { mutableStateOf(false) }

    // 句子快捷菜单与批注编辑弹窗状态
    var actionTargetSentence by remember { mutableStateOf<SentenceSegment?>(null) }
    var editingAnnotationTarget by remember { mutableStateOf<AnnotationEntity?>(null) }
    var creatingAnnotationSentence by remember { mutableStateOf<SentenceSegment?>(null) }
    var annotationDraft by remember { mutableStateOf("") }

    // 导出批注为本地文件（Markdown）
    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val b = book
        if (uri != null && b != null) {
            scope.launch {
                val md = repository.formatAnnotationsAsMarkdown(b.title, annotations)
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(md.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("批注已成功导出保存")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("导出失败：${err.message}")
                }
            }
        }
    }

    val currentChapterAnnotationsBySentence = remember(annotations, currentChapterIndex) {
        annotations.filter { it.chapterIndex == currentChapterIndex }.groupBy { it.sentenceIndex }
    }

    val listState = rememberLazyListState()
    val sessionStartMs = remember { System.currentTimeMillis() }

    // 1. 加载书籍元数据与目录
    LaunchedEffect(bookId) {
        val loadedBook = repository.getBook(bookId) ?: return@LaunchedEffect
        val loadedChapters = repository.getChapterSummaries(bookId)
        book = loadedBook
        chapters = loadedChapters
        currentChapterIndex = loadedBook.currentChapterIndex.coerceIn(0, (loadedChapters.size - 1).coerceAtLeast(0))
        currentPdfPage = loadedBook.currentPdfPage.coerceAtLeast(0)
        pdfViewMode = runCatching { PdfViewMode.valueOf(loadedBook.pdfViewMode) }
            .getOrDefault(PdfViewMode.TEXT_REFLOW)
    }

    // 2. 加载当前章节正文并断句
    LaunchedEffect(bookId, currentChapterIndex) {
        if (book == null) return@LaunchedEffect
        val ch = repository.getChapter(bookId, currentChapterIndex)
        currentChapter = ch
        sentences = ch?.let { SentenceSplitter.split(it.content) }.orEmpty()

        val savedBook = book
        if (savedBook != null && savedBook.currentChapterIndex == currentChapterIndex && savedBook.currentSentenceIndex > 0) {
            val targetIdx = (savedBook.currentSentenceIndex + 1).coerceIn(0, sentences.size)
            listState.scrollToItem(targetIdx)
        } else {
            listState.scrollToItem(0)
        }

        repository.updateReadingProgress(
            bookId = bookId,
            chapterIndex = currentChapterIndex,
            sentenceIndex = if (ttsState.bookId == bookId && ttsState.chapterIndex == currentChapterIndex) ttsState.sentenceIndex else 0,
            scrollIndex = 0,
            scrollOffset = 0,
            totalChapters = chapters.size.coerceAtLeast(1)
        )
    }

    // 3. 后台听书切章时同步切换阅读页章节
    LaunchedEffect(ttsState.bookId, ttsState.chapterIndex, ttsState.isPlaying) {
        if (ttsState.bookId == bookId && ttsState.isPlaying && ttsState.chapterIndex != currentChapterIndex) {
            currentChapterIndex = ttsState.chapterIndex
        }
    }

    // 4. 听书时自动平滑滚动到当前朗读句
    LaunchedEffect(ttsState.bookId, ttsState.chapterIndex, ttsState.sentenceIndex, ttsState.isPlaying) {
        if (ttsState.bookId == bookId &&
            ttsState.chapterIndex == currentChapterIndex &&
            ttsState.isPlaying &&
            pdfViewMode == PdfViewMode.TEXT_REFLOW
        ) {
            val targetItem = ttsState.sentenceIndex + 1
            if (targetItem in 1..sentences.size) {
                runCatching { listState.animateScrollToItem(targetItem, scrollOffset = -180) }
            }
        }
    }

    // 5. 平滑自动滚动引擎
    LaunchedEffect(isAutoScrolling, settings.autoScrollSpeedPxPerSec, currentChapterIndex, pdfViewMode) {
        if (!isAutoScrolling || pdfViewMode != PdfViewMode.TEXT_REFLOW) return@LaunchedEffect
        val frameMs = 16L
        while (isActive && isAutoScrolling) {
            val deltaPx = settings.autoScrollSpeedPxPerSec * (frameMs / 1000f)
            val consumed = listState.scrollBy(deltaPx)
            if (consumed < 0.1f && !listState.canScrollForward) {
                if (currentChapterIndex + 1 < chapters.size) {
                    delay(900L)
                    currentChapterIndex++
                } else {
                    isAutoScrolling = false
                    snackbarHostState.showSnackbar("已自动滚动至全书末尾")
                }
            }
            delay(frameMs)
        }
    }

    // 6. 状态提示
    LaunchedEffect(ttsState.statusMessage) {
        ttsState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    DisposableEffect(bookId) {
        onDispose {
            val deltaSec = (System.currentTimeMillis() - sessionStartMs) / 1000L
            scope.launch {
                repository.addReadingSeconds(bookId, deltaSec)
                val firstVisibleSentence = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                repository.updateReadingProgress(
                    bookId = bookId,
                    chapterIndex = currentChapterIndex,
                    sentenceIndex = firstVisibleSentence,
                    scrollIndex = listState.firstVisibleItemIndex,
                    scrollOffset = listState.firstVisibleItemScrollOffset,
                    totalChapters = chapters.size.coerceAtLeast(1)
                )
            }
        }
    }

    val theme = settings.theme
    val bgColor = Color(theme.bgColor)
    val textColor = Color(theme.textColor)
    val mutedColor = Color(theme.secondaryTextColor)
    val highlightBg = Color(theme.highlightBgColor)
    val isPdfBook = book?.format == BookFormat.PDF.name
    val isCurrentBookPlaying = ttsState.isPlaying && ttsState.bookId == bookId

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // 正文内容区
        if (isPdfBook && pdfViewMode == PdfViewMode.ORIGINAL_PAGE && book != null) {
            PdfOriginalViewer(
                filePath = book!!.filePath,
                currentPage = currentPdfPage,
                backgroundColor = bgColor,
                onPageChanged = { page, total ->
                    currentPdfPage = page
                    currentChapterIndex = page.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                    scope.launch {
                        repository.updatePdfProgress(
                            bookId = bookId,
                            pdfPage = page,
                            totalPdfPages = total,
                            viewMode = PdfViewMode.ORIGINAL_PAGE
                        )
                    }
                },
                onToggleControls = { showControls = !showControls }
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = settings.horizontalPaddingDp.dp,
                    end = settings.horizontalPaddingDp.dp,
                    top = 56.dp,
                    bottom = 120.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isAutoScrolling) {
                        detectTapGestures(
                            onTap = {
                                if (isAutoScrolling) {
                                    isAutoScrolling = false
                                    showControls = true
                                } else {
                                    showControls = !showControls
                                }
                            }
                        )
                    }
            ) {
                item(key = "chapter_header") {
                    Column(modifier = Modifier.padding(bottom = 18.dp)) {
                        Text(
                            text = currentChapter?.title ?: "加载中…",
                            color = textColor,
                            fontSize = (settings.fontSizeSp + 4f).sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = ((settings.fontSizeSp + 4f) * 1.4f).sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${book?.title.orEmpty()} · 第 ${currentChapterIndex + 1}/${chapters.size.coerceAtLeast(1)} 章（长按任意句可点读 / 写批注）",
                            color = mutedColor,
                            fontSize = 11.sp
                        )
                    }
                }

                itemsIndexed(sentences, key = { idx, _ -> "${currentChapterIndex}_$idx" }) { idx, seg ->
                    val isHighlighted = ttsState.bookId == bookId &&
                        ttsState.chapterIndex == currentChapterIndex &&
                        ttsState.sentenceIndex == idx &&
                        (ttsState.isPlaying || ttsState.currentSentenceText.isNotBlank())
                    val segNotes = currentChapterAnnotationsBySentence[idx].orEmpty()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    isHighlighted -> highlightBg
                                    segNotes.isNotEmpty() -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                }
                            )
                            .pointerInput(idx, currentChapterIndex, book) {
                                detectTapGestures(
                                    onTap = {
                                        if (isAutoScrolling) {
                                            isAutoScrolling = false
                                            showControls = true
                                        } else {
                                            showControls = !showControls
                                        }
                                    },
                                    onLongPress = {
                                        isAutoScrolling = false
                                        actionTargetSentence = seg
                                    }
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = seg.text,
                            color = textColor,
                            fontSize = settings.fontSizeSp.sp,
                            lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp
                        )
                        // 展示该句关联的批注小气泡，点击可编辑
                        if (segNotes.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            segNotes.forEach { note ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .padding(bottom = 3.dp)
                                        .clickable {
                                            editingAnnotationTarget = note
                                            annotationDraft = note.noteContent
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.EditNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = note.noteContent,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "chapter_footer") {
                    Spacer(Modifier.height(28.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = { if (currentChapterIndex > 0) currentChapterIndex-- },
                            enabled = currentChapterIndex > 0
                        ) { Text("上一章") }
                        TextButton(
                            onClick = { if (currentChapterIndex + 1 < chapters.size) currentChapterIndex++ },
                            enabled = currentChapterIndex + 1 < chapters.size
                        ) { Text("下一章") }
                    }
                }
            }
        }

        // 顶部极简页眉
        if (!showControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentChapter?.title ?: book?.title.orEmpty(),
                    color = mutedColor.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val pct = if (chapters.isEmpty()) 0 else ((currentChapterIndex + 1) * 100 / chapters.size)
                Text(
                    text = "$pct%",
                    color = mutedColor.copy(alpha = 0.78f),
                    fontSize = 11.sp
                )
            }
        }

        // 自动滚动运行中的右下角悬浮调速条
        if (isAutoScrolling && !showControls) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("自动滚动", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            preferences.update {
                                it.copy(autoScrollSpeedPxPerSec = (it.autoScrollSpeedPxPerSec - 15f).coerceAtLeast(15f))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("减速", fontSize = 12.sp) }
                    Text(
                        "${settings.autoScrollSpeedPxPerSec.toInt()}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = {
                            preferences.update {
                                it.copy(autoScrollSpeedPxPerSec = (it.autoScrollSpeedPxPerSec + 15f).coerceAtMost(260f))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("加速", fontSize = 12.sp) }
                    IconButton(
                        onClick = { isAutoScrolling = false },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = "暂停自动滚动", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 顶部沉浸控制栏
        AnimatedVisibility(
            visible = showControls,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回书架")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            book?.title.orEmpty(),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            currentChapter?.title.orEmpty(),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isPdfBook) {
                        TextButton(onClick = {
                            val nextMode = if (pdfViewMode == PdfViewMode.TEXT_REFLOW) {
                                isAutoScrolling = false
                                PdfViewMode.ORIGINAL_PAGE
                            } else {
                                PdfViewMode.TEXT_REFLOW
                            }
                            pdfViewMode = nextMode
                            currentPdfPage = currentChapterIndex.coerceIn(0, (book?.totalPdfPages ?: 1) - 1)
                            scope.launch {
                                repository.updatePdfProgress(
                                    bookId = bookId,
                                    pdfPage = currentPdfPage,
                                    totalPdfPages = book?.totalPdfPages ?: chapters.size,
                                    viewMode = nextMode
                                )
                            }
                        }) {
                            Icon(
                                if (pdfViewMode == PdfViewMode.TEXT_REFLOW) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (pdfViewMode == PdfViewMode.TEXT_REFLOW) "原版页" else "重排听书",
                                fontSize = 12.sp
                            )
                        }
                    }
                    IconButton(onClick = {
                        val ch = currentChapter ?: return@IconButton
                        val segIdx = if (ttsState.bookId == bookId) ttsState.sentenceIndex
                        else (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                        val snippet = sentences.getOrNull(segIdx)?.text ?: ch.content.take(80)
                        scope.launch {
                            repository.addBookmark(bookId, currentChapterIndex, ch.title, segIdx, snippet)
                            snackbarHostState.showSnackbar("已添加书签")
                        }
                    }) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "添加书签")
                    }
                }
            }
        }

        // 底部沉浸控制栏
        AnimatedVisibility(
            visible = showControls,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (chapters.size > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { if (currentChapterIndex > 0) currentChapterIndex-- },
                                enabled = currentChapterIndex > 0
                            ) { Text("上一章", fontSize = 12.sp) }

                            Slider(
                                value = currentChapterIndex.toFloat(),
                                onValueChange = { currentChapterIndex = it.toInt() },
                                valueRange = 0f..(chapters.size - 1).toFloat(),
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = { if (currentChapterIndex + 1 < chapters.size) currentChapterIndex++ },
                                enabled = currentChapterIndex + 1 < chapters.size
                            ) { Text("下一章", fontSize = 12.sp) }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        BottomActionItem(
                            icon = Icons.AutoMirrored.Rounded.List,
                            label = "目录/批注",
                            active = false,
                            onClick = { activePanel = ReaderPanel.TOC }
                        )
                        BottomActionItem(
                            icon = Icons.Rounded.Headphones,
                            label = if (isCurrentBookPlaying) "听书中" else "语音听书",
                            active = isCurrentBookPlaying,
                            onClick = {
                                if (isPdfBook && pdfViewMode == PdfViewMode.ORIGINAL_PAGE) {
                                    pdfViewMode = PdfViewMode.TEXT_REFLOW
                                }
                                // 平时点开默认只展示第一段精简播放控制，上滑再展开完整设置
                                isTtsOptionsExpanded = false
                                activePanel = ReaderPanel.TTS
                            }
                        )
                        BottomActionItem(
                            icon = Icons.Rounded.SlowMotionVideo,
                            label = if (isAutoScrolling) "滚动中" else "自动滚动",
                            active = isAutoScrolling,
                            onClick = {
                                if (isPdfBook && pdfViewMode == PdfViewMode.ORIGINAL_PAGE) {
                                    pdfViewMode = PdfViewMode.TEXT_REFLOW
                                }
                                activePanel = ReaderPanel.AUTO_SCROLL
                            }
                        )
                        BottomActionItem(
                            icon = Icons.Rounded.FormatSize,
                            label = "排版主题",
                            active = false,
                            onClick = { activePanel = ReaderPanel.APPEARANCE }
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (showControls) 128.dp else 20.dp)
        )
    }

    // ========= 句子长按快捷操作弹窗 =========
    actionTargetSentence?.let { seg ->
        AlertDialog(
            onDismissRequest = { actionTargetSentence = null },
            title = { Text("选中句子", fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = seg.text,
                            fontSize = 13.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val b = book
                                val ch = currentChapter
                                actionTargetSentence = null
                                if (b != null && ch != null) {
                                    ttsManager.startReading(
                                        bookId = b.id,
                                        bookTitle = b.title,
                                        chapterIndex = currentChapterIndex,
                                        chapterTitle = ch.title,
                                        chapterContent = ch.content,
                                        totalChapters = chapters.size.coerceAtLeast(1),
                                        startSentenceIndex = seg.index
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("从这句听", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                actionTargetSentence = null
                                creatingAnnotationSentence = seg
                                annotationDraft = ""
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("写批注", fontSize = 13.sp)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                val ch = currentChapter
                                actionTargetSentence = null
                                if (ch != null) {
                                    scope.launch {
                                        repository.addBookmark(bookId, currentChapterIndex, ch.title, seg.index, seg.text)
                                        snackbarHostState.showSnackbar("已添加到书签")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("加书签")
                        }
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(seg.text))
                                actionTargetSentence = null
                                scope.launch { snackbarHostState.showSnackbar("已复制原文") }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制原文")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetSentence = null }) { Text("关闭") }
            }
        )
    }

    // ========= 新建/编辑批注弹窗 =========
    if (creatingAnnotationSentence != null || editingAnnotationTarget != null) {
        val quote = editingAnnotationTarget?.quoteText ?: creatingAnnotationSentence?.text.orEmpty()
        AlertDialog(
            onDismissRequest = {
                creatingAnnotationSentence = null
                editingAnnotationTarget = null
            },
            title = { Text(if (editingAnnotationTarget != null) "编辑批注" else "添加批注") },
            text = {
                Column {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "“$quote”",
                            fontSize = 12.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = annotationDraft,
                        onValueChange = { annotationDraft = it },
                        placeholder = { Text("写下你的观点、启发或心得…") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val note = annotationDraft.trim()
                    if (note.isEmpty()) return@Button
                    scope.launch {
                        val editing = editingAnnotationTarget
                        val creating = creatingAnnotationSentence
                        if (editing != null) {
                            repository.updateAnnotation(editing, note)
                            snackbarHostState.showSnackbar("批注已更新")
                        } else if (creating != null) {
                            repository.addAnnotation(
                                bookId = bookId,
                                chapterIndex = currentChapterIndex,
                                chapterTitle = currentChapter?.title ?: "第 ${currentChapterIndex + 1} 章",
                                sentenceIndex = creating.index,
                                quoteText = creating.text,
                                noteContent = note
                            )
                            snackbarHostState.showSnackbar("批注已保存")
                        }
                        creatingAnnotationSentence = null
                        editingAnnotationTarget = null
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                Row {
                    if (editingAnnotationTarget != null) {
                        TextButton(onClick = {
                            val target = editingAnnotationTarget!!
                            scope.launch {
                                repository.deleteAnnotation(target)
                                snackbarHostState.showSnackbar("批注已删除")
                            }
                            editingAnnotationTarget = null
                        }) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = {
                        creatingAnnotationSentence = null
                        editingAnnotationTarget = null
                    }) { Text("取消") }
                }
            }
        )
    }

    // ========= 面板 1：目录 / 书签 / 批注与导出 =========
    if (activePanel == ReaderPanel.TOC) {
        var tabIndex by remember { mutableIntStateOf(0) }
        ModalBottomSheet(onDismissRequest = { activePanel = ReaderPanel.NONE }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.78f)
            ) {
                TabRow(selectedTabIndex = tabIndex) {
                    Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("目录(${chapters.size})", fontSize = 13.sp) })
                    Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("书签(${bookmarks.size})", fontSize = 13.sp) })
                    Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("批注(${annotations.size})", fontSize = 13.sp) })
                }

                when (tabIndex) {
                    0 -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(chapters, key = { it.id }) { ch ->
                                val selected = ch.chapterIndex == currentChapterIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            currentChapterIndex = ch.chapterIndex
                                            if (isPdfBook) currentPdfPage = ch.pageNumber
                                            activePanel = ReaderPanel.NONE
                                            showControls = false
                                        }
                                        .padding(horizontal = 20.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = ch.title,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                    }

                    1 -> {
                        if (bookmarks.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(40.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("暂无书签，点击阅读页右上角或锁屏页可随时添加")
                                }
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(bookmarks, key = { it.id }) { bm ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                currentChapterIndex = bm.chapterIndex
                                                activePanel = ReaderPanel.NONE
                                                showControls = false
                                            }
                                            .padding(horizontal = 18.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bm.chapterTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                bm.snippet,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { scope.launch { repository.deleteBookmark(bm) } }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除书签")
                                        }
                                    }
                                    HorizontalDivider(thickness = 0.5.dp)
                                }
                            }
                        }
                    }

                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // 批注导出操作栏
                            if (annotations.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val b = book ?: return@OutlinedButton
                                            val md = repository.formatAnnotationsAsMarkdown(b.title, annotations)
                                            runCatching {
                                                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                                val safeTitle = b.title.replace(Regex("""[\\/:*?"<>|]"""), "_").take(30)
                                                val outFile = File(exportDir, "${safeTitle}_批注.md")
                                                outFile.writeText(md, Charsets.UTF_8)
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    outFile
                                                )
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/markdown"
                                                    putExtra(Intent.EXTRA_SUBJECT, "《${b.title}》读书批注")
                                                    putExtra(Intent.EXTRA_TEXT, md)
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "分享批注到其他软件"))
                                            }.onFailure { err ->
                                                scope.launch { snackbarHostState.showSnackbar("分享失败：${err.message}") }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("分享", fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val safeTitle = (book?.title ?: "小虎听书")
                                                .replace(Regex("""[\\/:*?"<>|]"""), "_")
                                                .take(30)
                                            exportMarkdownLauncher.launch("${safeTitle}_批注.md")
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("导出文件", fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val b = book ?: return@OutlinedButton
                                            val md = repository.formatAnnotationsAsMarkdown(b.title, annotations)
                                            clipboard.setText(AnnotatedString(md))
                                            scope.launch { snackbarHostState.showSnackbar("已复制全部 ${annotations.size} 条批注") }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("复制全部", fontSize = 12.sp)
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }

                            if (annotations.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(44.dp))
                                        Spacer(Modifier.height(8.dp))
                                        Text("暂无批注，长按正文任意句或在锁屏页即可记录观点")
                                    }
                                }
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxSize()) {
                                    items(annotations, key = { it.id }) { item ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    currentChapterIndex = item.chapterIndex
                                                    activePanel = ReaderPanel.NONE
                                                    showControls = false
                                                }
                                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    item.chapterTitle,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Row {
                                                    TextButton(
                                                        onClick = {
                                                            editingAnnotationTarget = item
                                                            annotationDraft = item.noteContent
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                                    ) { Text("编辑", fontSize = 12.sp) }
                                                    IconButton(
                                                        onClick = { scope.launch { repository.deleteAnnotation(item) } },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除批注", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = item.quoteText,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(8.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = item.noteContent,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        HorizontalDivider(thickness = 0.5.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ========= 面板 2：两段式语音听书控制面板 =========
    // 第一段（默认）：仅显示精简播放控制（上一句/播放暂停/下一句/停止/快捷批注）
    // 第二段（继续上滑或点击展开条）：展开引擎、音色、音量放大、音乐共存、蓝牙优先、锁屏页、语速、定时等全部选项
    if (activePanel == ReaderPanel.TTS) {
        val systemVoices = remember(ttsState.engineType) { ttsManager.getSystemVoices() }
        val voiceList = if (ttsState.engineType == TtsEngineType.ONLINE_NEURAL) OnlineVoices.presets else systemVoices
        val ttsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = {
                activePanel = ReaderPanel.NONE
                isTtsOptionsExpanded = false
            },
            sheetState = ttsSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(isTtsOptionsExpanded) {
                        var totalDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                totalDrag += dragAmount
                                if (totalDrag < -36f && !isTtsOptionsExpanded) {
                                    isTtsOptionsExpanded = true
                                } else if (totalDrag > 70f && isTtsOptionsExpanded) {
                                    isTtsOptionsExpanded = false
                                }
                            }
                        )
                    }
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                // 第一段：精简播放控制区（平时点开只看到这里）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isCurrentBookPlaying) "正在语音听书" else "语音听书控制",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (ttsState.isBuffering) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("拟真语音合成中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Text(
                            text = "音量 ${settings.volumeBoostPercent}% · ${String.format("%.1f", settings.speechRate)}x",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (ttsState.currentSentenceText.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ttsState.currentSentenceText,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(14.dp))

                // 精简播放控制主按钮组
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { ttsManager.previousSentence() }) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一句", modifier = Modifier.size(30.dp))
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable {
                                val b = book ?: return@clickable
                                val ch = currentChapter ?: return@clickable
                                isAutoScrolling = false
                                val visibleIdx = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                ttsManager.togglePlayPause(
                                    bookId = b.id,
                                    bookTitle = b.title,
                                    chapterIndex = currentChapterIndex,
                                    chapterTitle = ch.title,
                                    chapterContent = ch.content,
                                    totalChapters = chapters.size.coerceAtLeast(1),
                                    fallbackSentenceIndex = visibleIdx
                                )
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isCurrentBookPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "播放/暂停",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    IconButton(onClick = { ttsManager.nextSentence() }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一句", modifier = Modifier.size(30.dp))
                    }

                    IconButton(onClick = { ttsManager.stop() }) {
                        Icon(Icons.Rounded.Stop, contentDescription = "停止听书", modifier = Modifier.size(26.dp))
                    }

                    IconButton(onClick = {
                        val segIdx = if (ttsState.bookId == bookId) ttsState.sentenceIndex
                        else (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                        val targetSeg = sentences.getOrNull(segIdx)
                        if (targetSeg != null) {
                            activePanel = ReaderPanel.NONE
                            creatingAnnotationSentence = targetSeg
                            annotationDraft = ""
                        }
                    }) {
                        Icon(Icons.Rounded.EditNote, contentDescription = "批注当前句", modifier = Modifier.size(26.dp))
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 上滑/点击展开更多设置的显式触发条
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { isTtsOptionsExpanded = !isTtsOptionsExpanded }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isTtsOptionsExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isTtsOptionsExpanded) "向下滑动或点击收起更多设置" else "继续往上拨展开音色、音量与蓝牙设置",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // 第二段：继续上滑或点击展开后显示的完整选项区
                AnimatedVisibility(
                    visible = isTtsOptionsExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 14.dp)
                    ) {
                        // 1. 独立音量与响度增益放大（0% ~ 200%）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("听书音量放大", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                "${settings.volumeBoostPercent}%" + if (settings.volumeBoostPercent > 100) "（已增强）" else "",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = settings.volumeBoostPercent.toFloat(),
                            onValueChange = { ttsManager.setVolumeBoostPercent(it.toInt()) },
                            valueRange = 0f..200f,
                            steps = 19
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf(100, 140, 160, 180, 200).forEach { pct ->
                                TextButton(
                                    onClick = { ttsManager.setVolumeBoostPercent(pct) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        "$pct%",
                                        fontSize = 12.sp,
                                        fontWeight = if (settings.volumeBoostPercent == pct) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), thickness = 0.5.dp)

                        // 2. 语音引擎与音色
                        Text("语音引擎", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            TtsEngineType.entries.forEach { engine ->
                                FilterChip(
                                    selected = ttsState.engineType == engine,
                                    onClick = { ttsManager.setEngineType(engine) },
                                    label = { Text(engine.displayName, fontSize = 13.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (ttsState.engineType == TtsEngineType.ONLINE_NEURAL) "拟真音色选择" else "手机离线语音包",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        if (voiceList.isEmpty()) {
                            Text("将使用手机默认离线中文语音包", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                voiceList.forEach { voice ->
                                    FilterChip(
                                        selected = ttsState.voiceId == voice.id,
                                        onClick = { ttsManager.setVoice(voice) },
                                        label = { Text(voice.displayName, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // 3. 语速与音调
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("朗读语速", fontSize = 13.sp)
                            Text(
                                "${String.format("%.1f", settings.speechRate)}x",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = settings.speechRate,
                            onValueChange = { ttsManager.setSpeechRate(it) },
                            valueRange = 0.5f..2.5f,
                            steps = 19
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("声音音调", fontSize = 13.sp)
                            Text("${String.format("%.1f", settings.speechPitch)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Slider(
                            value = settings.speechPitch,
                            onValueChange = { ttsManager.setSpeechPitch(it) },
                            valueRange = 0.5f..1.5f,
                            steps = 9
                        )

                        // 4. 定时关闭
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("定时关闭", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ttsState.sleepTimerRemainingSec > 0) {
                                val m = ttsState.sleepTimerRemainingSec / 60
                                val s = ttsState.sleepTimerRemainingSec % 60
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "剩余 %02d:%02d".format(m, s),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SleepTimerOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = ttsState.sleepTimerOption == opt,
                                    onClick = { ttsManager.setSleepTimer(opt) },
                                    label = { Text(opt.label, fontSize = 12.sp) }
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), thickness = 0.5.dp)

                        // 5. 跑步听书与蓝牙专属控制开关
                        SettingSwitchRow(
                            title = "与音乐软件混音共存",
                            subtitle = "其他音乐 App 切歌/播放/暂停时，不打断小虎听书",
                            checked = settings.coexistWithMusic,
                            onCheckedChange = { ttsManager.setCoexistWithMusic(it) }
                        )
                        SettingSwitchRow(
                            title = "蓝牙耳机优先控制小虎听书",
                            subtitle = "与音乐软件同开时，蓝牙播放/切歌键优先控制小虎听书",
                            checked = settings.bluetoothPriorityControl,
                            onCheckedChange = { ttsManager.setBluetoothControlPrefs(priorityControl = it) }
                        )
                        SettingSwitchRow(
                            title = "蓝牙音量键优先调听书音量",
                            subtitle = "按蓝牙音量 +/- 独立调节听书声音(0%~200%)，不改音乐音量",
                            checked = settings.bluetoothVolumeForBook,
                            onCheckedChange = { ttsManager.setBluetoothControlPrefs(volumeForBook = it) }
                        )
                        SettingSwitchRow(
                            title = "息屏点亮显示锁屏听书页",
                            subtitle = "点亮屏幕即可看两行朗读句、播放暂停及一键书签/批注",
                            checked = settings.lockScreenEnabled,
                            onCheckedChange = { enabled -> preferences.update { it.copy(lockScreenEnabled = enabled) } }
                        )
                    }
                }
            }
        }
    }

    // ========= 面板 3：自动滚动设置面板 =========
    if (activePanel == ReaderPanel.AUTO_SCROLL) {
        ModalBottomSheet(onDismissRequest = { activePanel = ReaderPanel.NONE }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("自动滚动阅读", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "解放双手平滑自动翻滚正文，滚动时点击屏幕即可随时暂停",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("滚动速度", fontSize = 14.sp)
                    Text(
                        "${settings.autoScrollSpeedPxPerSec.toInt()} px/秒",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.autoScrollSpeedPxPerSec,
                    onValueChange = { speed -> preferences.update { it.copy(autoScrollSpeedPxPerSec = speed) } },
                    valueRange = 15f..260f
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("慢速" to 35f, "舒适" to 65f, "中速" to 110f, "快速" to 180f).forEach { (label, spd) ->
                        FilterChip(
                            selected = kotlin.math.abs(settings.autoScrollSpeedPxPerSec - spd) < 12f,
                            onClick = { preferences.update { it.copy(autoScrollSpeedPxPerSec = spd) } },
                            label = { Text(label, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isAutoScrolling) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            isAutoScrolling = !isAutoScrolling
                            if (isAutoScrolling) {
                                activePanel = ReaderPanel.NONE
                                showControls = false
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (isAutoScrolling) "停止自动滚动" else "开始自动滚动",
                            color = if (isAutoScrolling) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    // ========= 面板 4：排版与主题设置 =========
    if (activePanel == ReaderPanel.APPEARANCE) {
        ModalBottomSheet(onDismissRequest = { activePanel = ReaderPanel.NONE }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("排版与阅读主题", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(14.dp))

                Text("背景主题", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReaderTheme.entries.forEach { t ->
                        val selected = settings.theme == t
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(t.bgColor))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { preferences.update { it.copy(theme = t) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(t.displayName, color = Color(t.textColor), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("字号大小", fontSize = 13.sp)
                    Text("${settings.fontSizeSp.toInt()} sp", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = settings.fontSizeSp,
                    onValueChange = { v -> preferences.update { it.copy(fontSizeSp = v) } },
                    valueRange = 14f..30f
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("行间距", fontSize = 13.sp)
                    Text(String.format("%.2f", settings.lineHeightMultiplier), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = settings.lineHeightMultiplier,
                    onValueChange = { v -> preferences.update { it.copy(lineHeightMultiplier = v) } },
                    valueRange = 1.3f..2.2f
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("左右页边距", fontSize = 13.sp)
                    Text("${settings.horizontalPaddingDp} dp", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = settings.horizontalPaddingDp.toFloat(),
                    onValueChange = { v -> preferences.update { it.copy(horizontalPaddingDp = v.toInt()) } },
                    valueRange = 10f..36f
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BottomActionItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = tint, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}
