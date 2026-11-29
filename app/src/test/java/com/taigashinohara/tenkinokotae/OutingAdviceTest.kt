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
        assertEquals("帰り：22時ごろ、雨傘は不要", advice.returnLine)
    }

    @Test fun activeOutingUsesRainBetweenNowAndReturnEvenWhenTheFinalHoursAreDry() {
        val forecast = Forecast(listOf(day { if (it.hour == 16) it.copy(precip = 1.0) else it }))
        val beforeRain = outingAdvice(forecast, date, now = date.atTime(14, 45))
        assertTrue(beforeRain.remainingTrip)
        assertEquals(Rules.UmbrellaLevel.NEED, beforeRain.umbrella?.level)
        assertEquals("16時ごろに雨の可能性", beforeRain.umbrella?.note)
        assertEquals("帰り：今から22時の帰宅まで、雨傘が必要", beforeRain.returnLine)

        val duringRain = outingAdvice(forecast, date, now = date.atTime(16, 59))
        assertEquals("今の時間帯に雨の可能性", duringRain.umbrella?.note)
        val afterRain = outingAdvice(forecast, date, now = date.atTime(17, 0))
        assertEquals(Rules.UmbrellaLevel.NONE, afterRain.umbrella?.level)
        assertTrue(afterRain.umbrella!!.note.contains("今から22時まで"))
        assertEquals("帰り：今から22時の帰宅まで、雨傘は不要", afterRain.returnLine)
    }

    @Test fun missingRainInRemainingHoursIsUnknownEvenWhenReturnIsColdAndDry() {
        val forecast = Forecast(listOf(day {
            when (it.hour) {
                16 -> it.copy(precip = Double.NaN)
                22 -> it.copy(apparent = 12.0)
                else -> it
            }
        }))
        val incomplete = outingAdvice(forecast, date, now = date.atTime(15, 45))
        assertNull(incomplete.umbrella)
        assertTrue(incomplete.returnLine.contains("傘は未判定"))
        assertTrue(incomplete.returnLine.contains("羽織り"))
        val complete = outingAdvice(forecast, date, now = date.atTime(17, 0))
        assertEquals(Rules.UmbrellaLevel.NONE, complete.umbrella?.level)
        assertTrue(complete.returnLine.contains("雨傘は不要"))
        assertTrue(complete.returnLine.contains("羽織り"))
    }

    @Test fun knownRainProbabilityDuringReturnCanWarnDespiteMissingHoursAndAmounts() {
        fun fromProbability(probability: Int): OutingAdvice {
            val forecast = Forecast(listOf(day(times = 21..22) {
                if (it.hour == 22) it.copy(precip = Double.NaN, precipProb = probability) else it
            }))
            return outingAdvice(forecast, date, now = date.atTime(20, 15))
        }
        val folding = fromProbability(30)
        assertEquals(Rules.UmbrellaLevel.FOLDING, folding.umbrella?.level)
        assertEquals("22時ごろに雨の可能性", folding.umbrella?.note)
        assertTrue(folding.returnLine.contains("折りたたみ傘"))
        val need = fromProbability(50)
        assertEquals(Rules.UmbrellaLevel.NEED, need.umbrella?.level)
        assertTrue(need.returnLine.contains("雨傘が必要"))
        val unknown = fromProbability(29)
        assertNull(unknown.umbrella)
        assertTrue(unknown.returnLine.contains("傘は未判定"))
    }

    @Test fun missingHourlySampleInsideRemainingIntervalPreventsDryConclusion() {
        val partial = day().let { it.copy(hours = it.hours.filter { hour -> hour.hour != 16 }) }
        val forecast = Forecast(listOf(partial))
        assertNull(outingAdvice(forecast, date, now = date.atTime(15, 1)).umbrella)
        assertEquals(Rules.UmbrellaLevel.NONE, outingAdvice(forecast, date, now = date.atTime(17, 0)).umbrella?.level)
    }

    @Test fun overnightActiveIntervalUsesTheCalendarDayOnEachSideOfMidnight() {
        val tomorrow = date.plusDays(1)
        val first = day { if (it.hour == 22 || it.hour == 2) it.copy(precip = 2.0) else it }
        val next = day(tomorrow) { if (it.hour == 1) it.copy(precip = 0.2) else it }
        val forecast = Forecast(listOf(first, next))
        val hours = OutingHours(22, 2)
        val tonight = outingAdvice(forecast, date, hours, now = date.atTime(23, 30))
        assertEquals(Rules.UmbrellaLevel.FOLDING, tonight.umbrella?.level)
        assertTrue(tonight.umbrella!!.note.contains("翌1時"))
        assertTrue(tonight.returnLine.contains("今から翌2時"))
        val afterMidnight = outingAdvice(forecast, date, hours, now = tomorrow.atStartOfDay())
        assertTrue(afterMidnight.remainingTrip)
        assertEquals("1時ごろに雨の可能性", afterMidnight.umbrella?.note)
        assertEquals("帰り：今から2時の帰宅まで、折りたたみ傘を", afterMidnight.returnLine)
        val arrived = outingAdvice(forecast, date, hours, now = tomorrow.atTime(2, 0))
        assertFalse(arrived.remainingTrip)
        assertEquals("帰り：2時で外出時間は終了", arrived.returnLine)
        assertEquals(Rules.UmbrellaLevel.NEED, arrived.umbrella?.level)
    }

    @Test fun anOvernightReturnDropsEarlierDaytimeUvAndRetainsMissingUvAsUnknown() {
        val tomorrow = date.plusDays(1)
        val first = day { if (it.hour == 14) it.copy(uv = 9.0) else it }
        val next = day(tomorrow)
        val hours = OutingHours(13, 2)
        val forecast = Forecast(listOf(first, next))
        val planned = outingAdvice(forecast, date, hours, now = date.atTime(12, 0))
        assertEquals(9.0, planned.uvMax!!, 0.001)
        val returning = outingAdvice(forecast, date, hours, now = tomorrow.atTime(1, 30))
        assertEquals(0.0, returning.uvMax!!, 0.001)
        assertEquals("日焼け止めは不要", returning.sunscreen?.title)

        val incomplete = Forecast(listOf(first, next.copy(hours = next.hours.filter { it.hour != 2 })))
        val gap = outingAdvice(incomplete, date, hours, now = tomorrow.atTime(1, 30))
        assertNull(gap.uvMax)
        assertNull(gap.sunscreen)
    }

    @Test fun onlyActiveTripGetsCurrentTimeWording() {
        val next = date.plusDays(1)
        val forecast = Forecast(listOf(day(), day(next)))
        assertFalse(outingAdvice(forecast, date, now = date.atTime(6, 59)).remainingTrip)
        assertTrue(outingAdvice(forecast, date, now = date.atTime(7, 0)).remainingTrip)
        assertTrue(outingAdvice(forecast, date, now = date.atTime(21, 59)).remainingTrip)
        val justFinished = outingAdvice(forecast, date, now = date.atTime(22, 0))
        assertFalse(justFinished.remainingTrip)
        assertEquals("帰り：22時で外出時間は終了", justFinished.returnLine)
        val future = outingAdvice(forecast, next, now = date.atTime(18, 0))
        assertFalse(future.remainingTrip)
        assertEquals("帰り：22時ごろ、雨傘は不要", future.returnLine)
        val past = outingAdvice(forecast, date, now = next.atTime(18, 0))
        assertFalse(past.remainingTrip)
        assertEquals("帰り：11月29日22時で外出時間は終了", past.returnLine)
    }

    @Test fun earlyMorningLowOutsideTheOutingDoesNotBecomeANightWarning() {
        val forecast = Forecast(listOf(day { if (it.hour == 4) it.copy(apparent = 7.0) else it }))
        assertNull(outingAdvice(forecast, date).layerNote)
        val coldDeparture = outingAdvice(forecast, date, OutingHours(4, 12))
        assertTrue(coldDeparture.layerNote!!.contains("出発時"))
        assertFalse(coldDeparture.returnLine.contains("羽織り"))
        val afterDeparture = outingAdvice(forecast, date, OutingHours(4, 12), now = date.atTime(4, 1))
        assertNull(afterDeparture.layerNote)
    }

    @Test fun coldAtReturnDoesSuggestALayer() {
        val forecast = Forecast(listOf(day { if (it.hour >= 20) it.copy(apparent = 14.0) else it }))
        val advice = outingAdvice(forecast, date)
        assertTrue(advice.layerNote!!.contains("帰るころ"))
        assertTrue(advice.returnLine.contains("羽織り"))
        val afterReturn = outingAdvice(forecast, date, now = date.atTime(22, 15))
        assertNull(afterReturn.layerNote)
        assertEquals("帰り：22時で外出時間は終了", afterReturn.returnLine)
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
        assertTrue(missingNextDay.returnLine.contains("未判定"))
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
        assertEquals("今日とほぼ同じ体感", advice.comparisonPhrase)
        assertNotNull(advice.coverageNote)
    }

    @Test fun oneHourTripDoesNotCoverTheRestOfTheDay() {
        val forecast = Forecast(listOf(day { if (it.hour == 12) it.copy(uv = 9.0) else it }))
        assertEquals("7時〜7時", OutingHours(7, 7).label)
        assertEquals(1, outingAdvice(forecast, date, OutingHours(7, 7)).hours.size)
        assertEquals(0.0, outingAdvice(forecast, date, OutingHours(7, 7)).uvMax!!, 0.001)
    }
}
