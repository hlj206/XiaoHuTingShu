package com.xiaohu.tingshu.ui.lockscreen

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaohu.tingshu.MainActivity
import com.xiaohu.tingshu.XiaoHuApp
import com.xiaohu.tingshu.ui.theme.BrandAmber
import com.xiaohu.tingshu.ui.theme.XiaoHuTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 息屏点亮后显示的专属锁屏听书页：
 * - 实时展示两行正在朗读的句子
 * - 大按钮播放/暂停、上一句、下一句
 * - 一键添加书签、一键记录批注
 */
class LockScreenActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(false)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        val app = application as XiaoHuApp

        setContent {
            XiaoHuTheme(darkTheme = true) {
                LockScreenPlayerContent(
                    app = app,
                    onRequestUnlockForInput = { requestKeyguardDismiss() },
                    onOpenFullReader = {
                        requestKeyguardDismiss()
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                        finish()
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    private fun requestKeyguardDismiss() {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isKeyguardLocked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            km.requestDismissKeyguard(this, null)
        }
    }
}

@Composable
private fun LockScreenPlayerContent(
    app: XiaoHuApp,
    onRequestUnlockForInput: () -> Unit,
    onOpenFullReader: () -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val ttsState by app.ttsManager.state.collectAsState()

    var currentTime by remember { mutableStateOf("") }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteQuoteSnapshot by remember { mutableStateOf("") }
    var noteChapterIndex by remember { mutableStateOf(0) }
    var noteChapterTitle by remember { mutableStateOf("") }
    var noteSentenceIndex by remember { mutableStateOf(0) }
    var noteDraft by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            currentTime = sdf.format(Date())
            delay(15_000L)
        }
    }

    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            delay(2500L)
            feedbackBanner = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF10131A), Color(0xFF181E2B), Color(0xFF12151C))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部：小虎标识 + 时间 + 关闭按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = BrandAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "小虎听书 · 锁屏控制",
                        color = Color(0xFFD0D6E2),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭锁屏页", tint = Color(0xFFB0B8C8))
                }
            }

            Spacer(Modifier.height(10.dp))

            // 大号时间与书名
            Text(
                text = currentTime,
                color = Color.White,
                fontSize = 48.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = ttsState.bookTitle.ifBlank { "小虎听书" },
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = ttsState.chapterTitle.ifBlank { "暂无正在播放的章节" },
                color = Color(0xFF9AA4B8),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(24.dp))

            // 核心两行朗读句子展示卡片
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.08f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = ttsState.currentSentenceText.ifBlank { "点击下方播放按钮继续听书" },
                        color = Color(0xFFFFE4C4),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 30.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (ttsState.nextSentenceText.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = ttsState.nextSentenceText,
                            color = Color(0xFF8C96AA),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = BrandAmber.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "音量 ${ttsState.volumeBoostPercent}% · 语速 ${String.format("%.1f", ttsState.speechRate)}x",
                            color = Color(0xFF9AA4B8),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // 反馈提示条
            if (feedbackBanner != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = BrandAmber.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = feedbackBanner!!,
                        color = Color(0xFFFFD8A8),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // 快捷书签与快捷批注双大按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        app.ttsManager.quickAddBookmark { ok ->
                            feedbackBanner = if (ok) "已保存当前句为书签" else "当前暂无可保存的句子"
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("加书签", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }

                FilledTonalButton(
                    onClick = {
                        if (ttsState.bookId <= 0 || ttsState.currentSentenceText.isBlank()) {
                            feedbackBanner = "当前暂无可批注的句子"
                        } else {
                            noteQuoteSnapshot = ttsState.currentSentenceText
                            noteChapterIndex = ttsState.chapterIndex
                            noteChapterTitle = ttsState.chapterTitle
                            noteSentenceIndex = ttsState.sentenceIndex
                            noteDraft = ""
                            showNoteDialog = true
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BrandAmber.copy(alpha = 0.25f),
                        contentColor = Color(0xFFFFDFB8)
                    )
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("写批注", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(26.dp))

            // 超大号播放控制区（上一句 / 播放·暂停 / 下一句）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .clickable { app.ttsManager.previousSentence() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "上一句",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = BrandAmber,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (ttsState.isPlaying) {
                                app.ttsManager.pause()
                            } else {
                                app.ttsManager.resumeIfLoaded()
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (ttsState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "播放/暂停",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .clickable { app.ttsManager.nextSentence() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "下一句",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            TextButton(onClick = onOpenFullReader) {
                Text("打开小虎听书阅读页", color = Color(0xFF9AA4B8), fontSize = 13.sp)
            }
        }
    }

    // 锁屏快捷批注弹窗
    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("记录批注观点") },
            text = {
                Column {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "“$noteQuoteSnapshot”",
                            fontSize = 12.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text("写下此刻的想法或批注…") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onRequestUnlockForInput) {
                        Text("若键盘未弹出，点此先解锁屏幕", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val content = noteDraft.trim()
                        if (content.isNotEmpty() && ttsState.bookId > 0) {
                            scope.launch {
                                app.repository.addAnnotation(
                                    bookId = ttsState.bookId,
                                    chapterIndex = noteChapterIndex,
                                    chapterTitle = noteChapterTitle,
                                    sentenceIndex = noteSentenceIndex,
                                    quoteText = noteQuoteSnapshot,
                                    noteContent = content
                                )
                                showNoteDialog = false
                                feedbackBanner = "批注已保存"
                            }
                        } else {
                            Toast.makeText(app, "请输入批注内容", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("保存批注")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}
