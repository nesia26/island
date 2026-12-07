package com.hyperpulse.island.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat

object SystemHeadsUpManager {

    private const val SETTING_HEADS_UP = "heads_up_notifications_enabled"
    private const val PREFS_NAME = "hyperpulse_headsup_guard"
    private const val KEY_WE_DISABLED = "we_disabled_heads_up"
    private const val KEY_PREV_VALUE = "prev_heads_up_value"

    fun hasWriteSecureSettings(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isSystemHeadsUpEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, SETTING_HEADS_UP, 1) == 1
        }.getOrDefault(true)
    }

    @Synchronized
    fun sync(context: Context, shouldHideHeadsUp: Boolean) {
        if (!hasWriteSecureSettings(context)) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (shouldHideHeadsUp) {
            val currentlyEnabled = isSystemHeadsUpEnabled(context)
            if (!sp.getBoolean(KEY_WE_DISABLED, false)) {
                sp.edit()
                    .putBoolean(KEY_WE_DISABLED, true)
                    .putInt(KEY_PREV_VALUE, if (currentlyEnabled) 1 else 0)
                    .apply()
            }
            if (currentlyEnabled) {
                runCatching {
                    Settings.Global.putInt(context.contentResolver, SETTING_HEADS_UP, 0)
                }
            }
        } else {
            restoreIfModified(context)
        }
    }

    @Synchronized
    fun restoreIfModified(context: Context) {
        if (!hasWriteSecureSettings(context)) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!sp.getBoolean(KEY_WE_DISABLED, false)) return
        val prev = sp.getInt(KEY_PREV_VALUE, 1)
        runCatching {
            Settings.Global.putInt(context.contentResolver, SETTING_HEADS_UP, prev)
        }
        sp.edit().putBoolean(KEY_WE_DISABLED, false).apply()
    }
}
