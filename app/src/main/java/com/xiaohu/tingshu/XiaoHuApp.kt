package com.xiaohu.tingshu

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.xiaohu.tingshu.data.prefs.ReaderPreferences
import com.xiaohu.tingshu.data.repository.BookRepository
import com.xiaohu.tingshu.tts.TtsManager

class XiaoHuApp : Application() {

    lateinit var preferences: ReaderPreferences
        private set

    lateinit var repository: BookRepository
        private set

    lateinit var ttsManager: TtsManager
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        preferences = ReaderPreferences(applicationContext)
        repository = BookRepository(applicationContext)
        ttsManager = TtsManager(applicationContext, repository, preferences)
    }
}
