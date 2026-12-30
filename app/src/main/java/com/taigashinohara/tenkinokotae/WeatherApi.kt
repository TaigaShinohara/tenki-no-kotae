package com.taigashinohara.tenkinokotae

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One hour of weather, local time. precipProb is null when the API has no value. */
data class HourEntry(
    val hour: Int,
    val temp: Double,
    val apparent: Double,
    val precipProb: Int?,
    val precip: Double,
    val weatherCode: Int,
    val pressure: Double,
    val wind: Double,
    val humidity: Int,
    val uv: Double
)

data class DayForecast(
    val date: String, // yyyy-MM-dd, local
    val hours: List<HourEntry>,
    val tempMax: Double,
    val tempMin: Double,
    val apparentMax: Double,
    val uvMax: Double,
    val sunrise: String,
    val sunset: String
) {
    fun hour(h: Int): HourEntry? = hours.firstOrNull { it.hour == h }
}

data class Forecast(val days: List<DayForecast>) {
    fun day(date: String): DayForecast? = days.firstOrNull { it.date == date }
}

data class City(
    val name: String,
    val lat: Double,
    val lon: Double,
    val prefecture: String = "",
    val region: String = ""
)

/**
 * Prefectural capitals. The first eight keep their original names and
 * coordinates so a saved city and its forecast cache still match.
 * [list] order of those eight stays stable for callers that index it.
 * The picker uses [grouped], which follows region then prefecture.
 */
object Cities {
    val regions = listOf("北海道", "東北", "関東", "中部", "近畿", "中国", "四国", "九州・沖縄")

    private val prefectureOrder = listOf(
        "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県", "福島県",
        "茨城県", "栃木県", "群馬県", "埼玉県", "千葉県", "東京都", "神奈川県",
        "新潟県", "富山県", "石川県", "福井県", "山梨県", "長野県", "岐阜県", "静岡県", "愛知県", "三重県",
        "滋賀県", "京都府", "大阪府", "兵庫県", "奈良県", "和歌山県",
        "鳥取県", "島根県", "岡山県", "広島県", "山口県",
        "徳島県", "香川県", "愛媛県", "高知県",
        "福岡県", "佐賀県", "長崎県", "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県"
    )

    val list = listOf(
        City("大阪", 34.6937, 135.5023, "大阪府", "近畿"),
        City("東京", 35.6762, 139.6503, "東京都", "関東"),
        City("名古屋", 35.1815, 136.9066, "愛知県", "中部"),
        City("仙台", 38.2682, 140.8694, "宮城県", "東北"),
        City("札幌", 43.0618, 141.3545, "北海道", "北海道"),
        City("福岡", 33.5904, 130.4017, "福岡県", "九州・沖縄"),
        City("広島", 34.3853, 132.4553, "広島県", "中国"),
        City("那覇", 26.2124, 127.6809, "沖縄県", "九州・沖縄"),
        City("青森", 40.8246, 140.7406, "青森県", "東北"),
        City("盛岡", 39.7021, 141.1545, "岩手県", "東北"),
        City("秋田", 39.7186, 140.1024, "秋田県", "東北"),
        City("山形", 38.2404, 140.3633, "山形県", "東北"),
        City("福島", 37.7608, 140.4747, "福島県", "東北"),
        City("水戸", 36.3418, 140.4468, "茨城県", "関東"),
        City("宇都宮", 36.5551, 139.8828, "栃木県", "関東"),
        City("前橋", 36.3895, 139.0634, "群馬県", "関東"),
        City("さいたま", 35.8617, 139.6455, "埼玉県", "関東"),
        City("千葉", 35.6074, 140.1065, "千葉県", "関東"),
        City("横浜", 35.4478, 139.6425, "神奈川県", "関東"),
        City("新潟", 37.9161, 139.0364, "新潟県", "中部"),
        City("富山", 36.6959, 137.2137, "富山県", "中部"),
        City("金沢", 36.5613, 136.6562, "石川県", "中部"),
        City("福井", 36.0652, 136.2219, "福井県", "中部"),
        City("甲府", 35.6642, 138.5684, "山梨県", "中部"),
        City("長野", 36.6513, 138.1810, "長野県", "中部"),
        City("岐阜", 35.3912, 136.7223, "岐阜県", "中部"),
        City("静岡", 34.9769, 138.3831, "静岡県", "中部"),
        City("津", 34.7303, 136.5086, "三重県", "中部"),
        City("大津", 35.0045, 135.8686, "滋賀県", "近畿"),
        City("京都", 35.0116, 135.7681, "京都府", "近畿"),
        City("神戸", 34.6901, 135.1956, "兵庫県", "近畿"),
        City("奈良", 34.6851, 135.8048, "奈良県", "近畿"),
        City("和歌山", 34.2260, 135.1675, "和歌山県", "近畿"),
        City("鳥取", 35.5014, 134.2351, "鳥取県", "中国"),
        City("松江", 35.4723, 133.0505, "島根県", "中国"),
        City("岡山", 34.6618, 133.9344, "岡山県", "中国"),
        City("山口", 34.1859, 131.4714, "山口県", "中国"),
        City("徳島", 34.0658, 134.5593, "徳島県", "四国"),
        City("高松", 34.3401, 134.0434, "香川県", "四国"),
        City("松山", 33.8416, 132.7657, "愛媛県", "四国"),
        City("高知", 33.5597, 133.5311, "高知県", "四国"),
        City("佐賀", 33.2494, 130.2988, "佐賀県", "九州・沖縄"),
        City("長崎", 32.7503, 129.8779, "長崎県", "九州・沖縄"),
        City("熊本", 32.7898, 130.7417, "熊本県", "九州・沖縄"),
        City("大分", 33.2382, 131.6126, "大分県", "九州・沖縄"),
        City("宮崎", 31.9111, 131.4239, "宮崎県", "九州・沖縄"),
        City("鹿児島", 31.5602, 130.5581, "鹿児島県", "九州・沖縄")
    )

