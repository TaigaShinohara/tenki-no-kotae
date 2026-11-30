package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

    private fun day(
        apparent: (Int) -> Double = { 15.0 },
        prob: (Int) -> Int? = { 0 },
        precip: (Int) -> Double = { 0.0 },
        pressure: (Int) -> Double = { 1013.0 },
        wind: (Int) -> Double = { 3.0 },
        uvMax: Double = 1.0
    ): DayForecast {
        val hours = (0..23).map { h ->
            HourEntry(h, apparent(h), apparent(h), prob(h), precip(h), 0, pressure(h), wind(h), 50, 0.0)
        }
        return DayForecast("2026-11-18", hours, 18.0, 8.0, 16.0, uvMax, "2026-11-18T06:30", "2026-11-18T17:00")
    }

    // ---------- 前日比 ----------

    @Test fun diffWord_levels() {
        assertEquals(-3, Rules.diffWord(-11.0).level)
        assertEquals(-2, Rules.diffWord(-7.0).level)
        assertEquals(-1, Rules.diffWord(-4.0).level)
        assertEquals(0, Rules.diffWord(0.0).level)
        assertEquals(0, Rules.diffWord(2.0).level)
        assertEquals(1, Rules.diffWord(4.0).level)
        assertEquals(2, Rules.diffWord(8.0).level)
        assertEquals(3, Rules.diffWord(12.0).level)
    }

    // v0.1.46: the home headline splits the diff phrase into the
    // intro and the display word; joined, they must always reproduce
    // diffWord's phrase exactly (one vocabulary, two shapes).
    @Test fun diffHeadline_recomposesDiffWord() {
        for (diff in listOf(-12.0, -10.0, -7.0, -3.0, -1.0, 0.0, 2.9, 3.0, 5.0, 8.0, 10.0, 15.0)) {
            for (base in listOf("昨日", "今日")) {
                val h = Rules.diffHeadline(diff, base)
                assertEquals(Rules.diffWord(diff, base).phrase, h.intro + h.big)
                assertEquals(Rules.diffWord(diff, base).level, h.level)
            }
        }
        assertEquals("昨日より", Rules.diffHeadline(-7.0).intro)
        assertEquals("ぐっと寒い", Rules.diffHeadline(-7.0).big)
        assertEquals("ほぼ同じ体感", Rules.diffHeadline(0.0).big)
        assertEquals("別世界なくらい暖かい", Rules.diffHeadline(12.0).big)
    }

    @Test fun feelWord_bands() {
        assertEquals("かなり暑い", Rules.feelWord(28.0))
        assertEquals("暖かい", Rules.feelWord(23.0))
        assertEquals("過ごしやすい暖かさ", Rules.feelWord(18.0))
        assertEquals("少し肌寒い", Rules.feelWord(13.0))
        assertEquals("寒い", Rules.feelWord(8.0))
        assertEquals("しっかり寒い", Rules.feelWord(3.0))
        assertEquals("凍える寒さ", Rules.feelWord(2.9))
    }

    @Test fun daytimeAvg_uses9to18() {
        val d = day(apparent = { it.toDouble() })
        // hours 9..17 average = (9+17)/2 = 13
        assertEquals(13.0, Rules.daytimeAvg(d), 0.001)
    }

    // ---------- 服装 ----------

    @Test fun clothing_ranks() {
        assertEquals(0, Rules.baseRank(30.0))
        assertEquals(1, Rules.baseRank(25.0))
        assertEquals(2, Rules.baseRank(20.0))
        assertEquals(3, Rules.baseRank(15.0))
        assertEquals(4, Rules.baseRank(10.0))
        assertEquals(5, Rules.baseRank(5.0))
        assertEquals(6, Rules.baseRank(0.0))
    }

    @Test fun clothing_feelOffsetAndWind() {
        val mild = day(apparent = { 20.0 }) // rank 2
        assertEquals(2, Rules.clothing(mild, 0).rank)
        assertEquals(3, Rules.clothing(mild, 1).rank)  // 寒がり
        assertEquals(1, Rules.clothing(mild, -1).rank) // 暑がり
        val windy = day(apparent = { 20.0 }, wind = { 12.0 })
        assertEquals(3, Rules.clothing(windy, 0).rank) // 強風で+1
    }

    // ---------- 傘 ----------

    @Test fun umbrella_levels() {
        assertEquals(Rules.UmbrellaLevel.NEED, Rules.umbrella(day(prob = { 60 })).level)
        assertEquals(Rules.UmbrellaLevel.FOLDING, Rules.umbrella(day(prob = { 40 })).level)
        assertEquals(Rules.UmbrellaLevel.NONE, Rules.umbrella(day(prob = { 10 })).level)
        // 降水量1mm以上 → NEED
        assertEquals(Rules.UmbrellaLevel.NEED, Rules.umbrella(day(precip = { if (it == 12) 1.5 else 0.0 })).level)
        // 通り雨1時間 → FOLDING
        assertEquals(Rules.UmbrellaLevel.FOLDING, Rules.umbrella(day(precip = { if (it == 12) 0.3 else 0.0 })).level)
    }

    @Test fun umbrella_eveningNote() {
        val d = day(prob = { if (it >= 16) 60 else 0 }, precip = { if (it >= 16) 0.5 else 0.0 })
        assertEquals("夕方だけ降りそう", Rules.umbrella(d).note)
    }

    // ---------- 日焼け止め ----------

    @Test fun sunscreen_levels() {
        assertTrue(Rules.sunscreen(1.0).title.contains("不要"))
        assertTrue(Rules.sunscreen(4.0).title.contains("塗ると安心"))
        assertTrue(Rules.sunscreen(7.0).title.contains("必須"))
        assertFalse(Rules.sunscreen(7.0).title.contains("帽子"))
        assertTrue(Rules.sunscreen(9.0).title.contains("帽子"))
    }

    // ---------- 気圧 ----------

    @Test fun pressure_steadyDay_hidden() {
        val d = day(pressure = { 1013.0 })
        assertEquals(-1, Rules.pressure(d, 1).level)
        assertFalse(Rules.pressure(d, 2).visible)
    }

    @Test fun pressure_moderateDrop() {
        val d = day(pressure = { 1020.0 - it * 0.6 }) // 6h drop = 3.6
        val r = Rules.pressure(d, 1)
        assertEquals(1, r.level)
        assertTrue(r.visible)
        assertTrue(r.title.contains("やすいかも"))
    }

    @Test fun pressure_steepDrop_visibleEvenForInsensitive() {
        val d = day(pressure = { 1024.0 - it * 1.2 }) // 6h drop = 7.2
        val r = Rules.pressure(d, 0)
        assertEquals(2, r.level)
        assertTrue(r.visible)
    }

    @Test fun pressure_slightDrop_onlyForSensitive() {
        val d = day(pressure = { 1015.0 - it * 0.3 }) // 6h drop = 1.8
        assertEquals(0, Rules.pressure(d, 2).level)
        assertTrue(Rules.pressure(d, 2).visible)
        assertFalse(Rules.pressure(d, 1).visible)
    }

    @Test fun pressure_lowAbsolute_triggers() {
        val d = day(pressure = { 1005.0 }) // flat but below 1007
        assertEquals(1, Rules.pressure(d, 1).level)
        assertEquals("低めで横ばい", Rules.pressure(d, 1).state)
        assertFalse(Rules.pressure(d, 1).title.contains("下が"))
        val d2 = day(pressure = { 1001.0 }) // below 1003
        assertEquals(2, Rules.pressure(d2, 1).level)
        assertEquals("低めで横ばい", Rules.pressure(d2, 1).state)
        val rising = day(pressure = { 1002.0 + it * 0.6 })
        assertEquals("低めで上がり気味", Rules.pressure(rising, 1).state)
        val tooShort = d.copy(hours = d.hours.take(4))
        assertEquals("低め・変化は未測定", Rules.pressure(tooShort, 1).state)
    }

    // v0.1.43: the card's state word and note. The state exists every
    // day (the card is always shown); the note keeps the old
    // sensitivity gate.

    @Test fun pressureState_steadyDay_isStable() {
        val r = Rules.pressure(day(pressure = { 1013.0 }), 1)
        assertEquals("安定", r.state)
        assertEquals("", r.note)
    }

    @Test fun pressureState_risingDay_isRising() {
        val d = day(pressure = { 1010.0 + it * 0.6 }) // 6h rise = 3.6, min stays >= 1007
        val r = Rules.pressure(d, 1)
        assertEquals(-1, r.level)
        assertEquals("上がり気味", r.state)
        assertEquals("", r.note)
    }

    // v0.1.46: the home big-display word. Falling (any drop level)
    // and absolutely low both read 低め; a clean rise reads 高め;
    // a steady day 安定; an unmeasurable day 未測定.
    @Test fun pressureHeadline_words() {
        assertEquals("低め", Rules.pressure(day(pressure = { 1024.0 - it * 1.2 }), 1).headline) // 急降下
        assertEquals("低め", Rules.pressure(day(pressure = { 1020.0 - it * 0.6 }), 1).headline) // 下がり気味
        assertEquals("低め", Rules.pressure(day(pressure = { 1015.0 - it * 0.3 }), 1).headline) // 少し下がり気味
        assertEquals("低め", Rules.pressure(day(pressure = { 1005.0 }), 1).headline) // 低めで横ばい
        assertEquals("低め", Rules.pressure(day(pressure = { 1002.0 + it * 0.6 }), 1).headline) // 低めで上がり気味
        assertEquals("高め", Rules.pressure(day(pressure = { 1010.0 + it * 0.6 }), 1).headline) // 上がり気味
        assertEquals("安定", Rules.pressure(day(pressure = { 1013.0 }), 1).headline)
        val tooShort = day().copy(hours = day().hours.take(4))
        assertEquals("未測定", Rules.pressure(tooShort, 1).headline)
    }

    @Test fun pressureState_levels() {
        assertEquals(
            "急降下",
            Rules.pressure(day(pressure = { 1024.0 - it * 1.2 }), 1).state
        )
        assertEquals(
            "下がり気味",
            Rules.pressure(day(pressure = { 1020.0 - it * 0.6 }), 1).state
        )
        assertEquals(
            "少し下がり気味",
            Rules.pressure(day(pressure = { 1015.0 - it * 0.3 }), 1).state
        )
    }

    @Test fun pressureNote_followsSensitivityGate() {
        val moderate = day(pressure = { 1020.0 - it * 0.6 }) // level 1
        assertEquals("頭が重くなりやすいかも", Rules.pressure(moderate, 1).note)
        // 弱い surfaces only level 2: the note stays empty at level 1
        // even though the state word still shows.
        val weak = Rules.pressure(moderate, 0)
        assertEquals("下がり気味", weak.state)
        assertEquals("", weak.note)
        val steep = day(pressure = { 1024.0 - it * 1.2 }) // level 2
        assertEquals("頭痛・だるさが出やすいかも", Rules.pressure(steep, 0).note)
        val slight = day(pressure = { 1015.0 - it * 0.3 }) // level 0
        assertEquals("敏感な人は無理のない範囲で", Rules.pressure(slight, 2).note)
        assertEquals("", Rules.pressure(slight, 1).note)
    }

    // ---------- 帰り・明日・結論 ----------

    @Test fun eveningLine_rain() {
        val d = day(prob = { if (it in 17..22) 80 else 0 }, precip = { if (it in 17..22) 0.5 else 0.0 })
        assertTrue(Rules.eveningLine(d).contains("雨"))
    }

    @Test fun eveningLine_calm() {
        assertEquals("帰りもそのままでOK", Rules.eveningLine(day()))
    }

    @Test fun tomorrowLine_andConclusion() {
        val today = day(apparent = { 15.0 })
        val tomorrow = day(apparent = { 10.0 })
        assertTrue(Rules.tomorrowLine(today, tomorrow).contains("今日より少し寒い"))
        val yesterday = day(apparent = { 20.0 })
        assertTrue(Rules.conclusion(today, yesterday, 0).contains("少し寒い"))
    }

    // ---------- 夜間モード（v0.1.36） ----------

    @Test fun nightSwitch_boundary() {
        assertEquals(Rules.HomeDay.TODAY, Rules.autoHomeDay(0))
        assertEquals(Rules.HomeDay.TODAY, Rules.autoHomeDay(18))
        assertEquals(Rules.HomeDay.TOMORROW, Rules.autoHomeDay(19))
        assertEquals(Rules.HomeDay.TOMORROW, Rules.autoHomeDay(23))
        assertEquals(19, Rules.NIGHT_SWITCH_HOUR)
    }

    @Test fun resolveHomeDay_conditions() {
        // 夜＋明日データあり＋自動 → 明日
        assertEquals(
            Rules.HomeDay.TOMORROW,
            Rules.resolveHomeDay(20, manualToday = false, tomorrowAvailable = true)
        )
        // 手動で今日に戻したら、その表示中は今日を維持
        assertEquals(
            Rules.HomeDay.TODAY,
            Rules.resolveHomeDay(20, manualToday = true, tomorrowAvailable = true)
        )
        // 明日のデータが無ければ今日のまま（あるふりをしない）
        assertEquals(
            Rules.HomeDay.TODAY,
            Rules.resolveHomeDay(20, manualToday = false, tomorrowAvailable = false)
        )
        // 昼は常に今日
        assertEquals(
            Rules.HomeDay.TODAY,
            Rules.resolveHomeDay(10, manualToday = false, tomorrowAvailable = true)
        )
    }

    @Test fun dateLabel_weekday() {
        assertEquals("11/27（金）", Rules.dateLabel("2026-11-27"))
        assertEquals("1/1（木）", Rules.dateLabel("2026-01-01"))
        assertEquals("変な文字列", Rules.dateLabel("変な文字列"))
    }

    @Test fun tonightLine_variants() {
        // 穏やかな夜
        assertEquals("今夜もそのままでOK", Rules.tonightLine(day()))
        // 夜だけ雨
        val rainy = day(
            prob = { if (it >= 19) 60 else 0 },
            precip = { if (it >= 19) 0.5 else 0.0 }
        )
        assertEquals("今夜： 雨が降りそう。傘を忘れずに", Rules.tonightLine(rainy))
        // 夜だけ冷える（日中15℃ → 夜5℃）
        val cold = day(apparent = { if (it >= 19) 5.0 else 15.0 })
        assertEquals("今夜： ぐっと冷える。羽織りを足して", Rules.tonightLine(cold))
        // 雨＋冷え
        val both = day(
            apparent = { if (it >= 19) 5.0 else 15.0 },
            prob = { if (it >= 19) 60 else 0 },
            precip = { if (it >= 19) 0.5 else 0.0 }
        )
        assertEquals("今夜： 雨も冷えもあり。傘＋羽織りを", Rules.tonightLine(both))
    }

    @Test fun conclusion_tomorrowBase() {
        // 明日表示の結論は「今日より〜」で始まり、物差しは従来どおり
        val today = day(apparent = { 15.0 })
        val tomorrow = day(apparent = { 10.0 })
        val text = Rules.conclusion(tomorrow, today, 0, base = "今日", dayWord = "明日")
        assertTrue(text.startsWith("今日より少し寒い。"))
        // 絶対評価へ落ちる時も「明日は〜」と言う
        val noPrev = Rules.conclusionNoYesterday(tomorrow, 0, "明日")
        assertTrue(noPrev.startsWith("明日は"))
    }

    @Test fun gapNote_largeGap() {
        val d = day(apparent = { if (it in 12..15) 20.0 else 10.0 })
        assertEquals("夜は冷える。羽織りを足して", Rules.gapNote(d))
        assertEquals(null, Rules.gapNote(day()))
    }

    // ---------- v0.1.19: 「今日の人」の追加判定の入力 ----------

    @Test fun daytimeFeelAvg_uses9to18Window() {
        // apparent = hour: the 9..18 average is (9+18)/2 = 13.5 —
        // one hour wider than the clothing window (9..17 -> 13.0).
        val d = day(apparent = { it.toDouble() })
        assertEquals(13.5, Rules.daytimeFeelAvg(d)!!, 0.001)
        // Only the hours that exist are averaged (a partial day from
        // the backup source): hours 15..23 -> the 15..18 slice.
        val partial = DayForecast(
            "2026-11-18",
            (15..23).map { h ->
                HourEntry(h, h.toDouble(), h.toDouble(), 0, 0.0, 0, 1013.0, 3.0, 50, 0.0)
            },
            18.0, 8.0, 16.0, 1.0, "2026-11-18T06:30", "2026-11-18T17:00"
        )
        assertEquals(16.5, Rules.daytimeFeelAvg(partial)!!, 0.001)
        // No window hours at all -> null, and the rules stay silent.
        val night = DayForecast(
            "2026-11-18",
            (19..23).map { h ->
                HourEntry(h, 10.0, 10.0, 0, 0.0, 0, 1013.0, 3.0, 50, 0.0)
            },
            18.0, 8.0, 16.0, 1.0, "2026-11-18T06:30", "2026-11-18T17:00"
        )
        assertEquals(null, Rules.daytimeFeelAvg(night))
        assertEquals(null, Rules.daytimeHumidityAvg(night))
    }

    @Test fun daytimeHumidityAvg_averagesTheWindow() {
        val d = DayForecast(
            "2026-11-18",
            (0..23).map { h ->
                HourEntry(h, 15.0, 15.0, 0, 0.0, 0, 1013.0, 3.0, if (h in 9..18) 30 else 90, 0.0)
            },
            18.0, 8.0, 16.0, 1.0, "2026-11-18T06:30", "2026-11-18T17:00"
        )
        assertEquals(30.0, Rules.daytimeHumidityAvg(d)!!, 0.001)
    }
}
