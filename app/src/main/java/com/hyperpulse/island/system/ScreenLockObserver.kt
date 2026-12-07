package com.hyperpulse.island.system

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.hyperpulse.island.data.IslandRepository

class ScreenLockObserver(private val context: Context) {

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> IslandRepository.setDeviceLocked(true)
                Intent.ACTION_USER_PRESENT, Intent.ACTION_USER_UNLOCKED -> refresh(ctx)
                Intent.ACTION_SCREEN_ON -> refresh(ctx)
            }
        }
    }

    fun start() {
        refresh(context)
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    companion object {
        fun refresh(context: Context): Boolean {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val locked = km?.let { it.isKeyguardLocked || it.isDeviceLocked } ?: false
            IslandRepository.setDeviceLocked(locked)
            return locked
        }
    }
}
