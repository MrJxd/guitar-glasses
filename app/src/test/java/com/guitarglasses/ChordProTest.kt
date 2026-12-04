package com.guitarglasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordProTest {
    @Test
    fun parsesHeaderDirectives() {
        val s = ChordPro.parse(
            """
            {title: ทดสอบ}
            {artist: ใครสักคน}
            {key: G}
            {capo: 2}
            {tempo: 96}
            {time: 3/4}
            {x_beats_per_line: 6}
            """.trimIndent()
        )
        assertEquals("ทดสอบ", s.title)
        assertEquals("ใครสักคน", s.artist)
        assertEquals("G", s.key)
        assertEquals(2, s.capo)
        assertEquals(96, s.effectiveTempo)
        assertEquals(3, s.beatsPerBar)
        assertEquals(6, s.effectiveBeatsPerLine)
    }

    @Test
    fun defaultsBeatsPerLineToTwoBars() {
        val s = ChordPro.parse("{time: 4/4}\nla")
        assertEquals(8, s.effectiveBeatsPerLine)
        assertEquals(80, s.effectiveTempo)
    }

    @Test
    fun splitsChordsAndThaiLyrics() {
        val seg = ChordPro.parseLyricLine("[Am]ฉันยังคง[F]รอเธอ")
        assertEquals(listOf(Segment("Am", "ฉันยังคง"), Segment("F", "รอเธอ")), seg)
    }

    @Test
    fun leadingTextWithoutChord() {
        val seg = ChordPro.parseLyricLine("โอ้ [G]ฟ้า")
        assertEquals(listOf(Segment(null, "โอ้ "), Segment("G", "ฟ้า")), seg)
    }

    @Test
    fun chordOnlyLine() {
        val seg = ChordPro.parseLyricLine("[C] [G] [Am]")
        assertEquals(listOf(Segment("C", " "), Segment("G", " "), Segment("Am", "")), seg)
    }

    @Test
    fun movesChordBeforeThaiToneMark() {
        // chord placed between ก and the tone mark ่ moves to the start of the syllable
        val seg = ChordPro.parseLyricLine("รักแท้ก[C]่อน")
        assertEquals(listOf(Segment(null, "รักแท้"), Segment("C", "ก่อน")), seg)
    }

    @Test
    fun movesChordBeforeStackedMarks() {
        val seg = ChordPro.parseLyricLine("ที[D]่นี่")
        assertEquals(listOf(Segment("D", "ที่นี่")), seg)
    }

    @Test
    fun movesChordBeforeLeadingVowel() {
        val seg = ChordPro.parseLyricLine("ที่เคยเ[D]ดินผ่าน")
        assertEquals(listOf(Segment(null, "ที่เคย"), Segment("D", "เดินผ่าน")), seg)
    }

    @Test
    fun sectionsAndChorusRepeat() {
        val s = ChordPro.parse(
            """
            {start_of_chorus}
            [C]ลา ลา
            {end_of_chorus}
            {start_of_verse: Verse 2}
            [G]โอ
            {chorus}
            """.trimIndent()
        )
        val labels = s.lines.filterIsInstance<SongLine.Section>().map { it.label }
        assertEquals(listOf("Chorus", "Verse 2", "Chorus"), labels)
        assertEquals(3, s.lines.count { it is SongLine.Lyric })
    }

    @Test
    fun ignoresHashComments() {
        val s = ChordPro.parse("# note\n[C]a")
        assertEquals(1, s.lines.size)
    }

    @Test
    fun transposesChords() {
        assertEquals("A", Chords.transpose("G", 2))
        assertEquals("F#m7", Chords.transpose("Em7", 2))
        assertEquals("Bb", Chords.transpose("Ab", 2))
        assertEquals("D/F#", Chords.transpose("C/E", 2))
        assertEquals("B", Chords.transpose("C", -1))
        assertEquals("N.C.", Chords.transpose("N.C.", 3))
    }

    @Test
    fun transposeDirectiveAppliesToLinesAndKey() {
        val s = ChordPro.parse("{key: C}\n{transpose: 2}\n[C]a [G]b")
        assertEquals("D", s.displayKey)
        val chords = (s.lines[0] as SongLine.Lyric).segments.mapNotNull { it.chord }
        assertEquals(listOf("D", "A"), chords)
    }
}

