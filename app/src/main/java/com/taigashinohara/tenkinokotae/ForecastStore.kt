package com.taigashinohara.tenkinokotae

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.Instant
import org.json.JSONObject

internal enum class ForecastSource(val prefix: String) {
    PRIMARY("cache"), BACKUP("metcache");

    fun parse(body: String): Forecast = when (this) {
        PRIMARY -> WeatherApi.parse(JSONObject(body))
        BACKUP -> MetApi.parse(JSONObject(body))
    }
}

internal data class ForecastRecord(
    val forecast: Forecast,
    val source: ForecastSource,
    val fetchedAt: Long,
    val requestedAt: Long
)

/** Count usable clothing, rain and UV inputs within the chosen outing, including the next day. */
internal data class ForecastTarget(val date: LocalDate, val hours: OutingHours) {
    val completeScore: Int get() = hours.offsets.count() * 3

    fun score(forecast: Forecast): Int = forecast.trip(date, hours).values.sumOf { hour ->
        listOf(hour.apparent.isFinite() && hour.wind.isFinite(),
            hour.precip.isFinite() || (hour.precipProb ?: 0) >= 30, hour.uv.isFinite()).count { it }
    }

    companion object {
        fun widget(prefs: SharedPreferences, now: Long): ForecastTarget {
            val local = Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo)
            val hours = prefs.outingHours()
            return ForecastTarget(hours.activeDate(local.toLocalDate(), local.toLocalTime()), hours)
        }
    }
}

/** The activity and widget worker share the original per-city, per-provider cache. */
internal object ForecastStore {
    const val REFRESH_MS = 3 * 60 * 60 * 1000L
    const val EXPIRY_MS = 24 * 60 * 60 * 1000L
    // Bound memory to one current and one retained body per source. Fresh fetches are parsed on the I/O thread before publishing.
    private val parsedBodies = mutableMapOf<String, Pair<String, ForecastRecord>>()

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("tenki_prefs", Context.MODE_PRIVATE)

    fun city(prefs: SharedPreferences): City =
        Cities.byName(prefs.getString("city", "大阪") ?: "大阪")

    fun valid(fetchedAt: Long, now: Long): Boolean =
        fetchedAt > 0 && now - fetchedAt in 0 until EXPIRY_MS

    /** A slow, older request must never overwrite a newer result from the same source. */
    @Synchronized
    fun save(
        prefs: SharedPreferences, city: City, source: ForecastSource, body: String,
        requestedAt: Long, fetchedAt: Long, target: ForecastTarget? = null
    ): ForecastRecord {
        val parsed = source.parse(body)
        require(parsed.days.any { it.hours.isNotEmpty() }) { "利用できる予報がありません" }
        if (target != null) require(target.score(parsed) > 0) { "選択した外出時間の予報がありません" }
        val prefix = source.prefix
        val previousAt = prefs.getLong("${prefix}_at_${city.name}", 0L)
        val previousRequest = prefs.getLong("${prefix}_request_${city.name}", previousAt)
        if (requestedAt < previousRequest && previousAt <= fetchedAt) {
            read(prefs, city, source)?.let { return it }
        }
        val edit = prefs.edit()
        // A rolling MET forecast can lose the start of today's outing. Retain one full(er) prior
        // response alongside the latest, so tomorrow can still use the newly fetched forecast.
        if (valid(previousAt, fetchedAt)) {
            val window = target ?: ForecastTarget.widget(prefs, fetchedAt)
            val previous = read(prefs, city, source)
            val newScore = window.score(parsed)
            if (previous != null && window.score(previous.forecast) > newScore) {
                val retainedPrefix = "retained_$prefix"
                val existing = read(prefs, city, source, retainedPrefix)?.takeIf { valid(it.fetchedAt, fetchedAt) }
                if (existing == null || window.score(previous.forecast) >= window.score(existing.forecast)) {
                    edit.putString("${retainedPrefix}_${city.name}", prefs.getString("${prefix}_${city.name}", null))
                        .putLong("${retainedPrefix}_at_${city.name}", previous.fetchedAt)
                        .putLong("${retainedPrefix}_request_${city.name}", previous.requestedAt)
                }
            }
        }
        edit.putString("${prefix}_${city.name}", body)
            .putLong("${prefix}_at_${city.name}", fetchedAt)
            .putLong("${prefix}_request_${city.name}", requestedAt).apply()
        return ForecastRecord(parsed, source, fetchedAt, requestedAt).also {
            parsedBodies[prefix] = body to it
        }
    }

    private fun read(
        prefs: SharedPreferences, city: City, source: ForecastSource, prefix: String = source.prefix
    ): ForecastRecord? {
        val fetched = prefs.getLong("${prefix}_at_${city.name}", 0L)
        val body = prefs.getString("${prefix}_${city.name}", null) ?: return null
        val requested = prefs.getLong("${prefix}_request_${city.name}", fetched)
        parsedBodies[prefix]?.let { (previous, record) ->
            if (previous == body && record.requestedAt == requested && record.fetchedAt == fetched) return record
        }
        val parsed = try { source.parse(body) } catch (_: Exception) { return null }
        if (parsed.days.none { it.hours.isNotEmpty() }) return null
        return ForecastRecord(parsed, source, fetched, requested).also {
            parsedBodies[prefix] = body to it
        }
    }

    /** MET begins at the current hour. Borrow only yesterday for comparison from the same city's primary cache. */
    @Synchronized
    fun previousDay(prefs: SharedPreferences, city: City, date: LocalDate, now: Long): DayForecast? {
        val acquired = prefs.getLong("cache_at_${city.name}", 0L)
        if (acquired <= 0L || now - acquired !in 0 until 3 * EXPIRY_MS) return null
        return read(prefs, city, ForecastSource.PRIMARY)?.forecast?.day(date.minusDays(1).toString())
    }

    /** Within the freshness window prefer coverage, then newer requests, then their primary over its hedge. */
    @Synchronized
    fun latest(
        prefs: SharedPreferences, city: City, now: Long, target: ForecastTarget? = null
    ): ForecastRecord? {
        val candidates = buildList<ForecastRecord> {
            for (source in ForecastSource.entries) {
                val prefixes = if (target == null) listOf(source.prefix)
                    else listOf(source.prefix, "retained_${source.prefix}")
                for (prefix in prefixes) {
                    if (!valid(prefs.getLong("${prefix}_at_${city.name}", 0L), now)) continue
                    read(prefs, city, source, prefix)?.let { add(it) }
                }
            }
        }
        return candidates.map { it to (target?.score(it.forecast) ?: 1) }
            .filter { it.second > 0 }
            .maxWithOrNull(compareBy({ it.second }, { it.first.requestedAt },
                { it.first.source == ForecastSource.PRIMARY }))?.first
    }
}
