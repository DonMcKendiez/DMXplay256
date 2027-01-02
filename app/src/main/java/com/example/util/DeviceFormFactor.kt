package com.example.util

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/**
 * Runtime form-factor detection for adaptive Phone, Tablet, Android TV (Leanback),
 * and Smart Watch (Wear OS) presentation within the unified DMXplay APK.
 */
object DeviceFormFactor {

    fun isTelevision(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val uiModeType = uiModeManager?.currentModeType ?: Configuration.UI_MODE_TYPE_NORMAL
        return uiModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    fun isWatch(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val uiModeType = uiModeManager?.currentModeType ?: Configuration.UI_MODE_TYPE_NORMAL
        return uiModeType == Configuration.UI_MODE_TYPE_WATCH ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
    }

    fun isWideLayout(context: Context, maxWidthDp: Int): Boolean {
        return isTelevision(context) || maxWidthDp >= 600
    }
}
