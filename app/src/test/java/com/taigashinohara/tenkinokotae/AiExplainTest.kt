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
        umbrellaWord = "傘がいる（17時ごろに雨の可能性）",
        sunscreenWord = "日焼け止めは塗ると安心",
        rainTimeline = "7時ごろから17時ごろまで雨の時間帯。11時ごろがいちばん強く、雨量は1時間に約2.5ミリ",
        feelTimeline = "朝は約9℃、昼は約14℃、夜は約10℃の体感",
        pressureDetail = "状態は「下がり気味」。6時間で最大4.2hPaの低下（7〜13時に低下）。最低気圧は約1005hPa",
        diffDetail = "昨日の同じ時間帯より体感が平均で約4℃低い"
    )

    private val goodText =
        "昨日より体感が下がるのは、昼になっても空気の温まり方が弱く、朝の冷たさが長く残るためです。" +
            "体感は朝の約9℃から昼の約14℃までしか上がらないので、長袖に薄手の羽織りを重ねる今の答えがちょうど合います。" +
            "雨は7時ごろから17時ごろまで続く見込みで、11時ごろがいちばん強くなります。" +
            "出かける前に傘を用意し、強まる時間帯は外を歩く用事をずらすと安心です。" +
            "気圧は下がり気味で、頭が重く感じられるかもしれません。無理のない予定で過ごしてください。"

    @Test
    fun prompt_carriesTheWidenedFacts() {
        val prompt = ExplainPrompt.build(facts)
        assertTrue(prompt.contains("ぐっと寒い"))
        assertTrue(prompt.contains("長袖シャツ"))
        assertTrue(prompt.contains("傘がいる"))
        assertTrue(prompt.contains("2.5ミリ"))
        assertTrue(prompt.contains("1005hPa"))
        assertTrue(prompt.contains("約4℃低い"))
        // The guardrails travel with the prompt.
        assertTrue(prompt.contains("確率の言い方だけ"))
        assertTrue(prompt.contains("作らない"))
        assertTrue(prompt.contains("医療の助言はしない"))
        assertTrue(prompt.contains("200字から350字"))
    }

    @Test
    fun prompt_omitsMissingPieces() {
        val bare = facts.copy(
            clothingWord = null, umbrellaWord = null, sunscreenWord = null,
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
        val raw = "```\n" +
            "・朝の空気は冷たく、昼も体感は上がりにくい一日です。\n" +
            "・雨の時間帯は出かける前に傘の用意を。気圧は下がり気味で、頭が重く感じられるかもしれません。無理のない予定で過ごしてください。\n" +
            "```"
        assertEquals(
            "朝の空気は冷たく、昼も体感は上がりにくい一日です。" +
                "雨の時間帯は出かける前に傘の用意を。気圧は下がり気味で、頭が重く感じられるかもしれません。無理のない予定で過ごしてください。",
            ExplainValidator.clean(raw, facts)
        )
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

    @Test
    fun clean_acceptsFactNumbers() {
        // Every digit of the good text comes from the facts; the
        // pressure's decimal (4.2) and floor (1005) are facts too.
        val withPressure = goodText + "気圧は6時間で最大4.2hPa下がり、最低は約1005hPaです。"
        assertEquals(withPressure, ExplainValidator.clean(withPressure, facts))
    }

    @Test
    fun cacheKey_differsByFacts() {
        assertTrue(facts.cacheKey() != facts.copy(rainTimeline = "雨の時間帯はない（雨の予報はない）").cacheKey())
        assertEquals(facts.cacheKey(), facts.copy().cacheKey())
    }

    // ---------- DetailTimelines ----------

    private fun hour(h: Int, precip: Double = 0.0, prob: Int? = null, apparent: Double = 10.0) =
        HourEntry(h, apparent, apparent, prob, precip, 0, 1013.0, 2.0, 50, 0.0)

    @Test
    fun rainTimeline_noRain() {
        val hours = (0..23).map { hour(it, prob = 10) }
        assertEquals("雨の時間帯はない（雨の予報はない）", DetailTimelines.rainTimeline(hours))
    }

    @Test
    fun rainTimeline_spanAndAmountPeak() {
        val hours = (0..23).map { h ->
            when (h) {
                in 7..17 -> hour(h, precip = if (h == 11) 2.5 else 0.5, prob = 60)
                else -> hour(h, prob = 10)
            }
        }
        val text = DetailTimelines.rainTimeline(hours)
        assertTrue(text.contains("7時ごろから17時ごろまで雨の時間帯"))
        assertTrue(text.contains("11時ごろがいちばん強く"))
        assertTrue(text.contains("約2.5ミリ"))
    }

    @Test
    fun rainTimeline_probabilityOnlyPeak() {
        val hours = (0..23).map { h ->
            when (h) {
                14 -> hour(h, prob = 40)
                15 -> hour(h, prob = 70)
                else -> hour(h, prob = 10)
            }
        }
        val text = DetailTimelines.rainTimeline(hours)
        assertTrue(text.contains("14時ごろから15時ごろまで雨の時間帯"))
        assertTrue(text.contains("15時ごろがピークで、降水確率は70%"))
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
