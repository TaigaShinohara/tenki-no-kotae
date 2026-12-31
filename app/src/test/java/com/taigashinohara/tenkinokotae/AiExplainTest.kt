package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The AI explanation's facts, prompt, timelines and validator
 * (v0.1.52): the prompt carries the day's measured facts — widened
 * with the answers and the hours — plus the guardrails, and the
 * validator is the gate every generated text must pass before the
 * Detail card may show it: long enough to be an explanation, under
 * the cap, no illness / medicine words, and no number that appears
 * in no fact.
 */
class AiExplainTest {

    private val facts = DayDetailFacts(
        base = DayFacts(
            dayWord = "今日", baseWord = "昨日", diffWord = "ぐっと寒い",
            weatherWord = "雨", feelMinC = 8, feelMaxC = 15,
            rain = "17時ごろに雨の可能性", pressureWord = "低め", uvWord = "ふつう"
        ),
        clothingWord = "長袖シャツ ＋ 薄手カーディガン（長袖＋羽織りで）",
        feelTimeline = "朝は約9℃、昼は約14℃、夜は約10℃の体感",
        diffDetail = "昨日の同じ時間帯より体感が平均で約4℃低い"
    )

    private val goodText =
        "体感は朝の約9℃から昼の約14℃まで上がります。朝の冷え込みには薄手の羽織りを重ね、昼間は脱いで調節できます。"

    @Test
    fun prompt_onlyExplainsTheOutfit() {
        val prompt = ExplainPrompt.build(facts)
        assertTrue(prompt.contains("ぐっと寒い"))
        assertTrue(prompt.contains("長袖シャツ"))
        assertTrue(prompt.contains("約4℃低い"))
        assertTrue(!prompt.contains("17時"))
        assertTrue(prompt.contains("作らない"))
        assertTrue(prompt.contains("医療の助言はしない"))
        assertTrue(prompt.contains("60〜100字"))
    }

    @Test
    fun prompt_omitsMissingPieces() {
        val bare = facts.copy(
            clothingWord = null,
            feelTimeline = null, diffDetail = null
        )
        val prompt = ExplainPrompt.build(bare)
        // The fact lines (label + colon) are gone; the viewpoint
        // instructions may still name the topics in prose.
        assertTrue(!prompt.contains("服装の答え:"))
        assertTrue(!prompt.contains("傘の答え:"))
        assertTrue(!prompt.contains("体感の移り変わり:"))
    }

    @Test
    fun clean_acceptsGoodExplanation() {
        assertEquals(goodText, ExplainValidator.clean(goodText, facts))
    }

    @Test
    fun clean_stripsMarkdownDressing() {
        assertEquals(goodText, ExplainValidator.clean("```\n・$goodText\n```", facts))
    }

    @Test
    fun clean_rejectsTooShortAndTooLong() {
        assertNull(ExplainValidator.clean("あ".repeat(ExplainValidator.MIN_CHARS - 1), facts))
        assertEquals(
            "あ".repeat(ExplainValidator.MIN_CHARS),
            ExplainValidator.clean("あ".repeat(ExplainValidator.MIN_CHARS), facts)
        )
        assertNull(ExplainValidator.clean("あ".repeat(ExplainValidator.MAX_CHARS + 1), facts))
        assertEquals(
            "あ".repeat(ExplainValidator.MAX_CHARS),
            ExplainValidator.clean("あ".repeat(ExplainValidator.MAX_CHARS), facts)
        )
    }

    @Test
    fun clean_rejectsForbiddenWords() {
        assertNull(ExplainValidator.clean(goodText + "頭痛が心配な人は薬を用意してください。", facts))
        assertNull(ExplainValidator.clean(goodText + "熱中症にも気をつけましょう。", facts))
    }

    @Test
    fun clean_rejectsInventedNumbers() {
        // 20 and 25 appear in no fact.
        assertNull(ExplainValidator.clean(goodText.replace("14℃", "20℃"), facts))
        assertNull(ExplainValidator.clean(goodText + "夜には25℃まで上がります。", facts))
    }

    @Test fun rejectsUnsupportedTimingIntensityAndSignEvenWithKnownDigits() {
        for (claim in listOf("朝は-9℃です。", "14時は雨です。", "必ず傘を。", "雨が強くなります。", "約0.1ミリです。", "朝は９度です。")) {
            assertNull(claim, ExplainValidator.clean(goodText + claim, facts))
        }
        val cold = facts.copy(feelTimeline = "朝は約-2℃、昼は約4℃の体感")
        assertEquals(goodText.replace("9℃", "-2℃").replace("14℃", "4℃"),
            ExplainValidator.clean(goodText.replace("9℃", "-2℃").replace("14℃", "4℃"), cold))
    }

    @Test
    fun cacheKey_differsByFacts() {
        assertTrue(facts.cacheKey() != facts.copy(feelTimeline = null).cacheKey())
        assertEquals(facts.cacheKey(), facts.copy().cacheKey())
    }

    // ---------- DetailTimelines ----------

    private fun hour(h: Int, precip: Double = 0.0, prob: Int? = null, apparent: Double = 10.0) =
        HourEntry(h, apparent, apparent, prob, precip, 0, 1013.0, 2.0, 50, 0.0)

    @Test fun doesNotReverseEveningAndNextMorning() {
        assertNull(DetailTimelines.feelTimeline(listOf(hour(20), hour(6))))
    }

    @Test
    fun feelTimeline_bands() {
        val hours = buildList {
            for (h in 5..10) add(hour(h, apparent = 9.0))
            for (h in 11..16) add(hour(h, apparent = 14.0))
            for (h in 17..22) add(hour(h, apparent = 10.0))
        }
        assertEquals(
            "朝は約9℃、昼は約14℃、夜は約10℃の体感",
            DetailTimelines.feelTimeline(hours)
        )
    }

    @Test
    fun feelTimeline_oneBandIsNotADrift() {
        val hours = (11..16).map { hour(it, apparent = 14.0) }
        assertNull(DetailTimelines.feelTimeline(hours))
    }
}
