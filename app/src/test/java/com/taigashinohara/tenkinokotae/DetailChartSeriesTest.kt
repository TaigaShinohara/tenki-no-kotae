package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailChartSeriesTest {
    private fun entry(
        hour: Int, probability: Int? = null,
        amount: Double = Double.NaN, apparent: Double = Double.NaN
    ) = HourEntry(hour, 12.0, apparent, probability, amount, 0, 1013.0, 2.0, 50, 0.0)

    @Test fun mixedProbabilityKeepsZeroUnknownAndRainWithoutTemperatureDistinct() {
        val chart = MainActivity.DetailChartSeries(20..22, listOf(
            entry(20, probability = 0, apparent = 17.0), entry(21, amount = 2.5),
            entry(22, probability = 85)
        ))
        assertEquals(listOf(0.0, null, 85.0), chart.rain.values.toList())
        assertEquals(listOf(20), chart.temperatureRuns.flatten().map { it.hour })
        assertTrue(chart.legend().contains("点線は雨なし"))
        assertTrue(chart.legend().contains("×はデータがない時間"))
        assertTrue(chart.legend(largeType = true).contains("\n点線は雨なし\n×はデータがない時間（21時）"))
        assertTrue(chart.description.contains("20時は0%、21時は未取得、22時は85%"))
    }

    @Test fun absentRowsSplitTemperatureAndKeepTheirPositionAcrossMidnight() {
        val chart = MainActivity.DetailChartSeries(22..27, listOf(
            entry(26, probability = 70, apparent = 10.0), entry(25, probability = 0, apparent = 11.0),
            entry(23, apparent = 12.0)
        ))
        assertEquals(listOf(22, 23, 24, 25, 26, 27), chart.rain.keys.toList())
        assertEquals(listOf(listOf(23), listOf(25, 26)), chart.temperatureRuns.map { run -> run.map { it.hour } })
        assertTrue(chart.description.contains("22時から翌0時は未取得、翌1時は0%、翌2時は70%、翌3時は未取得"))
    }

    @Test fun missingProbabilitiesUseOneAmountScaleAndKeepSmallPositiveAmountsWet() {
        val chart = MainActivity.DetailChartSeries(8..11, listOf(
            entry(8, amount = 0.0), entry(9, amount = 0.02), entry(10, amount = 3.5),
            entry(11, amount = -1.0)
        ))
        assertFalse(chart.probability)
        assertEquals(listOf(0.0, 0.02, 3.5, null), chart.rain.values.toList())
        assertTrue(chart.legend().contains("棒は雨の量"))
        assertTrue(chart.description.contains("8時は0 mm、9時は0.1 mm未満、10時は3.5 mm、11時は未取得"))
        assertTrue(chart.description.contains("体感温度は全時間未取得"))
    }

    @Test fun entirelyUnknownAndSingleSlotAreExplicit() {
        val none = MainActivity.DetailChartSeries(1..1, emptyList())
        assertNull(none.peakRain)
        assertTrue(none.legend().contains("雨のデータは、どの時間もありません"))
        assertFalse(none.legend().contains("mm"))
        val measured = MainActivity.DetailChartSeries(24..24, listOf(entry(24, probability = 0)))
        assertTrue(measured.description.contains("翌0時は0%"))
        assertFalse(measured.legend().contains("×"))
        assertEquals(24 to 0.0, measured.peakRain)
    }

    @Test fun longVariableDayHasShortSummaryAndPointsToHourlyDetails() {
        val chart = MainActivity.DetailChartSeries(0..23, (1..23).map { entry(it, probability = it) })
        assertTrue(chart.description.contains("23時に最大23%、未取得は1時間"))
        assertTrue(chart.description.contains("時間別の予報"))
        assertTrue(chart.description.length < 150)
    }
}
