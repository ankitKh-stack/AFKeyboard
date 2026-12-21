package com.afkeyboard.bubble

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.SystemClock
import android.view.View
import kotlin.math.roundToInt
import kotlin.math.sin

/** Canonical Light (Grey) and Dark (Charcoal) tokens for the Android floating bubble (docs/mockups/04-android-bubble.png). */
internal data class BubblePalette(
    val keytopFill: Int,
    val keytopBorder: Int,
    val keyBase: Int,
    val primaryInk: Int,
    val mutedInk: Int,
    val idleLed: Int,
    val listeningLed: Int, // orange means ONLY listening
    val listeningGlow: Int,
    val cancelFill: Int,
    val cancelBorder: Int,
    val cancelInk: Int,
    val retryFill: Int,
    val retryBase: Int,
    val retryInk: Int,
    val noteFill: Int,
    val noteBorder: Int,
    val noteInk: Int,
    val errorFill: Int,
    val errorBorder: Int,
    val errorInk: Int,
) {
    companion object {
        val Light = BubblePalette(
            keytopFill = Color.parseColor("#F6F7F8"),
            keytopBorder = Color.parseColor("#B3BAC1"),
            keyBase = Color.parseColor("#CDD2D7"),
            primaryInk = Color.parseColor("#23282D"),
            mutedInk = Color.parseColor("#525B64"),
            idleLed = Color.parseColor("#C2C8CF"),
            listeningLed = Color.parseColor("#E54D12"),
            listeningGlow = Color.parseColor("#2EE54D12"),
            cancelFill = Color.parseColor("#E4E7EA"),
            cancelBorder = Color.parseColor("#B3BAC1"),
            cancelInk = Color.parseColor("#23282D"),
            retryFill = Color.parseColor("#1F2428"),
            retryBase = Color.parseColor("#0F1214"),
            retryInk = Color.parseColor("#F6F7F8"),
            noteFill = Color.parseColor("#DDE7F2"),
            noteBorder = Color.parseColor("#9DB6D1"),
            noteInk = Color.parseColor("#1E3A5F"),
            errorFill = Color.parseColor("#B42318"),
            errorBorder = Color.parseColor("#911B12"),
            errorInk = Color.WHITE,
        )

        val Dark = BubblePalette(
            keytopFill = Color.parseColor("#343A3F"),
            keytopBorder = Color.parseColor("#4A5259"),
            keyBase = Color.parseColor("#111416"),
            primaryInk = Color.parseColor("#F0F2F3"),
            mutedInk = Color.parseColor("#8C969F"),
            idleLed = Color.parseColor("#4A5259"),
            listeningLed = Color.parseColor("#FF6A2B"),
            listeningGlow = Color.parseColor("#3DFF6A2B"),
            cancelFill = Color.parseColor("#2B3035"),
            cancelBorder = Color.parseColor("#4A5259"),
            cancelInk = Color.parseColor("#F0F2F3"),
            retryFill = Color.parseColor("#F0F2F3"),
            retryBase = Color.parseColor("#ADB5BC"),
            retryInk = Color.parseColor("#202427"),
            noteFill = Color.parseColor("#243447"),
            noteBorder = Color.parseColor("#3F5A78"),
            noteInk = Color.parseColor("#D6E6F7"),
            errorFill = Color.parseColor("#C42B2B"),
            errorBorder = Color.parseColor("#E05252"),
            errorInk = Color.WHITE,
        )
    }
}

internal fun keycapBackground(
    density: Float,
    fill: Int,
    border: Int,
    base: Int?,
    cornerRadiusDp: Float,
    bevelDp: Float = 0f,
): Drawable {
    val radiusPx = cornerRadiusDp * density
    val strokePx = (1.5f * density).roundToInt().coerceAtLeast(1)
    val top = GradientDrawable().apply {
        cornerRadius = radiusPx
        setColor(fill)
        setStroke(strokePx, border)
    }
    if (base == null || bevelDp <= 0f) return top
    val bevelPx = (bevelDp * density).roundToInt().coerceAtLeast(1)
    val bottom = GradientDrawable().apply {
        cornerRadius = radiusPx
        setColor(base)
    }
    return LayerDrawable(arrayOf(bottom, top)).apply {
        setLayerInset(0, 0, bevelPx, 0, 0)
        setLayerInset(1, 0, 0, 0, bevelPx)
    }
}

internal enum class BubbleIconKind { MIC, LOCK, CLOSE, RETRY, CLIPBOARD, INFO, ERROR_X }

