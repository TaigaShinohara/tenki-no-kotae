package com.taigashinohara.tenkinokotae

import android.content.SharedPreferences
import java.time.LocalDate
import java.time.LocalTime

internal data class ForecastDates(
    val active: LocalDate, val next: LocalDate, val selected: LocalDate,
    val activeAvailable: Boolean, val nextAvailable: Boolean, val preferred: LocalDate
) {
    val missingAutomaticNext get() = preferred == next && !nextAvailable
}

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

    fun preferredDate(active: ForecastTarget, widget: Boolean): LocalDate =
        if (widget) active.widgetDate else preferredDate(
            active.localNow.toLocalDate(), active.localNow.toLocalTime(), active.hours
        )

    /** Keep the user's choice separate from a temporary fallback when only one outing is available. */
    private fun dates(
        active: ForecastTarget, activeAvailable: Boolean, nextAvailable: Boolean, widget: Boolean
    ): ForecastDates {
        val preferred = preferredDate(active, widget)
        val next = active.date.plusDays(1)
        val selected = if (nextAvailable && (preferred == next || !activeAvailable)) next else active.date
        return ForecastDates(active.date, next, selected, activeAvailable, nextAvailable, preferred)
    }

    /** Home may prefer tomorrow at 19:00. The widget stays on the way home until arrival. */
    fun load(city: City, now: Long, widget: Boolean = false): Pair<ForecastDates, ForecastRecord>? {
        val active = ForecastTarget.widget(prefs, now)
        val (current, next) = ForecastStore.forOutings(prefs, city, now, active)
        val days = dates(active, current != null, next != null, widget)
        val record = (if (days.selected == days.active) current else next) ?: return null
        return days to record
    }

    fun resolve(forecast: Forecast, today: LocalDate, time: LocalTime, hours: OutingHours): ForecastDates {
        val active = ForecastTarget(hours.activeDate(today, time), hours, today.atTime(time))
        return dates(active, active.score(forecast) > 0, active.next.score(forecast) > 0, widget = false)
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
