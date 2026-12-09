package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeHeadlineTest {
    private val calm = Rules.PressureAdvice(
        -1, false, "", "", "", 0.0, 0.0, 1015.0, true, "安定", "", "安定"
    )
    private val low = calm.copy(note = "頭が重くなりやすいかも", headline = "低め")
    private val same = Rules.diffHeadline(0.0)
    private val colder = Rules.diffHeadline(-7.0)

    private fun pick(
        pressure: Rules.PressureAdvice = calm, windy: Boolean = false,
        umbrella: Rules.UmbrellaLevel? = Rules.UmbrellaLevel.NONE,
        diff: Rules.DiffHeadline? = same, parasol: Boolean = false
    ) = homeHeadline(pressure, windy, umbrella, diff, "寒い", "今日", parasol)

    @Test fun priorityRunsFromPressureToNoUmbrella() {
        val rain = Rules.UmbrellaLevel.NEED
        assertEquals("気圧 低め", pick(low, true, rain, colder).big)
        assertEquals("風が強い", pick(windy = true, umbrella = rain, diff = colder).big)
        assertEquals("雨傘を持って", pick(umbrella = rain, diff = colder).big)
        assertEquals("折りたたみ傘を", pick(umbrella = Rules.UmbrellaLevel.FOLDING).big)
        assertEquals("ぐっと寒い", pick(diff = colder, parasol = true).big)
        assertEquals("日傘を持って", pick(parasol = true).big)
        assertEquals("傘はいらない", pick().big)
    }

    @Test fun theLineBelowKeepsWhatTheHeadlineDidNotSay() {
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick().sub)
        assertEquals("昨日とほぼ同じ体感", pick(low).sub)
        assertEquals("昨日より・気圧 安定", pick(diff = colder).sub)
        assertEquals("今日は寒い・気圧 安定", pick(diff = null).sub)
    }

    @Test fun withoutAnUmbrellaForecastNothingIsPromised() {
        assertEquals("ほぼ同じ体感", pick(umbrella = null).big)
        assertEquals("寒い", pick(umbrella = null, diff = null).big)
    }
}
