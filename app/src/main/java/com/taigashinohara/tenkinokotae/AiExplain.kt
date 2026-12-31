package com.taigashinohara.tenkinokotae

import java.security.MessageDigest
import kotlin.math.roundToInt

/** Keep rain timing, pressure and UV in the measured forecast. The model explains the outfit. */
data class DayDetailFacts(
    val base: DayFacts,
    val clothingWord: String?,
    val feelTimeline: String?,
    val diffDetail: String?
) {
    fun cacheKey(): String {
        val raw = listOf("outing-v2", base.cacheKey(), clothingWord, feelTimeline, diffDetail).joinToString("|")
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** Match the entire signed temperature, never an unrelated hour or a decimal fragment. */
    fun temperatures() = buildSet {
        base.feelMinC?.let { add("$it℃") }
        base.feelMaxC?.let { add("$it℃") }
        for (field in listOfNotNull(feelTimeline, diffDetail)) {
            Regex("-?\\d+℃").findAll(field).forEach { add(it.value) }
        }
    }
}

object DetailTimelines {
    /**
     * The feel's drift across the day (morning / midday / night
     * averages of the apparent temperature). Needs at least two
     * bands with data, else null — one band is not a drift.
     */
    fun feelTimeline(hours: List<HourEntry>): String? {
        // The input is in trip order. A single morning/day/night sequence cannot describe two dates.
        if (hours.zipWithNext().any { (a, b) -> a.hour > b.hour }) return null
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
    fun build(f: DayDetailFacts): String {
        val b = f.base
        return buildList {
            add("外出中の体感に合わせて服を調節する理由と工夫を、次の情報だけで伝えてください。")
            add("外出する人に直接、自然な日本語で2文、60〜100字。最初に体感、次に服装の工夫を一つ。")
            add("情報にない事実や数値を作らない。自分の行動や大げさな表現は書かない。")
            add("体感温度以外の数字、天気、雨、傘、気圧、体調には触れない。医療の助言はしない。")
            add("対象は${b.dayWord}の外出。${b.baseWord}との比較または体感の目安は「${b.diffWord}」。")
            if (b.feelMinC != null && b.feelMaxC != null) add("体感温度は${b.feelMinC}℃〜${b.feelMaxC}℃。")
            f.diffDetail?.let { add(it) }
            f.feelTimeline?.let { add(it) }
            f.clothingWord?.let { add("服装の答え: $it") }
        }.joinToString("\n")
    }
}

object ExplainValidator {
    const val MIN_CHARS = 30
    const val MAX_CHARS = 120
    private val otherTopics = Regex("雨|雪|傘|降水|降る|晴れ|気圧|体調|必ず|絶対|完全な|万全の|ミリ|mm|hPa|[％%]")
    private val numbers = Regex("[+−ー-]?[\\p{Nd}]+(?:[.．][\\p{Nd}]+)?℃?")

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
        if (otherTopics.containsMatchIn(text)) return null
        val temperatures = facts.temperatures()
        if (numbers.findAll(text).any { it.value !in temperatures }) return null
        return text
    }
}
