package com.homeflix.tv.presentation.screens.player

import com.homeflix.tv.data.remote.dto.SegmentsDto
import com.homeflix.tv.data.remote.dto.SpanDto

// Skip Intro / Next Episode timing (server docs/SKIP_INTRO.md). The web player
// follows the same rules (frontend/src/lib/playerSegments.ts).

/** A stretch of the video in milliseconds. */
data class Span(val startMs: Long, val endMs: Long)

data class Segments(
    val intro: Span? = null,
    val recap: Span? = null,
    val credits: Span? = null,
    /** Something plays after the credits: offer Skip Credits, count down at the very end. */
    val afterCredits: Boolean = false,
    /** Running time the times were checked against (0 = use the player's). */
    val durationMs: Long = 0
) {
    companion object {
        val NONE = Segments()

        fun from(dto: SegmentsDto?, durationMs: Long = 0): Segments {
            if (dto == null) return NONE.copy(durationMs = durationMs)
            fun span(s: SpanDto?): Span? {
                val a = s?.start ?: return null
                val b = s.end ?: return null
                if (a.isNaN() || b.isNaN() || a < 0 || b <= a) return null
                return Span((a * 1000).toLong(), (b * 1000).toLong())
            }
            return Segments(span(dto.intro), span(dto.recap), span(dto.credits), dto.afterCredits == true, durationMs)
        }
    }
}

sealed interface Cue {
    data object None : Cue
    data class Skip(val label: String, val toMs: Long) : Cue
    data object Next : Cue
}

/** Seconds the Next Episode badge counts down before playing. */
const val NEXT_COUNTDOWN_S = 10

/**
 * What to show at position [posMs] of a video [durMs] long.
 * - Skip Intro / Skip Recap while that part plays (up to 2 s before its end).
 * - Credits that run to the end: the Next Episode badge from the credits on.
 * - A scene after the credits: Skip Credits during them, the badge in the last 10 s.
 * - No credits time: the badge in the last 10 s.
 */
fun cueAt(seg: Segments, posMs: Long, durMs: Long, hasNext: Boolean): Cue {
    if (durMs <= 0 || posMs < 0) return Cue.None
    fun inside(s: Span?) = s != null && posMs >= s.startMs && posMs < s.endMs - 2_000
    if (inside(seg.recap)) return Cue.Skip("Skip Recap", seg.recap!!.endMs)
    if (inside(seg.intro)) return Cue.Skip("Skip Intro", seg.intro!!.endMs)
    val tail = if (durMs > 60_000) durMs - NEXT_COUNTDOWN_S * 1_000L else Long.MAX_VALUE
    val credits = seg.credits?.takeIf { it.startMs < durMs }
    if (credits != null && !seg.afterCredits && posMs >= credits.startMs && hasNext) return Cue.Next
    if (credits != null && seg.afterCredits && inside(credits) && posMs < tail) return Cue.Skip("Skip Credits", credits.endMs)
    if (hasNext && posMs >= tail) return Cue.Next
    return Cue.None
}
