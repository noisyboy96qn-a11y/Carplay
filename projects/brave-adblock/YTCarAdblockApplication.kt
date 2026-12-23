package com.ltdat.ytcar.adblock

import android.app.Application

/**
 * The original APK has no custom Application class.
 * This additive initializer only starts the optional rule loader.
 */
class YTCarAdblockApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        YTCarAdblockBridge.initialize(this)
    }
}
