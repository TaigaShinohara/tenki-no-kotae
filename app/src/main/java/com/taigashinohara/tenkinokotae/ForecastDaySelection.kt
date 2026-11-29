package com.taigashinohara.tenkinokotae

import android.content.SharedPreferences
import java.time.LocalDate
import java.time.LocalTime

internal data class ForecastDates(
    val active: LocalDate, val next: LocalDate, val selected: LocalDate,
    val nextAvailable: Boolean, val missingAutomaticNext: Boolean
)

internal class ForecastDaySelection(private val prefs: SharedPreferences) {
    private var periodKey = ""

    fun choose(date: LocalDate) {
        prefs.edit().putString("forecastSelectionPeriod", periodKey)
            .putString("forecastSelectedDate", date.toString()).apply()
    }

    fun preferredDate(today: LocalDate, time: LocalTime, hours: OutingHours): LocalDate {
        val active = hours.activeDate(today, time)
        val next = active.plusDays(1)
        val evening = hours.end >= hours.start && time.hour >= Rules.NIGHT_SWITCH_HOUR
        periodKey = "$active/${hours.start}/${hours.end}/$evening"
        val manual = if (prefs.getString("forecastSelectionPeriod", null) == periodKey) {
            prefs.getString("forecastSelectedDate", null)
        } else null
        return when (manual) {
            active.toString() -> active
            next.toString() -> next
            else -> if (evening) next else active
        }
    }

    fun resolve(forecast: Forecast, today: LocalDate, time: LocalTime, hours: OutingHours): ForecastDates {
        val active = hours.activeDate(today, time)
        val next = active.plusDays(1)
        val preferred = preferredDate(today, time, hours)
        val available = hours.offsets.any { offset ->
            forecast.day(next.plusDays((offset / 24).toLong()).toString())?.hour(offset % 24) != null
        }
        val selected = if (available) preferred else active
        return ForecastDates(active, next, selected, available, preferred == next && !available)
    }
}

/** Use continuous hours for the return after midnight (01:00 on the next day is 25). */
internal fun Forecast.displayDay(date: LocalDate, hours: OutingHours): DayForecast? {
    val first = day(date.toString())
    if (hours.end >= hours.start) return first
    val following = day(date.plusDays(1).toString())
    val samples = first?.hours.orEmpty().filter { it.hour >= hours.start } +
        following?.hours.orEmpty().filter { it.hour <= hours.end }.map { it.copy(hour = it.hour + 24) }
    if (samples.isEmpty()) return null
    val temps = samples.map { it.temp }.filter { it.isFinite() }
    return DayForecast(date.toString(), samples, temps.maxOrNull() ?: Double.NaN,
        temps.minOrNull() ?: Double.NaN, samples.map { it.apparent }.filter { it.isFinite() }.maxOrNull() ?: Double.NaN,
        samples.map { it.uv }.filter { it.isFinite() }.maxOrNull() ?: Double.NaN, "", "")
}