/** Crisp vector icon drawn directly to Canvas so it stays sharp at every DPI and font scale. */
internal class BubbleIconView(
    context: Context,
    private val kind: BubbleIconKind,
    private val sizeDp: Float,
) : View(context) {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val path = Path()

    var tint: Int = Color.BLACK
        set(value) {
            if (field == value) return
            field = value
            strokePaint.color = value
            fillPaint.color = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = (sizeDp * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = minOf(w, h) / 24f
        canvas.save()
        canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f)
        strokePaint.color = tint
        fillPaint.color = tint

        when (kind) {
            BubbleIconKind.MIC -> {
                strokePaint.strokeWidth = 2.1f * s
                rect.set(9f * s, 3f * s, 15f * s, 14f * s)
                canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint)
                rect.set(5f * s, 4f * s, 19f * s, 18f * s)
                canvas.drawArc(rect, 0f, 180f, false, strokePaint)
                canvas.drawLine(12f * s, 18f * s, 12f * s, 21f * s, strokePaint)
            }
            BubbleIconKind.LOCK -> {
                strokePaint.strokeWidth = 2.2f * s
                rect.set(5f * s, 11f * s, 19f * s, 21f * s)
                canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint)
                rect.set(8f * s, 4f * s, 16f * s, 12f * s)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
                canvas.drawLine(8f * s, 8f * s, 8f * s, 11f * s, strokePaint)
                canvas.drawLine(16f * s, 8f * s, 16f * s, 11f * s, strokePaint)
            }
            BubbleIconKind.CLOSE -> {
                strokePaint.strokeWidth = 2.4f * s
                canvas.drawLine(6f * s, 6f * s, 18f * s, 18f * s, strokePaint)
                canvas.drawLine(18f * s, 6f * s, 6f * s, 18f * s, strokePaint)
            }
            BubbleIconKind.RETRY -> {
                strokePaint.strokeWidth = 2.3f * s
                rect.set(3f * s, 3f * s, 21f * s, 21f * s)
                canvas.drawArc(rect, 0f, 315f, false, strokePaint)
                path.reset()
                path.moveTo(21f * s, 3f * s)
                path.lineTo(21f * s, 9f * s)
                path.lineTo(15f * s, 9f * s)
                canvas.drawPath(path, strokePaint)
            }
            BubbleIconKind.CLIPBOARD -> {
                strokePaint.strokeWidth = 2.1f * s
                rect.set(8f * s, 3f * s, 16f * s, 7f * s)
                canvas.drawRoundRect(rect, 1f * s, 1f * s, strokePaint)
                path.reset()
                path.moveTo(16f * s, 5f * s)
                path.lineTo(18f * s, 5f * s)
                path.quadTo(20f * s, 5f * s, 20f * s, 7f * s)
                path.lineTo(20f * s, 19f * s)
                path.quadTo(20f * s, 21f * s, 18f * s, 21f * s)
                path.lineTo(6f * s, 21f * s)
                path.quadTo(4f * s, 21f * s, 4f * s, 19f * s)
                path.lineTo(4f * s, 7f * s)
                path.quadTo(4f * s, 5f * s, 6f * s, 5f * s)
                path.lineTo(8f * s, 5f * s)
                canvas.drawPath(path, strokePaint)
            }
            BubbleIconKind.INFO -> {
                strokePaint.strokeWidth = 2.1f * s
                canvas.drawCircle(12f * s, 12f * s, 9f * s, strokePaint)
                canvas.drawLine(12f * s, 11f * s, 12f * s, 16.5f * s, strokePaint)
                canvas.drawCircle(12f * s, 7.8f * s, 1.1f * s, fillPaint)
            }
            BubbleIconKind.ERROR_X -> {
                strokePaint.strokeWidth = 2.2f * s
                canvas.drawCircle(12f * s, 12f * s, 9f * s, strokePaint)
                canvas.drawLine(8.8f * s, 8.8f * s, 15.2f * s, 15.2f * s, strokePaint)
                canvas.drawLine(15.2f * s, 8.8f * s, 8.8f * s, 15.2f * s, strokePaint)
            }
        }
        canvas.restore()
    }
}

/** Idle keycap face: centered mic glyph + neutral top-right LED (zero orange). */
internal class IdleKeycapFace(context: Context) : View(context) {
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val micPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private var palette = BubblePalette.Light

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(palette: BubblePalette) {
        this.palette = palette
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = (56f * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        // Neutral idle LED in top-right corner
        ledPaint.color = palette.idleLed
        val ledRadius = 3.5f * d
        canvas.drawCircle(width - 10.5f * d, 10.5f * d, ledRadius, ledPaint)

        // Centered microphone glyph (22dp)
        val iconPx = 22f * d
        val s = iconPx / 24f
        canvas.save()
        canvas.translate((width - iconPx) / 2f, (height - iconPx) / 2f - 1f * d)
        micPaint.color = palette.primaryInk
        micPaint.strokeWidth = 2.1f * s
        rect.set(9f * s, 3f * s, 15f * s, 14f * s)
        canvas.drawRoundRect(rect, 3f * s, 3f * s, micPaint)
        rect.set(5f * s, 4f * s, 19f * s, 18f * s)
        canvas.drawArc(rect, 0f, 180f, false, micPaint)
        canvas.drawLine(12f * s, 18f * s, 12f * s, 21f * s, micPaint)
        canvas.restore()
    }
}

/** Orange listening LED with soft halo ring — used ONLY in Look.LISTENING. */
internal class ListeningLedView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var palette = BubblePalette.Light

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(palette: BubblePalette) {
        this.palette = palette
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = (17f * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        paint.color = palette.listeningGlow
        canvas.drawCircle(cx, cy, 8.5f * d, paint)
        paint.color = palette.listeningLed
        canvas.drawCircle(cx, cy, 5.5f * d, paint)
    }
}

/** 5-bar live mic-level waveform. Holds a static silhouette when animations are off. */
internal class WaveformView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var barColor = BubblePalette.Light.primaryInk
    private var level = 0f
    private var animationsEnabled = true

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(palette: BubblePalette) {
        barColor = palette.primaryInk
        invalidate()
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        invalidate()
    }

