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

    @Test fun discTracksDepartureThenCurrentHourWhileGearIncludesLaterRain() {
        val hours = OutingHours(9, 19)
        val forecast = Forecast(listOf(day { if (it.hour == 17) it.copy(precip = 1.5) else it }))
        val morning = date.atTime(7, 30)
        assertEquals(9, forecast.discHour(date, hours, morning)?.hour)
        assertEquals(0, forecast.discHour(date, hours, morning)?.discCode())
        assertEquals(Rules.UmbrellaLevel.NEED, outingAdvice(forecast, date, hours, now = morning).umbrella?.level)
        assertEquals(61, forecast.discHour(date, hours, date.atTime(17, 20))?.discCode())
    }

    @Test fun overnightDiscUsesNextDaySnowAndDoesNotInventMissingHours() {
        val tomorrow = date.plusDays(1)
        val hours = OutingHours(20, 4)
        val now = tomorrow.atTime(1, 10)
        val forecast = Forecast(listOf(day(), day(tomorrow, 2..4) { it.copy(weatherCode = 73, precip = 2.0) }))
        val entry = forecast.discHour(date, hours, now)
        assertEquals(2, entry?.hour)
        assertEquals(73, entry?.discCode())
        assertNull(Forecast(listOf(day())).discHour(date, hours, now))
    }

    @Test fun rainAtTwentyAgreesWithReturnAndAnEarlierReturnAvoidsIt() {
        val forecast = Forecast(listOf(day { if (it.hour == 20) it.copy(precip = 1.3) else it }))
        val late = outingAdvice(forecast, date)
        assertEquals(Rules.UmbrellaLevel.NEED, late.umbrella?.level)
        assertEquals("20時ごろ雨", late.umbrella?.note)
        assertNull(late.returnContrast)
        val early = outingAdvice(forecast, date, OutingHours(7, 17))
        assertEquals(Rules.UmbrellaLevel.NONE, early.umbrella?.level)
    }

    @Test fun repeatedMinimalAmountsAtLowProbabilitySuggestPackingAFoldingUmbrella() {
        fun morning(change: (HourEntry) -> HourEntry = { it }) = outingAdvice(Forecast(listOf(day {
            if (it.hour in 8..9) change(it.copy(weatherCode = 51, precip = 0.1, precipProb = if (it.hour == 8) 0 else 2))
            else it
        })), date)
        val answer = morning().umbrella!!
        assertEquals(Rules.UmbrellaLevel.FOLDING, answer.level)
        assertEquals("8〜9時ごろ小雨かも", answer.note)
        val trace = morning().decisionEntries.filter { it.precip > 0 }
        assertEquals(Rules.UmbrellaLevel.NEED, Rules.umbrella(trace, expectedHours = 3).level)
        assertEquals(Rules.UmbrellaLevel.NEED, Rules.umbrella(List(10) { trace.first().copy(hour = it) }).level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(precipProb = 50) }.umbrella?.level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(precip = 0.6) }.umbrella?.level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(weatherCode = 71) }.umbrella?.level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(weatherCode = 95) }.umbrella?.level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(wind = 10.0) }.umbrella?.level)
        assertEquals(Rules.UmbrellaLevel.NEED, morning { it.copy(precipProb = null) }.umbrella?.level)
    }

    @Test fun dryReturnDoesNotPromiseThatTheEntireOutingIsDry() {
        val forecast = Forecast(listOf(day { if (it.hour == 19) it.copy(precip = 1.3) else it }))
        val advice = outingAdvice(forecast, date)
        assertEquals(Rules.UmbrellaLevel.NEED, advice.umbrella?.level)
        assertEquals("22時の帰りは雨の心配少なめ", advice.returnContrast)
    }

    @Test fun activeOutingUsesRainBetweenNowAndReturnEvenWhenTheFinalHoursAreDry() {
        val forecast = Forecast(listOf(day { if (it.hour == 16) it.copy(precip = 1.0) else it }))
        val beforeRain = outingAdvice(forecast, date, now = date.atTime(14, 45))
        assertTrue(beforeRain.remainingTrip)
        assertEquals(Rules.UmbrellaLevel.NEED, beforeRain.umbrella?.level)
        assertEquals("16時ごろ雨", beforeRain.umbrella?.note)
        assertEquals("今〜22時", beforeRain.decisionWindow)
        assertNull(beforeRain.returnContrast)

        val duringRain = outingAdvice(forecast, date, now = date.atTime(16, 59))
        assertEquals("今の時間帯に雨", duringRain.umbrella?.note)
        val afterRain = outingAdvice(forecast, date, now = date.atTime(17, 0))
        assertEquals(Rules.UmbrellaLevel.NONE, afterRain.umbrella?.level)
        assertTrue(afterRain.umbrella!!.note.contains("今から22時まで"))
        assertNull(afterRain.returnContrast)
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
        assertNull(incomplete.returnContrast)
        assertEquals("帰るころは冷える。上着を持って", incomplete.layerNote)
        val complete = outingAdvice(forecast, date, now = date.atTime(17, 0))
        assertEquals(Rules.UmbrellaLevel.NONE, complete.umbrella?.level)
        assertEquals("帰るころは冷える。上着を持って", complete.layerNote)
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
        assertEquals("22時ごろ雨かも", folding.umbrella?.note)
        val need = fromProbability(50)
        assertEquals(Rules.UmbrellaLevel.NEED, need.umbrella?.level)
        val unknown = fromProbability(29)
        assertNull(unknown.umbrella)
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
        assertEquals("今〜翌2時", tonight.decisionWindow)
        val afterMidnight = outingAdvice(forecast, date, hours, now = tomorrow.atStartOfDay())
        assertTrue(afterMidnight.remainingTrip)
        assertEquals("1時ごろ雨かも", afterMidnight.umbrella?.note)
        assertEquals("今〜2時", afterMidnight.decisionWindow)
        val arrived = outingAdvice(forecast, date, hours, now = tomorrow.atTime(2, 0))
        assertFalse(arrived.remainingTrip)
        assertEquals("2時で外出時間は終了", arrived.returnContrast)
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
        assertEquals("22時で外出時間は終了", justFinished.returnContrast)
        val future = outingAdvice(forecast, next, now = date.atTime(18, 0))
        assertFalse(future.remainingTrip)
        assertNull(future.returnContrast)
        val past = outingAdvice(forecast, date, now = next.atTime(18, 0))
        assertFalse(past.remainingTrip)
        assertEquals("11月29日22時で外出時間は終了", past.returnContrast)
    }

    @Test fun earlyMorningLowOutsideTheOutingDoesNotBecomeANightWarning() {
        val forecast = Forecast(listOf(day { if (it.hour == 4) it.copy(apparent = 7.0) else it }))
        assertNull(outingAdvice(forecast, date).layerNote)
        val coldDeparture = outingAdvice(forecast, date, OutingHours(4, 12))
        assertEquals("出発時は冷える。上着を足して", coldDeparture.layerNote)
        val afterDeparture = outingAdvice(forecast, date, OutingHours(4, 12), now = date.atTime(4, 1))
        assertNull(afterDeparture.layerNote)
    }

    @Test fun coldAtReturnDoesSuggestALayer() {
        val forecast = Forecast(listOf(day { if (it.hour >= 20) it.copy(apparent = 14.0) else it }))
        val advice = outingAdvice(forecast, date)
        assertTrue(advice.layerNote!!.contains("帰るころ"))
        val afterReturn = outingAdvice(forecast, date, now = date.atTime(22, 15))
        assertNull(afterReturn.layerNote)
        assertEquals("22時で外出時間は終了", afterReturn.returnContrast)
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
        assertTrue(missingNextDay.returnContrast!!.contains("雨の予報が不足"))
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
        assertEquals("今日とほぼ同じ体感", advice.comparisonPhrase)
        // v0.1.46: the headline reads the same comparison as a number.
        assertEquals(0.0, advice.comparisonDiff!!, 0.001)
        assertNotNull(advice.coverageNote)
    }

    @Test fun lateClothingComparisonAndLayersUseOnlyTheRemainingHours() {
        // Sixteen outing hours average 21.4°C, but the three remaining hours average 10°C.
        val today = day { hour ->
            val feel = if (hour.hour < 20) 24.0 else (31 - hour.hour).toDouble()
            hour.copy(apparent = feel, wind = if (hour.hour == 8) 12.0 else 2.0,
                weatherCode = if (hour.hour == 8) 71 else 0, humidity = if (hour.hour < 20) 90 else 20)
        }
        val yesterday = day(date.minusDays(1)) { it.copy(apparent = if (it.hour < 20) 15.0 else 20.0) }
        val forecast = Forecast(listOf(yesterday, today))
        val evening = outingAdvice(forecast, date, now = date.atTime(20, 42))
        assertEquals(21.4, evening.hours.map { it.apparent }.average(), 0.05)
        assertEquals(listOf(11.0, 10.0, 9.0), evening.decisionEntries.map { it.apparent })
        assertEquals(Rules.clothing(10.0, 2.0, 0), evening.clothing)
        assertEquals(Rules.diffWord(-10.0, "昨日").phrase, evening.comparisonPhrase)
        assertNull(evening.layerNote)
        assertFalse(evening.clothingPartial)
        assertEquals(PersonHead.NONE, evening.personSpec()?.head)
        assertEquals(Rules.clothing(10.0, 2.0, 1), outingAdvice(forecast, date, feelOffset = 1,
            now = date.atTime(20, 42)).clothing)
        val windy = today.copy(hours = today.hours.map { if (it.hour == 22) it.copy(wind = 12.0) else it })
        assertEquals(Rules.clothing(10.0, 12.0, -1), outingAdvice(Forecast(listOf(windy)), date,
            feelOffset = -1, now = date.atTime(20, 42)).clothing)
        for (before in listOf(date.atTime(6, 59), date.minusDays(1).atTime(20, 42))) {
            val planned = outingAdvice(forecast, date, now = before)
            assertEquals(planned.hours, planned.decisionEntries)
            assertEquals(Rules.clothing(21.4, 12.0, 0), planned.clothing)
            assertNotNull(planned.layerNote)
        }
    }

    @Test fun remainingClothingAndComparisonFollowMidnightAndReturnBoundary() {
        val yesterday = day(date.minusDays(1))
        val today = day { it.copy(apparent = if (it.hour < 3) 16.0 else 25.0) }
        val tomorrow = day(date.plusDays(1)) { it.copy(apparent = 8.0) }
        val forecast = Forecast(listOf(yesterday, today, tomorrow))
        val hours = OutingHours(22, 2)
        val planned = outingAdvice(forecast, date, hours, now = date.atTime(21, 59))
        val started = outingAdvice(forecast, date, hours, now = date.atTime(22, 0))
        assertEquals(planned.clothing, started.clothing)
        assertEquals(planned.decisionEntries, started.decisionEntries)
        val active = outingAdvice(forecast, date, hours, now = date.plusDays(1).atTime(1, 59))
        assertEquals(listOf(1, 2), active.decisionEntries.map { it.hour })
        assertEquals(Rules.clothing(8.0, 2.0, 0), active.clothing)
        assertEquals(Rules.diffWord(-8.0, "昨日").phrase, active.comparisonPhrase)
        val ended = outingAdvice(forecast, date, hours, now = date.plusDays(1).atTime(2, 0))
        assertTrue(ended.finished)
        assertFalse(ended.remainingTrip)
        assertEquals(planned.decisionEntries, ended.decisionEntries)
        assertNull(ended.layerNote)
    }

    @Test fun pastSamplesCannotFillRemainingTemperatureWindOrMissingHours() {
        val now = date.atTime(20, 15)
        for (missingTemperature in listOf(true, false)) {
            fun withGap(from: Int) = Forecast(listOf(day { sample ->
                if (sample.hour < from) sample
                else if (missingTemperature) sample.copy(apparent = Double.NaN)
                else sample.copy(wind = Double.NaN)
            }))
            val unknown = outingAdvice(withGap(20), date, now = now)
            assertNull(unknown.clothing)
            assertNull(unknown.personSpec())
            assertNotNull(unknown.coverageNote)
            val estimate = outingAdvice(withGap(21), date, now = now)
            assertNotNull(estimate.clothing)
            assertTrue(estimate.clothingPartial)
            assertNotNull(estimate.coverageNote)
        }
        val onlyEarlier = outingAdvice(Forecast(listOf(day(times = 7..19))), date, now = now)
        assertTrue(onlyEarlier.hours.isNotEmpty())
        assertTrue(onlyEarlier.decisionEntries.isEmpty())
        assertNull(onlyEarlier.clothing)
        assertNull(onlyEarlier.comparisonPhrase)
        assertNull(onlyEarlier.comparisonDiff)
        assertEquals("帰宅までの予報がまだありません", onlyEarlier.coverageNote)
        val onlyRemaining = outingAdvice(Forecast(listOf(day(times = 20..22))), date, now = now)
        assertNotNull(onlyRemaining.clothing)
        assertFalse(onlyRemaining.clothingPartial)
        assertNull(onlyRemaining.coverageNote)
    }

    @Test fun oneHourTripDoesNotCoverTheRestOfTheDay() {
        val forecast = Forecast(listOf(day { if (it.hour == 12) it.copy(uv = 9.0) else it }))
        assertEquals("7時〜7時", OutingHours(7, 7).label)
        assertEquals(1, outingAdvice(forecast, date, OutingHours(7, 7)).hours.size)
        assertEquals(0.0, outingAdvice(forecast, date, OutingHours(7, 7)).uvMax!!, 0.001)
    }

    private fun rainNote(now: Int? = null, wet: Map<Int, Double>, code: Int = 61, missing: Set<Int> = emptySet()): String? =
        outingAdvice(Forecast(listOf(day {
            it.copy(precip = if (it.hour in missing) Double.NaN else wet[it.hour] ?: 0.0,
                weatherCode = if (it.hour in wet) code else 0)
        })), date, now = now?.let { date.atTime(it, 20) }).umbrella?.note

    @Test fun rainNoteSaysWhenItStartsAndStops() {
        fun hours(range: IntRange) = range.associateWith { 1.0 }
        assertEquals("17〜20時ごろ雨", rainNote(wet = hours(17..20)))
        assertEquals("17時ごろから雨", rainNote(wet = hours(17..23)))
        assertEquals("外出中ずっと雨", rainNote(wet = hours(0..23)))
        assertEquals("帰宅までずっと雨", rainNote(9, hours(0..23)))
        assertEquals("10時ごろまで雨", rainNote(7, hours(5..10)))
        assertEquals("8時ごろから時々雨", rainNote(7, hours(8..9) + hours(15..16)))
        assertEquals("今から時々雨", rainNote(8, hours(8..9) + hours(15..16)))
        assertEquals("14時ごろ雨かも", rainNote(7, mapOf(14 to 0.2)))
        assertEquals("17〜20時ごろ雪", rainNote(wet = hours(17..20), code = 73))
    }

    @Test fun aGapAfterTheRainIsNotReadAsTheRainStopping() {
        val wet = (7..10).associateWith { 1.0 }
        assertEquals("今の時間帯に雨", rainNote(7, wet, missing = setOf(12)))
        assertEquals("8時ごろから雨", rainNote(7, wet - 7, missing = setOf(12)))
    }

    @Test fun coldReturnAsksOnlyForWhatTheOutfitLacks() {
        fun note(day: Double, evening: Double) =
            outingAdvice(Forecast(listOf(day { it.copy(apparent = if (it.hour < 17) day else evening) })), date).layerNote
        assertEquals("帰るころは冷える。羽織りを持って", note(28.0, 18.0))
        assertEquals("帰るころは冷える。上着を持って", note(23.0, 15.0))
        assertEquals("帰るころは冷える。マフラーを持って", note(17.0, 9.0))
        assertEquals("帰るころは冷える。マフラーを持って", note(11.0, 4.0))
        assertEquals("帰るころは冷える。手袋を持って", note(6.0, 0.0))
        // Down and gloves already cover the coldest return.
        assertNull(note(2.0, -8.0))
    }

    @Test fun weatherNotesNameWhatToBring() {
        fun advice(change: (HourEntry) -> HourEntry) = outingAdvice(Forecast(listOf(day(change = change))), date)
        val snow = advice { it.copy(apparent = 0.0, precip = 1.0, weatherCode = 73) }
        assertTrue(snow.snow)
        assertEquals("足元に注意。滑りにくい靴で", snow.weatherNote)
        val storm = advice { it.copy(precip = 2.0, wind = 12.0, weatherCode = 63) }
        assertFalse(storm.snow)
        assertEquals("風も強い。丈夫な傘で", storm.weatherNote)
        assertEquals("体感36℃まで上がる。飲み物を持って", advice { it.copy(apparent = 36.0) }.weatherNote)
        assertNull(advice { it }.weatherNote)
    }

    @Test fun onlyAFullyKnownSteadyDryOutingSaysTheseClothesAreEnough() {
        fun settled(change: (HourEntry) -> HourEntry) = outingAdvice(Forecast(listOf(day(change = change))), date).settled
        assertTrue(settled { it })
        assertFalse(settled { if (it.hour == 20) it.copy(precip = 0.2) else it })
        assertFalse(settled { if (it.hour == 20) it.copy(precip = Double.NaN) else it })
        assertFalse(settled { if (it.hour == 20) it.copy(uv = Double.NaN) else it })
        assertFalse(settled { if (it.hour == 12) it.copy(wind = 11.0) else it })
        assertFalse(settled { if (it.hour == 14) it.copy(apparent = 30.0) else it })
        assertFalse(outingAdvice(Forecast(listOf(day())), date, now = date.atTime(22, 0)).settled)
    }

    @Test fun todaysClothesDoNotDependOnTheAvailabilityOfYesterdaysForecast() {
        val today = day()
        val full = outingAdvice(Forecast(listOf(day(date.minusDays(1)), today)), date)
        val gap = outingAdvice(Forecast(listOf(day(date.minusDays(1), 0..20), today)), date)
        val missing = outingAdvice(Forecast(listOf(today)), date)
        for (advice in listOf(full, gap, missing)) {
            assertEquals(1, advice.clothing?.rank)
            assertEquals("薄手のシャツで", advice.headline(Rules.pressure(today, 1), null, "昨日", "今日").big)
        }
        assertNotNull(full.diffHeadline("昨日"))
        assertNull(missing.diffHeadline("昨日"))
    }
}
