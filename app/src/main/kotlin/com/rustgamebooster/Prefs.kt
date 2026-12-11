package com.rustgamebooster

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("rgb_prefs", Context.MODE_PRIVATE)

    var intervalMs: Int
        get() = sp.getInt("interval_ms", 1000)
        set(v) = sp.edit().putInt("interval_ms", v).apply()

    var showFps: Boolean
        get() = sp.getBoolean("show_fps", true)
        set(v) = sp.edit().putBoolean("show_fps", v).apply()

    var boostBeforeLaunch: Boolean
        get() = sp.getBoolean("boost_before_launch", true)
        set(v) = sp.edit().putBoolean("boost_before_launch", v).apply()

    /** Floating button position in px, -1 = not placed yet. */
    var btnX: Int
        get() = sp.getInt("btn_x", -1)
        set(v) = sp.edit().putInt("btn_x", v).apply()

    var btnY: Int
        get() = sp.getInt("btn_y", -1)
        set(v) = sp.edit().putInt("btn_y", v).apply()
}
