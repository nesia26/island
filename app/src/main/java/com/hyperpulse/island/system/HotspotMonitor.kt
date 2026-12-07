package com.hyperpulse.island.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.hyperpulse.island.data.IslandRepository

class HotspotMonitor(private val context: Context) {

    companion object {
        private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val EXTRA_WIFI_AP_STATE = "wifi_state"
        private const val WIFI_AP_STATE_DISABLING = 10
        private const val WIFI_AP_STATE_DISABLED = 11
        private const val WIFI_AP_STATE_ENABLING = 12
        private const val WIFI_AP_STATE_ENABLED = 13
        private const val WIFI_AP_STATE_FAILED = 14
    }

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == ACTION_WIFI_AP_STATE_CHANGED) {
                handleState(intent)
            }
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter(ACTION_WIFI_AP_STATE_CHANGED)
        val sticky = runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }.getOrNull()
        registered = true
        sticky?.let { handleState(it) }
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private fun handleState(intent: Intent) {
        val state = intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1)
        when (state) {
            WIFI_AP_STATE_ENABLED, WIFI_AP_STATE_ENABLING -> {
                IslandRepository.setHotspotFromBroadcast(true)
            }
            WIFI_AP_STATE_DISABLED, WIFI_AP_STATE_DISABLING, WIFI_AP_STATE_FAILED -> {
                IslandRepository.setHotspotFromBroadcast(false)
            }
        }
    }
}