    fun setLevel(rawLevel: Float) {
        val target = rawLevel.coerceIn(0f, 1f)
        if (!animationsEnabled) return
        // Smooth decay so bars feel responsive without jittering
        level = if (target >= level) target else level * 0.65f + target * 0.35f
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        val widthPx = ((BAR_COUNT * BAR_WIDTH_DP + (BAR_COUNT - 1) * BAR_GAP_DP) * d).roundToInt()
        val heightPx = (MAX_BAR_HEIGHT_DP * d).roundToInt()
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val barW = BAR_WIDTH_DP * d
        val gap = BAR_GAP_DP * d
        val minH = MIN_BAR_HEIGHT_DP * d
        val maxH = MAX_BAR_HEIGHT_DP * d
        val cy = height / 2f
        val phaseTime = if (animationsEnabled) SystemClock.uptimeMillis() / 95.0 else 0.0
        paint.color = barColor

        for (i in 0 until BAR_COUNT) {
            val h = if (animationsEnabled) {
                val motion = (0.78 + 0.22 * sin(phaseTime + PHASES[i])).toFloat()
                (minH + (maxH - minH) * level * WEIGHTS[i] * motion).coerceIn(minH, maxH)
            } else {
                STATIC_HEIGHTS_DP[i] * d
            }
            val left = i * (barW + gap)
            rect.set(left, cy - h / 2f, left + barW, cy + h / 2f)
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
        }
    }

    private companion object {
        const val BAR_COUNT = 5
        const val BAR_WIDTH_DP = 3f
        const val BAR_GAP_DP = 3f
        const val MIN_BAR_HEIGHT_DP = 5f
        const val MAX_BAR_HEIGHT_DP = 22f
        val WEIGHTS = floatArrayOf(0.42f, 0.80f, 1.00f, 0.72f, 0.46f)
        val PHASES = doubleArrayOf(0.0, 1.1, 2.2, 3.3, 4.4)
        val STATIC_HEIGHTS_DP = floatArrayOf(8f, 15f, 20f, 13f, 8f)
    }
}

/** 3 neutral thinking dots (zero orange). Static center dot when animations are off. */
internal class ThinkingDotsView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var palette = BubblePalette.Light
    private var activeIndex = 1
    private var animating = false
    private var animationsEnabled = true

    private val ticker = object : Runnable {
        override fun run() {
            if (!animating || !animationsEnabled) return
            activeIndex = (activeIndex + 1) % DOT_COUNT
            invalidate()
            postDelayed(this, STEP_MS)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(palette: BubblePalette) {
        this.palette = palette
        invalidate()
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        removeCallbacks(ticker)
        if (!enabled) {
            activeIndex = 1
        } else if (animating) {
            postDelayed(ticker, STEP_MS)
        }
        invalidate()
    }

    fun setRunning(running: Boolean) {
        if (animating == running) return
        animating = running
        removeCallbacks(ticker)
        if (running && animationsEnabled) {
            activeIndex = 0
            postDelayed(ticker, STEP_MS)
        } else {
            activeIndex = 1
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        val widthPx = ((DOT_COUNT * DOT_SIZE_DP + (DOT_COUNT - 1) * DOT_GAP_DP + 8f) * d).roundToInt()
        val heightPx = (22f * d).roundToInt()
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val radius = (DOT_SIZE_DP / 2f) * d
        val step = (DOT_SIZE_DP + DOT_GAP_DP) * d
        val startX = 4f * d + radius
        val cy = height / 2f
        for (i in 0 until DOT_COUNT) {
            paint.color = if (i == activeIndex) palette.primaryInk else palette.mutedInk
            canvas.drawCircle(startX + i * step, cy, radius, paint)
        }
    }

    private companion object {
        const val DOT_COUNT = 3
        const val DOT_SIZE_DP = 7f
        const val DOT_GAP_DP = 6f
        const val STEP_MS = 300L
    }
}
