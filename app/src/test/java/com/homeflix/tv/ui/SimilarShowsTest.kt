package com.homeflix.tv.ui

import com.homeflix.tv.presentation.screens.tvshows.SimilarShows
import com.homeflix.tv.presentation.screens.tvshows.TvSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The series page's More Like This row. */
class SimilarShowsTest {

    private fun show(id: Int, vararg genres: String, year: Int? = 2020, rating: Double = 7.0) =
        TvSeries(id = id, title = "S$id", description = null, rating = rating, year = year, totalSeasons = 1,
            totalEpisodes = 8, genres = genres.toList(), posterPath = null, bannerPath = null)

    @Test
    fun closestGenresFirstAndNeverItself() {
        val me = show(1, "Drama", "Crime")
        val all = listOf(me, show(2, "Comedy"), show(3, "Crime"), show(4, "drama", "crime"), show(5, "Drama"))
        val picked = SimilarShows.pick(me, all)
        assertFalse(picked.any { it.id == 1 })
        assertEquals(4, picked.first().id) // shares both genres (case doesn't matter)
        assertEquals(listOf(4, 3, 5, 2), picked.map { it.id }) // then one genre, then the top-up
    }

    @Test
    fun nearerYearsBreakTies() {
        val me = show(1, "Drama", year = 2020)
        val all = listOf(show(2, "Drama", year = 1995), show(3, "Drama", year = 2019))
        assertEquals(listOf(3, 2), SimilarShows.pick(me, all).map { it.id })
    }

    @Test
    fun toppedUpWithBestRatedWhenFewShareAGenre() {
        val me = show(1, "Western")
        val all = listOf(show(2, "Comedy", rating = 6.0), show(3, "Drama", rating = 9.0), show(4, "Western"))
        assertEquals(listOf(4, 3, 2), SimilarShows.pick(me, all).map { it.id })
        assertEquals(2, SimilarShows.pick(me, all, limit = 2).size)
    }
}
