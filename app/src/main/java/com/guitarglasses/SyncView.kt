package com.guitarglasses

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.min

/**
 * "Receive songs" screen. Only the wearer can see the waveguide display (a phone camera can't scan it),
 * so it shows a short address and a 4-digit PIN in large text to type into Safari.
 */
class SyncView(context: Context, private val fonts: Fonts) : View(context) {
    var address: String? = null
        set(value) { field = value; invalidate() }
    var pin: String? = null
        set(value) { field = value; invalidate() }
    var message = ""
        set(value) { field = value; invalidate() }

    private val bigPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = fonts.chords }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(150, 150, 150); typeface = fonts.lyrics }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = fonts.lyrics }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val base = min(width, height) / 14f
        val pad = width * 0.05f
        labelPaint.textSize = base * 0.7f
        textPaint.textSize = base * 0.8f
        var y = pad
        val addr = address
        if (addr != null) {
            labelPaint.let { canvas.drawText("เปิดใน Safari:", pad, y + it.fontSpacing, it); y += it.fontSpacing * 1.2f }
            bigPaint.textSize = base * 1.2f
            while (bigPaint.measureText(addr) > width - 2 * pad && bigPaint.textSize > 10f) bigPaint.textSize -= 2f
            canvas.drawText(addr, pad, y + bigPaint.fontSpacing, bigPaint)
            y += bigPaint.fontSpacing * 1.4f
            pin?.let { p ->
                canvas.drawText("รหัส PIN:", pad, y + labelPaint.fontSpacing, labelPaint)
                y += labelPaint.fontSpacing * 1.2f
                bigPaint.textSize = base * 1.8f
                bigPaint.letterSpacing = 0.3f
                canvas.drawText(p, pad, y + bigPaint.fontSpacing, bigPaint)
                bigPaint.letterSpacing = 0f
                y += bigPaint.fontSpacing * 1.3f
            }
        }
        val layout = StaticLayout.Builder.obtain(message, 0, message.length, textPaint, (width - 2 * pad).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        canvas.save()
        canvas.translate(pad, y)
        layout.draw(canvas)
        canvas.restore()
    }
}
