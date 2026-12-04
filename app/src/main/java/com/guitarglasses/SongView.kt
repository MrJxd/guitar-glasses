package com.guitarglasses

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.max
import kotlin.math.min

/**
 * Draws one song: chords (bold, bright) above lyrics, on black (black is transparent on the waveguide).
 * Paging moves by whole blocks; auto-scroll moves each lyric row past the top at the song's tempo.
 */
class SongView(context: Context, private val fonts: Fonts) : View(context) {
    var song: Song? = null
        set(value) {
            field = value
            stopAuto()
            speed = songKey?.let { speedPrefs.getFloat(it, 1f) } ?: 1f
            offset = 0f
            targetOffset = 0f
            relayout()
        }

    /** Text size scale, changed from settings. */
    var scale = 1f
        set(value) { field = value; relayout() }

    var onStatusChanged: (() -> Unit)? = null

    private val bright = Color.WHITE
    private val dim = Color.rgb(150, 150, 150)

    private val lyricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bright; typeface = fonts.lyrics }
    private val chordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bright; typeface = fonts.chords }
    private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dim; typeface = Typeface.create(fonts.chords, Typeface.BOLD) }
    private val commentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dim; typeface = Typeface.create(fonts.lyrics, Typeface.ITALIC) }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dim; typeface = fonts.lyrics }
    private val linePaint = Paint().apply { color = Color.rgb(90, 90, 90); strokeWidth = 2f }

    private data class Laid(val block: Block, val top: Float, val height: Float, val beats: Float)

    private var laid: List<Laid> = emptyList()
    private var contentHeight = 0f
    private var headerHeight = 0f
    private val pad get() = width * 0.03f

    private var offset = 0f
    private var animator: ValueAnimator? = null

    // auto-scroll
    var autoScrolling = false
        private set
    var speed = 1f
        private set

    /** Remembers the auto-scroll speed per song. Set before [song]. */
    var songKey: String? = null
    private val speedPrefs = context.getSharedPreferences("speed", Context.MODE_PRIVATE)
    private var autoBeat = 0f // position in beats from the start of the song
    private var lastFrameNanos = 0L
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!autoScrolling) return
            val s = song ?: return
            if (lastFrameNanos != 0L) {
                val dt = (frameTimeNanos - lastFrameNanos) / 1e9f
                autoBeat += dt * s.effectiveTempo / 60f * speed
                offset = offsetForBeat(autoBeat)
                targetOffset = offset
                if (offset >= maxOffset()) {
                    offset = maxOffset()
                    stopAuto()
                }
                invalidate()
            }
            lastFrameNanos = frameTimeNanos
            if (autoScrolling) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = relayout()

    private fun relayout() {
        val s = song
        if (s == null || width == 0) { laid = emptyList(); invalidate(); return }
        val base = min(width, height) / 20f * scale
        lyricPaint.textSize = base
        chordPaint.textSize = base * 0.9f
        sectionPaint.textSize = base * 0.7f
        commentPaint.textSize = base * 0.75f
        headerPaint.textSize = base * 0.6f
        headerHeight = headerPaint.fontSpacing * 1.4f

        val measurer = object : Measurer {
            override fun lyric(text: String) = lyricPaint.measureText(text)
            override fun chord(text: String) = chordPaint.measureText(text)
        }
        val blocks = SongLayout.layout(s, width - 2 * pad, measurer)
        val beatsPerRow = s.effectiveBeatsPerLine.toFloat()
        var y = 0f
        val out = mutableListOf<Laid>()
        for (b in blocks) {
            val (h, beats) = when (b) {
                is Block.Section -> sectionPaint.fontSpacing * 1.2f to 0f
                is Block.Comment -> commentPaint.fontSpacing * 1.1f to 0f
                Block.Gap -> lyricPaint.fontSpacing * 0.4f to 0f
                is Block.Row -> {
                    val ch = if (b.chords.isNotEmpty()) chordPaint.fontSpacing * 0.95f else 0f
                    val ly = if (b.lyrics.isNotEmpty()) lyricPaint.fontSpacing * 1.05f else lyricPaint.fontSpacing * 0.2f
                    // a wrapped continuation row shares the time of its source line
                    ((ch + ly) * b.scale) to (if (b.first) beatsPerRow else 0f)
                }
            }
            out += Laid(b, y, h, beats)
            y += h
        }
        // give wrapped rows part of their line's time, so the scroll stays smooth
        val fixed = out.toMutableList()
        var i = 0
        while (i < fixed.size) {
            val l = fixed[i]
            if (l.block is Block.Row && (l.block as Block.Row).first) {
                var j = i + 1
                while (j < fixed.size && fixed[j].block is Block.Row && !(fixed[j].block as Block.Row).first) j++
                val n = j - i
                if (n > 1) for (k in i until j) fixed[k] = fixed[k].copy(beats = l.beats / n)
                i = j
            } else i++
        }
        laid = fixed
        contentHeight = y
        offset = offset.coerceIn(0f, maxOffset())
        targetOffset = offset
        computePageTops()
        invalidate()
        onStatusChanged?.invoke()
    }

    private val viewport get() = height - headerHeight
    private fun maxOffset() = max(0f, contentHeight - viewport + lyricPaint.fontSpacing * 0.5f)

    /** Scroll offset for a time position (in beats). Each lyric row reaches the top when its beat comes. */
    private fun offsetForBeat(beat: Float): Float {
        var t = 0f
        for (l in laid) {
            if (l.beats > 0f) {
                if (beat < t + l.beats) return l.top + (beat - t) / l.beats * l.height
                t += l.beats
            }
        }
        return maxOffset()
    }

    private fun beatForOffset(off: Float): Float {
        var t = 0f
        for (l in laid) {
            if (off < l.top + l.height) {
                return t + if (l.beats > 0f) ((off - l.top) / l.height).coerceIn(0f, 1f) * l.beats else 0f
            }
            t += l.beats
        }
        return t
    }

    // ---------- commands ----------

    fun pageForward() {
        if (autoScrolling) { changeSpeed(+0.1f); return }
        targetOffset = nextPageTop(targetOffset)
        scrollToAnimated(targetOffset)
    }

    /** Where the next page starts: the last fully visible block stays on screen as the new top (for continuity). */
    private fun nextPageTop(from: Float): Float {
        val bottom = from + viewport
        val lastFull = laid.lastOrNull { it.top + it.height <= bottom + 0.5f && it.top >= from }
        var target = lastFull?.top ?: bottom
        if (target <= from + 1f) target = laid.firstOrNull { it.top > from + 1f }?.top ?: bottom
        return target.coerceAtMost(maxOffset())
    }

    private var pageTops: List<Float> = listOf(0f)
    /** Where paging is heading (can be ahead of [offset] while the scroll animation runs). */
    private var targetOffset = 0f

    private fun computePageTops() {
        val tops = mutableListOf(0f)
        var guard = 0
        while (tops.last() < maxOffset() - 1f && guard++ < 500) {
            val next = nextPageTop(tops.last())
            if (next <= tops.last() + 1f) break
            tops += next
        }
        pageTops = tops
    }

    fun pageBack() {
        if (autoScrolling) { changeSpeed(-0.1f); return }
        // go back to the page start before the current position (pages are the same ones paging forward uses)
        targetOffset = pageTops.lastOrNull { it < targetOffset - 1f } ?: 0f
        scrollToAnimated(targetOffset)
    }

    fun toggleAuto() = if (autoScrolling) stopAuto() else startAuto()

    fun startAuto() {
        if (song == null) return
        animator?.cancel()
        if (offset >= maxOffset() - 1f) offset = 0f
        autoBeat = beatForOffset(offset)
        autoScrolling = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
        onStatusChanged?.invoke()
        invalidate()
    }

    fun stopAuto() {
        if (!autoScrolling) return
        autoScrolling = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        onStatusChanged?.invoke()
        invalidate()
    }

    fun changeSpeed(delta: Float) {
        speed = (Math.round((speed + delta) * 10) / 10f).coerceIn(0.3f, 3f)
        songKey?.let { speedPrefs.edit().putFloat(it, speed).apply() }
        onStatusChanged?.invoke()
        invalidate()
    }

    private fun scrollToAnimated(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { offset = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val s = song ?: return
        drawHeader(canvas, s)

        canvas.save()
        canvas.clipRect(0f, headerHeight, width.toFloat(), height.toFloat())
        canvas.translate(pad, headerHeight - offset)
        for (l in laid) {
            if (l.top + l.height < offset) continue
            if (l.top > offset + viewport) break
            when (val b = l.block) {
                is Block.Section -> {
                    canvas.drawText(b.label.uppercase(), 0f, l.top + sectionPaint.fontSpacing * 0.95f, sectionPaint)
                }
                is Block.Comment -> canvas.drawText(b.text, 0f, l.top + commentPaint.fontSpacing * 0.9f, commentPaint)
                Block.Gap -> {}
                is Block.Row -> {
                    canvas.save()
                    canvas.scale(b.scale, b.scale, 0f, l.top)
                    var y = l.top
                    if (b.chords.isNotEmpty()) {
                        y += chordPaint.fontSpacing * 0.85f
                        b.chords.forEach { canvas.drawText(it.text, it.x, y, chordPaint) }
                        y += chordPaint.fontSpacing * 0.1f
                    }
                    if (b.lyrics.isNotEmpty()) {
                        y += lyricPaint.fontSpacing * 0.9f
                        b.lyrics.forEach { canvas.drawText(it.text, it.x, y, lyricPaint) }
                    }
                    canvas.restore()
                }
            }
        }
        canvas.restore()
    }

    private fun drawHeader(canvas: Canvas, s: Song) {
        val parts = mutableListOf(s.title)
        s.displayKey?.let { parts += "Key $it" }
        if (s.capo > 0) parts += "Capo ${s.capo}"
        parts += "${Math.round(s.effectiveTempo * speed)} BPM"
        val right = listOf(if (autoScrolling) "▶ ${"%.1f".format(speed)}x" else if (speed != 1f) "${"%.1f".format(speed)}x" else "", pageLabel())
            .filter { it.isNotEmpty() }.joinToString("  ")
        val y = headerPaint.fontSpacing
        val rightW = headerPaint.measureText(right)
        canvas.save()
        canvas.clipRect(0f, 0f, width - rightW - pad * 2, headerHeight)
        canvas.drawText(parts.joinToString("  ·  "), pad, y, headerPaint)
        canvas.restore()
        canvas.drawText(right, width - pad - rightW, y, headerPaint)
        canvas.drawLine(pad, headerHeight - 3f, width - pad, headerHeight - 3f, linePaint)
    }

    private fun pageLabel(): String {
        if (pageTops.size <= 1) return ""
        val page = pageTops.indexOfLast { it <= targetOffset + 1f } + 1
        return "${page.coerceAtLeast(1)}/${pageTops.size}"
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAuto()
    }

    @Suppress("unused")
    private fun now() = SystemClock.uptimeMillis()
}
