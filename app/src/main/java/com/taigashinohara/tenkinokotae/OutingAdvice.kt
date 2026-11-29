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
    val returnLine: String,
    val coverageNote: String?,
    val hours: List<HourEntry>,
    val conclusion: String,
    val remainingTrip: Boolean = false,
    val comparisonPhrase: String? = null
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

/** [now] is local to the forecast. While out, rain and UV cover the rest of the outing. */
fun outingAdvice(
    forecast: Forecast,
    date: LocalDate,
    hours: OutingHours = OutingHours(),
    feelOffset: Int = 0,
    base: String = "昨日",
    now: LocalDateTime? = null
): OutingAdvice {
    val trip = forecast.trip(date, hours)
    val entries = trip.values.toList()
    val count = hours.offsets.count()
    val temperatures = entries.map { it.apparent }.filter { it.isFinite() }
    val winds = entries.map { it.wind }.filter { it.isFinite() }
    val average = temperatures.average()
    val clothing = if (average.isFinite() && winds.isNotEmpty()) {
        Rules.clothing(average, winds.max(), feelOffset)
    } else null

    val previous = forecast.trip(date.minusDays(1), hours)
    val matchedDiffs = trip.mapNotNull { (offset, hour) ->
        previous[offset]?.let { hour.apparent - it.apparent }?.takeIf { it.isFinite() }
    }
    val comparisonPhrase = if (matchedDiffs.isEmpty()) null else Rules.diffWord(matchedDiffs.average(), base).phrase
    val conclusion = when {
        clothing == null -> "服装の判断に必要な予報がありません"
        comparisonPhrase == null -> clothing.lead
        else -> "${comparisonPhrase}。${clothing.lead}"
    }

    val returnOffset = hours.offsets.last
    val departure = date.atTime(hours.start, 0)
    val arrival = date.atStartOfDay().plusHours(returnOffset.toLong())
    val finished = now != null && now >= arrival
    // The outing ends at the scheduled return. Until then, include its hourly forecast.
    val currentOffset = now?.takeIf { it >= departure && it < arrival }?.let {
        if (it.toLocalDate() == date) it.hour else it.hour + 24
    }
    val decisionHours = (currentOffset ?: hours.start)..returnOffset
    val umbrella = trip.umbrellaFor(decisionHours, currentOffset)
    val uvs = decisionHours.mapNotNull { trip[it]?.uv?.takeIf(Double::isFinite) }
    val uvMax = uvs.maxOrNull()?.takeIf { uvs.size == decisionHours.count() || it >= 3.0 }
    val sunscreen = uvMax?.let(Rules::sunscreen)

    // Compare actual temperatures at the trip's ends to a warmer part of the same outing.
    val peak = temperatures.maxOrNull()
    fun cooler(offset: Int): Boolean {
        val sample = trip[offset] ?: return false
        if (peak == null || !sample.apparent.isFinite() || peak - sample.apparent < 5.0) return false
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
    val returnLine = if (finished) {
        val endDate = if (arrival.toLocalDate() == now?.toLocalDate()) "" else "${arrival.monthValue}月${arrival.dayOfMonth}日"
        "帰り：${endDate}${arrival.hour}時で外出時間は終了"
    } else {
        val returnUmbrella = if (currentOffset != null) umbrella else {
            trip.umbrellaFor(maxOf(hours.start, returnOffset - 2)..returnOffset, null)
        }
        val returnHour = hourLabel(returnOffset, currentOffset ?: 0)
        val rainAction = when (returnUmbrella?.level) {
            Rules.UmbrellaLevel.NEED -> "雨傘が必要"
            Rules.UmbrellaLevel.FOLDING -> "折りたたみ傘を"
            Rules.UmbrellaLevel.NONE -> "雨傘は不要"
            null -> "雨の予報が足りず、傘は未判定"
        }
        val returnTiming = when {
            currentOffset != null -> "今から${returnHour}の帰宅まで、"
            returnUmbrella != null && returnUmbrella.level != Rules.UmbrellaLevel.NONE -> "${returnUmbrella.note}。"
            else -> "${returnHour}ごろ、"
        }
        "帰り：${returnTiming}${rainAction}" + if (coolReturn) "。羽織りもあると安心" else ""
    }
    val coverageNote = when {
        trip.isEmpty() -> "外出時間の予報がまだありません"
        entries.size < count || decisionHours.any { trip[it]?.precip?.isFinite() != true } ||
            uvs.size < decisionHours.count() ||
            temperatures.size < count || winds.size < count -> "外出時間の予報は一部未取得です"
        else -> null
    }
    return OutingAdvice(date, clothing, umbrella, sunscreen, uvMax, layerNote, returnLine,
        coverageNote, entries, conclusion, remainingTrip = currentOffset != null, comparisonPhrase = comparisonPhrase)
}