    fun byName(name: String): City? = list.firstOrNull { it.name == name }

    // Link readings by name, independent of the historical order of the first eight cities.
    private val readings = mapOf(
        "札幌" to "さっぽろ ほっかいどう", "青森" to "あおもり", "盛岡" to "もりおか いわて",
        "仙台" to "せんだい みやぎ", "秋田" to "あきた", "山形" to "やまがた", "福島" to "ふくしま",
        "水戸" to "みと いばらき", "宇都宮" to "うつのみや とちぎ", "前橋" to "まえばし ぐんま",
        "さいたま" to "さいたま", "千葉" to "ちば", "東京" to "とうきょう", "横浜" to "よこはま かながわ",
        "新潟" to "にいがた", "富山" to "とやま", "金沢" to "かなざわ いしかわ", "福井" to "ふくい",
        "甲府" to "こうふ やまなし", "長野" to "ながの", "岐阜" to "ぎふ", "静岡" to "しずおか",
        "名古屋" to "なごや あいち", "津" to "つ みえ", "大津" to "おおつ しが",
        "京都" to "きょうと", "大阪" to "おおさか", "神戸" to "こうべ ひょうご", "奈良" to "なら",
        "和歌山" to "わかやま", "鳥取" to "とっとり", "松江" to "まつえ しまね",
        "岡山" to "おかやま", "広島" to "ひろしま", "山口" to "やまぐち", "徳島" to "とくしま",
        "高松" to "たかまつ かがわ", "松山" to "まつやま えひめ", "高知" to "こうち", "福岡" to "ふくおか",
        "佐賀" to "さが", "長崎" to "ながさき", "熊本" to "くまもと", "大分" to "おおいた",
        "宮崎" to "みやざき", "鹿児島" to "かごしま", "那覇" to "なは おきなわ"
    )

    private val aliases = list.associateWith { city ->
        val names = readings.getValue(city.name).split(' ')
        val suffix = when (city.prefecture.last()) {
            '県' -> "けん"
            '府' -> "ふ"
            '都' -> "と"
            else -> ""
        }
        listOf(city.name + "市", city.prefecture, names.first() + "し", names.last() + suffix)
    }

