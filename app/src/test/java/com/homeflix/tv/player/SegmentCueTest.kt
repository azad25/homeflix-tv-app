package com.homeflix.tv.player

import com.homeflix.tv.data.remote.dto.SegmentsDto
import com.homeflix.tv.data.remote.dto.SpanDto
import com.homeflix.tv.presentation.screens.player.Cue
import com.homeflix.tv.presentation.screens.player.Segments
import com.homeflix.tv.presentation.screens.player.Span
import com.homeflix.tv.presentation.screens.player.cueAt
import org.junit.Assert.assertEquals
import org.junit.Test

class SegmentCueTest {
    private val dur = 2_700_000L // 45 min
    private val seg = Segments(
        intro = Span(60_000, 120_000),
        recap = Span(0, 40_000),
        credits = Span(2_600_000, 2_700_000)
    )

    @Test fun recapThenIntro() {
        assertEquals(Cue.Skip("Skip Recap", 40_000), cueAt(seg, 5_000, dur, true))
        assertEquals(Cue.None, cueAt(seg, 39_000, dur, true)) // last 2 s: hidden
        assertEquals(Cue.Skip("Skip Intro", 120_000), cueAt(seg, 61_000, dur, true))
        assertEquals(Cue.None, cueAt(seg, 300_000, dur, true))
    }

    @Test fun creditsToTheEndShowNext() {
        assertEquals(Cue.Next, cueAt(seg, 2_600_500, dur, true))
        assertEquals(Cue.None, cueAt(seg, 2_600_500, dur, false)) // last episode
    }

    @Test fun afterCreditsSceneGetsSkipCreditsThenNextAtTheEnd() {
        val s = seg.copy(credits = Span(2_500_000, 2_600_000), afterCredits = true)
        assertEquals(Cue.Skip("Skip Credits", 2_600_000), cueAt(s, 2_510_000, dur, true))
        assertEquals(Cue.None, cueAt(s, 2_650_000, dur, true)) // the scene itself
        assertEquals(Cue.Next, cueAt(s, 2_695_000, dur, true))
    }

    @Test fun noTimesStillCountsDownAtTheEnd() {
        assertEquals(Cue.None, cueAt(Segments.NONE, 1_000_000, dur, true))
        assertEquals(Cue.Next, cueAt(Segments.NONE, dur - 9_000, dur, true))
        assertEquals(Cue.None, cueAt(Segments.NONE, 20_000, 30_000, true)) // short clip
    }

    @Test fun fromDtoDropsBrokenSpans() {
        val s = Segments.from(
            SegmentsDto(
                intro = SpanDto(30.0, 90.5),
                recap = SpanDto(null, 20.0),
                credits = SpanDto(100.0, 50.0),
                afterCredits = true
            ),
            dur
        )
        assertEquals(Span(30_000, 90_500), s.intro)
        assertEquals(null, s.recap)
        assertEquals(null, s.credits)
        assertEquals(true, s.afterCredits)
        assertEquals(dur, s.durationMs)
        assertEquals(Segments.NONE.copy(durationMs = 5L), Segments.from(null, 5L))
    }
}
