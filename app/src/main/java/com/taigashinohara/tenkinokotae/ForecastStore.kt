package com.taigashinohara.tenkinokotae

import android.content.Context
import android.content.SharedPreferences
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

/** The activity and widget worker share the original per-city, per-provider cache. */
internal object ForecastStore {
    const val REFRESH_MS = 3 * 60 * 60 * 1000L
    const val EXPIRY_MS = 24 * 60 * 60 * 1000L
    // Bound memory to two parsed bodies. Fresh fetches are parsed on the I/O thread before publishing.
    private val parsedBodies = mutableMapOf<ForecastSource, Pair<String, ForecastRecord>>()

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
        requestedAt: Long, fetchedAt: Long
    ): ForecastRecord {
        val parsed = source.parse(body)
        require(parsed.days.any { it.hours.isNotEmpty() }) { "利用できる予報がありません" }
        val prefix = source.prefix
        val previousAt = prefs.getLong("${prefix}_at_${city.name}", 0L)
        val previousRequest = prefs.getLong("${prefix}_request_${city.name}", previousAt)
        if (requestedAt < previousRequest && previousAt <= fetchedAt) {
            read(prefs, city, source)?.let { return it }
        }
        prefs.edit().putString("${prefix}_${city.name}", body)
            .putLong("${prefix}_at_${city.name}", fetchedAt)
            .putLong("${prefix}_request_${city.name}", requestedAt).apply()
        return ForecastRecord(parsed, source, fetchedAt, requestedAt).also {
            parsedBodies[source] = body to it
        }
    }

    private fun read(prefs: SharedPreferences, city: City, source: ForecastSource): ForecastRecord? {
        val prefix = source.prefix
        val fetched = prefs.getLong("${prefix}_at_${city.name}", 0L)
        val body = prefs.getString("${prefix}_${city.name}", null) ?: return null
        val requested = prefs.getLong("${prefix}_request_${city.name}", fetched)
        parsedBodies[source]?.let { (previous, record) ->
            if (previous == body && record.requestedAt == requested && record.fetchedAt == fetched) return record
        }
        val parsed = try { source.parse(body) } catch (_: Exception) { return null }
        if (parsed.days.none { it.hours.isNotEmpty() }) return null
        return ForecastRecord(parsed, source, fetched, requested).also {
            parsedBodies[source] = body to it
        }
    }

    /** Prefer the newest request. A primary and hedge belonging to the same request tie in favor of primary. */
    @Synchronized
    fun latest(prefs: SharedPreferences, city: City, now: Long): ForecastRecord? {
        val sources = ForecastSource.entries.filter { source ->
            valid(prefs.getLong("${source.prefix}_at_${city.name}", 0L), now)
        }.sortedByDescending { source ->
            prefs.getLong("${source.prefix}_request_${city.name}",
                prefs.getLong("${source.prefix}_at_${city.name}", 0L))
        }
        return sources.firstNotNullOfOrNull { read(prefs, city, it) }
    }
}
