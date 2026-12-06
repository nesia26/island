package com.hyperpulse.island.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandActivity
import kotlin.math.abs

class BatteryMonitor(private val context: Context) {

    private var registered = false
    private var lastChargingState: Boolean? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    val sticky = ContextCompat.registerReceiver(
                        ctx,
                        null,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        ContextCompat.RECEIVER_EXPORTED
                    )
                    handleBatteryIntent(sticky ?: intent, forceSplash = true)
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    lastChargingState = false
                    IslandRepository.upsertCharging(
                        IslandActivity.Charging(
                            levelPercent = 0,
                            isCharging = false,
                            plugTypeLabel = "Dilepas",
                            temperatureCelsius = 0f,
                            currentMa = 0,
                            showAsSplash = false,
                            updatedAtElapsedMs = SystemClock.elapsedRealtime()
                        ),
                        triggerSplash = false
                    )
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    handleBatteryIntent(intent, forceSplash = false)
                }
            }
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val stickyIntent = ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
        stickyIntent?.let { handleBatteryIntent(it, forceSplash = false) }
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
        lastChargingState = null
    }

    private fun handleBatteryIntent(intent: Intent, forceSplash: Boolean) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0

        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val tempC = tempTenths / 10f

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentMa = abs(rawCurrent).let { if (it > 20_000) it / 1000 else it }

        val plugLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> if (currentMa >= 3000) "Fast / Turbo AC" else "Pengisian AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "Pengisian USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless Charge"
            else -> if (status == BatteryManager.BATTERY_STATUS_FULL) "Baterai Penuh" else "Mengisi Daya"
        }

        val transitionedToCharging = lastChargingState == false && isCharging
        val triggerSplash = forceSplash || transitionedToCharging
        lastChargingState = isCharging

        val currentPrimary = IslandRepository.uiState.value.activities
            .filterIsInstance<IslandActivity.Charging>()
            .firstOrNull()
        val keepSplashFlag = triggerSplash || (currentPrimary?.showAsSplash == true && isCharging)

        IslandRepository.upsertCharging(
            IslandActivity.Charging(
                levelPercent = percent,
                isCharging = isCharging,
                plugTypeLabel = plugLabel,
                temperatureCelsius = tempC,
                currentMa = currentMa,
                showAsSplash = keepSplashFlag,
                updatedAtElapsedMs = SystemClock.elapsedRealtime()
            ),
            triggerSplash = triggerSplash
        )
    }
}
