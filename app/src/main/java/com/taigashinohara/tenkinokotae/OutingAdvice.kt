package com.taigashinohara.tenkinokotae

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

/** Both endpoints are included. A return hour earlier than departure belongs to the following day. */
data class OutingHours(val start: Int = 7, val end: Int = 22) {
    init {
        require(start in 0..23 && end in 0..23)
    }

    val label: String get() = "${start}時〜${if (end < start) "翌" else ""}${end}時"
    internal val offsets: IntRange get() = start..(if (end < start) end + 24 else end)
}

data class OutingAdvice(
    val date: LocalDate,
    val clothing: Rules.Clothing?,
    val umbrella: Rules.Umbrella?,
    val sunscreen: Rules.Sunscreen?,
    val uvMax: Double?,
    val layerNote: String?,
    val returnContrast: String?,
    val coverageNote: String?,
    val hours: List<HourEntry>,
    val decisionEntries: List<HourEntry>,
    val clothingPartial: Boolean,
    val remainingTrip: Boolean,
    val finished: Boolean,
    val decisionWindow: String,
    val returnHourLabel: String,
    val comparisonPhrase: String?,
    /** 前日比の数値（外出窓の同一時刻同士の平均差）。比べる時刻が無い日は null。[comparisonPhrase] と同じ材料。 */
    val comparisonDiff: Double?,
    /** 前日の同じ時間帯の服装。全時間がそろわない日は null（「同じ服で」と言い切らない）。 */
    val previousClothing: Rules.Clothing? = null,
    /** 天気への備えの一言（雪・雨の強風・猛暑）。 */
    val weatherNote: String? = null,
    /** 外出の終わりまで、この服のままで足りると予報から言える。 */
    val settled: Boolean = false
) {
    /** 風が服や傘に響く強さか。人物の仕草と同じ閾値。 */
    val windy: Boolean get() = decisionEntries.any { it.wind.isFinite() && it.wind >= PersonMood.WIND_MS }

    /** 傘の要る時間に降るのが雪だけか。 */
    val snow: Boolean get() = decisionEntries.filter { it.isWet() }.let { wet -> wet.isNotEmpty() && wet.all { it.isSnow() } }

    /** 外出する時間の体感の平均。 */
    private val feel: Double? get() =
        decisionEntries.map { it.apparent }.filter(Double::isFinite).takeIf { it.isNotEmpty() }?.average()

    /** 前日と比べられない日の体感の言葉。 */
    val feelWord: String get() = feel?.let(Rules::feelWord) ?: "予報が不足しています"

    /** 前日比の言葉。暑い日は「暑い」、夏の下降は「涼しい」と言う。 */
    fun diffHeadline(base: String): Rules.DiffHeadline? =
        comparisonDiff?.let { Rules.diffHeadline(it, base, feel) }
}

/** 傘の判定と同じ、降るとみなす下限。 */
private fun HourEntry.isWet() = precip >= 0.1 || (precipProb ?: 0) >= 30
private fun HourEntry.isSnow() = weatherCode in PersonFigure.SNOW_CODES

internal fun Forecast.trip(date: LocalDate, hours: OutingHours): Map<Int, HourEntry> {
    val first = day(date.toString())
    val next = if (hours.end < hours.start) day(date.plusDays(1).toString()) else null
    return buildMap {
        for (offset in hours.offsets) {
            val day = if (offset < 24) first else next
            day?.hour(offset % 24)?.let { put(offset, it) }
        }
    }
}

private fun hourLabel(offset: Int, reference: Int = 0) =
    "${if (offset / 24 > reference / 24) "翌" else ""}${offset % 24}時"

private fun Map<Int, HourEntry>.umbrellaFor(offsets: IntRange, currentOffset: Int?): Rules.Umbrella? {
    val samples = offsets.mapNotNull { this[it] }
    val answer = Rules.umbrella(samples)
    if (answer.level == Rules.UmbrellaLevel.NONE) {
        if (samples.count { it.precip.isFinite() } != offsets.count()) return null
        if (currentOffset == null) return answer
        return answer.copy(note = "今から${hourLabel(offsets.last, currentOffset)}まで雨の心配は小さめ")
    }
    return answer.copy(note = wetTiming(offsets, currentOffset, unsure = answer.level == Rules.UmbrellaLevel.FOLDING))
}

