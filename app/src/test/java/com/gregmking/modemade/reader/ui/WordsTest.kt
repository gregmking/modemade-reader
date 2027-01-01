package com.gregmking.modemade.reader.ui

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WordsTest {
    private val zone = ZoneId.systemDefault()
    private val now = ZonedDateTime.of(2027, 1, 1, 9, 0, 0, 0, zone)
    private fun words(at: ZonedDateTime) = timeWords(RuntimeEnvironment.getApplication(), at.toInstant().toEpochMilli(), now.toInstant().toEpochMilli(), zone)

    @Test fun `says when, as people do`() {
        assertEquals("Just now", words(now.minusSeconds(20)))
        assertEquals("Yesterday", words(now.minusHours(10)))
        assertEquals("Wednesday", words(now.minusDays(2)))
        assertEquals("December 12, 2026", words(now.withYear(2026).withMonth(12).withDayOfMonth(12)))
        assert("2" in words(now.minusHours(2)) && "ago" in words(now.minusHours(2)))
    }

    @Test fun `days start at midnight here`() {
        fun day(at: ZonedDateTime) = dayOf(at.toInstant().toEpochMilli(), now.toInstant().toEpochMilli(), zone)
        assertEquals(listOf(Day.Today, Day.Yesterday, Day.Yesterday, Day.Earlier),
            listOf(now.withHour(0), now.minusHours(10), now.minusDays(1).withHour(0), now.minusDays(2)).map(::day))
    }

    @Test fun `an address is short`() = assertEquals("9to5google.com", plainAddress("https://www.9to5google.com/"))
}
