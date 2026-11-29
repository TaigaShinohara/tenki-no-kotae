package com.taigashinohara.tenkinokotae

import java.time.LocalDate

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
    val conclusion: String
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

private fun hourLabel(offset: Int) = "${if (offset >= 24) "翌" else ""}${offset % 24}時"

/** Derives each answer from the same outing. Missing samples cannot establish a dry or low-UV trip. */
fun outingAdvice(
    forecast: Forecast,
    date: LocalDate,
    hours: OutingHours = OutingHours(),
    feelOffset: Int = 0,
    base: String = "昨日"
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
    val conclusion = when {
        clothing == null -> "服装の判断に必要な予報がありません"
        matchedDiffs.isEmpty() -> clothing.lead
        else -> "${Rules.diffWord(matchedDiffs.average(), base).phrase}。${clothing.lead}"
    }

    val wetTimes = trip.filterValues { it.precip >= 0.1 || (it.precipProb ?: 0) >= 30 }.keys
    val precipitationComplete = entries.count { it.precip.isFinite() } == count
    val umbrella = when {
        wetTimes.isNotEmpty() -> {
            val first = hourLabel(wetTimes.first())
            val note = if (wetTimes.size == 1) "${first}ごろに雨の可能性" else "${first}ごろから雨の可能性"
            Rules.umbrella(entries).copy(note = note)
        }
        precipitationComplete -> Rules.umbrella(entries)
        else -> null
    }
    val uvs = entries.map { it.uv }.filter { it.isFinite() }
    val uvMax = uvs.maxOrNull()?.takeIf { uvs.size == count || it >= 3.0 }
    val sunscreen = uvMax?.let(Rules::sunscreen)

    val returnOffset = hours.offsets.last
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
        coolReturn -> "帰るころは冷える。羽織りを持って"
        cooler(hours.start) -> "出発時は冷える。羽織りを持って"
        else -> null
    }
    val returnStart = maxOf(hours.start, returnOffset - 2)
    val rainyReturn = wetTimes.firstOrNull { it >= returnStart }
    val returnComplete = (returnStart..returnOffset).all { offset ->
        trip[offset]?.let { it.precip.isFinite() && it.apparent.isFinite() } == true
    }
    val returnLine = when {
        rainyReturn != null && coolReturn -> "帰り：${hourLabel(rainyReturn)}ごろは雨。傘と羽織りを"
        rainyReturn != null -> "帰り：${hourLabel(rainyReturn)}ごろは雨。傘を持って"
        coolReturn -> "帰り：${hourLabel(returnOffset)}ごろは羽織りを"
        !returnComplete -> "帰りの予報は一部未取得です"
        else -> "帰り：${hourLabel(returnOffset)}ごろの雨の心配は小さめ"
    }
    val coverageNote = when {
        trip.isEmpty() -> "外出時間の予報がまだありません"
        entries.size < count || !precipitationComplete || uvs.size < count ||
            temperatures.size < count || winds.size < count -> "外出時間の予報は一部未取得です"
        else -> null
    }
    return OutingAdvice(date, clothing, umbrella, sunscreen, uvMax, layerNote, returnLine,
        coverageNote, entries, conclusion)
}
