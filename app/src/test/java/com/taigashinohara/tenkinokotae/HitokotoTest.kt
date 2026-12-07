package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The AI line's prompt and validator (v0.1.51): the prompt carries
 * the day's measured facts and nothing else, and the validator is
 * the gate every generated sentence must pass before Home may show
 * it — non-empty, within the cap, no illness / medicine words, and
 * no number that appears in no fact.
 */
class HitokotoTest {

    private val facts = DayFacts(
        dayWord = "今日", baseWord = "昨日", diffWord = "ぐっと寒い",
        weatherWord = "晴れ", feelMinC = 8, feelMaxC = 15,
        rain = "17時ごろに雨の可能性", pressureWord = "低め", uvWord = "ふつう"
    )

    @Test
    fun prompt_carriesTheFacts() {
        val prompt = HitokotoPrompt.build(facts)
        assertTrue(prompt.contains("今日"))
        assertTrue(prompt.contains("ぐっと寒い"))
        assertTrue(prompt.contains("晴れ"))
        assertTrue(prompt.contains("8℃から15℃くらい"))
        assertTrue(prompt.contains("17時ごろに雨の可能性"))
        assertTrue(prompt.contains("低め"))
        // The guardrails travel with the prompt.
        assertTrue(prompt.contains("作らない"))
        assertTrue(prompt.contains("薬の話はしない"))
    }

    @Test
    fun prompt_singleFeelValue() {
        val prompt = HitokotoPrompt.build(facts.copy(feelMinC = 10, feelMaxC = 10))
        assertTrue(prompt.contains("10℃くらい"))
    }

    @Test
    fun clean_acceptsPlainSentence() {
        assertEquals(
            "冷たい空気が気持ちいい、温かくして出かけたい一日です",
            HitokotoValidator.clean("冷たい空気が気持ちいい、温かくして出かけたい一日です", facts)
        )
    }

    @Test
    fun clean_stripsQuotesAndExtraLines() {
        assertEquals(
            "すっきり晴れて、深呼吸したくなる朝です",
            HitokotoValidator.clean("「すっきり晴れて、深呼吸したくなる朝です」\n補足の行", facts)
        )
    }

    @Test
    fun clean_rejectsEmpty() {
        assertNull(HitokotoValidator.clean("", facts))
        assertNull(HitokotoValidator.clean("  \n ", facts))
    }

    @Test
    fun clean_rejectsOverCap() {
        assertNull(HitokotoValidator.clean("あ".repeat(HitokotoValidator.MAX_CHARS + 1), facts))
        assertEquals(
            "あ".repeat(HitokotoValidator.MAX_CHARS),
            HitokotoValidator.clean("あ".repeat(HitokotoValidator.MAX_CHARS), facts)
        )
    }

    @Test
    fun clean_rejectsForbiddenWords() {
        assertNull(HitokotoValidator.clean("頭痛がしやすいので薬を飲んでください", facts))
        assertNull(HitokotoValidator.clean("熱中症に気をつけて過ごしましょう", facts))
        assertNull(HitokotoValidator.clean("体調が悪い人は病院へ行きましょう", facts))
    }

    @Test
    fun clean_rejectsInventedNumbers() {
        // 25 appears in no fact (feel range is 8..15, rain at 17時).
        assertNull(HitokotoValidator.clean("日中は25℃まで上がる暖かさです", facts))
        assertNull(HitokotoValidator.clean("午後3時ごろから風が強まります", facts))
    }

    @Test
    fun clean_acceptsFactNumbers() {
        // Numbers that are in the facts may be echoed.
        assertEquals(
            "夕方17時ごろの雨に備えて、早めの帰宅が安心です",
            HitokotoValidator.clean("夕方17時ごろの雨に備えて、早めの帰宅が安心です", facts)
        )
        assertEquals(
            "15℃くらいまで上がる、穏やかな一日です",
            HitokotoValidator.clean("15℃くらいまで上がる、穏やかな一日です", facts)
        )
        // 一日 (the everyday counter) is not an invented number.
        assertEquals(
            "今日1日、気持ちよく晴れそうです",
            HitokotoValidator.clean("今日1日、気持ちよく晴れそうです", facts)
        )
    }

    @Test
    fun cacheKey_differsByFacts() {
        assertTrue(facts.cacheKey() != facts.copy(diffWord = "ほぼ同じ").cacheKey())
        assertEquals(facts.cacheKey(), facts.copy().cacheKey())
    }
}