/** いつ降り、いつやむか。「17時ごろから雨」「10時ごろまで雨」「14〜15時ごろ雨かも」。 */
private fun Map<Int, HourEntry>.wetTiming(offsets: IntRange, currentOffset: Int?, unsure: Boolean): String {
    val wet = offsets.filter { this[it]?.isWet() == true }
    if (wet.isEmpty()) return ""
    val word = when {
        wet.all { getValue(it).isSnow() } -> "雪"
        wet.any { getValue(it).isSnow() } -> "雨か雪"
        else -> "雨"
    } + if (unsure) "かも" else ""
    val first = wet.first()
    val last = wet.last()
    fun label(offset: Int) = hourLabel(offset, currentOffset ?: 0)
    // A gap in the forecast must not read as the rain having stopped.
    val endKnown = (last + 1..offsets.last).all { this[it]?.precip?.isFinite() == true }
    return when {
        wet.size == offsets.count() && wet.size > 1 -> if (currentOffset == null) "外出中ずっと$word" else "帰宅までずっと$word"
        wet.size < last - first + 1 -> if (first == currentOffset) "今から時々$word" else "${label(first)}ごろから時々$word"
        first == currentOffset -> when {
            last == first || !endKnown -> "今の時間帯に$word"
            else -> "${label(last)}ごろまで$word"
        }
        last == first -> "${label(first)}ごろ$word"
        last == offsets.last || !endKnown -> "${label(first)}ごろから$word"
        else -> "${label(first).removeSuffix("時")}〜${label(last)}ごろ$word"
    }
}

/** 飲み物を勧める体感温度（℃）。 */
private const val HOT_PEAK = 33.0

