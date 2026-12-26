package com.xiaohu.tingshu.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PDF 原版页面高清浏览组件（支持双指缩放、平移、翻页与页码同步）
 */
@Composable
fun PdfOriginalViewer(
    filePath: String,
    currentPage: Int,
    backgroundColor: androidx.compose.ui.graphics.Color,
    onPageChanged: (page: Int, totalPages: Int) -> Unit,
    onToggleControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    var totalPages by remember { mutableIntStateOf(1) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(filePath, currentPage) {
        isLoading = true
        scale = 1f
        offset = Offset.Zero
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount.coerceAtLeast(1)
                        val safePage = currentPage.coerceIn(0, count - 1)
                        renderer.openPage(safePage).use { page ->
                            val targetW = 1440
                            val targetH = (targetW.toFloat() * page.height / page.width)
                                .toInt()
                                .coerceIn(400, 3200)
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Pair(bmp, count)
                        }
                    }
                }
            }
        }
        isLoading = false
        result.onSuccess { (bmp, count) ->
            val old = renderedBitmap
            renderedBitmap = bmp
            old?.recycle()
            totalPages = count
            errorMsg = null
            onPageChanged(currentPage.coerceIn(0, count - 1), count)
        }.onFailure { err ->
            errorMsg = "无法渲染 PDF 原版页面：${err.message}"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            renderedBitmap?.recycle()
            renderedBitmap = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1.2f) 1f else 2f
                        offset = Offset.Zero
                    },
                    onTap = { onToggleControls() }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                    scale = newScale
                    offset = if (newScale > 1.02f) {
                        Offset(
                            x = (offset.x + pan.x).coerceIn(-600f * newScale, 600f * newScale),
                            y = (offset.y + pan.y).coerceIn(-800f * newScale, 800f * newScale)
                        )
                    } else {
                        Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoading -> CircularProgressIndicator()
            errorMsg != null -> Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
            renderedBitmap != null -> {
                Image(
                    bitmap = renderedBitmap!!.asImageBitmap(),
                    contentDescription = "PDF 第 ${currentPage + 1} 页",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 56.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }

        // 底部轻巧翻页胶囊
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            tonalElevation = 4.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = {
                        if (currentPage > 0) onPageChanged(currentPage - 1, totalPages)
                    },
                    enabled = currentPage > 0
                ) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一页")
                }
                Text(
                    text = "第 ${currentPage + 1} / $totalPages 页",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = {
                        if (currentPage + 1 < totalPages) onPageChanged(currentPage + 1, totalPages)
                    },
                    enabled = currentPage + 1 < totalPages
                ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下一页")
                }
            }
        }
    }
}
