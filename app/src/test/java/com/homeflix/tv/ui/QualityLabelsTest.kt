package com.homeflix.tv.ui

import com.homeflix.tv.presentation.ui.QualityLabels
import org.junit.Assert.assertEquals
import org.junit.Test

class QualityLabelsTest {
    @Test
    fun probedStream_givesResolutionAndLayout() {
        assertEquals(listOf("4K", "5.1"), QualityLabels.of(width = 3840, height = 2160, audioChannels = 6))
        assertEquals(listOf("HD", "7.1"), QualityLabels.of(width = 1920, height = 1080, audioChannels = 8))
    }

    @Test
    fun probedSizeWinsOverFileName() {
        // A 2160p name on a file that probes at 720x480 shows no resolution label.
        assertEquals(emptyList<String>(), QualityLabels.of(width = 720, height = 480, fileName = "Movie.2160p.mkv"))
    }

    @Test
    fun serverTags_andFileName_giveHdrAndAudio() {
        assertEquals(
            listOf("4K", "Dolby Vision", "Dolby Atmos"),
            QualityLabels.of(tags = listOf("4K", "Dolby Vision", "Dolby Atmos"))
        )
        assertEquals(
            listOf("HD", "HDR", "5.1"),
            QualityLabels.of(fileName = "Some.Movie.2021.1080p.HDR10.DDP5.1.mkv")
        )
    }

    @Test
    fun subtitlesAddCc_andNothingIsGuessed() {
        assertEquals(listOf("CC"), QualityLabels.of(hasSubtitles = true))
        assertEquals(emptyList<String>(), QualityLabels.of(fileName = "home_video.mp4"))
    }
}