    /** Prefixes avoid matching 東京都 when the user types 京都. */
    fun grouped(query: String = ""): List<Pair<String, List<City>>> {
        val normalized = java.text.Normalizer.normalize(query.trim(), java.text.Normalizer.Form.NFKC)
        val q = buildString {
            normalized.forEach { append(if (it in 'ァ'..'ヶ') it - 0x60 else it) }
        }
        val hits = if (q.isEmpty()) list else list.filter { city ->
            // A pasted address can narrow the list to its prefecture. The picker still
            // shows the actual forecast city and waits for an explicit selection.
            city.name.contains(q) || city.region.contains(q) || q.startsWith(city.prefecture) ||
                aliases.getValue(city).any { it.startsWith(q) }
        }
        return regions.mapNotNull { region ->
            val cities = hits.filter { it.region == region }.sortedBy {
                val index = prefectureOrder.indexOf(it.prefecture)
                if (index < 0) prefectureOrder.size else index
            }
            if (cities.isEmpty()) null else region to cities
        }
    }
}

/** Identifies the app to data providers (MET Norway requires a UA with contact info). */
const val APP_USER_AGENT = "TenkiNoKotae/0.1.3 (github.com/TaigaShinohara)"

/**
 * HTTP error carrying the status code, so retry logic can tell a
 * deterministic rejection (most 4xx — retrying will not change it; fall
 * back to the other source at once) from a transient failure (408, 429
 * and 5xx — worth another attempt inside the budget). The message keeps
 * the provider's human-readable reason for the error screen, and
 * [retryAfterMs] carries the provider's Retry-After hint when sent.
 */
class HttpStatusException(
    val code: Int,
    message: String,
    val retryAfterMs: Long? = null
) : RuntimeException(message)

/**
 * The load that owned this fetch was superseded by a newer generation
 * (city switch / fresh load). Not a failure: the caller discards the
 * whole load silently instead of falling back or showing an error.
 */
class FetchCancelledException : RuntimeException("取得が新しい読み込みに置き換えられました")

/** A response body grew past the hard size cap while being read. */
class ResponseTooLargeException(val limitBytes: Int) :
    IOException("応答が上限（$limitBytes バイト）を超えました")

/** Hard cap for a decoded response body (FETCH_REVIEW #1). */
internal const val MAX_BODY_BYTES = 10 * 1024 * 1024

/** Error bodies are only read far enough to extract a short reason. */
internal const val MAX_ERROR_BODY_BYTES = 8 * 1024

/** Retry-After is honored, but never beyond this wait (FETCH_REVIEW #5). */
internal const val RETRY_AFTER_CAP_MS = 10_000L

/** Wait between attempts when the provider gave no Retry-After hint. */
internal const val DEFAULT_BACKOFF_MS = 1_000L

/**
 * Reads a stream fully as UTF-8 text, but refuses to grow past
 * [maxBytes] (FETCH_REVIEW #1): an abnormal or hostile response —
 * including a gzip decompression bomb, since this runs *after* the
 * gzip wrapper — fails with [ResponseTooLargeException] instead of
 * eating the heap until the process dies. Pure helper over
 * [InputStream] so it is unit-testable without a network.
 */
internal fun readLimitedText(stream: InputStream, maxBytes: Int): String {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        total += n
        if (total > maxBytes) throw ResponseTooLargeException(maxBytes)
        out.write(buf, 0, n)
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}

/**
 * Splits what is left of a source's budget into one attempt's
 * (connect, read) timeouts (FETCH_REVIEW #4): the pair's *sum* never
 * exceeds the remaining budget, so an attempt can no longer spend the
 * remainder twice (once connecting, once reading). Each side keeps its
 * historical per-phase cap (10 s / 25 s) and a 1 s floor; a remainder
 * under 2 s is coerced up to 2 s so a first attempt always gets a real
 * chance. Pure function of the remaining time — unit-tested.
 */
internal fun splitTimeouts(remainingMs: Long): Pair<Int, Int> {
    val rem = remainingMs.coerceAtLeast(2_000L)
    val connect = minOf(10_000L, rem - 1_000L)
    val read = minOf(25_000L, rem - connect)
    return connect.toInt() to read.toInt()
}

/**
 * True when an HTTP status is a rejection that retrying cannot change
 * (FETCH_REVIEW #5): every 4xx *except* 408 (request timeout) and 429
 * (rate limit), which are transient by definition. Non-4xx statuses
 * (5xx, stray 3xx) are retryable.
 */
