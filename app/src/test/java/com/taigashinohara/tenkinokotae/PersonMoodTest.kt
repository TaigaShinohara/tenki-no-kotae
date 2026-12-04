package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PersonMoodTest {
    private val none = Rules.UmbrellaLevel.NONE
    private val need = Rules.UmbrellaLevel.NEED

    private fun of(
        pressure: Boolean = false, wind: Double? = 2.0, umbrella: Rules.UmbrellaLevel? = none,
        diff: Double? = 0.0, rank: Int? = 2
    ) = PersonMood.of(pressure, wind, umbrella, diff, rank)

    @Test fun onlyTheStrongestStateWins() {
        assertEquals(PersonMood.PRESSURE, of(true, 15.0, need, -8.0, 6))
        assertEquals(PersonMood.WIND, of(wind = 10.0, umbrella = need, diff = -8.0, rank = 6))
        assertEquals(PersonMood.RAIN, of(umbrella = need, diff = -8.0, rank = 6))
        assertEquals(PersonMood.COLDER, of(diff = -8.0, rank = 6))
        assertEquals(PersonMood.WARMER, of(diff = 8.0, rank = 0))
        assertEquals(PersonMood.HOT, of(rank = 0))
        assertEquals(PersonMood.FREEZING, of(rank = 5))
        assertEquals(PersonMood.FREEZING, of(rank = 6))
        assertEquals(PersonMood.NONE, of(wind = 9.9, rank = 4))
        assertEquals(PersonMood.NONE, of(umbrella = Rules.UmbrellaLevel.FOLDING))
    }

    /** The picture changes exactly where the headline's wording says 「ぐっと」 or more. */
    @Test fun dayOverDayStateFollowsTheHeadlineWording() {
        for (tenths in -150..150) {
            val diff = tenths / 10.0
            val phrase = Rules.diffWord(diff).phrase
            val big = "ぐっと" in phrase || "別世界" in phrase
            val expected = when {
                big && diff < 0 -> PersonMood.COLDER
                big -> PersonMood.WARMER
                else -> PersonMood.NONE
            }
            assertEquals("$diff", expected, of(diff = diff))
        }
    }

    @Test fun missingForecastsNeverTrigger() {
        assertEquals(PersonMood.NONE, of(wind = null, umbrella = null, diff = null, rank = null))
    }

    private val today = LocalDate.of(2026, 12, 4)

    private fun day(date: LocalDate, apparent: Double, wind: Double = 2.0, drop: Double = 0.0) =
        DayForecast(date.toString(), (0..23).map {
            HourEntry(hour = it, temp = apparent, apparent = apparent, precip = 0.0, precipProb = 0,
                weatherCode = 0, pressure = if (it < 12) 1015.0 else 1015.0 - drop, humidity = 60,
                wind = if (it == 3) 20.0 else wind, uv = 1.0)
        }, apparent, apparent, apparent, 1.0, "", "")

    /** Same date and outing hours as the text answers; wind outside the outing does not count. */
    @Test fun specUsesTheOutingTheTextAnswersUse() {
        val hours = OutingHours(7, 22)
        fun spec(forecast: Forecast, sensitivity: Int = 1) = outingAdvice(forecast, today, hours)
            .moodSpec(Rules.pressure(forecast.displayDay(today, hours)!!, sensitivity))!!
        val yesterday = day(today.minusDays(1), 18.0)
        assertEquals(PersonMood.NONE, spec(Forecast(listOf(yesterday, day(today, 18.0)))).mood)
        assertEquals(PersonMood.COLDER, spec(Forecast(listOf(yesterday, day(today, 12.0)))).mood)
        assertEquals(PersonMood.NONE, spec(Forecast(listOf(day(today, 12.0)))).mood)
        assertEquals(PersonMood.WIND, spec(Forecast(listOf(yesterday, day(today, 18.0, wind = 10.0)))).mood)
        val falling = Forecast(listOf(yesterday, day(today, 18.0, wind = 10.0, drop = 4.0)))
        assertEquals(PersonMood.PRESSURE, spec(falling).mood)
        assertEquals(PersonMood.WIND, spec(falling, sensitivity = 0).mood)
    }
}
