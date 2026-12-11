package com.homeflix.tv.ui

import com.homeflix.tv.data.remote.dto.ApiDates
import com.homeflix.tv.domain.model.Media
import com.homeflix.tv.domain.model.MediaType
import com.homeflix.tv.presentation.screens.feeds.Rows
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date

class HeroPickTest {
    private fun movie(id: Int, year: Int, released: String? = null, addedDaysAgo: Int = 0) = Media(
        id = id, uuid = "u$id", title = "Movie $id", type = MediaType.MOVIE, filePath = "", fileSize = 0, duration = 5400,
        year = year, releaseDate = ApiDates.parse(released),
        createdAt = Date(System.currentTimeMillis() - addedDaysAgo * 86_400_000L)
    )

    @Test
    fun picksThisYearsNewestReleases_notNewestAdditions() {
        val movies = listOf(
            movie(1, 2026, "2026-02-10", addedDaysAgo = 0),   // older release, added today
            movie(2, 2025, "2025-12-20", addedDaysAgo = 0),
            movie(3, 2026, "2026-11-05", addedDaysAgo = 30),  // newest release, added a month ago
            movie(4, 2026, "2026-07-01", addedDaysAgo = 3)
        )
        val heroes = Rows.heroThisYear(movies, year = 2026)
        assertEquals(listOf("Movie 3", "Movie 4", "Movie 1"), heroes.map { it.title })
    }

    @Test
    fun yearOnlyTitlesGoAfterDatedOnesOfTheSameYear() {
        val movies = listOf(movie(1, 2026, null), movie(2, 2026, "2026-03-01"), movie(3, 2026, "2026-09-30"))
        assertEquals(listOf(3, 2, 1), Rows.newestReleases(movies).map { it.id })
    }

    @Test
    fun releaseYearComesFromTheDateWhenYearIsMissing() {
        val noYear = movie(1, 0, "2026-05-01")
        val older = movie(2, 2025, "2025-12-31")
        assertEquals(listOf(1, 2), Rows.newestReleases(listOf(older, noYear)).map { it.id })
    }

    @Test
    fun topsUpWhenThisYearIsThin() {
        val movies = listOf(movie(1, 2026, "2026-01-05"), movie(2, 2025, "2025-06-01"), movie(3, 2019, "2019-01-01"))
        val heroes = Rows.heroThisYear(movies, year = 2026)
        assertEquals(listOf("Movie 1", "Movie 2", "Movie 3"), heroes.map { it.title })
    }

    @Test
    fun billboardNeverShowsShows() {
        val episode = movie(9, 2026, "2026-12-01").copy(type = MediaType.EPISODE)
        val heroes = Rows.heroThisYear(listOf(episode, movie(1, 2026, "2026-01-01")), year = 2026)
        assertEquals(listOf("Movie 1"), heroes.map { it.title })
    }
}
