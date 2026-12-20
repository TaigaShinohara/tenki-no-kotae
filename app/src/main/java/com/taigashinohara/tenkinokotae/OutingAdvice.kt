package com.taigashinohara.tenkinokotae

import java.time.LocalDate
import java.time.LocalDateTime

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
    val comparisonDiff: Double?
)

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
    val firstWet = offsets.firstOrNull { offset ->
        this[offset]?.let { it.precip >= 0.1 || (it.precipProb ?: 0) >= 30 } == true
    } ?: return answer
    val timing = if (firstWet == currentOffset) "今の時間帯" else "${hourLabel(firstWet, currentOffset ?: 0)}ごろ"
    return answer.copy(note = "${timing}に雨の可能性")
}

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
    val comparisonPhrase = comparisonDiff?.let { Rules.diffWord(it, base).phrase }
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
    val coolReturn = cooler(returnOffset)
    val layerNote = when {
        finished -> null
        coolReturn -> "帰るころは冷える。羽織りを持って"
        (now == null || now <= departure) && cooler(hours.start) -> "出発時は冷える。羽織りを持って"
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
    return OutingAdvice(
        date = date, clothing = clothing, umbrella = umbrella, sunscreen = sunscreen,
        uvMax = uvMax, layerNote = layerNote, returnContrast = returnContrast, coverageNote = coverageNote,
        hours = trip.values.toList(), decisionEntries = decisionEntries,
        clothingPartial = clothing != null && clothingIncomplete, remainingTrip = currentOffset != null,
        finished = finished, decisionWindow = decisionWindow, returnHourLabel = returnHour,
        comparisonPhrase = comparisonPhrase, comparisonDiff = comparisonDiff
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
