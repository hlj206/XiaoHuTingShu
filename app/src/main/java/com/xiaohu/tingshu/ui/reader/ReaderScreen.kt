package com.xiaohu.tingshu.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by preferences.settings.collectAsState()
    val ttsState by ttsManager.state.collectAsState()
    val bookmarks by repository.observeBookmarks(bookId).collectAsState(initial = emptyList())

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

        // 恢复章节内滚动位置或回到顶部
        val savedBook = book
        if (savedBook != null && savedBook.currentChapterIndex == currentChapterIndex && savedBook.currentSentenceIndex > 0) {
            val targetIdx = (savedBook.currentSentenceIndex + 1).coerceIn(0, sentences.size)
            listState.scrollToItem(targetIdx)
        } else {
            listState.scrollToItem(0)
        }

        // 记录进度
        repository.updateReadingProgress(
            bookId = bookId,
            chapterIndex = currentChapterIndex,
            sentenceIndex = if (ttsState.bookId == bookId && ttsState.chapterIndex == currentChapterIndex) ttsState.sentenceIndex else 0,
            scrollIndex = 0,
            scrollOffset = 0,
            totalChapters = chapters.size.coerceAtLeast(1)
        )
    }

    // 3. 当听书在后台自动切章时，阅读器界面同步跟随切章
    LaunchedEffect(ttsState.bookId, ttsState.chapterIndex, ttsState.isPlaying) {
        if (ttsState.bookId == bookId && ttsState.isPlaying && ttsState.chapterIndex != currentChapterIndex) {
            currentChapterIndex = ttsState.chapterIndex
        }
    }

    // 4. 听书时自动平滑滚动到当前正在朗读的句子
    LaunchedEffect(ttsState.bookId, ttsState.chapterIndex, ttsState.sentenceIndex, ttsState.isPlaying) {
        if (ttsState.bookId == bookId &&
            ttsState.chapterIndex == currentChapterIndex &&
            ttsState.isPlaying &&
            pdfViewMode == PdfViewMode.TEXT_REFLOW
        ) {
            val targetItem = ttsState.sentenceIndex + 1 // 0 为章节标题
            if (targetItem in 1..sentences.size) {
                runCatching { listState.animateScrollToItem(targetItem, scrollOffset = -180) }
            }
        }
    }

    // 5. 平滑自动滚动引擎（按帧平滑滚动，滚到底部自动切下一章）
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

    // 6. 显示听书状态提示（如在线语音自动切换离线回退等）
    LaunchedEffect(ttsState.statusMessage) {
        ttsState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // 离开页面时累加阅读时长并保存当前位置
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
        // 正文内容区：PDF 原版视图 vs 文本重排视图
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
                // 章节大标题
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
                            text = "${book?.title.orEmpty()} · 第 ${currentChapterIndex + 1}/${chapters.size.coerceAtLeast(1)} 章（长按任意句可从该句开始听书）",
                            color = mutedColor,
                            fontSize = 11.sp
                        )
                    }
                }

                // 逐句渲染（支持高亮与长按点读）
                itemsIndexed(sentences, key = { idx, _ -> "${currentChapterIndex}_$idx" }) { idx, seg ->
                    val isHighlighted = ttsState.bookId == bookId &&
                        ttsState.chapterIndex == currentChapterIndex &&
                        ttsState.sentenceIndex == idx &&
                        (ttsState.isPlaying || ttsState.currentSentenceText.isNotBlank())

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isHighlighted) highlightBg else Color.Transparent)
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
                                        val b = book ?: return@detectTapGestures
                                        val ch = currentChapter ?: return@detectTapGestures
                                        isAutoScrolling = false
                                        ttsManager.startReading(
                                            bookId = b.id,
                                            bookTitle = b.title,
                                            chapterIndex = currentChapterIndex,
                                            chapterTitle = ch.title,
                                            chapterContent = ch.content,
                                            totalChapters = chapters.size.coerceAtLeast(1),
                                            startSentenceIndex = idx
                                        )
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
                    }
                }

                // 章末翻章按钮
                item(key = "chapter_footer") {
                    Spacer(Modifier.height(28.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = { if (currentChapterIndex > 0) currentChapterIndex-- },
                            enabled = currentChapterIndex > 0
                        ) {
                            Text("上一章")
                        }
                        TextButton(
                            onClick = { if (currentChapterIndex + 1 < chapters.size) currentChapterIndex++ },
                            enabled = currentChapterIndex + 1 < chapters.size
                        ) {
                            Text("下一章")
                        }
                    }
                }
            }
        }

        // 顶部常驻极简页眉（未展开菜单时展示）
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

        // 自动滚动运行中的右下角悬浮快速调速条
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
                    // PDF 双模式切换按钮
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
                    // 添加书签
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
                    // 章节进度滑动条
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
                            label = "目录/书签",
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

    // ========= 面板 1：目录与书签 =========
    if (activePanel == ReaderPanel.TOC) {
        var tabIndex by remember { mutableIntStateOf(0) }
        ModalBottomSheet(onDismissRequest = { activePanel = ReaderPanel.NONE }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
            ) {
                TabRow(selectedTabIndex = tabIndex) {
                    Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("目录 (${chapters.size})") })
                    Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("书签 (${bookmarks.size})") })
                }

                if (tabIndex == 0) {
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
                } else {
                    if (bookmarks.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(40.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("暂无书签，点击阅读页右上角可随时添加")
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
            }
        }
    }

    // ========= 面板 2：语音听书控制面板（离线 TTS + 在线拟真语音） =========
    if (activePanel == ReaderPanel.TTS) {
        val systemVoices = remember(ttsState.engineType) { ttsManager.getSystemVoices() }
        val voiceList = if (ttsState.engineType == TtsEngineType.ONLINE_NEURAL) OnlineVoices.presets else systemVoices

        ModalBottomSheet(onDismissRequest = { activePanel = ReaderPanel.NONE }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("小虎语音听书", style = MaterialTheme.typography.titleMedium)
                    if (ttsState.isBuffering) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("拟真语音合成中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 引擎模式切换：在线拟真语音 vs 系统离线 TTS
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

                // 音色选择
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

                // 语速调节 0.5x ~ 2.5x
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf(0.8f, 1.0f, 1.2f, 1.5f, 2.0f).forEach { preset ->
                        TextButton(
                            onClick = { ttsManager.setSpeechRate(preset) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(
                                "${preset}x",
                                fontSize = 12.sp,
                                fontWeight = if (kotlin.math.abs(settings.speechRate - preset) < 0.05f) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                // 音调调节
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("声音音调", fontSize = 13.sp)
                    Text("${String.format("%.1f", settings.speechPitch)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { ttsManager.setSpeechPitch(it) },
                    valueRange = 0.5f..1.5f,
                    steps = 9
                )

                // 定时关闭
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

                Spacer(Modifier.height(14.dp))

                // 播放控制主按钮组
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("滚动速度", fontSize = 14.sp)
                    Text(
                        "${settings.autoScrollSpeedPxPerSec.toInt()} px/秒",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.autoScrollSpeedPxPerSec,
                    onValueChange = { speed ->
                        preferences.update { it.copy(autoScrollSpeedPxPerSec = speed) }
                    },
                    valueRange = 15f..260f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
