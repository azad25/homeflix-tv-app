package com.homeflix.tv.screensaver

import com.google.gson.annotations.SerializedName
import com.homeflix.tv.presentation.ui.InfoTag
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** One slide of the screen saver, from GET /api/screensaver (homeflix-wifi docs/TV_SCREENSAVER.md). */
data class SaverSlide(
    val key: String = "",
    /** coming_soon | new */
    val kind: String = KIND_NEW,
    @SerializedName("media_type") val mediaType: String = "movie",
    @SerializedName("media_id") val mediaId: Int = 0,
    @SerializedName("tmdb_id") val tmdbId: Int = 0,
    val title: String = "",
    val tagline: String? = null,
    val overview: String? = null,
    val year: Int = 0,
    val rating: Double = 0.0,
    val certification: String? = null,
    val genres: List<String>? = null,
    @SerializedName("release_date") val releaseDate: String? = null,
    @SerializedName("release_label") val releaseLabel: String? = null,
    @SerializedName("days_until") val daysUntil: Int = 0,
    @SerializedName("added_at") val addedAt: String? = null,
    @SerializedName("poster_url") val posterUrl: String? = null,
    @SerializedName("backdrop_url") val backdropUrl: String? = null,
    @SerializedName("logo_url") val logoUrl: String? = null,
    @SerializedName("video_url") val videoUrl: String? = null,
    /** Seconds into the video where the screen saver starts it (trailers skip their studio cards). */
    @SerializedName("video_start") val videoStart: Double = 0.0,
    /** Seconds of it to show; 0 = play the clip to its end. */
    @SerializedName("video_duration") val videoDuration: Double = 0.0
) {
    val isComingSoon: Boolean get() = kind == KIND_COMING_SOON
    val hasVideo: Boolean get() = !videoUrl.isNullOrBlank()

    /** Server-relative URLs ("/api/…") made absolute against [root] (the server, without /api). */
    fun resolved(root: String): SaverSlide {
        fun abs(u: String?): String? = u?.trim()?.takeIf { it.isNotEmpty() }?.let {
            if (it.startsWith("http")) it else root.trimEnd('/') + "/" + it.trimStart('/')
        }
        return copy(posterUrl = abs(posterUrl), backdropUrl = abs(backdropUrl), logoUrl = abs(logoUrl), videoUrl = abs(videoUrl))
    }

    companion object {
        const val KIND_COMING_SOON = "coming_soon"
        const val KIND_NEW = "new"
    }
}

data class SaverFeed(val items: List<SaverSlide>? = null)

/** The words on a slide. Pure, so it's unit tested. */
object SaverText {
    /** The pill: what kind of slide this is. */
    fun badge(s: SaverSlide): String = when {
        !s.isComingSoon -> "NEW ON HOMEFLIX"
        s.mediaType == "tv" && !s.releaseLabel.isNullOrBlank() && s.releaseLabel != "New Series" -> "NEW SEASON"
        else -> "COMING SOON"
    }

    /** Next to the pill: when it arrives or when it was added. */
    fun whenLine(s: SaverSlide, now: Calendar = Calendar.getInstance()): String =
        if (s.isComingSoon) releaseLine(s, now) else addedLine(s.addedAt, now)

    private fun releaseLine(s: SaverSlide, now: Calendar): String {
        val label = s.releaseLabel?.takeIf { s.mediaType == "tv" && it.isNotBlank() }
        val date = when (val d = s.daysUntil) {
            in 2..45 -> "In $d days"
            1 -> "Tomorrow"
            else -> parseDay(s.releaseDate)?.let { c ->
                if (d <= 0) "Out now"
                else SimpleDateFormat(if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR)) "MMMM d" else "MMMM yyyy", Locale.ENGLISH).format(c.time)
            } ?: ""
        }
        return listOfNotNull(label, date.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    /** "Added today", "Added yesterday", "Added 4 days ago"; older or unknown: "Recently added". */
    fun addedLine(addedAt: String?, now: Calendar = Calendar.getInstance()): String {
        val added = parseInstant(addedAt) ?: return "Recently added"
        val days = dayNumber(now) - dayNumber(Calendar.getInstance(now.timeZone).apply { timeInMillis = added })
        return when {
            days <= 0 -> "Added today"
            days == 1L -> "Added yesterday"
            days <= 13 -> "Added $days days ago"
            else -> "Recently added"
        }
    }

    /** "2026 · Action · Sci-Fi · ★ 7.8 · PG-13" (parts left out when unknown). */
    fun meta(s: SaverSlide): String = buildList {
        if (s.year > 0) add(s.year.toString())
        s.genres.orEmpty().filter { it.isNotBlank() }.take(2).forEach { add(it) }
        if (s.rating >= 1.0) add("★ " + String.format(Locale.US, "%.1f", s.rating))
        s.certification?.takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" · ")

    /**
     * The top-left tags for one slide, in the order they play: what it is,
     * what's playing, when it arrives (or when it was added), its rating or
     * genre, and what's next. Parts the server doesn't know are left out.
     */
    fun tags(s: SaverSlide, next: SaverSlide? = null, withVideo: Boolean = s.hasVideo, now: Calendar = Calendar.getInstance()): List<InfoTag> = buildList {
        add(InfoTag(badge(s), s.title))
        if (withVideo && s.hasVideo) add(InfoTag("NOW PLAYING", if (s.isComingSoon) "Trailer · ${s.title}" else "A look at ${s.title}"))
        val whenText = whenLine(s, now)
        if (whenText.isNotBlank()) add(InfoTag(if (s.isComingSoon) "ARRIVING" else "ON HOMEFLIX", whenText))
        val genres = s.genres.orEmpty().filter { it.isNotBlank() }.take(2)
        when {
            s.rating >= 7.0 -> add(InfoTag("TOP RATED", "★ " + String.format(Locale.US, "%.1f", s.rating) + (genres.firstOrNull()?.let { " · $it" } ?: "")))
            genres.isNotEmpty() -> add(InfoTag("GENRE", genres.joinToString(" · ")))
        }
        if (next != null && next.key != s.key && next.title.isNotBlank()) add(InfoTag("UP NEXT", next.title))
    }

    /** One or two lines under the title: the tagline, else the start of the overview. */
    fun blurb(s: SaverSlide): String =
        s.tagline?.trim()?.takeIf { it.isNotEmpty() } ?: s.overview?.trim().orEmpty()

    private fun parseDay(date: String?): Calendar? {
        if (date.isNullOrBlank()) return null
        return runCatching {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getDefault() }
            Calendar.getInstance().apply { time = f.parse(date)!! }
        }.getOrNull()
    }

    private fun parseInstant(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        for (p in listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd")) {
            runCatching {
                return SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)!!.time
            }
        }
        return null
    }

    /** Days since 1970 on the wall clock of [c]'s time zone. */
    private fun dayNumber(c: Calendar): Long = (c.timeInMillis + c.timeZone.getOffset(c.timeInMillis)) / 86_400_000L
}
