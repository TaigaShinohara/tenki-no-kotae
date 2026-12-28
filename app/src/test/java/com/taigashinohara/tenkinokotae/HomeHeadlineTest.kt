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
        clothing: String = "昨日と同じ服で",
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
        assertEquals("しっかり厚着で", pick(diff = colder, parasol = true, clothing = "しっかり厚着で").big)
        assertEquals("日傘を持って", pick(diff = slightlyWarmer, parasol = true).big)
        assertEquals("昨日と同じ服で", pick().big)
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

    @Test fun clothesAreMeasuredAgainstYesterday() {
        assertEquals("昨日と同じ服で", clothingHeadline(4, 4, 0, "昨日"))
        assertEquals("今日と同じ服で", clothingHeadline(4, 4, 1, "今日"))
        assertEquals("昨日より厚着で", clothingHeadline(4, 3, -1, "昨日"))
        assertEquals("しっかり厚着で", clothingHeadline(5, 3, -2, "昨日"))
        assertEquals("昨日より薄着で", clothingHeadline(3, 4, 1, "昨日"))
        assertEquals("ぐっと薄着で", clothingHeadline(1, 4, 3, "昨日"))
    }

    @Test fun clothesAreNamedWhenTheComparisonWouldMislead() {
        // The list shows a coat; "same as yesterday" would contradict it.
        assertEquals("コートを着て", clothingHeadline(4, 3, 0, "昨日"))
        // A windy day dresses warmer although it feels milder.
        assertEquals("コートを着て", clothingHeadline(4, 3, 1, "昨日"))
        // Already the warmest or the lightest outfit.
        assertEquals("ダウンを着て", clothingHeadline(6, 6, -2, "昨日"))
        assertEquals("半袖一枚で", clothingHeadline(0, 0, 2, "昨日"))
        assertEquals("コートを着て", clothingHeadline(4, null, null, "昨日"))
        assertEquals("コートを着て", clothingHeadline(4, 4, 0, "一昨日"))
        assertEquals("服装は予報不足", clothingHeadline(null, 4, 0, "昨日"))
    }

    @Test fun everyClothingAnswerFitsTheUprightTitleAndItsFont() {
        // The JDK can read the bundled subset, but android.jar hides java.awt from the compiler.
        val awt = Class.forName("java.awt.Font")
        val file = listOf("", "app/").map { java.io.File(it + "src/main/res/font/noto_serif_jp_bold.ttf") }.first { it.isFile }
        val font = awt.getMethod("createFont", Int::class.java, java.io.File::class.java).invoke(null, 0, file)
        val firstMissing = awt.getMethod("canDisplayUpTo", String::class.java)
        val answers = (0..6).flatMap { rank ->
            (listOf(null) + (0..6)).flatMap { before ->
                (-3..3).flatMap { diff -> listOf("昨日", "今日").map { clothingHeadline(rank, before, diff, it) } }
            }
        } + clothingHeadline(null, null, null, "昨日") + listOf(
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
