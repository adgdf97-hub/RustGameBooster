package com.rustgamebooster

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The side menu "Gaming Dashboard" shown above the game. */
class OverlayPanel(
    private val ctx: Context,
    private val prefs: Prefs,
    private val onClose: () -> Unit,
    private val onFreeRam: () -> Unit,
    private val onOpenApp: () -> Unit,
    private val onStopOverlay: () -> Unit,
    private val onLaunch: (String) -> Unit,
) : FrameLayout(ctx) {

    private val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    private val ramPct = Ui.text(ctx, "--%", 26f, Ui.OLIVE_BRIGHT, bold = true, mono = true)
    private val ramDetail = Ui.text(ctx, "", 12f, Ui.TEXT, mono = true)
    private val ramBar = BarView(ctx)
    private val ramStats = Ui.text(ctx, "", 11f, Ui.MUTED, mono = true)

    private val tempCpu = Ui.text(ctx, "n/a", 13f, Ui.MUTED, bold = true, mono = true)
    private val tempGpu = Ui.text(ctx, "n/a", 13f, Ui.MUTED, bold = true, mono = true)
    private val tempBat = Ui.text(ctx, "n/a", 13f, Ui.MUTED, bold = true, mono = true)
    private val tempThrottle = Ui.text(ctx, "n/a", 13f, Ui.MUTED, bold = true, mono = true)
    private val tempNote = Ui.text(ctx, "", 10f, Ui.MUTED)

    private val cpuLine = Ui.text(ctx, "", 12f, Ui.TEXT, mono = true)

    private val fpsCard = Ui.card(ctx)
    private val fpsBig = Ui.text(ctx, "--", 26f, Ui.OLIVE_BRIGHT, bold = true, mono = true)
    private val fpsDetail = Ui.text(ctx, "", 12f, Ui.TEXT, mono = true)

    private val status = Ui.text(ctx, "", 12f, Ui.OLIVE_BRIGHT)
    private val gamesBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }

    init {
        background = Ui.rounded(Ui.BG, Ui.dp(ctx, 18).toFloat(), Ui.OLIVE, Ui.dp(ctx, 1))
        val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        content.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14))
        build()
    }

    private fun row(label: String, value: TextView): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(Ui.text(ctx, label, 12f, Ui.MUTED), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(value)
        setPadding(0, Ui.dp(ctx, 3), 0, Ui.dp(ctx, 3))
    }

    private fun build() {
        val w = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        // Header
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(Ui.text(ctx, "GAMING DASHBOARD", 15f, Ui.OLIVE_BRIGHT, bold = true))
        titles.addView(Ui.text(ctx, "Rust engine v${NativeEngine.version()}", 10f, Ui.MUTED))
        header.addView(titles, LinearLayout.LayoutParams(0, wrap, 1f))
        header.addView(Ui.button(ctx, "✕", false) { onClose() })
        content.addView(header, Ui.lp(w, wrap))

        // RAM
        val ram = Ui.card(ctx)
        ram.addView(Ui.text(ctx, "RAM", 11f, Ui.MUTED, bold = true))
        ram.addView(ramPct)
        ram.addView(ramDetail)
        ram.addView(ramBar, Ui.lp(w, Ui.dp(ctx, 10), 8, ctx))
        ram.addView(ramStats, Ui.lp(w, wrap, 6, ctx))
        content.addView(ram, Ui.lp(w, wrap, 12, ctx))

        // Temperatures
        val temp = Ui.card(ctx)
        temp.addView(Ui.text(ctx, "TEMPERATURE", 11f, Ui.MUTED, bold = true))
        temp.addView(row("CPU", tempCpu))
        temp.addView(row("GPU", tempGpu))
        temp.addView(row("Battery", tempBat))
        temp.addView(row("Throttle risk", tempThrottle))
        temp.addView(tempNote)
        content.addView(temp, Ui.lp(w, wrap, 10, ctx))

        // CPU
        val cpu = Ui.card(ctx)
        cpu.addView(Ui.text(ctx, "CPU", 11f, Ui.MUTED, bold = true))
        cpu.addView(cpuLine)
        content.addView(cpu, Ui.lp(w, wrap, 10, ctx))

        // FPS
        fpsCard.addView(Ui.text(ctx, "DISPLAY FPS", 11f, Ui.MUTED, bold = true))
        fpsCard.addView(fpsBig)
        fpsCard.addView(fpsDetail)
        fpsCard.addView(Ui.text(ctx, "Frame pacing of the screen (vsync). Android does not let a no-root app read another app's own FPS.", 10f, Ui.MUTED), Ui.lp(w, wrap, 4, ctx))
        content.addView(fpsCard, Ui.lp(w, wrap, 10, ctx))
        fpsCard.visibility = if (prefs.showFps) View.VISIBLE else View.GONE

        // Actions
        content.addView(status, Ui.lp(w, wrap, 10, ctx))
        content.addView(Ui.button(ctx, "FREE RAM") { onFreeRam() }, Ui.lp(w, wrap, 6, ctx))
        content.addView(Ui.button(ctx, "GAMES  ▾", false) { toggleGames() }, Ui.lp(w, wrap, 8, ctx))
        content.addView(gamesBox, Ui.lp(w, wrap, 4, ctx))
        content.addView(Ui.button(ctx, "OPEN APP", false) { onOpenApp() }, Ui.lp(w, wrap, 8, ctx))
        content.addView(Ui.button(ctx, "STOP OVERLAY", false) { onStopOverlay() }, Ui.lp(w, wrap, 8, ctx))
    }

    fun setStatus(s: String) {
        status.text = s
    }

    fun setGames(games: List<AppEntry>) {
        gamesBox.removeAllViews()
        if (games.isEmpty()) {
            gamesBox.addView(Ui.text(ctx, "No games found. Open the app to see all apps.", 11f, Ui.MUTED))
            return
        }
        for (g in games.take(30)) {
            gamesBox.addView(
                Ui.button(ctx, g.label, false) { onLaunch(g.pkg) },
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6, ctx),
            )
        }
    }

    private var gamesLoader: (() -> Unit)? = null
    fun setGamesLoader(l: () -> Unit) {
        gamesLoader = l
    }

    private fun toggleGames() {
        if (gamesBox.visibility == View.VISIBLE) {
            gamesBox.visibility = View.GONE
        } else {
            gamesLoader?.invoke()
            gamesBox.visibility = View.VISIBLE
        }
    }

    fun update(s: Snapshot?, x: Extra) {
        val mem = s?.mem
        if (mem != null) {
            val f = (mem.usedPct / 100.0).toFloat()
            ramPct.text = String.format("%.0f%%", mem.usedPct)
            ramPct.setTextColor(Ui.levelColor(f))
            ramDetail.text = "${Ui.kbToText(mem.usedKb)} / ${Ui.kbToText(mem.totalKb)}  ·  free ${Ui.kbToText(mem.availableKb)}"
            ramBar.fraction = f
            val sw = if (mem.swapTotalKb > 0) "  swap ${Ui.kbToText(mem.swapTotalKb - mem.swapFreeKb)}" else ""
            ramStats.text = String.format("min %.0f%%  max %.0f%%  avg %.0f%%%s", mem.minPct ?: 0.0, mem.maxPct ?: 0.0, mem.avgPct ?: 0.0, sw)
        } else {
            val total = x.amTotalKb
            val used = (total - x.amAvailKb).coerceAtLeast(0)
            val f = if (total > 0) used.toFloat() / total else 0f
            ramPct.text = String.format("%.0f%%", f * 100)
            ramDetail.text = "${Ui.kbToText(used)} / ${Ui.kbToText(total)}  (ActivityManager)"
            ramBar.fraction = f
            ramStats.text = if (x.lowMemory) "System reports LOW MEMORY" else ""
        }

        setTemp(tempCpu, s?.thermal?.cpuC)
        setTemp(tempGpu, s?.thermal?.gpuC)
        setTemp(tempBat, x.batteryC?.toDouble() ?: s?.thermal?.batteryC)
        if (x.headroom != null) {
            tempThrottle.text = String.format("%.0f%%  (%s)", x.headroom * 100, SystemStats.thermalName(x.thermalStatus))
            tempThrottle.setTextColor(Ui.levelColor(x.headroom))
        } else if (x.thermalStatus >= 0) {
            tempThrottle.text = SystemStats.thermalName(x.thermalStatus)
            tempThrottle.setTextColor(if (x.thermalStatus >= 2) Ui.WARN else Ui.OLIVE_BRIGHT)
        } else {
            tempThrottle.text = "n/a"
            tempThrottle.setTextColor(Ui.MUTED)
        }
        val t = s?.thermal
        tempNote.text = if (t != null && t.cpuC == null) "CPU/GPU sensors are not exposed to apps on this device (${t.zonesReadable}/${t.zonesTotal} readable)." else ""
        tempNote.visibility = if (tempNote.text.isEmpty()) View.GONE else View.VISIBLE

        val c = s?.cpu
        cpuLine.text = if (c == null) "n/a" else buildString {
            append("${c.coresOnline} cores online")
            if (c.freqMhz.isNotEmpty()) append("\n").append(c.freqMhz.joinToString(" ") { "$it" }).append(" MHz")
            else append("\nfrequency not readable")
            if (c.loadPct != null) append(String.format("\nload %.0f%%", c.loadPct))
        }

        val f = s?.fps
        if (prefs.showFps && f != null) {
            if (f.samples >= 2 && f.fps > 0) {
                fpsBig.text = String.format("%.0f", f.fps)
                fpsDetail.text = String.format("frame %.1f ms · worst %.1f ms · jank %d%s", f.frameMs, f.worstMs, f.jank, if (x.refreshHz != null) String.format("\ndisplay %.0f Hz", x.refreshHz) else "")
            } else {
                fpsBig.text = "--"
                fpsDetail.text = "measuring…"
            }
        }
    }

    private fun setTemp(v: TextView, c: Double?) {
        if (c == null) {
            v.text = "n/a"
            v.setTextColor(Ui.MUTED)
        } else {
            v.text = String.format("%.1f °C", c)
            v.setTextColor(Ui.tempColor(c))
        }
    }
}
