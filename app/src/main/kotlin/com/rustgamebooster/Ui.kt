package com.rustgamebooster

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Black + military olive green design system, built in code (no XML layouts, no AndroidX). */
object Ui {
    val BG = 0xFF0A0B09.toInt()
    val SURFACE = 0xFF141812.toInt()
    val SURFACE2 = 0xFF1C2217.toInt()
    val OLIVE = 0xFF6B7B3A.toInt()
    val OLIVE_BRIGHT = 0xFF9DB04A.toInt()
    val TEXT = 0xFFE6EBD8.toInt()
    val MUTED = 0xFF8C9678.toInt()
    val WARN = 0xFFD99A2B.toInt()
    val DANGER = 0xFFC8452F.toInt()

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }

    fun text(ctx: Context, s: String, sp: Float = 14f, color: Int = TEXT, bold: Boolean = false, mono: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            textSize = sp
            setTextColor(color)
            typeface = if (mono) Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
            else Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    fun button(ctx: Context, label: String, filled: Boolean = true, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            text = label
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            letterSpacing = 0.06f
            setTextColor(if (filled) BG else OLIVE_BRIGHT)
            background = rounded(if (filled) OLIVE_BRIGHT else 0, dp(ctx, 10).toFloat(), OLIVE, if (filled) 0 else dp(ctx, 1))
            setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11))
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(SURFACE, dp(ctx, 14).toFloat(), 0x886B7B3A.toInt(), dp(ctx, 1))
        setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
    }

    fun lp(w: Int, h: Int, top: Int = 0, ctx: Context? = null): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { if (ctx != null) topMargin = dp(ctx, top) }

    fun kbToText(kb: Long): String {
        val mb = kb / 1024.0
        return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0) else String.format("%.0f MB", mb)
    }

    fun levelColor(fraction: Float): Int = when {
        fraction >= 0.90f -> DANGER
        fraction >= 0.75f -> WARN
        else -> OLIVE_BRIGHT
    }

    fun tempColor(c: Double): Int = when {
        c >= 45 -> DANGER
        c >= 40 -> WARN
        else -> OLIVE_BRIGHT
    }
}

/** Horizontal usage bar. */
class BarView(ctx: Context) : View(ctx) {
    var fraction: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SURFACE2 }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(context, 10))
    }

    override fun onDraw(c: Canvas) {
        val rad = height / 2f
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawRoundRect(r, rad, rad, track)
        if (fraction > 0f) {
            fill.color = Ui.levelColor(fraction)
            r.set(0f, 0f, (width * fraction).coerceAtLeast(height.toFloat()), height.toFloat())
            c.drawRoundRect(r, rad, rad, fill)
        }
    }
}

/** The floating button: a ring that shows live RAM usage around a bolt/percentage. */
class RingButtonView(ctx: Context) : View(ctx) {
    var fraction: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var label: String = "R"
        set(v) {
            field = v
            invalidate()
        }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE60A0B09.toInt() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x556B7B3A
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.OLIVE_BRIGHT
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val oval = RectF()

    override fun onDraw(c: Canvas) {
        val s = width.toFloat()
        val stroke = s * 0.09f
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        c.drawCircle(s / 2, s / 2, s / 2, disc)
        val pad = stroke / 2 + s * 0.04f
        oval.set(pad, pad, s - pad, s - pad)
        c.drawArc(oval, 0f, 360f, false, track)
        arc.color = Ui.levelColor(fraction)
        c.drawArc(oval, -90f, 360f * fraction, false, arc)
        txt.textSize = s * 0.30f
        c.drawText(label, s / 2, s / 2 - (txt.descent() + txt.ascent()) / 2, txt)
    }
}
