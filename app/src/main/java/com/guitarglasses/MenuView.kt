package com.guitarglasses

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextUtils
import android.text.TextPaint
import android.view.View
import kotlin.math.min

/** A simple list for the song list. Forward/back move the highlight; tap opens. */
class MenuView(context: Context, private val fonts: Fonts) : View(context) {
    data class Item(val title: String, val subtitle: String? = null)

    var heading = ""
    var footer = ""
    var items: List<Item> = emptyList()
        set(value) { field = value; selected = selected.coerceIn(0, maxOf(0, value.size - 1)); invalidate() }
    /** Text size scale, shared with the song view. */
    var scale = 1f
        set(value) { field = value; invalidate() }
    var selected = 0
        set(value) { field = value; invalidate() }

    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = fonts.lyrics }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(150, 150, 150); typeface = fonts.lyrics }
    private val headPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(150, 150, 150); typeface = fonts.lyricsBold }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f }

    fun move(delta: Int) {
        if (items.isEmpty()) return
        selected = (selected + delta + items.size) % items.size
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val base = min(width, height) / 21f * scale
        titlePaint.textSize = base
        subPaint.textSize = base * 0.65f
        headPaint.textSize = base * 0.7f
        val pad = width * 0.04f
        var y = headPaint.fontSpacing * 1.1f
        canvas.drawText(heading, pad, y, headPaint)
        y += headPaint.fontSpacing * 0.5f

        val footerH = if (footer.isNotEmpty()) subPaint.fontSpacing * 1.4f else 0f
        val itemH = titlePaint.fontSpacing + subPaint.fontSpacing + base * 0.5f
        val visible = maxOf(1, ((height - y - footerH) / itemH).toInt())
        val first = (selected - visible / 2).coerceIn(0, maxOf(0, items.size - visible))
        for (i in first until min(items.size, first + visible)) {
            val it = items[i]
            val top = y
            val maxW = width - pad * 3
            canvas.drawText(TextUtils.ellipsize(it.title, titlePaint, maxW, TextUtils.TruncateAt.END).toString(),
                pad * 1.5f, top + titlePaint.fontSpacing, titlePaint)
            it.subtitle?.let { s ->
                canvas.drawText(TextUtils.ellipsize(s, subPaint, maxW, TextUtils.TruncateAt.END).toString(),
                    pad * 1.5f, top + titlePaint.fontSpacing + subPaint.fontSpacing, subPaint)
            }
            if (i == selected) canvas.drawRoundRect(RectF(pad * 0.7f, top + base * 0.15f, width - pad * 0.7f, top + itemH - base * 0.1f), 12f, 12f, boxPaint)
            y += itemH
        }
        if (footer.isNotEmpty()) canvas.drawText(footer, pad, height - subPaint.fontSpacing * 0.5f, subPaint)
    }
}
