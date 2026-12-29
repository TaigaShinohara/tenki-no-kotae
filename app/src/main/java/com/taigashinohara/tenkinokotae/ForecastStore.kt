package com.taigashinohara.tenkinokotae

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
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

internal data class SavedOuting(
    val record: ForecastRecord, val preferredAvailable: Boolean, val preferredComplete: Boolean
)

/** Count usable clothing, rain and UV inputs within the chosen outing, including the next day. */
internal data class ForecastTarget(val date: LocalDate, val hours: OutingHours, val localNow: LocalDateTime) {
    data class Coverage(val decision: Int, val outing: Int) : Comparable<Coverage> {
        override fun compareTo(other: Coverage): Int = compareValuesBy(this, other, { it.decision }, { it.outing })
    }

    private val decisionStart: Int
        get() {
            val hour = ChronoUnit.HOURS.between(date.atStartOfDay(), localNow.truncatedTo(ChronoUnit.HOURS))
            return if (hour in hours.start until hours.offsets.last) hour.toInt() else hours.start
        }
    /** 帰宅の時刻を過ぎたか。 */
    val finished: Boolean get() =
        ChronoUnit.HOURS.between(date.atStartOfDay(), localNow.truncatedTo(ChronoUnit.HOURS)) >= hours.offsets.last
    val next: ForecastTarget get() = copy(date = date.plusDays(1))
    val widgetDate: LocalDate get() = if (finished) date.plusDays(1) else date
    val completeScore: Int get() = (hours.offsets.last - decisionStart + 1) * 3
    fun score(forecast: Forecast): Int = coverage(forecast).decision

    private val HourEntry.hasClothing get() = apparent.isFinite() && wind.isFinite()
    private val HourEntry.hasRain get() = precip.isFinite() || (precipProb ?: 0) >= 30

    fun coverage(forecast: Forecast, missingFrom: Forecast? = null): Coverage {
        val start = decisionStart
        val other = missingFrom?.trip(date, hours).orEmpty()
        var decision = 0
        var outing = 0
        for ((offset, hour) in forecast.trip(date, hours)) {
            val covered = other[offset]
            val usable = listOf(
                hour.hasClothing && covered?.hasClothing != true,
                hour.hasRain && covered?.hasRain != true,
                hour.uv.isFinite() && covered?.uv?.isFinite() != true
            ).count { it }
            outing += usable
            if (offset >= start) decision += usable
        }
        return Coverage(decision, outing)
    }

    companion object {
        fun widget(prefs: SharedPreferences, now: Long): ForecastTarget {
            val local = Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo)
            val hours = prefs.outingHours()
            return ForecastTarget(hours.activeDate(local.toLocalDate(), local.toLocalTime()), hours, local.toLocalDateTime())
        }
    }
}

/** The activity and widget worker share the original per-city, per-provider cache. */
internal object ForecastStore {
    const val REFRESH_MS = 3 * 60 * 60 * 1000L
    const val EXPIRY_MS = 24 * 60 * 60 * 1000L
    // One current response and at most one retained response per outing and provider.
    private val parsedBodies = mutableMapOf<String, Pair<String, ForecastRecord>>()
    private fun retainedPrefixes(prefix: String) = listOf("retained_$prefix", "retained_next_$prefix")

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("tenki_prefs", Context.MODE_PRIVATE)

    /**
     * 利用者の地域。まだ選んでいなければ null で、予報は取りに行かない。
     * 以前の版は選ばなくても大阪を使っていたので、その予報が残っている端末は大阪のまま続ける。
     */
    fun city(prefs: SharedPreferences): City? {
        prefs.getString("city", null)?.let(Cities::byName)?.let { return it }
        return Cities.list.first().takeIf { prefs.contains("cache_${it.name}") || prefs.contains("metcache_${it.name}") }
    }

    fun valid(fetchedAt: Long, now: Long): Boolean =
        fetchedAt > 0 && now - fetchedAt in 0 until EXPIRY_MS

    /** An alternative day is worth saving, but must not stop a fetch for the preferred outing. */
    fun saveForOuting(
        prefs: SharedPreferences, city: City, source: ForecastSource, body: String,
        requestedAt: Long, fetchedAt: Long, widget: Boolean = false
    ): SavedOuting {
        val active = ForecastTarget.widget(prefs, fetchedAt)
        val preferred = active.copy(date = ForecastDaySelection(prefs).preferredDate(active, widget))
        val record = save(prefs, city, source, body, requestedAt, fetchedAt, active, allowNext = true)
        val score = preferred.score(record.forecast)
        return SavedOuting(record, score > 0, score == preferred.completeScore)
    }