class SongLayoutTest {
    /** Every char is 10px, chords 10px per char. */
    private val m = object : Measurer {
        override fun lyric(text: String) = text.count { !ChordPro.isAttachingMark(it) } * 10f
        override fun chord(text: String) = text.length * 10f
    }

    @Test
    fun chordsAlignWithTheirSyllables() {
        val rows = SongLayout.layoutLine(SongLine.Lyric(ChordPro.parseLyricLine("[C]hello [G]world")), 1000f, m)
        assertEquals(1, rows.size)
        val r = rows[0]
        assertEquals(listOf(0f, 60f), r.chords.map { it.x })
        assertEquals("C", r.chords[0].text)
    }

    @Test
    fun closeChordsPushLyricRight() {
        val rows = SongLayout.layoutLine(SongLine.Lyric(ChordPro.parseLyricLine("[Cmaj7]a[G]b")), 1000f, m)
        val r = rows[0]
        assertTrue(r.chords[1].x >= 50f)
        assertEquals(r.chords[1].x, r.lyrics[1].x)
    }

    @Test
    fun wrapsLongLines() {
        val rows = SongLayout.layoutLine(
            SongLine.Lyric(ChordPro.parseLyricLine("[C]one two three [G]four five six")), 100f, m
        )
        assertTrue(rows.size > 1)
        rows.forEach { row -> row.lyrics.forEach { assertTrue(it.x + m.lyric(it.text) <= 100f + 0.1f) } }
        assertTrue(rows[0].first)
    }

    @Test
    fun slightlyLongLineShrinksInsteadOfWrapping() {
        val line = SongLine.Lyric(ChordPro.parseLyricLine("[C]one two three four"))  // 190px
        val rows = SongLayout.fitLine(line, 170f, m)
        assertEquals(1, rows.size)
        assertTrue(rows[0].scale < 1f && rows[0].scale > 0.85f)
        assertTrue(SongLayout.fitLine(line, 100f, m).size > 1) // far too long: wraps
    }

    @Test
    fun chordOnlyLineKeepsBarsOnTheChordRow() {
        val rows = SongLayout.layoutLine(SongLine.Lyric(ChordPro.parseLyricLine("[Am] | [Em] | [F] [G] |")), 1000f, m)
        assertEquals(1, rows.size)
        assertEquals(listOf("Am", "|", "Em", "|", "F", "G", "|"), rows[0].chords.map { it.text })
        assertTrue(rows[0].lyrics.isEmpty())
        val xs = rows[0].chords.map { it.x }
        assertEquals(xs.sorted(), xs)
    }

    @Test
    fun keepsWordWithInnerChordTogether() {
        // "re[D]lieved" must not be split across rows
        val rows = SongLayout.layoutLine(
            SongLine.Lyric(ChordPro.parseLyricLine("And [G]grace my fears re[D]lieved")), 210f, m
        )
        assertTrue(rows.size >= 2)
        val firstRowText = rows[0].lyrics.joinToString("") { it.text }
        assertTrue("row 0 was '$firstRowText'", !firstRowText.endsWith("re"))
        val withD = rows.first { r -> r.chords.any { it.text == "D" } }
        val d = withD.chords.first { it.text == "D" }
        val lieved = withD.lyrics.first { it.text.startsWith("lieved") }
        assertEquals(lieved.x, d.x)
        assertTrue(withD.lyrics.any { it.text.startsWith("re") })
    }

    @Test
    fun splitsThaiIntoWords() {
        val words = SongLayout.splitWords("ฉันรักเธอมากมาย")
        assertTrue("expected several Thai words but got $words", words.size >= 3)
        assertEquals("ฉันรักเธอมากมาย", words.joinToString(""))
    }
}
