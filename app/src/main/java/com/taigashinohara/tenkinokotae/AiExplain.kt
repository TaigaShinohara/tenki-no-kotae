package com.taigashinohara.tenkinokotae

import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * 「端末AIの解説」の材料・プロンプト・検証 (v0.1.52)。
 *
 * The detailed sibling of Home's 「今日のひとこと」 (Hitokoto.kt):
 * on the Detail screen, the on-device AI retells the day's measured
 * facts as a few sentences of reasoning and advice — why the feel
 * and the clothing answer come out as they do, when the rain falls
 * and how to carry the umbrella, what the pressure is doing (in the
 * app's probability-only words), and sun care on strong-UV days.
 *
 * Everything here is pure (no Android, no ML Kit), like Hitokoto.kt.
 * The facts are the day's measured values only — the same numbers
 * the rule-based answers are built from, widened with the detail
 * screen's own material (the answers themselves, the rain's hours,
 * the feel's drift across the day, the pressure's measured drop).
 * The validator refuses any text that invents a number, names an
 * illness / medicine, or runs long; a refused text is never shown
 * and the Detail screen simply has no AI card that day.
 */
data class DayDetailFacts(
    /** The same facts Home's one-liner is built from. */
    val base: DayFacts,
    /** 服装の答え（タイトル＋ひとこと）。判定できなかった日は null。 */
    val clothingWord: String?,
    /** 傘の答え（タイトル＋補足）。判定できなかった日は null。 */
    val umbrellaWord: String?,
    /** 日焼け止めの答え。判定できなかった日は null。 */
    val sunscreenWord: String?,
    /** 雨の時間帯の要約（[DetailTimelines.rainTimeline]）。 */
    val rainTimeline: String,
    /** 体感の移り変わり（朝／昼／夜）。材料が足りない日は null。 */
    val feelTimeline: String?,
    /** 気圧の詳しい状態（状態語＋6時間の低下量と時間帯＋最低気圧）。 */
    val pressureDetail: String,
    /** 前日比の数値差（「昨日の同じ時間帯より体感が平均で約4℃低い」）。比べられない日は null。 */
    val diffDetail: String?
) {
    /**
     * The numbers a generated text may legitimately mention: the
     * base facts' numbers, plus every digit appearing in the detail
     * fields themselves (the rain's hours and peak, the feel drift,
     * the pressure's drop and floor, the day-over-day difference).
     */
    fun allowedNumbers(): Set<Int> {
        val out = base.allowedNumbers().toMutableSet()
        fun scan(s: String?) {
            if (s == null) return
            Regex("\\d+").findAll(s).forEach { it.value.toIntOrNull()?.let(out::add) }
        }
        scan(clothingWord)
        scan(umbrellaWord)
        scan(sunscreenWord)
        scan(rainTimeline)
        scan(feelTimeline)
        scan(pressureDetail)
        scan(diffDetail)
        return out
    }

    /** Cache key for a generated explanation: all the facts, hashed. */
    fun cacheKey(): String {
        val raw = listOf(
            base.cacheKey(),
            clothingWord ?: "-", umbrellaWord ?: "-", sunscreenWord ?: "-",
            rainTimeline, feelTimeline ?: "-", pressureDetail, diffDetail ?: "-"
        ).joinToString("|")
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

/**
 * Summaries of the day's hours, in words, for the explanation's
 * facts. Built only from hours that exist — a partial day simply
 * yields a shorter summary, never an invented one.
 */
object DetailTimelines {

    /** "2.5" / "3" — a measured value without a trailing .0. */
    private fun numText(v: Double): String =
        if (v == Math.floor(v)) v.toInt().toString() else String.format("%.1f", v)

    /**
     * When the rain falls: the wet span and its peak. Wet is the
     * umbrella rule's own threshold (precip >= 0.1, or a
     * probability of 30%+ where the source gives one).
     */
    fun rainTimeline(hours: List<HourEntry>): String {
        val wet = hours.sortedBy { it.hour }
            .filter { it.precip >= 0.1 || (it.precipProb ?: 0) >= 30 }
        if (wet.isEmpty()) return "雨の時間帯はない（雨の予報はない）"
        val first = wet.first().hour
        val last = wet.last().hour
        val peak = if (wet.any { it.precip >= 0.1 }) {
            wet.maxByOrNull { it.precip }!!
        } else {
            wet.maxByOrNull { it.precipProb ?: 0 }!!
        }
        val peakText = when {
            peak.precip >= 0.1 ->
                "${peak.hour}時ごろがいちばん強く、雨量は1時間に約${numText(peak.precip)}ミリ"
            (peak.precipProb ?: 0) > 0 ->
                "${peak.hour}時ごろがピークで、降水確率は${peak.precipProb}%"
            else -> "${peak.hour}時ごろがピーク"
        }
        val span = if (first == last) {
            "${first}時ごろだけ雨の時間帯"
        } else {
            "${first}時ごろから${last}時ごろまで雨の時間帯"
        }
        return "$span。$peakText"
    }

    /**
     * The feel's drift across the day (morning / midday / night
     * averages of the apparent temperature). Needs at least two
     * bands with data, else null — one band is not a drift.
     */
    fun feelTimeline(hours: List<HourEntry>): String? {
        fun avg(range: IntRange): Int? {
            val vs = hours.filter { it.hour in range }
                .map { it.apparent }.filter { it.isFinite() }
            return if (vs.isEmpty()) null else vs.average().roundToInt()
        }
        val parts = listOfNotNull(
            avg(5..10)?.let { "朝は約${it}℃" },
            avg(11..16)?.let { "昼は約${it}℃" },
            avg(17..22)?.let { "夜は約${it}℃" }
        )
        return if (parts.size < 2) null else parts.joinToString("、") + "の体感"
    }
}

object ExplainPrompt {

    /**
     * Plain text in, plain text out — no JSON, the same call as
     * the one-liner (docs/FEATURE_v0.1.51.md): the safety net is
     * [ExplainValidator], not a schema. The model is asked for a
     * few sentences, one per viewpoint, in the app's own order:
     * feel and clothing first, then rain, then pressure, then sun.
     */
    fun build(f: DayDetailFacts): String {
        val b = f.base
        val feel = if (b.feelMinC != null && b.feelMaxC != null) {
            if (b.feelMinC == b.feelMaxC) "${b.feelMinC}℃くらい"
            else "${b.feelMinC}℃から${b.feelMaxC}℃くらい"
        } else {
            "不明"
        }
        val facts = buildList {
            add("- 対象: ${b.dayWord}（比べる相手は${b.baseWord}）")
            add("- ${b.baseWord}との体感の差: ${b.diffWord}")
            f.diffDetail?.let { add("- 体感の差の内訳: $it") }
            add("- 天気: ${b.weatherWord}")
            add("- 体感温度（外出の時間帯）: $feel")
            f.feelTimeline?.let { add("- 体感の移り変わり: $it") }
            f.clothingWord?.let { add("- 服装の答え: $it") }
            add("- 雨: ${b.rain}")
            add("- 雨の時間帯: ${f.rainTimeline}")
            f.umbrellaWord?.let { add("- 傘の答え: $it") }
            add("- 気圧: ${f.pressureDetail}")
            add("- 紫外線: ${b.uvWord}")
            f.sunscreenWord?.let { add("- 日焼け止めの答え: $it") }
        }.joinToString("\n")
        return """
            あなたは天気アプリの案内役です。下の「今日の情報」だけを使って、その日の天気の詳しい解説とアドバイスを書いてください。

            条件:
            - 日本語で、200字から350字くらいの文章。3文から5文で、話題ごとに文を分ける。
            - 次の観点を、この順で触れる。
              1. なぜその体感・服装になるのか（比べる相手との差と、体感の移り変わりから理由を伝える）
              2. 雨の時間帯と傘の使い方（雨がない日は、そのことに短く触れるだけでよい）
              3. 気圧の見通しと体調へのひとこと。体調のことは「かもしれません」「やすいかも」のような確率の言い方だけにし、断定しない
              4. 紫外線が「強い」か「とても強い」日だけ、日差し対策にも触れる
            - 情報にない数値・時刻・事実を作らない。数値は情報にあるものだけを使う。
            - 病気の名前、薬の話、医療の助言はしない。
            - 服装・傘の答えと食い違うことを書かない。
            - 見出し・箇条書き・記号の装飾は付けず、普通の文章だけで書く。
            - 服装・傘・日焼け止めの結論そのものはアプリが別に出すので、そのまま繰り返さず、理由と過ごし方の工夫を伝える。

            今日の情報:
            $facts

            解説:
        """.trimIndent()
    }
}

object ExplainValidator {

    /** Hard cap for a shown explanation (the prompt asks for 200–350). */
    const val MAX_CHARS = 400

    /**
     * Floor for a shown explanation: below this the text is a
     * one-liner, not an explanation (Home's line caps at 60), and
     * the card stays hidden rather than dressing a fragment up as
     * the detailed surface.
     */
    const val MIN_CHARS = 80

    /**
     * Cleans a raw model output into a showable explanation, or
     * returns null when it must not be shown: too short or too
     * long, a forbidden word, or a digit that appears in no fact
     * (an invented number). Markdown dressing the model was told
     * not to emit (headings, bullets, list numbers, code fences)
     * is stripped and the lines are joined — Japanese prose reads
     * the same unbroken — but nothing else is forgiven.
     */
    fun clean(raw: String, facts: DayDetailFacts): String? {
        val lines = raw.replace("```", " ").lines().map { line ->
            var s = line.trim()
            s = s.replace(Regex("^[#＃]+\\s*"), "")
            s = s.replace(Regex("^[・\\-＊*●○]\\s*"), "")
            s = s.replace(Regex("^\\d+[.、)）]\\s+"), "")
            s.trim()
        }.filter { it.isNotEmpty() }
        var text = lines.joinToString("")
        text = text.trim('「', '」', '『', '』', '"', '“', '”', ' ', '　')
        if (text.length < MIN_CHARS || text.length > MAX_CHARS) return null
        if (AI_FORBIDDEN_WORDS.any { text.contains(it) }) return null
        if (contradictsFeel(text, facts.base, wholeDay = false)) return null
        val allowed = facts.allowedNumbers()
        val invented = Regex("\\d+").findAll(text)
            .mapNotNull { it.value.toIntOrNull() }
            .any { it !in allowed }
        if (invented) return null
        return text
    }
}
