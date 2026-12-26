package com.xiaohu.tingshu

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.xiaohu.tingshu.ui.bookshelf.BookshelfScreen
import com.xiaohu.tingshu.ui.reader.ReaderScreen
import com.xiaohu.tingshu.ui.theme.XiaoHuTheme

class MainActivity : ComponentActivity() {

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 授权与否均不影响主体阅读与听书功能 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        val app = application as XiaoHuApp

        setContent {
            val settings by app.preferences.settings.collectAsState()
            var openedBookId by remember { mutableStateOf<Long?>(null) }

            XiaoHuTheme(darkTheme = settings.theme.isDark) {
                val activeId = openedBookId
                if (activeId == null) {
                    BookshelfScreen(
                        repository = app.repository,
                        preferences = app.preferences,
                        ttsManager = app.ttsManager,
                        onOpenBook = { bookId -> openedBookId = bookId }
                    )
                } else {
                    BackHandler { openedBookId = null }
                    ReaderScreen(
                        bookId = activeId,
                        repository = app.repository,
                        preferences = app.preferences,
                        ttsManager = app.ttsManager,
                        onBack = { openedBookId = null }
                    )
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
