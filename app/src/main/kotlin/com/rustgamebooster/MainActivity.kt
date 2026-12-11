package com.rustgamebooster

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var stats: SystemStats
    private val main = Handler(Looper.getMainLooper())
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null

    private lateinit var overlayState: TextView
    private lateinit var overlayGrant: TextView
    private lateinit var notifState: TextView
    private lateinit var notifGrant: TextView
    private lateinit var toggleBtn: TextView
    private lateinit var ramPct: TextView
    private lateinit var ramDetail: TextView
    private lateinit var ramBar: BarView
    private lateinit var liveLine: TextView
    private lateinit var boostResult: TextView
    private lateinit var gamesBox: LinearLayout
    private lateinit var report: TextView
    private val intervalButtons = mutableListOf<Pair<Int, TextView>>()
    private var showAllApps = false

    private var lastSnap: Snapshot? = null
    private var lastExtra: Extra? = null

    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            NativeEngine.frameTick(frameTimeNanos)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        stats = SystemStats(this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
        loadApps()
        NativeEngine.resetFps()
        Choreographer.getInstance().postFrameCallback(frameCb)
        val t = HandlerThread("rgb-main-poll").also { it.start() }
        worker = t
        workerHandler = Handler(t.looper).also { it.post(poll) }
    }

    override fun onPause() {
        Choreographer.getInstance().removeFrameCallback(frameCb)
        workerHandler?.removeCallbacksAndMessages(null)
        worker?.quitSafely()
        worker = null
        workerHandler = null
        super.onPause()
    }

    private val poll = object : Runnable {
        override fun run() {
            val s = NativeEngine.snapshot()
            val x = stats.read()
            main.post { onData(s, x) }
            workerHandler?.postDelayed(this, prefs.intervalMs.toLong())
        }
    }

    // ---------------- UI ----------------

    private fun buildUi(): ScrollView {
        val w = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 32))
        }

        root.addView(Ui.text(this, "RUST GAME BOOSTER", 22f, Ui.OLIVE_BRIGHT, bold = true))
        root.addView(
            Ui.text(
                this,
                "Rust engine ${NativeEngine.version()} · ${if (NativeEngine.loaded) "loaded" else "NOT LOADED"} · ABI ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"} · Android ${Build.VERSION.RELEASE}",
                11f, if (NativeEngine.loaded) Ui.MUTED else Ui.DANGER, mono = true,
            ),
        )

        // Setup
        val setup = Ui.card(this)
        setup.addView(Ui.text(this, "SETUP", 11f, Ui.MUTED, bold = true))
        overlayState = Ui.text(this, "", 13f)
        overlayGrant = Ui.button(this, "GRANT", true) { openOverlaySettings() }
        setup.addView(permRow("Draw over other apps", overlayState, overlayGrant), Ui.lp(w, wrap, 8, this))
        notifState = Ui.text(this, "", 13f)
        notifGrant = Ui.button(this, "GRANT", true) { requestNotifications() }
        setup.addView(permRow("Notifications", notifState, notifGrant), Ui.lp(w, wrap, 8, this))
        toggleBtn = Ui.button(this, "START OVERLAY") { toggleOverlay() }
        setup.addView(toggleBtn, Ui.lp(w, wrap, 12, this))
        root.addView(setup, Ui.lp(w, wrap, 14, this))

        // Live
        val live = Ui.card(this)
        live.addView(Ui.text(this, "LIVE", 11f, Ui.MUTED, bold = true))
        ramPct = Ui.text(this, "--%", 30f, Ui.OLIVE_BRIGHT, bold = true, mono = true)
        ramDetail = Ui.text(this, "", 12f, Ui.TEXT, mono = true)
        ramBar = BarView(this)
        liveLine = Ui.text(this, "", 12f, Ui.TEXT, mono = true)
        live.addView(ramPct)
        live.addView(ramDetail)
        live.addView(ramBar, Ui.lp(w, Ui.dp(this, 10), 8, this))
        live.addView(liveLine, Ui.lp(w, wrap, 10, this))
        root.addView(live, Ui.lp(w, wrap, 12, this))

        // Boost
        val boost = Ui.card(this)
        boost.addView(Ui.text(this, "BOOST", 11f, Ui.MUTED, bold = true))
        boost.addView(
            Ui.text(this, "Asks Android to stop cached background apps (user-installed only). No root: the system may restart some of them.", 11f, Ui.MUTED),
            Ui.lp(w, wrap, 4, this),
        )
        boostResult = Ui.text(this, "", 12f, Ui.OLIVE_BRIGHT)
        boost.addView(Ui.button(this, "FREE RAM NOW") { freeRamNow() }, Ui.lp(w, wrap, 10, this))
        boost.addView(boostResult, Ui.lp(w, wrap, 8, this))
        root.addView(boost, Ui.lp(w, wrap, 12, this))

        // Games
        val games = Ui.card(this)
        games.addView(Ui.text(this, "GAMES", 11f, Ui.MUTED, bold = true))
        gamesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        games.addView(gamesBox, Ui.lp(w, wrap, 4, this))
        games.addView(Ui.button(this, "SHOW ALL APPS", false) { showAllApps = !showAllApps; loadApps() }, Ui.lp(w, wrap, 10, this))
        root.addView(games, Ui.lp(w, wrap, 12, this))

        // Settings
        val set = Ui.card(this)
        set.addView(Ui.text(this, "SETTINGS", 11f, Ui.MUTED, bold = true))
        set.addView(Ui.text(this, "Refresh interval", 12f, Ui.TEXT), Ui.lp(w, wrap, 8, this))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((ms, label) in listOf(500 to "0.5 s", 1000 to "1 s", 2000 to "2 s")) {
            val b = Ui.button(this, label, prefs.intervalMs == ms) { prefs.intervalMs = ms; styleIntervals() }
            intervalButtons += ms to b
            row.addView(b, LinearLayout.LayoutParams(0, wrap, 1f).apply { rightMargin = Ui.dp(this@MainActivity, 6) })
        }
        set.addView(row, Ui.lp(w, wrap, 6, this))
        set.addView(switch("Show FPS in the dashboard", prefs.showFps) { prefs.showFps = it }, Ui.lp(w, wrap, 10, this))
        set.addView(switch("Free RAM before launching a game", prefs.boostBeforeLaunch) { prefs.boostBeforeLaunch = it }, Ui.lp(w, wrap, 4, this))
        root.addView(set, Ui.lp(w, wrap, 12, this))

        // Device report
        val rep = Ui.card(this)
        rep.addView(Ui.text(this, "WHAT THIS DEVICE EXPOSES (no root)", 11f, Ui.MUTED, bold = true))
        report = Ui.text(this, "reading…", 11f, Ui.TEXT, mono = true)
        rep.addView(report, Ui.lp(w, wrap, 6, this))
        root.addView(rep, Ui.lp(w, wrap, 12, this))

        return ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
            addView(root, ViewGroup.LayoutParams(w, wrap))
        }
    }

    private fun permRow(label: String, state: TextView, grant: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.text(this@MainActivity, label, 13f))
            addView(state)
        }
        addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(grant)
    }

    private fun switch(label: String, initial: Boolean, onChange: (Boolean) -> Unit): Switch = Switch(this).apply {
        text = label
        textSize = 13f
        setTextColor(Ui.TEXT)
        isChecked = initial
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun styleIntervals() {
        for ((ms, b) in intervalButtons) {
            val on = prefs.intervalMs == ms
            b.setTextColor(if (on) Ui.BG else Ui.OLIVE_BRIGHT)
            b.background = Ui.rounded(if (on) Ui.OLIVE_BRIGHT else 0, Ui.dp(this, 10).toFloat(), Ui.OLIVE, if (on) 0 else Ui.dp(this, 1))
        }
    }

    // ---------------- permissions / service ----------------

    private fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun refreshPermissionUi() {
        val overlay = Settings.canDrawOverlays(this)
        overlayState.text = if (overlay) "granted" else "required for the floating button"
        overlayState.setTextColor(if (overlay) Ui.OLIVE_BRIGHT else Ui.WARN)
        overlayGrant.visibility = if (overlay) android.view.View.GONE else android.view.View.VISIBLE

        val notif = notificationsGranted()
        notifState.text = if (notif) "granted" else "recommended (shows the Stop action)"
        notifState.setTextColor(if (notif) Ui.OLIVE_BRIGHT else Ui.WARN)
        notifGrant.visibility = if (notif) android.view.View.GONE else android.view.View.VISIBLE

        toggleBtn.text = if (OverlayService.running) "STOP OVERLAY" else "START OVERLAY"
        styleIntervals()
    }

    private fun openOverlaySettings() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionUi()
    }

    private fun toggleOverlay() {
        if (OverlayService.running) {
            OverlayService.stop(this)
            main.postDelayed({ refreshPermissionUi() }, 300)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant “Draw over other apps” first", Toast.LENGTH_LONG).show()
            openOverlaySettings()
            return
        }
        if (!notificationsGranted()) requestNotifications()
        OverlayService.start(this)
        Toast.makeText(this, "Overlay started — open a game", Toast.LENGTH_SHORT).show()
        main.postDelayed({ refreshPermissionUi() }, 400)
    }

    // ---------------- actions ----------------

    private fun freeRamNow() {
        boostResult.text = "Working…"
        Booster.freeRam(this, null) { r ->
            boostResult.text = if (r.freedKb >= 10 * 1024) {
                "Freed ~${Ui.kbToText(r.freedKb)} (asked Android to stop ${r.killed} background apps)"
            } else {
                "Nothing significant to free (${r.killed} apps checked) — background is already clean"
            }
        }
    }

    private fun loadApps() {
        Thread {
            val all = Booster.listLaunchable(this)
            val list = if (showAllApps) all else all.filter { it.isGame }
            main.post { renderApps(list, all.isNotEmpty()) }
        }.start()
    }

    private fun renderApps(list: List<AppEntry>, anyApps: Boolean) {
        gamesBox.removeAllViews()
        if (list.isEmpty()) {
            gamesBox.addView(
                Ui.text(this, if (anyApps) "No apps flagged as games. Use “Show all apps”." else "No launchable apps visible.", 12f, Ui.MUTED),
            )
            return
        }
        for (a in list) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            r.addView(Ui.text(this, a.label, 13f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(Ui.button(this, "LAUNCH", false) { launchApp(a.pkg) })
            gamesBox.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6, this))
        }
    }

    private fun launchApp(pkg: String) {
        if (prefs.boostBeforeLaunch) {
            boostResult.text = "Freeing RAM, then launching…"
            Booster.freeRam(this, pkg) { Booster.launch(this, pkg) }
        } else {
            Booster.launch(this, pkg)
        }
    }

    // ---------------- live data ----------------

    private fun onData(s: Snapshot?, x: Extra) {
        lastSnap = s
        lastExtra = x
        val mem = s?.mem
        if (mem != null) {
            val f = (mem.usedPct / 100.0).toFloat()
            ramPct.text = String.format("RAM %.0f%%", mem.usedPct)
            ramPct.setTextColor(Ui.levelColor(f))
            ramDetail.text = "${Ui.kbToText(mem.usedKb)} / ${Ui.kbToText(mem.totalKb)} · free ${Ui.kbToText(mem.availableKb)}"
            ramBar.fraction = f
        } else {
            val used = (x.amTotalKb - x.amAvailKb).coerceAtLeast(0)
            val f = if (x.amTotalKb > 0) used.toFloat() / x.amTotalKb else 0f
            ramPct.text = String.format("RAM %.0f%%", f * 100)
            ramDetail.text = "${Ui.kbToText(used)} / ${Ui.kbToText(x.amTotalKb)} (ActivityManager)"
            ramBar.fraction = f
        }
        val cpuT = s?.thermal?.cpuC
        val bat = x.batteryC?.toDouble() ?: s?.thermal?.batteryC
        val fps = s?.fps
        liveLine.text = buildString {
            append("CPU temp   ").append(if (cpuT != null) String.format("%.1f °C", cpuT) else "n/a").append('\n')
            append("Battery    ").append(if (bat != null) String.format("%.1f °C", bat) else "n/a")
            if (x.batteryPct != null) append("  (${x.batteryPct}%${if (x.charging) ", charging" else ""})")
            append('\n')
            append("Throttle   ")
            append(
                when {
                    x.headroom != null -> String.format("%.0f%% · %s", x.headroom * 100, SystemStats.thermalName(x.thermalStatus))
                    x.thermalStatus >= 0 -> SystemStats.thermalName(x.thermalStatus)
                    else -> "n/a"
                },
            )
            append('\n')
            append("Display    ")
            append(if (fps != null && fps.samples >= 2 && fps.fps > 0) String.format("%.0f fps · jank %d", fps.fps, fps.jank) else "measuring…")
            if (x.refreshHz != null) append(String.format(" (panel %.0f Hz)", x.refreshHz))
        }
        report.text = buildString {
            val t = s?.thermal
            val c = s?.cpu
            append("RAM           /proc/meminfo: ").append(if (mem != null) "readable" else "blocked").append('\n')
            append("CPU/GPU temp  ").append(if (t?.cpuC != null) "readable" else "not exposed").append(" (${t?.zonesReadable ?: 0}/${t?.zonesTotal ?: 0} zones)\n")
            append("Battery temp  ").append(if (x.batteryC != null) "BatteryManager" else if (t?.batteryC != null) "sysfs" else "unavailable").append('\n')
            append("Thermal API   ").append(if (x.thermalStatus >= 0) "status" else "none").append(if (x.headroom != null) " + headroom" else "").append('\n')
            append("CPU freq      ").append(if (c != null && c.freqMhz.isNotEmpty()) "readable" else "not exposed").append('\n')
            append("CPU load      ").append(if (c?.loadPct != null) "readable" else "not exposed (Android 8+ blocks /proc/stat)").append('\n')
            append("Game FPS      display pacing only; per-app FPS needs root or ADB")
        }
    }
}
