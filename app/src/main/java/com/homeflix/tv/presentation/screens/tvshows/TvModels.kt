package com.homeflix.tv.presentation.screens.tvshows

/** A TV series as returned by the server (also cached by the data layer). */
data class TvSeries(
    val id: Int,
    val title: String,
    val description: String?,
    val rating: Double,
    val year: Int?,
    val totalSeasons: Int,
    val totalEpisodes: Int,
    val genres: List<String>,
    val posterPath: String?,
    val bannerPath: String?,
    val tmdbPosterUrl: String? = null,
    val tmdbBackdropUrl: String? = null,
    val createdAt: String? = null,
    val tmdbId: Int? = null,
    /** Last change on the server; versions the poster and backdrop addresses. */
    val updatedAt: String? = null
)

/** One episode of a season. */
data class Episode(
    val id: Int,
    val title: String,
    val episodeTitle: String? = null, // episode_title from API, more specific than title
    val description: String?,
    val duration: Int?, // in minutes
    val rating: Double,
    val airDate: String?,
    val thumbnailPath: String?,
    val episodeStillPath: String? = null // episode_still_path from API for still images
)

/**
 * "More Like This" for a show: other shows in the library that share its genres,
 * closest first (more shared genres, then similar years, then rating). Topped up
 * with the best-rated other shows when few share a genre, so the row is never thin.
 */
object SimilarShows {
    fun pick(show: TvSeries, all: List<TvSeries>, limit: Int = 20): List<TvSeries> {
        val mine = show.genres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val others = all.filter { it.id != show.id }.distinctBy { it.id }
        fun shared(o: TvSeries) = o.genres.count { it.trim().lowercase() in mine }
        val related = others.filter { shared(it) > 0 }.sortedWith(
            compareByDescending<TvSeries> { shared(it) }
                .thenBy { yearGap(show, it) }
                .thenByDescending { it.rating }
        )
        if (related.size >= limit || related.size >= 8) return related.take(limit)
        val fill = (others - related.toSet()).sortedByDescending { it.rating }
        return (related + fill).take(limit)
    }

    private fun yearGap(a: TvSeries, b: TvSeries): Int {
        val x = a.year?.takeIf { it > 0 } ?: return 50
        val y = b.year?.takeIf { it > 0 } ?: return 50
        return kotlin.math.abs(x - y)
    }
}
