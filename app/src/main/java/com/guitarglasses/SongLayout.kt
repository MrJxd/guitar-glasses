package com.guitarglasses

import java.text.BreakIterator
import java.util.Locale

/** Measures text widths. Implemented with Paint on Android, and with a fake in unit tests. */
interface Measurer {
    fun lyric(text: String): Float
    fun chord(text: String): Float
}

data class Placed(val x: Float, val text: String)

/** One block on screen, top to bottom. */
sealed class Block {
    data class Section(val label: String) : Block()
    data class Comment(val text: String) : Block()
    object Gap : Block()
    /** A chord row and/or a lyric row. [first] is true for the first row of a source line. */
    data class Row(val chords: List<Placed>, val lyrics: List<Placed>, val first: Boolean) : Block()
}

/**
 * Lays out chords above lyrics, wrapping to [width].
 * A chord never overlaps the chord before it: when two chords are too close, the lyric is pushed right.
 * Lines wrap at word boundaries (Thai words are found with the Thai line-break dictionary).
 */
object SongLayout {
    private const val CHORD_GAP_EM = 0.6f

    fun layout(song: Song, width: Float, m: Measurer): List<Block> {
        val out = mutableListOf<Block>()
        for (line in song.lines) {
            when (line) {
                is SongLine.Section -> out += Block.Section(line.label)
                is SongLine.Comment -> out += Block.Comment(line.text)
                SongLine.Blank -> out += Block.Gap
                is SongLine.Lyric -> out += layoutLine(line, width, m)
            }
        }
        return out
    }

    private data class Piece(val chord: String?, val text: String)

    private fun pieces(line: SongLine.Lyric): List<Piece> {
        val out = mutableListOf<Piece>()
        for (seg in line.segments) {
            val words = splitWords(seg.text)
            if (words.isEmpty()) out += Piece(seg.chord, "")
            words.forEachIndexed { i, w -> out += Piece(if (i == 0) seg.chord else null, w) }
        }
        return out
    }

    fun splitWords(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val it = BreakIterator.getLineInstance(Locale.forLanguageTag("th"))
        it.setText(text)
        val out = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            out += text.substring(start, end)
            start = end
            end = it.next()
        }
        return out
    }

    fun layoutLine(line: SongLine.Lyric, width: Float, m: Measurer): List<Block.Row> {
        val rows = mutableListOf<Block.Row>()
        var chords = mutableListOf<Placed>()
        var lyrics = mutableListOf<Placed>()
        var x = 0f
        var chordEnd = 0f
        val gap = m.chord("M") * CHORD_GAP_EM

        fun flush() {
            if (chords.isNotEmpty() || lyrics.isNotEmpty()) {
                rows += Block.Row(chords, lyrics, rows.isEmpty())
            }
            chords = mutableListOf(); lyrics = mutableListOf(); x = 0f; chordEnd = 0f
        }

        for (p in pieces(line)) {
            val textW = if (p.text.isEmpty()) 0f else m.lyric(p.text)
            val chordW = p.chord?.let { m.chord(it) } ?: 0f
            var px = x
            if (p.chord != null) px = maxOf(px, chordEnd)
            val needed = maxOf(textW, chordW)
            if (px + needed > width && (chords.isNotEmpty() || lyrics.isNotEmpty())) {
                flush()
                px = 0f
            }
            if (p.chord != null) {
                chords += Placed(px, p.chord)
                chordEnd = px + chordW + gap
            }
            if (p.text.isNotEmpty()) lyrics += Placed(px, p.text)
            x = px + textW
        }
        flush()
        return rows
    }
}
