package com.rustgamebooster

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.hypot

/**
 * Foreground service that owns the floating button and the side dashboard.
 * Uses only SYSTEM_ALERT_WINDOW (TYPE_APPLICATION_OVERLAY) - no root, no accessibility service.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "com.rustgamebooster.STOP"
        private const val CHANNEL = "overlay"
        private const val NOTIF_ID = 1

        @Volatile
        var running = false
            private set

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, OverlayService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private lateinit var stats: SystemStats
    private val main = Handler(Looper.getMainLooper())
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null

    private var button: RingButtonView? = null
    private var buttonLp: WindowManager.LayoutParams? = null
    private var btnSize = 0
    private var panel: OverlayPanel? = null
    private var panelOpen = false
    private var panelOnLeft = true

    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            NativeEngine.frameTick(frameTimeNanos)
            if (panelOpen && prefs.showFps) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        prefs = Prefs(this)
        stats = SystemStats(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (button == null) addButton()
        if (worker == null) startWorker()
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        workerHandler?.removeCallbacksAndMessages(null)
        worker?.quitSafely()
        worker = null
        Choreographer.getInstance().removeFrameCallback(frameCb)
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        button?.let { runCatching { wm.removeView(it) } }
        button = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (panelOpen) closePanel(animate = false)
        val v = button ?: return
        val lp = buttonLp ?: return
        val (sw, sh) = screen()
        lp.x = lp.x.coerceIn(0, (sw - btnSize).coerceAtLeast(0))
        lp.y = lp.y.coerceIn(0, (sh - btnSize).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(v, lp) }
    }

    // ---------- foreground notification ----------

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Overlay", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rgb)
            .setContentTitle("Rust Game Booster")
            .setContentText("Floating monitor is active")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_rgb), "Stop", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    // ---------- helpers ----------

    private fun screen(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            return b.width() to b.height()
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun overlayParams(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    // ---------- floating button ----------

    private fun addButton() {
        btnSize = Ui.dp(this, 54)
        val (sw, sh) = screen()
        val v = RingButtonView(this)
        val lp = overlayParams(btnSize, btnSize, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        lp.x = (if (prefs.btnX >= 0) prefs.btnX else sw - btnSize).coerceIn(0, (sw - btnSize).coerceAtLeast(0))
        lp.y = (if (prefs.btnY >= 0) prefs.btnY else sh / 3).coerceIn(0, (sh - btnSize).coerceAtLeast(0))

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        v.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            override fun onTouch(view: View, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY
                        startX = lp.x; startY = lp.y
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX
                        val dy = e.rawY - downY
                        if (!moved && hypot(dx, dy) > slop) moved = true
                        if (moved) {
                            val (w, h) = screen()
                            lp.x = (startX + dx).toInt().coerceIn(0, (w - btnSize).coerceAtLeast(0))
                            lp.y = (startY + dy).toInt().coerceIn(0, (h - btnSize).coerceAtLeast(0))
                            runCatching { wm.updateViewLayout(view, lp) }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) snapToEdge(view, lp) else {
                            view.performClick()
                            openPanel()
                        }
                        return true
                    }
                }
                return false
            }
        })
        wm.addView(v, lp)
        button = v
        buttonLp = lp
    }

    private fun snapToEdge(view: View, lp: WindowManager.LayoutParams) {
        val (sw, _) = screen()
        val target = if (lp.x + btnSize / 2 < sw / 2) 0 else (sw - btnSize).coerceAtLeast(0)
        ValueAnimator.ofInt(lp.x, target).apply {
            duration = 180
            addUpdateListener {
                lp.x = it.animatedValue as Int
                runCatching { wm.updateViewLayout(view, lp) }
            }
            start()
        }
        prefs.btnX = target
        prefs.btnY = lp.y
    }

    // ---------- side dashboard ----------

    private fun openPanel() {
        if (panel != null) return
        val lpBtn = buttonLp ?: return
        val (sw, sh) = screen()
        val pw = minOf(Ui.dp(this, 270), (sw * 0.80f).toInt())
        val ph = (sh - Ui.dp(this, 120)).coerceAtLeast(Ui.dp(this, 200))
        val onLeft = lpBtn.x + btnSize / 2 < sw / 2
        panelOnLeft = onLeft

        val p = OverlayPanel(
            this, prefs,
            onClose = { closePanel() },
            onFreeRam = { doFreeRam() },
            onOpenApp = {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                closePanel()
            },
            onStopOverlay = { stopSelf() },
            onLaunch = { pkg -> doLaunch(pkg) },
        )
        p.setGamesLoader { loadGames() }
        p.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) {
                closePanel()
                true
            } else false
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val lp = overlayParams(pw, ph, flags).apply {
            x = if (onLeft) Ui.dp(this@OverlayService, 8) else sw - pw - Ui.dp(this@OverlayService, 8)
            y = Ui.dp(this@OverlayService, 60)
        }
        p.translationX = if (onLeft) -pw.toFloat() else pw.toFloat()
        wm.addView(p, lp)
        p.animate().translationX(0f).setDuration(180).start()
        panel = p
        panelOpen = true
        button?.visibility = View.INVISIBLE

        if (prefs.showFps) {
            NativeEngine.resetFps()
            Choreographer.getInstance().postFrameCallback(frameCb)
        }
        workerHandler?.post(tick) // refresh immediately and switch to the faster interval
    }

    private fun closePanel(animate: Boolean = true) {
        val p = panel ?: return
        panel = null
        panelOpen = false
        Choreographer.getInstance().removeFrameCallback(frameCb)
        button?.visibility = View.VISIBLE
        val remove = { runCatching { wm.removeView(p) } }
        if (animate) {
            val away = if (panelOnLeft) -p.width.toFloat() else p.width.toFloat()
            p.animate().translationX(away).setDuration(150).withEndAction { remove() }.start()
        } else remove()
    }

    // ---------- actions ----------

    private fun doFreeRam() {
        panel?.setStatus("Freeing RAM…")
        Booster.freeRam(this, null) { r ->
            panel?.setStatus(
                if (r.freedKb >= 10 * 1024) "Freed ~${Ui.kbToText(r.freedKb)} (asked Android to stop ${r.killed} background apps)"
                else "Nothing significant to free (${r.killed} apps checked) — background is already clean",
            )
        }
    }

    private fun doLaunch(pkg: String) {
        if (prefs.boostBeforeLaunch) {
            panel?.setStatus("Freeing RAM, then launching…")
            Booster.freeRam(this, pkg) {
                Booster.launch(this, pkg)
                closePanel()
            }
        } else {
            Booster.launch(this, pkg)
            closePanel()
        }
    }

    private fun loadGames() {
        workerHandler?.post {
            val all = Booster.listLaunchable(this)
            val games = all.filter { it.isGame }.ifEmpty { all.take(20) }
            main.post { panel?.setGames(games) }
        }
    }

    // ---------- live data ----------

    private val tick = object : Runnable {
        override fun run() {
            workerHandler?.removeCallbacks(this)
            val snap = NativeEngine.snapshot()
            val extra = stats.read()
            main.post { onData(snap, extra) }
            workerHandler?.postDelayed(this, if (panelOpen) prefs.intervalMs.toLong() else 2000L)
        }
    }

    private fun startWorker() {
        val t = HandlerThread("rgb-engine").also { it.start() }
        worker = t
        workerHandler = Handler(t.looper).also { it.post(tick) }
    }

    private fun onData(s: Snapshot?, x: Extra) {
        val pct = s?.mem?.usedPct ?: if (x.amTotalKb > 0) (x.amTotalKb - x.amAvailKb) * 100.0 / x.amTotalKb else 0.0
        button?.fraction = (pct / 100.0).toFloat()
        button?.label = String.format("%.0f", pct)
        panel?.update(s, x)
    }
}
