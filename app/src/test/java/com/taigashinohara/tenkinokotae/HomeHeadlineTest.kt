package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        parasol: Boolean = false,
        clothing: String = "コートを着て",
        snow: Boolean = false
    ) = homeHeadline(pressure, windy, umbrella, diff, feel, dayWord, parasol, clothing, snow)

    @Test fun whatWouldBeRegrettedMostComesFirst() {
        val rain = Rules.UmbrellaLevel.NEED
        val folding = Rules.UmbrellaLevel.FOLDING
        assertEquals("雨傘を持って", pick(low, true, rain, colder, parasol = true).big)
        assertEquals("傘を持って", pick(low, true, rain, colder, parasol = true, snow = true).big)
        assertEquals("無理をしないで", pick(low, true, folding, colder, parasol = true).big)
        assertEquals("予定は軽めに", pick(low.copy(level = 2), true, folding, colder, parasol = true).big)
        assertEquals("風を防ぐ服で", pick(windy = true, umbrella = folding, diff = colder, parasol = true).big)
        assertEquals("折りたたみ傘を", pick(umbrella = folding, diff = colder, parasol = true).big)
        assertEquals("冬コートを着て", pick(diff = colder, parasol = true, clothing = "冬コートを着て").big)
        assertEquals("日傘を持って", pick(diff = slightlyWarmer, parasol = true).big)
        assertEquals("コートを着て", pick().big)
    }

    @Test fun theLineBelowIsAlwaysAWholePhrase() {
        assertEquals("昨日とほぼ同じ体感・気圧 安定", pick().sub)
        assertEquals("昨日より少し暖かい・気圧 安定", pick(diff = slightlyWarmer).sub)
        assertEquals("昨日よりぐっと寒い・気圧 安定", pick(diff = colder).sub)
        assertEquals("昨日よりぐっと暖かい・気圧 安定", pick(diff = muchWarmer).sub)
        assertEquals("今日は寒い・気圧 安定", pick(diff = null).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 低め", pick(low).sub)
        assertEquals("昨日とほぼ同じ体感・気圧 低め", pick(low, umbrella = Rules.UmbrellaLevel.NEED).sub)
        assertEquals("風が強い・昨日とほぼ同じ体感", pick(windy = true).sub)
    }

    @Test fun everyOutfitNamesSomethingYouCanWearWithoutRecallingYesterday() {
        val choices = listOf("半袖一枚で", "薄手のシャツで", "長袖に羽織りを", "軽い上着を着て",
            "コートを着て", "冬コートを着て", "ダウンを着て")
        assertEquals(choices, (0..6).map(::clothingHeadline))
        assertEquals("服装は予報不足", clothingHeadline(null))
    }

    @Test fun yesterdayChangesTheReasonButNotTodaysOutfit() {
        for (diff in listOf(null, same, slightlyWarmer, colder, muchWarmer)) {
            assertEquals("コートを着て", pick(diff = diff, clothing = clothingHeadline(4)).big)
            assertEquals("服装は予報不足", pick(diff = diff, clothing = clothingHeadline(null)).big)
        }
    }

    @Test fun everyClothingAnswerFitsTheUprightTitleAndItsFont() {
        // The JDK can read the bundled subset, but android.jar hides java.awt from the compiler.
        val awt = Class.forName("java.awt.Font")
        val file = listOf("", "app/").map { java.io.File(it + "src/main/res/font/noto_serif_jp_bold.ttf") }.first { it.isFile }
        val font = awt.getMethod("createFont", Int::class.java, java.io.File::class.java).invoke(null, 0, file)
        val firstMissing = awt.getMethod("canDisplayUpTo", String::class.java)
        val answers = (0..6).map(::clothingHeadline) + clothingHeadline(null) + listOf(
            pick(umbrella = Rules.UmbrellaLevel.NEED), pick(umbrella = Rules.UmbrellaLevel.NEED, snow = true),
            pick(umbrella = Rules.UmbrellaLevel.FOLDING), pick(low), pick(low.copy(level = 2)),
            pick(windy = true), pick(parasol = true)
        ).map { it.big }
        for (answer in answers.toSet()) {
            assertTrue(answer, answer.length <= 7)
            assertEquals(answer, -1, firstMissing.invoke(font, answer))
        }
    }
}
