package com.homeflix.tv.data.remote.dto

import com.google.gson.annotations.SerializedName

/** GET /api/media/{id}/segments: intro, recap and credits times in seconds (docs/SKIP_INTRO.md on the server). */
data class SegmentsDto(
    val intro: SpanDto? = null,
    val recap: SpanDto? = null,
    val credits: SpanDto? = null,
    @SerializedName("after_credits")
    val afterCredits: Boolean? = null
)

data class SpanDto(
    val start: Double? = null,
    val end: Double? = null
)
