package com.guitarglasses

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily

/**
 * The glasses' system language is Chinese by default and may not ship a Thai font,
 * so the app bundles Noto Sans Thai and falls back to the system sans-serif for Latin text.
 */
class Fonts(context: Context) {
    val lyrics: Typeface = build(context, R.font.noto_sans_thai, Typeface.NORMAL)
    val lyricsBold: Typeface = build(context, R.font.noto_sans_thai_bold, Typeface.BOLD)
    val chords: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private fun build(context: Context, res: Int, style: Int): Typeface = try {
        val font = Font.Builder(context.resources, res).build()
        Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build())
            .setSystemFallback("sans-serif")
            .build()
    } catch (e: Exception) {
        Typeface.create(Typeface.SANS_SERIF, style)
    }
}
