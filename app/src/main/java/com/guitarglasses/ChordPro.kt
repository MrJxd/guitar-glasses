package com.guitarglasses

/**
 * A small ChordPro reader that is pure Kotlin (no Android types), so it can be unit tested on the JVM.
 *
 * Supported:
 *  - [Am] inline chords
 *  - {title}/{t}, {subtitle}/{st}/{artist}, {key}, {capo}, {tempo}, {time}, {transpose}
 *  - {x_beats_per_line: N}  (how many beats one lyric line lasts, for auto-scroll)
 *  - {start_of_verse|sov[: label]}, {start_of_chorus|soc}, {start_of_bridge|sob}, {start_of_tab|sot}, {end_of_*}
 *  - {chorus}  (repeats the last chorus)
 *  - {comment|c|ci|cb: text}
 *  - lines starting with # are ignored
 */
data class Segment(val chord: String?, val text: String)

sealed class SongLine {
    data class Section(val label: String) : SongLine()
    data class Lyric(val segments: List<Segment>) : SongLine() {
        val hasChords get() = segments.any { it.chord != null }
        val hasText get() = segments.any { it.text.isNotBlank() }
    }
    data class Comment(val text: String) : SongLine()
    object Blank : SongLine()
}

data class Song(
    val title: String,
    val artist: String? = null,
    val key: String? = null,
    val capo: Int = 0,
    val tempo: Int? = null,
    val beatsPerBar: Int = 4,
    val beatsPerLine: Int? = null,
    val transpose: Int = 0,
    val lines: List<SongLine> = emptyList(),
) {
    /** Tempo used for auto-scroll when the file has none. */
    val effectiveTempo: Int get() = tempo?.takeIf { it in 20..300 } ?: 80
    val effectiveBeatsPerLine: Int get() = beatsPerLine?.takeIf { it in 1..64 } ?: (beatsPerBar * 2)
    /** Key after transposition, for the header. */
    val displayKey: String? get() = key?.let { Chords.transpose(it, transpose) }
}

object ChordPro {
    // Android's ICU regex engine is stricter than the JVM's: every literal { } [ ] must be escaped.
    private val directive = Regex("""^\{\s*([A-Za-z_]+)\s*(?:[:\s]\s*(.*?))?\s*\}\s*$""")
    private val chordMarker = Regex("""\[([^\]]*)\]""")

    fun parse(source: String, fallbackTitle: String = "ไม่มีชื่อเพลง"): Song {
        var title: String? = null
        var artist: String? = null
        var key: String? = null
        var capo = 0
        var tempo: Int? = null
        var beatsPerBar = 4
        var beatsPerLine: Int? = null
        var transpose = 0
        val lines = mutableListOf<SongLine>()
        var lastChorus: List<SongLine> = emptyList()
        var chorusCollector: MutableList<SongLine>? = null

        fun add(line: SongLine) {
            lines += line
            chorusCollector?.add(line)
        }

        for (raw in source.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("#")) continue
            val d = directive.matchEntire(line.trim())
            if (d != null) {
                val name = d.groupValues[1].lowercase()
                val value = d.groupValues[2].trim()
                when (name) {
                    "title", "t" -> title = value
                    "subtitle", "st", "artist" -> artist = value
                    "key" -> key = value.ifBlank { null }
                    "capo" -> capo = value.toIntOrNull() ?: 0
                    "tempo" -> tempo = value.toIntOrNull()
                    "time" -> beatsPerBar = value.substringBefore('/').trim().toIntOrNull() ?: 4
                    "transpose" -> transpose = value.toIntOrNull() ?: 0
                    "x_beats_per_line" -> beatsPerLine = value.toIntOrNull()
                    "start_of_chorus", "soc" -> {
                        add(SongLine.Section(value.ifBlank { "Chorus" }))
                        chorusCollector = mutableListOf()
                    }
                    "end_of_chorus", "eoc" -> {
                        chorusCollector?.let { lastChorus = it.toList() }
                        chorusCollector = null
                    }
                    "chorus" -> {
                        add(SongLine.Section(value.ifBlank { "Chorus" }))
                        lastChorus.forEach { add(it) }
                    }
                    "start_of_verse", "sov" -> add(SongLine.Section(value.ifBlank { "Verse" }))
                    "start_of_bridge", "sob" -> add(SongLine.Section(value.ifBlank { "Bridge" }))
                    "start_of_tab", "sot" -> add(SongLine.Section(value.ifBlank { "Tab" }))
                    "start_of_intro" -> add(SongLine.Section(value.ifBlank { "Intro" }))
                    "start_of_outro" -> add(SongLine.Section(value.ifBlank { "Outro" }))
                    "comment", "c", "ci", "cb", "comment_italic", "comment_box", "highlight" ->
                        if (value.isNotBlank()) add(SongLine.Comment(value))
                    else -> { /* unknown directive: ignore */ }
                }
                continue
            }
            if (line.isBlank()) {
                if (lines.isNotEmpty() && lines.last() !is SongLine.Blank) add(SongLine.Blank)
                continue
            }
            add(SongLine.Lyric(parseLyricLine(line)))
        }
        while (lines.lastOrNull() is SongLine.Blank) lines.removeAt(lines.size - 1)

