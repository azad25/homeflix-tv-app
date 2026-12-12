package com.homeflix.tv.search

import com.homeflix.tv.presentation.screens.search.GenreMatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreMatchTest {
    @Test
    fun sameName_ignoringCaseAndPunctuation() {
        assertTrue(GenreMatch.matches("Comedy", listOf("comedy")))
        assertFalse(GenreMatch.matches("Drama", listOf("Comedy", "Horror")))
        assertFalse(GenreMatch.matches("", listOf("Drama")))
    }

    @Test
    fun movieAndSeriesNames_matchBothWays() {
        assertTrue(GenreMatch.matches("Science Fiction", listOf("Sci-Fi & Fantasy")))
        assertTrue(GenreMatch.matches("Sci-Fi & Fantasy", listOf("Science Fiction")))
        assertTrue(GenreMatch.matches("Action", listOf("Action & Adventure")))
        assertTrue(GenreMatch.matches("War", listOf("War & Politics")))
    }

    @Test
    fun aliasDoesNotLeakIntoNeighbourGenre() {
        // "Adventure" pairs with "Action & Adventure", not with plain "Action".
        assertFalse(GenreMatch.matches("Adventure", listOf("Action")))
    }
}
