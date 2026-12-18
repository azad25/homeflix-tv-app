package com.homeflix.tv.ui

import com.homeflix.tv.presentation.screens.player.SubtitleSize
import com.homeflix.tv.presentation.screens.player.SubtitleText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subtitle cleaning: no tag ever reaches the screen, and what the tags meant is kept. */
class SubtitleTextTest {

    private fun styleOf(s: SubtitleText.Styled, word: String): Triple<Boolean, Boolean, Boolean> {
        val at = s.text.indexOf(word)
        require(at >= 0) { "'$word' not in '${s.text}'" }
        val run = s.runs.firstOrNull { at >= it.start && at + word.length <= it.end }
            ?: return Triple(false, false, false)
        return Triple(run.bold, run.italic, run.underline)
    }

    @Test
    fun htmlTagsBecomeStyles() {
        val s = SubtitleText.clean("<i>I know</i> what you <b>did</b>.")
        assertEquals("I know what you did.", s.text)
        assertEquals(Triple(false, true, false), styleOf(s, "I know"))
        assertEquals(Triple(true, false, false), styleOf(s, "did"))
        assertEquals(Triple(false, false, false), styleOf(s, "what"))
    }

    @Test
    fun escapedTagsAreNotShown() {
        assertEquals("Hello", SubtitleText.clean("&lt;i&gt;Hello&lt;/i&gt;").text)
        assertEquals("Hello", SubtitleText.clean("&amp;lt;i&amp;gt;Hello&amp;lt;/i&amp;gt;").text)
        assertTrue(SubtitleText.clean("&lt;i&gt;Hello&lt;/i&gt;").runs.single().italic)
    }

    @Test
    fun fontAndUnknownTagsAreDroppedButTheirTextStays() {
        val s = SubtitleText.clean("<font color=\"#ffff00\">Yellow</font> <c.red>text</c> <v Bob>hi</v><00:00:01.500>")
        assertEquals("Yellow text hi", s.text)
        assertTrue(s.runs.isEmpty())
    }

    @Test
    fun assOverridesAreRemovedAndReadAsStyles() {
        val s = SubtitleText.clean("{\\an8}{\\i1}Upstairs{\\i0} now\\N{\\b1}Go!{\\b0}")
        assertEquals("Upstairs now\nGo!", s.text)
        assertEquals(Triple(false, true, false), styleOf(s, "Upstairs"))
        assertEquals(Triple(true, false, false), styleOf(s, "Go!"))
        assertEquals(Triple(false, false, false), styleOf(s, "now"))
    }

    @Test
    fun assDrawingsAndCommentsAreNotText() {
        assertEquals("Sign", SubtitleText.clean("{\\p1}m 0 0 l 100 0 100 100{\\p0}Sign{translator: pun}").text)
        assertEquals("Reset here", SubtitleText.clean("{\\i1}Reset{\\r} here").text)
        assertFalse(SubtitleText.clean("{\\i1}Reset{\\rDefault} here").let { styleOf(it, "here").second })
    }

    @Test
    fun entitiesAreDecoded() {
        assertEquals("Tom & Jerry say \"hi\" it's 5 < 6", SubtitleText.clean("Tom &amp; Jerry say &quot;hi&quot; it&#39;s 5 &lt; 6").text)
        assertEquals("café", SubtitleText.clean("caf&#xE9;").text)
    }

    @Test
    fun plainTextWithAngleBracketsIsLeftAlone() {
        assertEquals("I <3 you, 5 < 6 > 2", SubtitleText.clean("I <3 you, 5 < 6 > 2").text)
    }

    @Test
    fun linesAreTidied() {
        assertEquals("One\nTwo", SubtitleText.clean("  One  \n\n <i> </i>\r\n   Two   ").text)
        assertEquals("A B", SubtitleText.clean("A    B").text)
        assertEquals("Line\nbreak", SubtitleText.clean("Line<br/>break").text)
        assertTrue(SubtitleText.clean("<i></i>  ").isBlank)
    }

    @Test
    fun styledTextRoundTripsThroughTags() {
        // A cue the player's parser already styled ("Hi" italic) with a literal tag left over.
        val text = "Hi <b>there</b>"
        val tagged = SubtitleText.tagged(text) { i -> Triple(false, i < 2, false) }
        val s = SubtitleText.clean(tagged)
        assertEquals("Hi there", s.text)
        assertEquals(Triple(false, true, false), styleOf(s, "Hi"))
        assertEquals(Triple(true, false, false), styleOf(s, "there"))
    }

    @Test
    fun threeSizesWithMediumByDefault() {
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.DEFAULT)
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.of(null))
        assertEquals(SubtitleSize.LARGE, SubtitleSize.of("LARGE"))
        assertTrue(SubtitleSize.SMALL.fraction < SubtitleSize.MEDIUM.fraction)
        assertTrue(SubtitleSize.MEDIUM.fraction < SubtitleSize.LARGE.fraction)
        assertTrue("lower than before (0.08)", SubtitleSize.BOTTOM_PADDING < 0.08f)
    }
}
