package com.taigashinohara.tenkinokotae

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class OutingAdviceTest {
    private val date = LocalDate.of(2026, 11, 29)

    private fun day(
        date: LocalDate = this.date,
        times: IntRange = 0..23,
        change: (HourEntry) -> HourEntry = { it }
    ): DayForecast {
        val hours = times.map { hour ->
            change(HourEntry(hour, 23.0, 23.0, 0, 0.0, 0, 1013.0, 2.0, 50, 0.0))
        }
        return DayForecast(date.toString(), hours, 23.0, 23.0, 23.0, 0.0, "", "")
    }

    @Test fun rainAtTwentyAgreesWithReturnAndAnEarlierReturnAvoidsIt() {
        val forecast = Forecast(listOf(day { if (it.hour == 20) it.copy(precip = 1.3) else it }))
        val late = outingAdvice(forecast, date)
        assertEquals(Rules.UmbrellaLevel.NEED, late.umbrella?.level)
        assertTrue(late.returnLine.contains("20時"))
        assertTrue(late.returnLine.contains("傘"))
        val early = outingAdvice(forecast, date, OutingHours(7, 17))
        assertEquals(Rules.UmbrellaLevel.NONE, early.umbrella?.level)
    }

    @Test fun dryReturnDoesNotPromiseThatTheEntireOutingIsDry() {
        val forecast = Forecast(listOf(day { if (it.hour == 19) it.copy(precip = 1.3) else it }))
        val advice = outingAdvice(forecast, date)
        assertEquals(Rules.UmbrellaLevel.NEED, advice.umbrella?.level)
        assertEquals("帰り：22時ごろの雨の心配は小さめ", advice.returnLine)
    }

    @Test fun earlyMorningLowOutsideTheOutingDoesNotBecomeANightWarning() {
        val forecast = Forecast(listOf(day { if (it.hour == 4) it.copy(apparent = 7.0) else it }))
        assertNull(outingAdvice(forecast, date).layerNote)
        val coldDeparture = outingAdvice(forecast, date, OutingHours(4, 12))
        assertTrue(coldDeparture.layerNote!!.contains("出発時"))
        assertFalse(coldDeparture.returnLine.contains("羽織り"))
    }

    @Test fun coldAtReturnDoesSuggestALayer() {
        val forecast = Forecast(listOf(day { if (it.hour >= 20) it.copy(apparent = 14.0) else it }))
        val advice = outingAdvice(forecast, date)
        assertTrue(advice.layerNote!!.contains("帰るころ"))
        assertTrue(advice.returnLine.contains("羽織り"))
    }

    @Test fun aStillHotEveningDoesNotCallForAnExtraLayer() {
        val forecast = Forecast(listOf(day { it.copy(apparent = if (it.hour < 18) 35.0 else 29.0) }))
        assertNull(outingAdvice(forecast, date).layerNote)
    }

    @Test fun overnightUsesActualFollowingDateForRainClothingAndUv() {
        val first = day { if (it.hour == 1) it.copy(uv = 10.0) else it }
        val next = day(date.plusDays(1)) { it.copy(apparent = 7.0, precip = 1.5) }
        val advice = outingAdvice(Forecast(listOf(first, next)), date, OutingHours(22, 2))
        assertEquals(listOf(22, 23, 0, 1, 2), advice.hours.map { it.hour })
        assertEquals(Rules.UmbrellaLevel.NEED, advice.umbrella?.level)
        assertTrue(advice.umbrella!!.note.contains("翌0時"))
        assertEquals(0.0, advice.uvMax!!, 0.001)
        assertEquals(3, advice.clothing?.rank)
        assertNotNull(advice.layerNote)
    }

    @Test fun missingHoursOrValuesNeverProduceAnAllClear() {
        val noNight = Forecast(listOf(day()))
        val missingNextDay = outingAdvice(noNight, date, OutingHours(22, 2))
        assertNull(missingNextDay.umbrella)
        assertNull(missingNextDay.sunscreen)
        assertNotNull(missingNextDay.coverageNote)
        assertTrue(missingNextDay.returnLine.contains("未取得"))
        val empty = outingAdvice(noNight, date.plusDays(1))
        assertNull(empty.clothing)
        assertNull(empty.umbrella)
        assertNull(empty.sunscreen)
        val gaps = Forecast(listOf(day { it.copy(uv = Double.NaN, precip = Double.NaN, apparent = Double.NaN) }))
        val advice = outingAdvice(gaps, date)
        assertNull(advice.sunscreen)
        assertNull(advice.umbrella)
        assertNull(advice.clothing)
    }

    @Test fun comparisonUsesOnlyMatchingOutingHours() {
        val previous = day(date.minusDays(1)) { it.copy(apparent = it.hour.toDouble()) }
        val partial = day(times = 17..22) { it.copy(apparent = it.hour.toDouble()) }
        val advice = outingAdvice(Forecast(listOf(previous, partial)), date, base = "今日")
        assertTrue(advice.conclusion.startsWith("今日とほぼ同じ体感"))
        assertNotNull(advice.coverageNote)
    }

    @Test fun oneHourTripDoesNotCoverTheRestOfTheDay() {
        val forecast = Forecast(listOf(day { if (it.hour == 12) it.copy(uv = 9.0) else it }))
        assertEquals("7時〜7時", OutingHours(7, 7).label)
        assertEquals(1, outingAdvice(forecast, date, OutingHours(7, 7)).hours.size)
        assertEquals(0.0, outingAdvice(forecast, date, OutingHours(7, 7)).uvMax!!, 0.001)
    }
}
