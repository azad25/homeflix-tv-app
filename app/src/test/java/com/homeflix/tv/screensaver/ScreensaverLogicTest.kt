package com.homeflix.tv.screensaver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The screen saver's rules and words, without Android. */
class ScreensaverLogicTest {

    private fun utc(y: Int, m: Int, d: Int, h: Int = 10): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(y, m, d, h, 0, 0) }

    private fun slide(key: String, video: Boolean, kind: String = SaverSlide.KIND_NEW) =
        SaverSlide(key = key, kind = kind, title = key, backdropUrl = "/b/$key", videoUrl = if (video) "/v/$key" else null)

    @Test
    fun startsOnlyWhenIdleLongEnoughAndNothingIsWatched() {
        assertTrue(IdlePolicy.shouldStart(enabled = true, foreground = true, showing = false, blocked = false, idleMs = 60_000, delayMs = 60_000))
        assertFalse("too soon", IdlePolicy.shouldStart(true, true, false, false, 59_999, 60_000))
        assertFalse("a movie or channel is playing", IdlePolicy.shouldStart(true, true, false, true, 600_000, 60_000))
        assertFalse("turned off", IdlePolicy.shouldStart(false, true, false, false, 600_000, 60_000))
        assertFalse("app in the background", IdlePolicy.shouldStart(true, false, false, false, 600_000, 60_000))
        assertFalse("already showing", IdlePolicy.shouldStart(true, true, true, false, 600_000, 60_000))
    }

    @Test
    fun waitsLongerOverAPausedMovieThanWhileBrowsing() {
        assertEquals(5 * 60_000L, IdlePolicy.delayMs(baseMinutes = 5, paused = false))
        assertEquals(10 * 60_000L, IdlePolicy.delayMs(baseMinutes = 5, paused = true))
        assertEquals("never less than a minute", 60_000L, IdlePolicy.delayMs(baseMinutes = 0, paused = false))
        assertFalse("a short pause while browsing doesn't start it",
            IdlePolicy.shouldStart(true, true, false, false, idleMs = 90_000, delayMs = IdlePolicy.delayMs(5, false)))
    }

    @Test
    fun waitsLongerInPlacesWherePeopleReadOrPick() {
        assertEquals("Home", 5 * 60_000L, IdlePolicy.delayMs(5, emptySet()))
        assertEquals("details page", 7 * 60_000L, IdlePolicy.delayMs(5, setOf("details")))
        assertEquals("Search", 10 * 60_000L, IdlePolicy.delayMs(5, setOf("search")))
        assertEquals("Settings", 10 * 60_000L, IdlePolicy.delayMs(5, setOf("settings")))
        assertEquals("paused movie", 10 * 60_000L, IdlePolicy.delayMs(5, setOf("player")))
        assertEquals("the longest place wins during a screen change", 10 * 60_000L,
            IdlePolicy.delayMs(5, setOf("details", "player")))
        assertEquals("the chosen delay scales every place", 21 * 60_000L, IdlePolicy.delayMs(15, setOf("details")))
    }

    @Test
    fun aNewPlayerKeepsItsHoldWhenTheOldOneLeaves() {
        // Auto-next: the next episode's player comes in before the old one leaves.
        val holds = Holds()
        val oldPlayer = Any()
        val newPlayer = Any()
        holds.add(oldPlayer, "player")
        holds.add(newPlayer, "player")
        assertTrue(holds.remove(oldPlayer))
        assertFalse("the next episode still holds the screen saver back", holds.isEmpty())
        assertEquals(setOf("player"), holds.tags())
        assertFalse("removing twice is harmless", holds.remove(oldPlayer))
        assertTrue(holds.remove(newPlayer))
        assertTrue(holds.isEmpty())
    }

    @Test
    fun startAfterChoicesAreMinutes() {
        assertEquals(5, ScreensaverSettings.DEFAULT_DELAY_MIN)
        assertTrue(ScreensaverSettings.DEFAULT_DELAY_MIN in ScreensaverSettings.DELAYS_MIN)
        assertEquals("10 minutes", ScreensaverSettings.delayLabel(10))
    }

    @Test
    fun badgeSaysWhatKindOfSlideItIs() {
        assertEquals("NEW ON HOMEFLIX", SaverText.badge(slide("a", true)))
        assertEquals("COMING SOON", SaverText.badge(slide("b", true, SaverSlide.KIND_COMING_SOON)))
        assertEquals("NEW SEASON", SaverText.badge(SaverSlide(kind = SaverSlide.KIND_COMING_SOON, mediaType = "tv", releaseLabel = "Season 3")))
        assertEquals("COMING SOON", SaverText.badge(SaverSlide(kind = SaverSlide.KIND_COMING_SOON, mediaType = "tv", releaseLabel = "New Series")))
    }

    @Test
    fun comingSoonSaysWhen() {
        val now = utc(2026, Calendar.DECEMBER, 11)
        assertEquals("In 12 days", SaverText.whenLine(SaverSlide(kind = SaverSlide.KIND_COMING_SOON, daysUntil = 12), now))
        assertEquals("Season 3 · Tomorrow", SaverText.whenLine(
            SaverSlide(kind = SaverSlide.KIND_COMING_SOON, mediaType = "tv", releaseLabel = "Season 3", daysUntil = 1), now))
        assertEquals("March 2027", SaverText.whenLine(
            SaverSlide(kind = SaverSlide.KIND_COMING_SOON, releaseDate = "2027-03-01", daysUntil = 80), now))
        assertEquals("March 26", SaverText.whenLine(
            SaverSlide(kind = SaverSlide.KIND_COMING_SOON, releaseDate = "2027-03-26", daysUntil = 80), utc(2027, Calendar.JANUARY, 5)))
    }

    @Test
    fun newArrivalsSayWhenTheyWereAdded() {
        val now = utc(2026, Calendar.DECEMBER, 11)
        assertEquals("Added today", SaverText.addedLine("2026-12-11T08:00:00Z", now))
        assertEquals("Added yesterday", SaverText.addedLine("2026-12-10T23:00:00Z", now))
        assertEquals("Added 4 days ago", SaverText.addedLine("2026-12-07T12:00:00Z", now))
        assertEquals("Recently added", SaverText.addedLine("2026-10-01T00:00:00Z", now))
        assertEquals("Recently added", SaverText.addedLine(null, now))
        assertEquals("over New Year", "Added yesterday",
            SaverText.addedLine("2026-12-31T20:00:00Z", utc(2027, Calendar.JANUARY, 1, 5)))
    }

    @Test
    fun metaLineLeavesOutWhatIsUnknown() {
        val s = SaverSlide(year = 2026, genres = listOf("Action", "Sci-Fi", "Drama"), rating = 7.84, certification = "PG-13")
        assertEquals("2026 · Action · Sci-Fi · ★ 7.8 · PG-13", SaverText.meta(s))
        assertEquals("", SaverText.meta(SaverSlide()))
        assertEquals("Tagline", SaverText.blurb(SaverSlide(tagline = " Tagline ", overview = "Overview")))
        assertEquals("Overview", SaverText.blurb(SaverSlide(tagline = "", overview = "Overview")))
    }

    @Test
    fun tagsPlayWhatItIsThenWhatsOnThenWhatsNext() {
        val now = utc(2026, Calendar.DECEMBER, 11)
        val coming = SaverSlide(key = "u1", kind = SaverSlide.KIND_COMING_SOON, title = "Atlas Falls", daysUntil = 12,
            videoUrl = "/v/u1", genres = listOf("Drama"))
        val next = SaverSlide(key = "n1", title = "Glass Orchard", rating = 8.14, genres = listOf("Thriller", "Drama"), addedAt = "2026-12-10T08:00:00Z")
        val tags = SaverText.tags(coming, next, now = now)
        assertEquals(listOf("COMING SOON", "NOW PLAYING", "ARRIVING", "GENRE", "UP NEXT"), tags.map { it.label })
        assertEquals("Trailer · Atlas Falls", tags[1].text)
        assertEquals("In 12 days", tags[2].text)
        assertEquals("Glass Orchard", tags.last().text)

        val added = SaverText.tags(next, coming, now = now)
        assertEquals(listOf("NEW ON HOMEFLIX", "ON HOMEFLIX", "TOP RATED", "UP NEXT"), added.map { it.label })
        assertEquals("Added yesterday", added[1].text)
        assertEquals("★ 8.1 · Thriller", added[2].text)

        assertFalse("no 'now playing' when the box can't play clips",
            SaverText.tags(coming, null, withVideo = false, now = now).any { it.label == "NOW PLAYING" })
        assertFalse("no 'up next' for the same slide", SaverText.tags(coming, coming, now = now).any { it.label == "UP NEXT" })
    }

    @Test
    fun serverRelativeUrlsBecomeAbsolute() {
        val s = SaverSlide(posterUrl = "/api/posters/1", backdropUrl = "https://image.tmdb.org/t/p/w1280/x.jpg", logoUrl = " ", videoUrl = "api/preview-clips/1")
            .resolved("http://192.168.0.109:8252/")
        assertEquals("http://192.168.0.109:8252/api/posters/1", s.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/x.jpg", s.backdropUrl)
        assertNull(s.logoUrl)
        assertEquals("http://192.168.0.109:8252/api/preview-clips/1", s.videoUrl)
    }

    @Test
    fun fallbackMixMatchesTheServer() {
        val mixed = ScreensaverRepository.mix(
            arrivals = listOf(slide("n1", false), slide("n2", true), slide("n2", true)),
            upcoming = listOf(slide("u1", true, SaverSlide.KIND_COMING_SOON)),
            limit = 10
        )
        assertEquals(listOf("n2", "u1", "n1"), mixed.map { it.key })
        assertEquals(2, ScreensaverRepository.mix(mixed, emptyList(), 2).size)
    }

    @Test
    fun trailersPlayAHighlightPastTheStudioCards() {
        assertEquals(12.0 to 30.0, ScreensaverRepository.highlight(150.0))
        assertEquals(6.0 to 30.0, ScreensaverRepository.highlight(50.0))
        assertEquals(0.0 to 0.0, ScreensaverRepository.highlight(25.0))
        assertEquals(0.0 to 0.0, ScreensaverRepository.highlight(0.0))
    }
}
