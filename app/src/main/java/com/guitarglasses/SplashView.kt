package com.guitarglasses

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.min

/** Opening screen with the app name and the credit line ([BuildInfo.CREDIT]). */
class SplashView(context: Context, private val fonts: Fonts) : View(context) {
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = fonts.chords; textAlign = Paint.Align.CENTER }
    private val creditPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = fonts.lyrics; textAlign = Paint.Align.CENTER }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(130, 130, 130); typeface = fonts.lyrics; textAlign = Paint.Align.CENTER }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val base = min(width, height) / 9f
        titlePaint.textSize = base
        creditPaint.textSize = base * 0.55f
        smallPaint.textSize = base * 0.35f
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawText("Guitar Glasses", cx, cy, titlePaint)
        canvas.drawText(BuildInfo.CREDIT, cx, cy + base * 0.9f, creditPaint)
        canvas.drawText("v${BuildInfo.VERSION}", cx, height - smallPaint.fontSpacing, smallPaint)
    }
}