internal fun isDeterministicFailure(code: Int): Boolean =
    code in 400..499 && code != 408 && code != 429

/**
 * Parses a Retry-After header value into milliseconds from now
 * (FETCH_REVIEW #5). Both standard forms are supported: delta-seconds
 * ("120") and an HTTP-date. A date in the past means "retry now" (0).
 * Unparseable or negative values yield null (no hint). Pure — the
 * caller passes the current time.
 */
internal fun parseRetryAfterMs(header: String?, nowMs: Long): Long? {
    val h = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    h.toLongOrNull()?.let { secs -> return if (secs >= 0) secs * 1_000L else null }
    return try {
        val dateMs = java.time.ZonedDateTime
            .parse(h, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant().toEpochMilli()
        (dateMs - nowMs).coerceAtLeast(0L)
    } catch (e: Exception) {
        null
    }
}

/**
 * How long to wait before the next attempt, or null to stop retrying
 * (FETCH_REVIEW #5): the provider's Retry-After hint wins and is
 * capped at [RETRY_AFTER_CAP_MS]; without a hint the short default
 * backoff applies. A wait that would consume the whole remaining
 * budget leaves nothing to retry *with*, so it ends the loop instead
 * (null) — the other source gets its turn sooner.
 */
internal fun retryWaitMs(retryAfterMs: Long?, remainingMs: Long): Long? {
    val wait = if (retryAfterMs != null) {
        minOf(retryAfterMs, RETRY_AFTER_CAP_MS)
    } else {
        DEFAULT_BACKOFF_MS
    }
    return if (wait < remainingMs) wait else null
}

/**
 * Shared plain-HTTP GET: gzip, caller-bounded timeouts, and — on HTTP
 * errors — the provider's reason (from the error body) folded into the
 * exception message so the error screen can show *why* it failed, not
 * just the code. Both the success body and the error body are read
 * through [readLimitedText] (FETCH_REVIEW #1): the decoded body is
 * capped at [MAX_BODY_BYTES] and the error body at
 * [MAX_ERROR_BODY_BYTES], so a broken or hostile response fails the
 * fetch instead of exhausting the heap. [onConnection] (when given)
 * receives the live connection before any I/O, so the caller can
 * disconnect it from another thread to abort this fetch
 * (FETCH_REVIEW #2).
 */
internal fun httpGetText(
    url: String,
    userAgent: String,
    connectTimeoutMs: Int = 10_000,
    readTimeoutMs: Int = 25_000,
    onConnection: ((HttpURLConnection) -> Unit)? = null
): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    onConnection?.invoke(conn)
    conn.connectTimeout = connectTimeoutMs
    conn.readTimeout = readTimeoutMs
    conn.requestMethod = "GET"
    conn.setRequestProperty("Accept-Encoding", "gzip")
    conn.setRequestProperty("User-Agent", userAgent)
    try {
        val code = conn.responseCode
        if (code != 200) {
            val retryAfterMs = parseRetryAfterMs(
                conn.getHeaderField("Retry-After"), System.currentTimeMillis()
            )
            val body = try {
                val es = conn.errorStream
                if (es == null) null else {
                    val stream = if (conn.contentEncoding?.contains("gzip") == true) {
                        java.util.zip.GZIPInputStream(es)
                    } else es
                    readLimitedText(stream, MAX_ERROR_BODY_BYTES)
                }
            } catch (e: Exception) {
                null
            }
            val reason = WeatherApi.extractErrorReason(body)
            throw HttpStatusException(
                code,
                if (reason != null) "HTTP $code: $reason" else "HTTP $code",
                retryAfterMs
            )
        }
        val raw = if (conn.contentEncoding?.contains("gzip") == true) {
            java.util.zip.GZIPInputStream(conn.inputStream)
        } else {
            conn.inputStream
        }
        return readLimitedText(raw, MAX_BODY_BYTES)
    } finally {
        conn.disconnect()
    }
}