        return Song(
            title = title?.ifBlank { null } ?: fallbackTitle,
            artist = artist?.ifBlank { null },
            key = key, capo = capo, tempo = tempo, beatsPerBar = beatsPerBar,
            beatsPerLine = beatsPerLine, transpose = transpose,
            lines = if (transpose != 0) lines.map { transposeLine(it, transpose) } else lines,
        )
    }

    fun parseLyricLine(line: String): List<Segment> {
        val segments = mutableListOf<Segment>()
        var pendingChord: String? = null
        var pos = 0
        for (m in chordMarker.findAll(line)) {
            val text = line.substring(pos, m.range.first)
            if (text.isNotEmpty() || pendingChord != null) segments += Segment(pendingChord, text)
            pendingChord = m.groupValues[1].trim().ifEmpty { null }
            pos = m.range.last + 1
        }
        val tail = line.substring(pos)
        if (tail.isNotEmpty() || pendingChord != null) segments += Segment(pendingChord, tail)
        return fixThaiMarks(segments)
    }

    /**
     * Thai vowels and tone marks that sit above/below a consonant cannot be drawn on their own.
     * If a chord was placed right before such a mark (e.g. "ก[C]่"), move the chord back so it
     * sits on the whole syllable cluster ("[C]ก่"), otherwise the mark would be split from its base.
     */
    internal fun fixThaiMarks(input: List<Segment>): List<Segment> {
        val out = input.toMutableList()
        for (i in 1 until out.size) {
            val cur = out[i]
            if (cur.chord == null) continue
            // a leading vowel (เ แ โ ใ ไ) belongs to the syllable that follows it: "เ[D]ดิน" -> "[D]เดิน"
            val prevText = out[i - 1].text
            if (prevText.isNotEmpty() && prevText.last() in '\u0E40'..'\u0E44') {
                out[i - 1] = out[i - 1].copy(text = prevText.dropLast(1))
                out[i] = cur.copy(text = prevText.last() + cur.text)
                continue
            }
            if (cur.text.isEmpty() || !isAttachingMark(cur.text[0])) continue
            val prev = out[i - 1]
            val cut = clusterStart(prev.text)
            if (cut < 0) continue
            out[i - 1] = prev.copy(text = prev.text.substring(0, cut))
            out[i] = cur.copy(text = prev.text.substring(cut) + cur.text)
        }
        return out.filter { it.chord != null || it.text.isNotEmpty() }
    }

    /** Index where the last grapheme cluster (base + marks) of [s] starts, or -1. */
    private fun clusterStart(s: String): Int {
        var i = s.length - 1
        while (i >= 0 && isAttachingMark(s[i])) i--
        return i
    }

    fun isAttachingMark(c: Char): Boolean =
        c == 'ั' || c == 'ำ' || c in 'ิ'..'ฺ' || c in '็'..'๎' ||
            Character.getType(c) == Character.NON_SPACING_MARK.toInt()

    private fun transposeLine(line: SongLine, steps: Int): SongLine = when (line) {
        is SongLine.Lyric -> SongLine.Lyric(line.segments.map { s ->
            s.copy(chord = s.chord?.let { Chords.transpose(it, steps) })
        })
        else -> line
    }
}

object Chords {
    private val sharps = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val flats = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val root = Regex("""^([A-G])([#b]?)""")

    private fun shiftNote(note: String, steps: Int, preferFlats: Boolean): String {
        val idx = sharps.indexOf(note).takeIf { it >= 0 } ?: flats.indexOf(note)
        if (idx < 0) return note
        val n = ((idx + steps) % 12 + 12) % 12
        return if (preferFlats) flats[n] else sharps[n]
    }

    /** Transposes a chord name such as "F#m7/C#". Anything that is not a chord is returned as is. */
    fun transpose(chord: String, steps: Int): String {
        if (steps % 12 == 0) return chord
        val m = root.find(chord) ?: return chord
        val preferFlats = m.groupValues[2] == "b"
        val newRoot = shiftNote(m.value, steps, preferFlats)
        val rest = chord.substring(m.value.length)
        val slash = rest.lastIndexOf('/')
        if (slash >= 0) {
            val bass = rest.substring(slash + 1)
            val bm = root.find(bass)
            if (bm != null && bm.value == bass) {
                return newRoot + rest.substring(0, slash + 1) +
                    shiftNote(bass, steps, bm.groupValues[2] == "b" || preferFlats)
            }
        }
        return newRoot + rest
    }
}
