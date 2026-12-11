package com.rustgamebooster

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.Display

data class Extra(
    val batteryC: Float?,
    val batteryPct: Int?,
    val charging: Boolean,
    val thermalStatus: Int,      // PowerManager.THERMAL_STATUS_*, -1 = unsupported
    val headroom: Float?,        // ~1.0 means the device is about to throttle; null = unsupported
    val refreshHz: Float?,
    val amAvailKb: Long,
    val amTotalKb: Long,
    val lowMemory: Boolean,
)

/** Android-API side of the monitoring (things the OS exposes officially to normal apps). */
class SystemStats(private val ctx: Context) {
    private val am = ctx.getSystemService(ActivityManager::class.java)
    private val pm = ctx.getSystemService(PowerManager::class.java)
    private val dm = ctx.getSystemService(DisplayManager::class.java)
    private var lastHeadroom: Float? = null
    private var lastHeadroomAt = 0L

    fun read(): Extra {
        val b: Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        var tempC: Float? = null
        var pct: Int? = null
        var charging = false
        if (b != null) {
            val t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (t != Int.MIN_VALUE && t > -300 && t < 1500) tempC = t / 10f
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) pct = level * 100 / scale
            val st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        }

        var status = -1
        var headroom: Float? = null
        if (Build.VERSION.SDK_INT >= 29) {
            status = runCatching { pm.currentThermalStatus }.getOrDefault(-1)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // The OS rate-limits this call (about once per second), so reuse the last good value in between.
            val now = System.nanoTime()
            if (now - lastHeadroomAt >= 1_000_000_000L) {
                lastHeadroomAt = now
                val h = runCatching { pm.getThermalHeadroom(10) }.getOrDefault(Float.NaN)
                if (!h.isNaN() && h >= 0f) lastHeadroom = h
            }
            headroom = lastHeadroom
        }

        val hz = runCatching { dm.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate }.getOrNull()

        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)

        return Extra(tempC, pct, charging, status, headroom, hz, mi.availMem / 1024, mi.totalMem / 1024, mi.lowMemory)
    }

    companion object {
        fun thermalName(s: Int): String = when (s) {
            0 -> "None"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4 -> "Critical"
            5 -> "Emergency"
            6 -> "Shutdown"
            else -> "n/a"
        }
    }
}