/**
 * Retry-with-deadline fetch shared by both sources (BUG_REVIEW #7,
 * hardened by FETCH_REVIEW #4/#5/#2): each source gets a wall-clock
 * budget and every attempt's (connect + read) timeouts are split from
 * what is left of it by [splitTimeouts], so one attempt can no longer
 * spend the remainder twice — primary ~35 s + backup ~20 s keeps the
 * all-sources-failed path at ~55 s of network time plus parsing.
 * A deterministic HTTP failure ([isDeterministicFailure]) ends the
 * loop at once (retrying a rejection changes nothing; the other
 * source should get its turn), while 408/429 stay retryable and a
 * Retry-After hint is honored via [retryWaitMs] — every wait is
 * charged to the same budget. [isCancelled] is polled between
 * attempts (and the caller aborts the in-flight attempt itself by
 * disconnecting its connection, see [httpGetText]); a cancelled fetch
 * surfaces as [FetchCancelledException], never as a source failure.
 * [registerConnection] is handed to each attempt so the caller can
 * track the live connection per load generation.
 */
internal fun fetchWithBudget(
    budgetMs: Long,
    maxAttempts: Int,
    isCancelled: () -> Boolean = { false },
    registerConnection: (HttpURLConnection) -> Unit = {},
    attempt: (connectMs: Int, readMs: Int, register: (HttpURLConnection) -> Unit) -> String
): String {
    val start = System.currentTimeMillis()
    fun elapsed() = System.currentTimeMillis() - start
    var lastError: Exception? = null
    var n = 0
    while (n < maxAttempts) {
        if (isCancelled()) throw FetchCancelledException()
        n++
        val remaining = budgetMs - elapsed()
        if (n > 1 && remaining <= 0) break
        val (connectMs, readMs) = splitTimeouts(remaining)
        try {
            return attempt(connectMs, readMs, registerConnection)
        } catch (e: FetchCancelledException) {
            throw e
        } catch (e: HttpStatusException) {
            lastError = e
            if (isCancelled()) throw FetchCancelledException()
            if (isDeterministicFailure(e.code)) break
            if (n >= maxAttempts) break
            val wait = retryWaitMs(e.retryAfterMs, budgetMs - elapsed()) ?: break
            if (wait > 0) Thread.sleep(wait)
        } catch (e: Exception) {
            lastError = e
            if (isCancelled()) throw FetchCancelledException()
            if (n >= maxAttempts) break
            val wait = retryWaitMs(null, budgetMs - elapsed()) ?: break
            if (wait > 0) Thread.sleep(wait)
        }
    }
    if (isCancelled()) throw FetchCancelledException()
    throw lastError ?: RuntimeException("取得に失敗しました")
}

/** Open-Meteo Forecast API access (no key needed). Plain HttpURLConnection + org.json. */
object WeatherApi {

    fun fetch(city: City): Forecast = parse(JSONObject(fetchText(city)))

