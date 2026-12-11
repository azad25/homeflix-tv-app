package com.homeflix.tv.util

import com.homeflix.tv.data.remote.dto.ApiDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiDatesTest {
    private fun iso(s: String) = java.time.Instant.parse(s).toEpochMilli()

    @Test
    fun readsTheFormatsTheServerSends() {
        assertEquals(iso("2026-03-14T00:00:00Z"), ApiDates.parse("2026-03-14")?.time)
        assertEquals(iso("2026-03-14T00:00:00Z"), ApiDates.parse("2026-03-14T00:00:00Z")?.time)
        assertEquals(iso("2026-11-03T21:42:35Z"), ApiDates.parse("2026-11-03T21:42:35.123456789Z")?.time)
        assertEquals(iso("2026-11-03T15:42:35Z"), ApiDates.parse("2026-11-03T21:42:35+06:00")?.time)
        assertEquals(iso("2026-11-03T15:42:35Z"), ApiDates.parse("2026-11-03 21:42:35+0600")?.time)
    }

    @Test
    fun zeroOrBrokenDatesAreMissing() {
        assertNull(ApiDates.parse("0001-01-01T00:00:00Z"))
        assertNull(ApiDates.parse(""))
        assertNull(ApiDates.parse(null))
        assertNull(ApiDates.parse("soon"))
        assertNull(ApiDates.parse("2026-13-40"))
    }

    @Test
    fun yearIsTheUtcYear() {
        assertEquals(2026, ApiDates.yearOf(ApiDates.parse("2026-01-01")!!))
    }
}
