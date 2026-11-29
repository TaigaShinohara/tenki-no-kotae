package com.taigashinohara.tenkinokotae

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetForecastTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = ForecastStore.preferences(app)
    private val city = Cities.list.first()
    private val date = ScreenshotSupport.today()
    private fun at(date: LocalDate, time: String) =
        date.atTime(LocalTime.parse(time)).atZone(WidgetSnapshot.tokyo).toInstant().toEpochMilli()

    @Test fun widgetChangesDayUsingStoredForecastAndKeepsAcquisitionTime() {
        val fetchedAt = at(date, "19:30")
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(),
            fetchedAt - 1_000, fetchedAt)
        val yesterday = WidgetSnapshot.load(app, fetchedAt)!!
        val tomorrow = WidgetSnapshot.load(app, at(date.plusDays(1), "07:30"))!!
        assertEquals(date, yesterday.outingDate) // The widget still shows today after 19:00.
        assertEquals(date.plusDays(1), tomorrow.outingDate)
        assertEquals(fetchedAt, tomorrow.updatedAt)
        assertNull(WidgetSnapshot.load(app, fetchedAt + ForecastStore.EXPIRY_MS))
        prefs.edit().putString("city", "札幌").apply()
        assertNull(WidgetSnapshot.load(app, fetchedAt))
    }

    @Test fun overnightWidgetSwitchesAtReturnTime() {
        val fetchedAt = at(date, "20:00")
        prefs.edit().putInt("outingStart", 18).putInt("outingEnd", 2).apply()
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), fetchedAt, fetchedAt)
        val next = date.plusDays(1)
        assertEquals(date, WidgetSnapshot.load(app, at(next, "01:59"))!!.outingDate)
        assertEquals(next, WidgetSnapshot.load(app, at(next, "02:00"))!!.outingDate)
    }

    @Test fun legacyUndatedWidgetAnswersCannotBeShownEvenIfRecentlyRedrawn() {
        app.getSharedPreferences("tenki_widget", Context.MODE_PRIVATE).edit()
            .putString("headline", "傘はいらない").putLong("updatedAt", at(date, "09:00")).apply()
        assertNull(WidgetSnapshot.load(app, at(date, "09:01")))
    }

    @Test fun olderRequestCannotOverwriteNewerCityForecastAndHedgeCannotDisplacePrimary() {
        val now = at(date, "11:00")
        val primary = ScreenshotSupport.rainCacheJson()
        val backup = javaClass.getResourceAsStream("/met_complete_sample.json")!!.bufferedReader().use { it.readText() }
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, primary, now - 2_000, now - 800)
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now - 3_000, now - 500)
        ForecastStore.save(prefs, city, ForecastSource.BACKUP, backup, now - 2_000, now - 50)
        var result = ForecastStore.latest(prefs, city, now)!!
        assertEquals(ForecastSource.PRIMARY, result.source)
        assertEquals(now - 800, result.fetchedAt)
        assertEquals(primary, prefs.getString("cache_大阪", null))
        ForecastStore.save(prefs, city, ForecastSource.BACKUP, backup, now - 100, now)
        result = ForecastStore.latest(prefs, city, now)!!
        assertEquals(ForecastSource.BACKUP, result.source)
    }

    @Test fun workerTriesBackupAndPreservesCacheWhenOfflineOrCancelled() {
        val backup = javaClass.getResourceAsStream("/met_complete_sample.json")!!.bufferedReader().use { it.readText() }
        val calls = mutableListOf<ForecastSource>()
        assertTrue(WidgetRefreshWorker.refreshForecast(prefs, city, { false }) {
            calls += it
            if (it == ForecastSource.PRIMARY) error("primary unavailable")
            backup
        })
        assertEquals(listOf(ForecastSource.PRIMARY, ForecastSource.BACKUP), calls)
        val timestamp = prefs.getLong("metcache_at_大阪", 0L)
        assertTrue(timestamp > 0)
        assertFalse(WidgetRefreshWorker.refreshForecast(prefs, city, { false }) { error("offline") })
        assertEquals(timestamp, prefs.getLong("metcache_at_大阪", 0L))
        var cancelled = false
        assertFalse(WidgetRefreshWorker.refreshForecast(prefs, city, { cancelled }) {
            cancelled = true
            ScreenshotSupport.sunnyCacheJson()
        })
        assertFalse(prefs.contains("cache_大阪"))
    }
}