/** [now] is local to the forecast. While out, all actionable advice covers the current hour through arrival. */
fun outingAdvice(
    forecast: Forecast,
    date: LocalDate,
    hours: OutingHours = OutingHours(),
    feelOffset: Int = 0,
    base: String = "昨日",
    now: LocalDateTime? = null
): OutingAdvice {
    val trip = forecast.trip(date, hours)
    val returnOffset = hours.offsets.last
    val departure = date.atTime(hours.start, 0)
    val arrival = date.atStartOfDay().plusHours(returnOffset.toLong())
    val finished = now != null && now >= arrival
    // The outing ends at the scheduled return. Until then, include its hourly forecast.
    val currentOffset = now?.takeIf { it >= departure && it < arrival }?.let {
        if (it.toLocalDate() == date) it.hour else it.hour + 24
    }
    val decisionHours = (currentOffset ?: hours.start)..returnOffset
    val decisionEntries = decisionHours.mapNotNull { trip[it] }
    val expected = decisionHours.count()
    val temperatures = decisionEntries.map { it.apparent }.filter(Double::isFinite)
    val winds = decisionEntries.map { it.wind }.filter(Double::isFinite)
    val clothing = if (temperatures.isNotEmpty() && winds.isNotEmpty()) {
        Rules.clothing(temperatures.average(), winds.max(), feelOffset)
    } else null
    val clothingIncomplete = temperatures.size < expected || winds.size < expected

    val previous = forecast.trip(date.minusDays(1), hours)
    val matchedDiffs = decisionHours.mapNotNull { offset ->
        val temperature = trip[offset]?.apparent ?: return@mapNotNull null
        val previousTemperature = previous[offset]?.apparent ?: return@mapNotNull null
        (temperature - previousTemperature).takeIf(Double::isFinite)
    }
    val comparisonDiff = if (matchedDiffs.isEmpty()) null else matchedDiffs.average()
    val previousEntries = decisionHours.mapNotNull { previous[it] }
        .filter { it.apparent.isFinite() && it.wind.isFinite() }
    val previousClothing = if (previousEntries.size < expected || clothingIncomplete) null else {
        Rules.clothing(previousEntries.map { it.apparent }.average(), previousEntries.maxOf { it.wind }, feelOffset)
    }
    val comparisonPhrase = comparisonDiff?.let {
        Rules.diffWord(it, base, temperatures.takeIf { t -> t.isNotEmpty() }?.average()).phrase
    }
    val umbrella = trip.umbrellaFor(decisionHours, currentOffset)
    val uvs = decisionEntries.map { it.uv }.filter(Double::isFinite)
    val uvMax = uvs.maxOrNull()?.takeIf { uvs.size == expected || it >= 3.0 }
    val sunscreen = uvMax?.let(Rules::sunscreen)

    // Compare actual temperatures at the trip's ends to a warmer part of the same outing.
    val peak = temperatures.maxOrNull()
    fun cooler(offset: Int): Boolean {
        val sample = trip[offset] ?: return false
        if (peak == null || !sample.apparent.isFinite() || !sample.wind.isFinite() || peak - sample.apparent < 5.0) return false
        // A dip from a hot afternoon to a still-hot evening does not call for another layer.
        return Rules.clothing(sample.apparent, sample.wind, feelOffset).rank >= 2
    }
    /** その時刻に、着て出る服では足りないもの。足りていれば null。 */
    fun missingLayer(offset: Int): String? {
        if (!cooler(offset)) return null
        val sample = trip.getValue(offset)
        val rank = clothing?.rank ?: return "羽織り"
        return when {
            Rules.clothing(sample.apparent, sample.wind, feelOffset).rank <= rank -> null
            rank <= 1 -> "羽織り"
            rank == 2 -> "上着"
            rank <= 4 -> "マフラー"
            else -> "手袋"
        }
    }
    val returnLayer = missingLayer(returnOffset)
    val departureLayer = if (now == null || now <= departure) missingLayer(hours.start) else null
    val layerNote = when {
        finished -> null
        returnLayer != null -> "帰るころは冷える。${returnLayer}を持って"
        departureLayer != null -> "出発時は冷える。${departureLayer}を足して"
        else -> null
    }
    val wetHours = decisionEntries.filter { it.isWet() }
    val weatherNote = when {
        finished || (umbrella?.level != Rules.UmbrellaLevel.NEED && (peak ?: 0.0) < HOT_PEAK) -> null
        umbrella?.level == Rules.UmbrellaLevel.NEED && wetHours.any { it.isSnow() } -> "足元に注意。滑りにくい靴で"
        umbrella?.level == Rules.UmbrellaLevel.NEED &&
            wetHours.any { it.wind.isFinite() && it.wind >= PersonMood.WIND_MS } -> "風も強い。丈夫な傘で"
        (peak ?: 0.0) >= HOT_PEAK -> "体感${peak!!.roundToInt()}℃まで上がる。飲み物を持って"
        else -> null
    }
    val returnHour = hourLabel(returnOffset, currentOffset ?: 0)
    val decisionWindow = if (currentOffset == null) "${hours.start}〜$returnHour" else "今〜$returnHour"
    val returnContrast = when {
        finished -> {
            val endDate = if (arrival.toLocalDate() == now.toLocalDate()) "" else "${arrival.monthValue}月${arrival.dayOfMonth}日"
            "${endDate}${arrival.hour}時で外出時間は終了"
        }
        currentOffset != null -> null
        else -> {
            val late = trip.umbrellaFor(maxOf(hours.start, returnOffset - 2)..returnOffset, null)
            when {
                late == null -> "${returnHour}の帰宅ごろは雨の予報が不足しています"
                late.level == umbrella?.level -> null
                late.level == Rules.UmbrellaLevel.NONE -> "${returnHour}の帰宅ごろは雨の心配は小さめ"
                else -> "${returnHour}の帰宅ごろは${late.title}"
            }
        }
    }
    val scope = if (currentOffset == null) "外出時間" else "帰宅まで"
    val coverageNote = when {
        decisionEntries.isEmpty() -> "${scope}の予報がまだありません"
        clothingIncomplete || decisionEntries.count { it.precip.isFinite() } < expected ||
            uvs.size < expected -> "${scope}の予報は一部未取得です"
        else -> null
    }
    // 「この服で大丈夫」は、欠測がなく、雨も強風もなく、どの時間も平均から5℃以内の日だけ言う。
    val average = temperatures.average()
    val settled = !finished && coverageNote == null && clothing != null && layerNote == null && weatherNote == null &&
        umbrella?.level == Rules.UmbrellaLevel.NONE && winds.max() < PersonMood.WIND_MS &&
        temperatures.all { abs(it - average) <= 5.0 }
    return OutingAdvice(
        date = date, clothing = clothing, umbrella = umbrella, sunscreen = sunscreen,
        uvMax = uvMax, layerNote = layerNote, returnContrast = returnContrast, coverageNote = coverageNote,
        hours = trip.values.toList(), decisionEntries = decisionEntries,
        clothingPartial = clothing != null && clothingIncomplete, remainingTrip = currentOffset != null,
        finished = finished, decisionWindow = decisionWindow, returnHourLabel = returnHour,
        comparisonPhrase = comparisonPhrase, comparisonDiff = comparisonDiff,
        previousClothing = previousClothing, weatherNote = weatherNote, settled = settled
    )
}

/** The disc shows one forecast hour. Clothing and gear still cover the whole decision window. */
internal fun Forecast.discHour(date: LocalDate, hours: OutingHours, now: LocalDateTime): HourEntry? {
    val time = maxOf(date.atTime(hours.start, 0), now)
    val day = day(time.toLocalDate().toString()) ?: return null
    return day.hour(time.hour) ?: day.hours.minByOrNull { kotlin.math.abs(it.hour - time.hour) }
}

/** Match the rain streaks when the provider reports precipitation with a dry or missing code. */
internal fun HourEntry.discCode(): Int = when {
    skyGroupForCode(weatherCode) in setOf(SkyGroup.SNOW, SkyGroup.THUNDER, SkyGroup.RAIN) -> weatherCode
    precip >= 0.1 -> 61
    else -> weatherCode
}
