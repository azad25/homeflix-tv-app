package com.homeflix.tv.comingsoon

import com.google.gson.annotations.SerializedName
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** One upcoming title from GET /api/comingsoon (homeflix-wifi docs/COMING_SOON.md). */
data class ComingSoonItem(
    @SerializedName("tmdb_id") val tmdbId: Int = 0,
    /** movie | tv */
    @SerializedName("media_type") val mediaType: String = "movie",
    val title: String = "",
    val overview: String? = null,
    val tagline: String? = null,
    /** YYYY-MM-DD */
    @SerializedName("release_date") val releaseDate: String? = null,
    /** tv: "New Series" or "Season 3" */
    @SerializedName("release_label") val releaseLabel: String? = null,
    val season: Int = 0,
    @SerializedName("days_until") val daysUntil: Int = 0,
    @SerializedName("poster_url") val posterUrl: String? = null,
    @SerializedName("backdrop_url") val backdropUrl: String? = null,
    /** TMDB title logo (newer servers). */
    @SerializedName("logo_url") val logoUrl: String? = null,
    val genres: List<String>? = null,
    val cast: List<String>? = null,
    val studio: String? = null,
    val rank: Int = 0,
    val trailer: ComingSoonTrailer? = null,
    val notify: ComingSoonNotify? = null
) {
    val key: String get() = "$mediaType:$tmdbId"
    val isSeries: Boolean get() = mediaType == "tv"
    val notifyOn: Boolean get() = notify?.on == true
}

data class ComingSoonTrailer(
    /** ready | pending | downloading | encoding | failed | no_downloader | over_budget */
    val state: String? = null,
    /** Server-relative MP4 (H.264, faststart), only when ready. */
    @SerializedName("video_url") val videoUrl: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Double = 0.0
)

data class ComingSoonNotify(val on: Boolean = false, val status: String? = null)

data class ComingSoonList(
    val movies: List<ComingSoonItem>? = null,
    val series: List<ComingSoonItem>? = null
)

data class NotifyBody(@SerializedName("media_type") val mediaType: String, @SerializedName("tmdb_id") val tmdbId: Int)

data class NotifyResult(val on: Boolean = false, val status: String? = null, val message: String? = null)

object ComingSoonDates {
    private fun parse(date: String?): Calendar? {
        if (date.isNullOrBlank()) return null
        return runCatching {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getDefault() }
            Calendar.getInstance().apply { time = f.parse(date)!! }
        }.getOrNull()
    }

    /** Card line: "In 12 days" within 45 days, else "Dec 18" this year / "Feb 2027" later. */
    fun cardLine(item: ComingSoonItem, now: Calendar = Calendar.getInstance()): String {
        val d = item.daysUntil
        if (d in 0..45) return countdown(d)
        val c = parse(item.releaseDate) ?: return ""
        val sameYear = c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        return SimpleDateFormat(if (sameYear) "MMM d" else "MMM yyyy", Locale.ENGLISH).format(c.time)
    }

    /** "Friday, February 12, 2027" */
    fun fullDate(item: ComingSoonItem): String =
        parse(item.releaseDate)?.let { SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.ENGLISH).format(it.time) } ?: ""

    fun countdown(days: Int): String = when {
        days <= 0 -> "Out today"
        days == 1 -> "Tomorrow"
        else -> "In $days days"
    }
}

/**
 * The top-left tags for one Coming Soon title, in the order they play:
 * what it is, when it arrives, its place in the lineup, who makes it, the
 * reminder, and what comes next. Parts the server doesn't know are left out.
 */
object ComingSoonTags {
    fun of(item: ComingSoonItem, next: ComingSoonItem? = null): List<com.homeflix.tv.presentation.ui.InfoTag> = buildList {
        fun tag(label: String, text: String) = add(com.homeflix.tv.presentation.ui.InfoTag(label, text))
        val label = item.releaseLabel?.trim().orEmpty()
        tag(
            when {
                !item.isSeries -> "COMING SOON"
                label.isBlank() || label.equals("New Series", ignoreCase = true) -> "NEW SERIES"
                else -> "NEW SEASON"
            },
            item.title
        )
        val date = ComingSoonDates.fullDate(item)
        when {
            item.daysUntil in 0..45 -> tag(ComingSoonDates.countdown(item.daysUntil).uppercase(), date.ifBlank { item.title })
            date.isNotBlank() -> tag("RELEASE DATE", date)
        }
        if (item.isSeries && label.isNotBlank() && !label.equals("New Series", ignoreCase = true)) tag(label.uppercase(), item.title)
        if (item.rank in 1..10) tag("TOP 10", "#${item.rank} in Coming Soon ${if (item.isSeries) "Series" else "Movies"}")
        item.studio?.trim()?.takeIf { it.isNotEmpty() }?.let { tag("FROM", it) }
            ?: item.genres.orEmpty().filter { it.isNotBlank() }.take(2).takeIf { it.isNotEmpty() }?.let { tag("GENRE", it.joinToString(" · ")) }
        if (item.notifyOn) tag("REMINDER ON", "We'll tell you when it's out")
        if (next != null && next.key != item.key) tag("UP NEXT", next.title)
    }
}
