package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeHeadlineTest {
    private val calm = Rules.PressureAdvice(
        -1, false, "", "", "", 0.0, 0.0, 1015.0, true, "安定", "", "安定"
    )
    private val low = calm.copy(note = "頭が重くなりやすいかも", headline = "低め")
    private val same = Rules.diffHeadline(0.0)
    private val slightlyWarmer = Rules.diffHeadline(4.0)
    private val colder = Rules.diffHeadline(-7.0)
    private val muchWarmer = Rules.diffHeadline(7.0)

    private fun pick(
        pressure: Rules.PressureAdvice = calm,
        windy: Boolean = false,
        umbrella: Rules.UmbrellaLevel? = Rules.UmbrellaLevel.NONE,
        diff: Rules.DiffHeadline? = same,
        feel: String = "寒い",
        dayWord: String = "今日",
        parasol: Boolean = false
    ) = homeHeadline(pressure, windy, umbrella, diff, feel, dayWord, parasol)

    @Test fun priorityRunsFromPressureToCalmFeel() {
        val rain = Rules.UmbrellaLevel.NEED
        assertEquals("気圧 低め", pick(low, true, rain, colder, parasol = true).big)
        assertEquals("風が強い", pick(windy = true, umbrella = rain, diff = colder, parasol = true).big)
        assertEquals("雨傘を持って", pick(umbrella = rain, diff = colder, parasol = true).big)
        assertEquals("折りたたみ傘を", pick(umbrella = Rules.UmbrellaLevel.FOLDING, diff = colder, parasol = true).big)
        assertEquals("ぐっと寒い", pick(diff = colder, parasol = true).big)
        assertEquals("ぐっと暖かい", pick(diff = muchWarmer, parasol = true).big)
        assertEquals("日傘を持って", pick(diff = slightlyWarmer, parasol = true).big)
        assertEquals("少し暖かい", pick(diff = slightlyWarmer).big)
        assertEquals("ほぼ同じ体感", pick().big)
    }

    @Test fun calmDayHeadlinesFeelInsteadOfNoUmbrella() {
        val withSame = pick()
        assertEquals(HomeHeadline("ほぼ同じ体感", "昨日と・気圧 安定"), withSame)
        assertFalse(withSame.big.contains("傘"))
        assertFalse(withSame.sub.contains(withSame.big))

        val withSmallDiff = pick(diff = slightlyWarmer)
        assertEquals(HomeHeadline("少し暖かい", "昨日より・気圧 安定"), withSmallDiff)
        assertFalse(withSmallDiff.sub.contains(withSmallDiff.big))

        val noYesterday = pick(diff = null, feel = "過ごしやすい暖かさ")
        assertEquals(HomeHeadline("過ごしやすい暖かさ", "今日は・気圧 安定"), noYesterday)
        assertFalse(noYesterday.sub.contains(noYesterday.big))

        val tomorrowNoDiff = pick(diff = null, feel = "暖かい", dayWord = "明日")
        assertEquals(HomeHeadline("暖かい", "明日は・気圧 安定"), tomorrowNoDiff)
    }

    @Test fun theLineBelowKeepsWhatTheHeadlineDidNotSay() {
        assertEquals("昨日とほぼ同じ体感", pick(low).sub)
        assertEquals("今日は寒い", pick(low, diff = null).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick(windy = true).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick(umbrella = Rules.UmbrellaLevel.NEED).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick(umbrella = Rules.UmbrellaLevel.FOLDING).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick(parasol = true).sub)
        assertEquals("今日は寒い・気圧 安定", pick(parasol = true, diff = null).sub)
        assertEquals("昨日より・気圧 安定", pick(diff = colder).sub)
    }

    @Test fun withoutAnUmbrellaForecastMatchesCalmDay() {
        assertEquals(HomeHeadline("ほぼ同じ体感", "昨日と・気圧 安定"), pick(umbrella = null))
        assertEquals(HomeHeadline("寒い", "今日は・気圧 安定"), pick(umbrella = null, diff = null))
    }
}
