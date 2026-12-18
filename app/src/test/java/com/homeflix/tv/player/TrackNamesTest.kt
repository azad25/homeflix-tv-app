package com.homeflix.tv.player

import com.homeflix.tv.presentation.screens.player.SubtitleInfo
import com.homeflix.tv.presentation.screens.player.TrackNames
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNamesTest {
    @Test fun languageOnlyNeverTheFileName() {
        val names = TrackNames.subtitleNames(listOf(
            SubtitleInfo("en", "The.Show.S01E02.1080p.WEB-DL.DDP5.1.H.264-NTb"),
            SubtitleInfo("eng", "OpenSubtitles: The Show S01E02 (2023) [YIFY]"),
            SubtitleInfo("fr", "Le.Show.S01E02.FRENCH.srt")
        ))
        assertEquals(listOf("English", "English 2", "French"), names)
    }

    @Test fun languageFromTheNameWhenTheTrackHasNone() {
        val names = TrackNames.subtitleNames(listOf(
            SubtitleInfo(null, "Movie.2020.1080p.BluRay.x264.en.srt"),
            SubtitleInfo("und", "Spanish"),
            SubtitleInfo(null, "Track 3")
        ))
        assertEquals(listOf("English", "Spanish", "Subtitles"), names)
    }

    @Test fun sdhAndForcedStayApart() {
        val names = TrackNames.subtitleNames(listOf(
            SubtitleInfo("en", "English"),
            SubtitleInfo("en", "English [SDH]"),
            SubtitleInfo("en", null, forced = true),
            SubtitleInfo("en", null, sdh = true)
        ))
        assertEquals(listOf("English", "English (SDH)", "English (Forced)", "English (SDH) 2"), names)
    }

    @Test fun codes() {
        assertEquals("Portuguese", TrackNames.language("pt-BR"))
        assertEquals("English", TrackNames.language("English"))
        assertEquals(null, TrackNames.language("und"))
        assertEquals(null, TrackNames.language("Movie.2020"))
    }
}
