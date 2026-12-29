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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class WidgetForecastTest {
    @org.junit.Before fun initializeWidgetScheduler() {
        androidx.startup.AppInitializer.getInstance(app)
            .initializeComponent(androidx.work.WorkManagerInitializer::class.java)
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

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
        assertEquals(19, yesterday.forecastHour)
        val beforeDeparture = WidgetSnapshot.load(app, at(date.plusDays(1), "05:30"))!!
        assertEquals(7, beforeDeparture.forecastHour)
        assertEquals(fetchedAt, tomorrow.updatedAt)
        assertNull(WidgetSnapshot.load(app, fetchedAt + ForecastStore.EXPIRY_MS))
        prefs.edit().putString("city", "札幌").apply()
        assertNull(WidgetSnapshot.load(app, fetchedAt))
    }

    @Test fun eveningWidgetShowsRemainingClothesOnBothSizesAndMarksMissingWind() {
        val body = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = body.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        for (i in 0 until times.length()) {
            val time = java.time.LocalDateTime.parse(times.getString(i))
            if (time.toLocalDate() != date) continue
            val hour = time.hour
            hourly.getJSONArray("apparent_temperature").put(i, if (hour < 20) 24.0 else (31 - hour).toDouble())
            if (hour in 21..22) hourly.getJSONArray("wind_speed_10m").put(i, org.json.JSONObject.NULL)
        }
        val now = at(date, "20:30")
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, body.toString(), now, now)
        val snapshot = WidgetSnapshot.load(app, now)!!
        assertEquals("コートを着て", snapshot.headline)
        assertEquals("服　ニット＋コート", snapshot.compactAnswers.lineSequence().first())
        assertEquals("服の目安　ニット＋コート", snapshot.clothing)
        assertEquals(PersonGarment.COAT, snapshot.figure?.garment)
        assertTrue(snapshot.partial)
        val unknown = WidgetSnapshot.load(app, at(date, "21:00"))!!
        assertEquals("服装は予報不足", unknown.headline)
        assertEquals("服　予報不足", unknown.compactAnswers.lineSequence().first())
        assertNull(unknown.figure)
    }

    @Test fun overnightWidgetSwitchesAtReturnTime() {
        val fetchedAt = at(date, "20:00")
        prefs.edit().putInt("outingStart", 18).putInt("outingEnd", 2).apply()
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), fetchedAt, fetchedAt)
        val next = date.plusDays(1)
        assertEquals(date, WidgetSnapshot.load(app, at(next, "01:59"))!!.outingDate)
        assertEquals(next, WidgetSnapshot.load(app, at(next, "02:00"))!!.outingDate)
    }

    @Test fun overnightWidgetDropsEarlierRainButKeepsTheDepartureDate() {
        prefs.edit().putInt("outingStart", 18).putInt("outingEnd", 2).apply()
        val fetchedAt = at(date, "17:00")
        val body = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = body.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val wet = (0 until times.length()).single { times.getString(it) == "${date}T23:00" }
        hourly.getJSONArray("precipitation").put(wet, 2.0)
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, body.toString(), fetchedAt, fetchedAt)

        val planned = WidgetSnapshot.load(app, fetchedAt)!!
        assertEquals("18〜翌2時", planned.rainWindow)
        assertEquals("必要", planned.umbrella)
        val evening = WidgetSnapshot.load(app, at(date, "20:30"))!!
        assertEquals("今〜翌2時", evening.rainWindow)
        assertEquals("翌2時", evening.activeReturnHour)
        assertEquals(PersonHeld.OPEN, evening.figure?.held)
        val afterRain = WidgetSnapshot.load(app, at(date.plusDays(1), "01:30"))!!
        assertEquals(date, afterRain.outingDate)
        assertEquals("今〜2時", afterRain.rainWindow)
        assertEquals("2時", afterRain.activeReturnHour)
        assertEquals("不要", afterRain.umbrella)
        assertFalse(afterRain.figure?.held in listOf(PersonHeld.OPEN, PersonHeld.FOLDED, PersonHeld.PARASOL))
    }

    @Test fun tappingWidgetCarriesItsVisibleDateAndClearsItWhenNoForecastIsShown() {
        val now = at(date, "20:00")
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now, now)
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        val application: android.app.Application = org.robolectric.RuntimeEnvironment.getApplication()
        fun tap(): android.content.Intent {
            TenkiWidgetProvider.requestUpdate(app, now)
            val root = host.getViewFor(id).findViewById<android.view.View>(R.id.widget_root)
            assertTrue(root.performClick())
            return requireNotNull(org.robolectric.Shadows.shadowOf(application).nextStartedActivity)
        }
        val dated = tap()
        assertEquals(date.toString(), dated.getStringExtra(MainActivity.EXTRA_OUTING_DATE))
        assertTrue(dated.flags and android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        prefs.edit().putString("city", "札幌").apply()
        assertNull(WidgetSnapshot.load(app, now))
        val empty = tap()
        assertEquals(MainActivity.ACTION_REFRESH_WIDGET, empty.action)
        assertFalse(empty.hasExtra(MainActivity.EXTRA_OUTING_DATE))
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

    private fun metHours(target: LocalDate, times: IntRange): String {
        val entries = times.joinToString(",") { hour ->
            val time = target.atTime(hour, 0).atZone(WidgetSnapshot.tokyo).toInstant()
            """{"time":"$time","data":{"instant":{"details":{"air_temperature":21,"relative_humidity":60,"wind_speed":2,"ultraviolet_index_clear_sky":1,"air_pressure_at_sea_level":1013}},"next_1_hours":{"details":{"precipitation_amount":0},"summary":{"symbol_code":"clearsky_day"}}}}"""
        }
        return """{"properties":{"timeseries":[$entries]}}"""
    }

    @Test fun retainedReturnForecastBeatsMorePastHoursUntilArrival() {
        val now = at(date, "20:00")
        val morning = at(date, "08:00")
        val returnHours = metHours(date, 20..22)
        val pastHours = metHours(date, 7..19)
        ForecastStore.save(prefs, city, ForecastSource.BACKUP, returnHours, morning - 2000, morning - 2000)
        ForecastStore.save(prefs, city, ForecastSource.BACKUP, pastHours, morning - 1000, morning - 1000)

        val early = ForecastTarget.widget(prefs, morning)
        assertEquals(morning - 1000, ForecastStore.latest(prefs, city, morning, early)!!.fetchedAt)
        val active = ForecastTarget.widget(prefs, now)
        assertEquals(morning - 2000, ForecastStore.latest(prefs, city, now, active)!!.fetchedAt)
        val partial = MetApi.parse(org.json.JSONObject(returnHours))
        assertEquals(active.completeScore, active.score(partial))
        val ended = ForecastTarget.widget(prefs, at(date, "22:00"))
        assertEquals(morning - 1000, ForecastStore.latest(prefs, city, at(date, "22:00"), ended)!!.fetchedAt)
        assertEquals(16 * 3, active.copy(date = date.plusDays(1)).completeScore)
    }

    @Test fun overnightCacheCoverageStartsOnTheCurrentCalendarDay() {
        prefs.edit().putInt("outingStart", 18).putInt("outingEnd", 2).apply()
        val next = date.plusDays(1)
        val now = at(next, "01:30")
        val active = ForecastTarget.widget(prefs, now)
        assertEquals(date, active.date)
        val past = MetApi.parse(org.json.JSONObject(metHours(date, 18..23)))
        val remaining = MetApi.parse(org.json.JSONObject(metHours(next, 1..2)))
        assertEquals(0, active.score(past))
        assertEquals(6, active.completeScore)
        assertEquals(active.completeScore, active.score(remaining))
        assertEquals(9 * 3, active.copy(date = next).completeScore)
    }

    @Test fun laterPartialFetchKeepsCompleteOutingFromEitherSourceOrPriorResponse() {
        val now = at(date, "19:30")
        prefs.edit().putInt("outingStart", 8).putInt("outingEnd", 19).apply()
        val city2 = Cities.list[1]
        val full = metHours(date, 8..19)
        val late = metHours(date, 19..23)
        val target = ForecastTarget.widget(prefs, now)
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now-2000, now-2000)
        ForecastStore.save(prefs, city, ForecastSource.BACKUP, late, now-1000, now-1000)
        assertEquals(ForecastSource.PRIMARY, ForecastStore.latest(prefs, city, now, target)!!.source)
        ForecastStore.save(prefs, city2, ForecastSource.BACKUP, full, now-2000, now-2000)
        ForecastStore.save(prefs, city2, ForecastSource.BACKUP, late, now-1000, now-1000)
        assertEquals(now-2000, ForecastStore.latest(prefs, city2, now, target)!!.fetchedAt)
    }

    @Test fun eachDateCanUseItsOwnProviderWithoutChangingTheManualSelection() {
        val now = at(date, "20:00")
        val next = date.plusDays(1)
        val selection = ForecastDaySelection(prefs)
        val onlyToday = ScreenshotSupport.onDate(ScreenshotSupport.rainCacheJson(), date.minusDays(1))
        val saved = ForecastStore.saveForOuting(prefs, city, ForecastSource.PRIMARY, onlyToday, now - 1, now - 1)
        assertFalse(saved.preferredAvailable)
        val fallback = selection.load(city, now)!!.first
        assertTrue(fallback.missingAutomaticNext)
        assertEquals(date, fallback.selected)
        assertEquals(next, fallback.preferred)

        val backup = ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, metHours(next, 7..22), now, now)
        assertTrue(backup.preferredComplete)
        val (days, tomorrow) = selection.load(city, now)!!
        assertTrue(days.activeAvailable && days.nextAvailable)
        assertEquals(next, days.selected)
        assertEquals(ForecastSource.BACKUP, tomorrow.source)
        assertEquals(date, WidgetSnapshot.load(app, now)!!.outingDate)
        selection.choose(date)
        assertEquals(ForecastSource.PRIMARY, selection.load(city, now)!!.second.source)
        selection.choose(next)
        assertEquals(ForecastSource.BACKUP, ForecastDaySelection(prefs).load(city, now)!!.second.source)
    }

    @Test fun tomorrowOnlyFallsBackUntilTheRemainingHoursArrive() {
        val now = at(date, "10:00")
        val next = date.plusDays(1)
        val selection = ForecastDaySelection(prefs)
        val saved = ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, metHours(next, 7..22), now, now)
        assertFalse(saved.preferredAvailable)
        val days = selection.load(city, now)!!.first
        assertFalse(days.activeAvailable)
        assertTrue(days.nextAvailable)
        assertEquals(date, days.preferred)
        assertEquals(next, days.selected)
        assertEquals(next, WidgetSnapshot.load(app, now)!!.outingDate)

        val onlyPast = metHours(date, 7..9)
        val failure = runCatching {
            ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, onlyPast, now + 1, now + 1)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals(now, selection.load(city, now + 1)!!.second.fetchedAt)

        val restored = ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, metHours(date, 10..22), now + 2, now + 2)
        assertTrue(restored.preferredComplete)
        assertEquals(date, selection.load(city, now + 2)!!.first.selected)
        assertNull(selection.load(city, now + 2 + ForecastStore.EXPIRY_MS))
    }

    @Test fun missingMeasurementsCannotEnableTomorrowOrCountAsAFreshResponse() {
        val now = at(date, "20:00")
        val next = date.plusDays(1)
        val empty = metHours(next, 7..7)
            .replace("\"wind_speed\":2", "\"wind_speed\":null")
            .replace("\"ultraviolet_index_clear_sky\":1", "\"ultraviolet_index_clear_sky\":null")
            .replace("\"precipitation_amount\":0", "\"precipitation_amount\":null")
        val forecast = MetApi.parse(org.json.JSONObject(empty))
        val days = ForecastDaySelection(prefs).resolve(forecast, date, LocalTime.of(20, 0), OutingHours())
        assertFalse(days.nextAvailable)
        val failure = runCatching {
            ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, empty, now, now)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertNull(ForecastDaySelection(prefs).load(city, now))
    }

    @Test fun shortResponseCannotDisplaceEitherOutingsCompleteRetainedForecast() {
        val now = at(date, "10:00")
        val next = date.plusDays(1)
        val selection = ForecastDaySelection(prefs)
        fun save(day: LocalDate, hours: IntRange, stamp: Long) {
            ForecastStore.saveForOuting(prefs, city, ForecastSource.BACKUP, metHours(day, hours), stamp, stamp)
        }
        save(next, 7..22, now - 2)
        save(date, 10..22, now - 1)
        save(date, 10..11, now)
        assertEquals(now - 1, selection.load(city, now)!!.second.fetchedAt)
        selection.choose(next)
        assertEquals(now - 2, selection.load(city, now)!!.second.fetchedAt)
        val morning = at(next, "08:00")
        assertEquals(now - 2, selection.load(city, morning)!!.second.fetchedAt)
        save(next, 8..10, morning)
        assertEquals(now - 2, selection.load(city, morning)!!.second.fetchedAt)
        assertEquals(next, WidgetSnapshot.load(app, morning)!!.outingDate)
    }

    @Test fun afterArrivalWorkerTriesTomorrowEvenWhenTodayIsComplete() {
        val now = at(date, "22:00")
        val next = date.plusDays(1)
        val onlyToday = ScreenshotSupport.onDate(ScreenshotSupport.rainCacheJson(), date.minusDays(1))
        val observed = mutableListOf<ForecastSource>()
        assertTrue(WidgetRefreshWorker.refreshForecast(prefs, city, { false }, { now }) { source ->
            observed += source
            if (source == ForecastSource.PRIMARY) onlyToday else metHours(next, 7..22)
        })
        assertEquals(ForecastSource.entries.toList(), observed)
        val snapshot = WidgetSnapshot.load(app, now)!!
        assertEquals(next, snapshot.outingDate)
        assertFalse(snapshot.finished)
        assertEquals("不要", snapshot.umbrella)
    }

    @Test fun afterArrivalWorkerKeepsFinishedOutingWhenTomorrowCannotBeFetched() {
        val now = at(date, "22:30")
        val onlyToday = ScreenshotSupport.onDate(ScreenshotSupport.rainCacheJson(), date.minusDays(1))
        assertTrue(WidgetRefreshWorker.refreshForecast(prefs, city, { false }, { now }) {
            if (it == ForecastSource.PRIMARY) onlyToday else error("offline")
        })
        val snapshot = WidgetSnapshot.load(app, now)!!
        assertEquals(date, snapshot.outingDate)
        assertTrue(snapshot.finished)
    }

    @Test fun workerDiscardsWrongDayAndFallsBackToAvailablePartialHours() {
        val now = at(date, "19:30")
        val observed = mutableListOf<ForecastSource>()
        assertTrue(WidgetRefreshWorker.refreshForecast(prefs, city, { false }, { now }) {
            observed += it
            if (it == ForecastSource.PRIMARY) ScreenshotSupport.onDate(ScreenshotSupport.sunnyCacheJson(), date.minusDays(4))
            else metHours(date, 20..23)
        })
        assertEquals(ForecastSource.entries.toList(), observed)
        assertFalse(prefs.contains("cache_大阪"))
        val snapshot = WidgetSnapshot.load(app, now)!!
        assertEquals(now, snapshot.updatedAt)
        assertEquals("予報不足", snapshot.umbrella)
    }

    @Test fun workerTriesBackupAndPreservesCacheWhenOfflineOrCancelled() {
        val now = at(date, "08:00")
        val backup = metHours(date, 7..22)
        val calls = mutableListOf<ForecastSource>()
        assertTrue(WidgetRefreshWorker.refreshForecast(prefs, city, { false }, { now }) {
            calls += it
            if (it == ForecastSource.PRIMARY) error("primary unavailable")
            backup
        })
        assertEquals(listOf(ForecastSource.PRIMARY, ForecastSource.BACKUP), calls)
        val timestamp = prefs.getLong("metcache_at_大阪", 0L)
        assertTrue(timestamp > 0)
        assertFalse(WidgetRefreshWorker.refreshForecast(prefs, city, { false }, { now }) { error("offline") })
        assertEquals(timestamp, prefs.getLong("metcache_at_大阪", 0L))
        var cancelled = false
        assertFalse(WidgetRefreshWorker.refreshForecast(prefs, city, { cancelled }, { now }) {
            cancelled = true
            ScreenshotSupport.sunnyCacheJson()
        })
        assertFalse(prefs.contains("cache_大阪"))
    }

    @Test fun foregroundActivityShowsNewlyStoredWeatherWithoutStartingAnotherFetch() {
        ScreenshotSupport.repinClock()
        ScreenshotSupport.seedSunnyCache(app)
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            ScreenshotSupport.awaitSettled(activity)
            val generation = MainActivity::class.java.getDeclaredField("loadGeneration").apply { isAccessible = true }
            val initial = generation.getInt(activity)
            // The launch may already have fetched over the network and stamped cache_at with the
            // pinned instant. A later instant keeps this save a change the screen is told about.
            val fetched = MainActivity.nowMillis() + 1_000
            MainActivity.nowMillis = { fetched }
            ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.rainCacheJson(), fetched, fetched)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val rainRow = activity.window.decorView.findViewWithTag<android.view.View>("answer/umbrella")
            org.junit.Assert.assertTrue(rainRow.contentDescription.startsWith("帰宅までの傘、雨傘"))
            assertEquals(initial, generation.getInt(activity))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun singlePeriodicRequestIsCancelledWhenLastWidgetIsDisabled() {
        val manager = androidx.work.WorkManager.getInstance(app)
        val provider = TenkiWidgetProvider()
        provider.onEnabled(app)
        WidgetRefreshWorker.schedule(app)
        fun infos() = manager.getWorkInfosForUniqueWork(WidgetRefreshWorker.PERIODIC)
            .get(10, java.util.concurrent.TimeUnit.SECONDS)
        val scheduled = infos().filterNot { it.state.isFinished }
        assertEquals(1, scheduled.size)
        assertEquals(androidx.work.NetworkType.CONNECTED, scheduled.single().constraints.requiredNetworkType)
        assertEquals(ForecastStore.REFRESH_MS, scheduled.single().periodicityInfo!!.repeatIntervalMillis)
        provider.onDisabled(app)
        assertTrue(infos().all { it.state.isFinished })
    }

    @Test fun calendarWidgetPreview() {
        val now = ScreenshotSupport.fixedNowMillis()
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now, now)
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 156)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val view = host.getViewFor(id)
        fun exact(px: Int) = android.view.View.MeasureSpec.makeMeasureSpec(px, android.view.View.MeasureSpec.EXACTLY)
        view.measure(exact(600), exact(312))
        view.layout(0, 0, 600, 312)
        val bitmap = ScreenshotSupport.drawToBitmap(view)
        ScreenshotSupport.assertNotBlank(bitmap, "widget_preview")
        val out = java.io.File("build/outputs/roborazzi/widget_preview.png")
        out.parentFile!!.mkdirs()
        out.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun smallestWidgetShowsTheEndOfAllThreeAnswerLines() {
        val now = ScreenshotSupport.fixedNowMillis()
        val body = ScreenshotSupport.longestCacheJson()
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, body, now, now)
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val view = host.getViewFor(id)
        fun px(dp: Int) = (dp * app.resources.displayMetrics.density).toInt()
        fun exactdp(dp: Int) = android.view.View.MeasureSpec.makeMeasureSpec(px(dp), android.view.View.MeasureSpec.EXACTLY)
        view.measure(exactdp(180), exactdp(110))
        view.layout(0, 0, px(180), px(110))
        val answers = view.findViewById<android.widget.TextView>(R.id.widget_answers)
        assertTrue(answers.text.contains("雨傘 今〜22時 不要"))
        assertTrue(answers.text.contains("日焼け止め＋帽子か日傘"))
        assertEquals(3, answers.layout.lineCount)
        val bounds = android.graphics.Rect()
        assertTrue(answers.getLocalVisibleRect(bounds))
        assertTrue("last answer is clipped: $bounds (text height = ${answers.layout.height}, visible = ${answers.height})", bounds.bottom >= answers.compoundPaddingTop + answers.layout.getLineBottom(2))
        assertEquals(android.view.View.GONE, view.findViewById<android.view.View>(R.id.widget_person).visibility)

        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 237)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 195)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val figure = host.getViewFor(id).findViewById<android.widget.ImageView>(R.id.widget_person)
        assertEquals(android.view.View.VISIBLE, figure.visibility)
        assertNotNull(figure.drawable)
        assertTrue(figure.contentDescription.contains("日傘"))
        val caption = host.getViewFor(id).findViewById<android.widget.TextView>(R.id.widget_parasol_caption)
        assertEquals(android.view.View.VISIBLE, caption.visibility)
        assertEquals("日傘", caption.text.toString())

        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val standard = host.getViewFor(id).findViewById<android.widget.TextView>(R.id.widget_answers)
        val headline = host.getViewFor(id).findViewById<android.widget.TextView>(R.id.widget_headline)
        assertEquals(WidgetSnapshot.load(app, now)!!.headline, headline.text.toString())
        assertEquals("予定は軽めに", headline.text.toString())
        assertTrue(standard.text.contains("服　薄手ニット＋上着"))
        assertEquals(3, standard.text.lines().size)
        assertFalse(standard.text.contains("服装"))
        assertTrue(standard.text.contains("雨傘 今〜22時：不要"))
        assertTrue(standard.text.contains("日焼け止め：必須＋帽子か日傘も"))
    }

    @Test fun afterReturningHomeTheWidgetAnswersTomorrow() {
        val now = at(date, "22:10")
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now, now)
        assertEquals(date, WidgetSnapshot.load(app, at(date, "21:59"))?.outingDate ?: date)
        val home = WidgetSnapshot.load(app, now)!!
        assertEquals(date.plusDays(1), home.outingDate)
        assertFalse(home.finished)
        assertFalse(home.headline.contains("昨日"))

        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        TenkiWidgetProvider.requestUpdate(app, now)
        val root = host.getViewFor(id)
        val tomorrow = date.plusDays(1)
        assertEquals("大阪　明日 ${tomorrow.monthValue}/${tomorrow.dayOfMonth}の外出",
            root.findViewById<android.widget.TextView>(R.id.widget_city).text.toString())
        root.findViewById<android.view.View>(R.id.widget_root).performClick()
        val application: android.app.Application = org.robolectric.RuntimeEnvironment.getApplication()
        val tapped = org.robolectric.Shadows.shadowOf(application).nextStartedActivity
        MainActivity.nowMillis = { now }
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java, tapped).setup()
        try {
            val decor = controller.get().window.decorView
            assertTrue(ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る")!!.isSelected)
        } finally {
            controller.pause().stop().destroy()
            ScreenshotSupport.repinClock()
        }
    }

    @Test fun widgetSaysWhenItRainsAndWhatToAddForTheWayHome() {
        val now = at(date, "07:20")
        val body = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = body.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        for (i in 0 until times.length()) {
            val hour = java.time.LocalDateTime.parse(times.getString(i)).hour
            hourly.getJSONArray("apparent_temperature").put(i, if (hour < 17) 17.0 else 9.0)
            hourly.getJSONArray("precipitation").put(i, if (hour in 17..20) 1.5 else 0.0)
        }
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, body.toString(), now, now)
        val data = WidgetSnapshot.load(app, now)!!
        assertEquals("雨傘　17〜20時ごろ雨", data.umbrellaAnswer)
        assertEquals("雨傘 17〜20時雨", data.compactAnswers.lines()[1])
        assertEquals("帰るころは冷える。マフラーを持って", data.careNote)

        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 156)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val view = host.getViewFor(id)
        fun exact(px: Int) = android.view.View.MeasureSpec.makeMeasureSpec(px, android.view.View.MeasureSpec.EXACTLY)
        view.measure(exact(600), exact(312))
        view.layout(0, 0, 600, 312)
        val answers = view.findViewById<android.widget.TextView>(R.id.widget_answers)
        assertEquals(4, answers.layout.lineCount)
        assertTrue("the last line is clipped", answers.height >= answers.layout.height)
    }

    @Test fun widgetAsksForAnAreaBeforeOneIsChosen() {
        val now = ScreenshotSupport.fixedNowMillis()
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        TenkiWidgetProvider.requestUpdate(app, now)
        val headline = host.getViewFor(id).findViewById<android.widget.TextView>(R.id.widget_headline)
        assertEquals("地域を選んでください", headline.text.toString())
        prefs.edit().putString("city", "大阪").commit()
        TenkiWidgetProvider.requestUpdate(app, now)
        assertEquals("外出の予報を取得できていません", headline.text.toString())
    }

    @Test fun compactWidgetResetsItsColorsAndTimestampWhenTheCityHasNoForecast() {
        val now = at(date, "10:00")
        ForecastStore.save(prefs, city, ForecastSource.PRIMARY, ScreenshotSupport.sunnyCacheJson(), now, now)
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val host = org.robolectric.Shadows.shadowOf(manager)
        val id = host.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        })
        TenkiWidgetProvider.requestUpdate(app, now)
        val first = host.getViewFor(id)
        assertEquals(android.view.View.GONE, first.findViewById<android.view.View>(R.id.widget_headline).visibility)
        assertEquals(0xff1e2c5f.toInt(), first.findViewById<android.widget.TextView>(R.id.widget_answers).currentTextColor)
        prefs.edit().putString("city", "札幌").apply()
        TenkiWidgetProvider.requestUpdate(app, now)
        val empty = host.getViewFor(id)
        val headline = empty.findViewById<android.widget.TextView>(R.id.widget_headline)
        assertEquals(android.view.View.VISIBLE, headline.visibility)
        assertEquals(0xfff5f1ea.toInt(), headline.currentTextColor)
        assertEquals(0xfff5f1ea.toInt(), empty.findViewById<android.widget.TextView>(R.id.widget_answers).currentTextColor)
        assertEquals(0xffb9c4ce.toInt(), empty.findViewById<android.widget.TextView>(R.id.widget_city).currentTextColor)
        assertTrue(empty.findViewById<android.widget.TextView>(R.id.widget_city).text.startsWith("札幌"))
        assertEquals("", empty.findViewById<android.widget.TextView>(R.id.widget_updated).text.toString())
        assertEquals(android.view.View.GONE, empty.findViewById<android.view.View>(R.id.widget_updated).visibility)
        assertEquals(android.view.View.GONE, empty.findViewById<android.view.View>(R.id.widget_person).visibility)
        prefs.edit().putString("city", city.name).apply()
        TenkiWidgetProvider.requestUpdate(app, now)
        val restored = host.getViewFor(id)
        assertEquals(android.view.View.VISIBLE, restored.findViewById<android.view.View>(R.id.widget_updated).visibility)
        assertEquals(0xff1e2c5f.toInt(), restored.findViewById<android.widget.TextView>(R.id.widget_answers).currentTextColor)
    }
}
