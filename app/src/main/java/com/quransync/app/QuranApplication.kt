package com.quransync.app

import android.app.Application
import com.quransync.app.player.QuranPlayerManager
import com.quransync.core.data.AppSettings
import com.quransync.core.ui.AppThemeHelper

class QuranApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppThemeHelper.applyNightMode(AppSettings(this).darkMode)
        // Pre-initialize player manager and media session
        QuranPlayerManager.get(this)
    }
}
