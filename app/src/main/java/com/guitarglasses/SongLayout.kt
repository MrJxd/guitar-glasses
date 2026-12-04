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
    data class Row(val chords: List<Placed>, val lyrics: List<Placed>, val first: Boolean, val scale: Float = 1f) : Block()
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
                is SongLine.Lyric -> out += fitLine(line, width, m)
            }
        }
        return out
    }

    private data class Piece(val chord: String?, val text: String, val breakBefore: Boolean)

    /**
     * Splits a line into pieces at chord positions and at word boundaries of the WHOLE line,
     * so a word that has a chord in its middle ("re[D]lieved") is still kept together when wrapping.
     */
    private fun pieces(line: SongLine.Lyric): List<Piece> {
        val full = line.segments.joinToString("") { it.text }
        val breaks = HashSet<Int>()
        if (full.isNotEmpty()) {
            val it = BreakIterator.getLineInstance(Locale.forLanguageTag("th"))
            it.setText(full)
            var b = it.first()
            while (b != BreakIterator.DONE) { breaks += b; b = it.next() }
        }
        val out = mutableListOf<Piece>()
        var offset = 0
        for (seg in line.segments) {
            if (seg.text.isEmpty()) {
                out += Piece(seg.chord, "", breakBefore = offset in breaks || out.isEmpty())
                continue
            }
            var pieceStart = 0
            for (i in 1..seg.text.length) {
                if (i == seg.text.length || (offset + i) in breaks) {
                    out += Piece(
                        chord = if (pieceStart == 0) seg.chord else null,
                        text = seg.text.substring(pieceStart, i),
                        breakBefore = (offset + pieceStart) in breaks || out.isEmpty(),
                    )
                    pieceStart = i
                }
            }
            offset += seg.text.length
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

    /** Lines up to this much wider than the screen are shrunk to fit on one row instead of wrapping. */
    const val MAX_SHRINK = 1.25f

    /**
     * Wraps a line, unless it is only a little too long: then it stays on one row drawn slightly smaller,
     * so a single word is not left alone on the next row.
     */
    fun fitLine(line: SongLine.Lyric, width: Float, m: Measurer): List<Block.Row> {
        val rows = layoutLine(line, width, m)
        if (rows.size <= 1) return rows
        val wide = layoutLine(line, width * MAX_SHRINK, m)
        if (wide.size != 1) return rows
        val row = wide[0]
        val right = maxOf(
            row.chords.maxOfOrNull { it.x + m.chord(it.text) } ?: 0f,
            row.lyrics.maxOfOrNull { it.x + m.lyric(it.text) } ?: 0f,
        )
        return listOf(row.copy(scale = (width / right).coerceAtMost(1f)))
    }

    /** True for lines like "[Am] | [Em] | [F] [G] |": only chords, bar lines and spaces. */
    fun isChordOnly(line: SongLine.Lyric): Boolean = line.hasChords &&
        line.segments.all { seg -> seg.text.all { it.isWhitespace() || it == '|' || it == '/' || it == '-' || it == '%' || it == '.' } }

    /** Chord-only lines go on one chord row, with the bar lines between the chords: "Am | Em | F | G |". */
    private fun layoutChordOnly(line: SongLine.Lyric, width: Float, m: Measurer): List<Block.Row> {
        val rows = mutableListOf<Block.Row>()
        var items = mutableListOf<Placed>()
        var x = 0f
        val space = m.chord(" ").coerceAtLeast(m.chord("M") * 0.3f)
        fun put(text: String) {
            val w = m.chord(text)
            if (x + w > width && items.isNotEmpty()) { rows += Block.Row(items, emptyList(), rows.isEmpty()); items = mutableListOf(); x = 0f }
            items += Placed(x, text)
            x += w + space
        }
        for (seg in line.segments) {
            seg.chord?.let { put(it) }
            seg.text.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }.forEach { put(it) }
        }
        if (items.isNotEmpty()) rows += Block.Row(items, emptyList(), rows.isEmpty())
        return rows
    }

    fun layoutLine(line: SongLine.Lyric, width: Float, m: Measurer): List<Block.Row> {
        if (isChordOnly(line)) return layoutChordOnly(line, width, m)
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

        // group pieces into unbreakable units (a word, possibly with chords inside it)
        val units = mutableListOf<MutableList<Piece>>()
        for (p in pieces(line)) {
            if (p.breakBefore || units.isEmpty()) units += mutableListOf(p) else units.last() += p
        }

        for (unit in units) {
            // try to place the whole unit on the current row
            fun place(startX: Float, startChordEnd: Float): Triple<List<Placed>, List<Placed>, Pair<Float, Float>> {
                val cs = mutableListOf<Placed>(); val ls = mutableListOf<Placed>()
                var ux = startX; var ce = startChordEnd; var right = startX
                for (p in unit) {
                    val textW = if (p.text.isEmpty()) 0f else m.lyric(p.text)
                    var px = ux
                    if (p.chord != null) {
                        px = maxOf(px, ce)
                        val cw = m.chord(p.chord)
                        cs += Placed(px, p.chord)
                        ce = px + cw + gap
                        right = maxOf(right, px + cw)
                    }
                    if (p.text.isNotEmpty()) ls += Placed(px, p.text)
                    ux = px + textW
                    right = maxOf(right, ux)
                }
                return Triple(cs, ls, Pair(ux, ce).also { lastRight = right })
            }
            var r = place(x, chordEnd)
            if (lastRight > width && (chords.isNotEmpty() || lyrics.isNotEmpty())) {
                flush()
                r = place(0f, 0f)
            }
            chords += r.first; lyrics += r.second
            x = r.third.first; chordEnd = r.third.second
        }
        flush()
        return rows
    }

    private var lastRight = 0f
}
