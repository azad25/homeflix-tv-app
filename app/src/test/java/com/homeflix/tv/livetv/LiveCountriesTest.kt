package com.homeflix.tv.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCountriesTest {

    @Test
    fun internationalAndMyChannelsHaveNamesAndIcons() {
        assertEquals("International", LiveCountries.name("INT"))
        assertEquals("🌐", LiveCountries.flag("INT"))
        assertEquals("My Channels", LiveCountries.name("ZZ"))
        assertEquals("📺", LiveCountries.flag("ZZ"))
    }

    @Test
    fun countriesStillUseFlags() {
        assertEquals("Bangladesh", LiveCountries.name("BD"))
        assertEquals("🇧🇩", LiveCountries.flag("BD"))
    }

    @Test
    fun guideListsInternationalAsAGroup() {
        val chs = listOf(
            LiveChannel(id = "a", name = "Al Jazeera", country = "INT", categories = listOf("news"), number = 1),
            LiveChannel(id = "b", name = "Somoy TV", country = "BD", categories = listOf("news"), number = 2)
        )
        val labels = LiveTvController.groups(chs, emptySet()).map { it.title }
        assertTrue(labels.toString(), labels.any { it.contains("International") && it.contains("🌐") })
    }
}