    /**
     * Pulls the human-readable reason out of an error body.
     * Open-Meteo returns {"error":true,"reason":"..."}; anything else JSON
     * yields null, a short plain-text body is used as-is.
     */
    fun extractErrorReason(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            val r = JSONObject(body).optString("reason", "")
            if (r.isNotEmpty()) r else null
        } catch (e: Exception) {
            val s = body.trim()
            if (s.length in 1..120 && !s.contains("<")) s else null
        }
    }

    /**
     * Raw JSON fetch with retry under a wall-clock budget (see
     * [fetchWithBudget]): the free Open-Meteo endpoint is sometimes slow
     * on a cold (uncached) request — v0.1.0 timed out at 15 s on a real
     * device — so attempts keep generous timeouts, but the *total* wait
     * for this source is capped at ~35 s and a deterministic 4xx (the
     * 403 this app actually met) stops retrying at once so the backup
     * source gets its turn.
     */
    fun fetchText(
        city: City,
        isCancelled: () -> Boolean = { false },
        registerConnection: (HttpURLConnection) -> Unit = {}
    ): String {
        val tz = URLEncoder.encode("Asia/Tokyo", "UTF-8")
        // forecast_days=7 (v0.1.47): the detail screen's daily list
        // shows a week ahead; before v0.1.47 three days sufficed
        // because nothing looked past tomorrow.
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${city.lat}&longitude=${city.lon}" +
            "&hourly=temperature_2m,apparent_temperature,precipitation_probability," +
            "precipitation,weather_code,pressure_msl,wind_speed_10m," +
            "relative_humidity_2m,uv_index" +
            "&daily=temperature_2m_max,temperature_2m_min,apparent_temperature_max," +
            "uv_index_max,sunrise,sunset" +
            "&past_days=1&forecast_days=7&wind_speed_unit=ms&timezone=$tz"
        return fetchWithBudget(
            budgetMs = 35_000L, maxAttempts = 3,
            isCancelled = isCancelled, registerConnection = registerConnection
        ) { c, r, reg ->
            httpGetText(url, APP_USER_AGENT, c, r, reg)
        }
    }

    fun parse(root: JSONObject): Forecast {
        val hourly = root.getJSONObject("hourly")
        val hTime = hourly.getJSONArray("time")
        val hTemp = hourly.getJSONArray("temperature_2m")
        val hApp = hourly.optJSONArray("apparent_temperature")
        val hProb = hourly.optJSONArray("precipitation_probability")
        val hPrec = hourly.optJSONArray("precipitation")
        val hCode = hourly.optJSONArray("weather_code")
        val hPres = hourly.getJSONArray("pressure_msl")
        val hWind = hourly.getJSONArray("wind_speed_10m")
        val hHum = hourly.getJSONArray("relative_humidity_2m")
        val hUv = hourly.optJSONArray("uv_index")
        // Responses cached before wind_speed_unit=ms used Open-Meteo's default km/h.
        val windScale = when (root.optJSONObject("hourly_units")?.optString("wind_speed_10m", "km/h")) {
            "m/s" -> 1.0
            "km/h", null -> 1.0 / 3.6
            else -> Double.NaN
        }

        val hoursByDate = linkedMapOf<String, MutableList<HourEntry>>()
        for (i in 0 until hTime.length()) {
            val t = hTime.getString(i) // "2026-11-18T09:00"
            val date = t.substring(0, 10)
            val hour = t.substring(11, 13).toInt()
            val entry = HourEntry(
                hour = hour,
                temp = hTemp.optDouble(i, Double.NaN),
                apparent = hApp?.optDouble(i, Double.NaN) ?: Double.NaN,
                precipProb = hProb?.optDouble(i, Double.NaN)?.takeIf { it in 0.0..100.0 && it % 1.0 == 0.0 }?.toInt(),
                precip = hPrec?.optDouble(i, Double.NaN)?.takeIf { it >= 0 && it.isFinite() } ?: Double.NaN,
                weatherCode = hCode?.optInt(i, -1) ?: -1,
                pressure = hPres.optDouble(i, Double.NaN),
                wind = hWind.optDouble(i, Double.NaN) * windScale,
                humidity = hHum.optInt(i, -1),
                uv = hUv?.optDouble(i, Double.NaN) ?: Double.NaN
            )
            hoursByDate.getOrPut(date) { mutableListOf() }.add(entry)
        }

        val daily = root.getJSONObject("daily")
        val dTime = daily.getJSONArray("time")
        val dTMax = daily.getJSONArray("temperature_2m_max")
        val dTMin = daily.getJSONArray("temperature_2m_min")
        val dAMax = daily.getJSONArray("apparent_temperature_max")
        val dUvMax = daily.optJSONArray("uv_index_max")
        val dSunrise = daily.getJSONArray("sunrise")
        val dSunset = daily.getJSONArray("sunset")

        val days = mutableListOf<DayForecast>()
        for (i in 0 until dTime.length()) {
            val date = dTime.getString(i)
            days.add(
                DayForecast(
                    date = date,
                    hours = hoursByDate[date] ?: emptyList(),
                    tempMax = dTMax.optDouble(i, Double.NaN),
                    tempMin = dTMin.optDouble(i, Double.NaN),
                    apparentMax = dAMax.optDouble(i, Double.NaN),
                    uvMax = dUvMax?.optDouble(i, Double.NaN) ?: Double.NaN,
                    sunrise = dSunrise.optString(i, ""),
                    sunset = dSunset.optString(i, "")
                )
            )
        }
        return Forecast(days)
    }
}