    /** A slow, older request must never overwrite a newer result from the same source. */
    @Synchronized
    fun save(
        prefs: SharedPreferences, city: City, source: ForecastSource, body: String,
        requestedAt: Long, fetchedAt: Long, target: ForecastTarget? = null, allowNext: Boolean = false
    ): ForecastRecord {
        val parsed = source.parse(body)
        require(parsed.days.any { it.hours.isNotEmpty() }) { "利用できる予報がありません" }
        if (target != null) require(target.score(parsed) > 0 || (allowNext && target.next.score(parsed) > 0)) {
            "選択した外出時間の予報がありません"
        }
        val prefix = source.prefix
        val previousAt = prefs.getLong("${prefix}_at_${city.name}", 0L)
        val previousRequest = prefs.getLong("${prefix}_request_${city.name}", previousAt)
        if (requestedAt < previousRequest && previousAt <= fetchedAt) {
            read(prefs, city, source)?.let { return it }
        }
        val edit = prefs.edit()
        retainOutings(prefs, edit, city, source, fetchedAt, target ?: ForecastTarget.widget(prefs, fetchedAt), parsed)
        edit.putString("${prefix}_${city.name}", body)
            .putLong("${prefix}_at_${city.name}", fetchedAt)
            .putLong("${prefix}_request_${city.name}", requestedAt).apply()
        return ForecastRecord(parsed, source, fetchedAt, requestedAt).also {
            parsedBodies[prefix] = body to it
        }
    }

    /** A short evening response and tomorrow's full response can each be the only usable one. */
    private fun retainOutings(
        prefs: SharedPreferences, edit: SharedPreferences.Editor, city: City, source: ForecastSource,
        now: Long, active: ForecastTarget, incoming: Forecast
    ) {
        val slots = retainedPrefixes(source.prefix)
        val prior = (listOf(source.prefix) + slots).mapNotNull { prefix ->
            if (!valid(prefs.getLong("${prefix}_at_${city.name}", 0L), now)) return@mapNotNull null
            read(prefs, city, source, prefix)?.let { prefix to it }
        }
        if (prior.isEmpty()) return
        val retained = listOf(active, active.next).mapNotNull { target ->
            // Keep a whole response. A small supplement cannot replace a full day's data just because it is newer.
            prior.filter { target.coverage(it.second.forecast, missingFrom = incoming).outing > 0 }
                .maxWithOrNull(compareBy({ target.coverage(it.second.forecast) }, { it.second.requestedAt }))
        }.distinctBy { it.first }
        // Read both old slots before applying the edit. At midnight yesterday's second slot can become today's first.
        for ((index, slot) in slots.withIndex()) {
            val keep = retained.getOrNull(index)
            if (keep == null) {
                if (prefs.contains("${slot}_${city.name}")) {
                    edit.remove("${slot}_${city.name}").remove("${slot}_at_${city.name}")
                        .remove("${slot}_request_${city.name}")
                    parsedBodies.remove(slot)
                }
            } else if (slot != keep.first) {
                val body = prefs.getString("${keep.first}_${city.name}", null) ?: continue
                edit.putString("${slot}_${city.name}", body)
                    .putLong("${slot}_at_${city.name}", keep.second.fetchedAt)
                    .putLong("${slot}_request_${city.name}", keep.second.requestedAt)
                parsedBodies[slot] = body to keep.second
            }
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

    private fun candidates(
        prefs: SharedPreferences, city: City, now: Long, retained: Boolean
    ): List<ForecastRecord> = buildList {
        for (source in ForecastSource.entries) {
            val prefixes = if (retained) listOf(source.prefix) + retainedPrefixes(source.prefix) else listOf(source.prefix)
            for (prefix in prefixes) {
                if (!valid(prefs.getLong("${prefix}_at_${city.name}", 0L), now)) continue
                read(prefs, city, source, prefix)?.let { add(it) }
            }
        }
    }

    private val byRequest = compareBy<ForecastRecord>({ it.requestedAt }, { it.source == ForecastSource.PRIMARY })

    /** Past hours alone cannot answer a question about the way home. */
    private fun best(candidates: List<ForecastRecord>, target: ForecastTarget): ForecastRecord? {
        return candidates.map { it to target.coverage(it.forecast) }
            .filter { it.second.decision > 0 }
            .maxWithOrNull(compareBy<Pair<ForecastRecord, ForecastTarget.Coverage>> { it.second }
                .thenBy(byRequest) { it.first })?.first
    }

    @Synchronized
    fun forOutings(
        prefs: SharedPreferences, city: City, now: Long, active: ForecastTarget
    ): Pair<ForecastRecord?, ForecastRecord?> {
        val records = candidates(prefs, city, now, retained = true)
        return best(records, active) to best(records, active.next)
    }

    /** Within the freshness window prefer coverage, then newer requests, then their primary over its hedge. */
    @Synchronized
    fun latest(
        prefs: SharedPreferences, city: City, now: Long, target: ForecastTarget? = null
    ): ForecastRecord? {
        val records = candidates(prefs, city, now, retained = target != null)
        return if (target == null) records.maxWithOrNull(byRequest) else best(records, target)
    }
}
