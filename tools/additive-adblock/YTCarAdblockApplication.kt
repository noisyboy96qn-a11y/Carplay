package com.ltdat.ytcar.adblock

import android.app.Application

/**
 * The original APK does not declare a custom Application class.
 * This class only starts the optional filter loader; it does not alter app services.
 */
class YTCarAdblockApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        YTCarAdblockBridge.initialize(this)
    }
}
