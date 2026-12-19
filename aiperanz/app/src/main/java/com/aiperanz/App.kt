package com.aiperanz

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Assistant.init(this)   // thread principale: serve per voce e riconoscimento vocale
    }
}
