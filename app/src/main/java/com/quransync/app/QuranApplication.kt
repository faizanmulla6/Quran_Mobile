package com.quransync.app

import android.app.Application
import com.quransync.app.player.QuranPlayerManager

class QuranApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Pre-initialize player manager and media session
        QuranPlayerManager.get(this)
    }
}
