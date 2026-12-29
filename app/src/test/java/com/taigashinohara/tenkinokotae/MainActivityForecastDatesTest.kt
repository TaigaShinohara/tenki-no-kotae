package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import com.github.takahirom.roborazzi.captureRoboImage
import android.widget.ScrollView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityForecastDatesTest {
    private fun launch(overnight: Boolean = false, cache: String? = null): MainActivity {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ScreenshotSupport.seedSunnyCache(app)
        if (cache != null) app.getSharedPreferences("tenki_prefs", 0).edit().putString("cache_大阪", cache).apply()
        if (overnight) app.getSharedPreferences("tenki_prefs", 0).edit()
            .putInt("outingStart", 22).putInt("outingEnd", 2).apply()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinNightClock()
        tap(activity.window.decorView, "ホーム")
        return activity
    }

    private fun tap(decor: View, label: String) {
        assertTrue(label, ScreenshotSupport.findByContentDescription(decor, label)!!.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun chosenDayTravelsBetweenHomeAndDetailInBothDirections() {
        val decor = launch().window.decorView
        tap(decor, "予報")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る")!!.isSelected)
        tap(decor, "今日の天気を見る")
        tap(decor, "ホーム")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!.isSelected)
        tap(decor, "明日の天気を見る")
        tap(decor, "予報")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る")!!.isSelected)
        // v0.1.47: the hero figures live in the 体感・UVと時間別の数値 fold.
        tap(decor, "体感・UVと時間別の数値")
        assertNotNull(ScreenshotSupport.findByText(decor, "体感温度（外出中の平均）"))
        assertNotNull(ScreenshotSupport.findByText(decor, "最高気温"))
        assertNotNull(ScreenshotSupport.findByText(decor, "最低気温"))
    }

    @Test fun widgetTapOpensItsOutingAtNightFromColdStartAndOnRepeatTap() {
        val app = RuntimeEnvironment.getApplication()
        ScreenshotSupport.repinNightClock()
        app.getSharedPreferences("tenki_prefs", 0).edit().putBoolean("skymotion", false).apply()
        ScreenshotSupport.seedSunnyCache(app)
        val widget = android.content.Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OUTING_DATE, ScreenshotSupport.today().toString())
        val controller = Robolectric.buildActivity(MainActivity::class.java, widget).setup()
        try {
            val activity = controller.get()
            ScreenshotSupport.awaitSettled(activity)
            val decor = activity.window.decorView
            assertTrue(ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!.isSelected)
            tap(decor, "明日の天気を見る")
            tap(decor, "設定")
            decor.findViewWithTag<android.view.View>("outing-hours")!!.performClick()
            val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
            assertTrue(dialog.isShowing)
            controller.newIntent(widget)
            assertTrue(!dialog.isShowing)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(ScreenshotSupport.findByContentDescription(decor, "ホーム")!!.isSelected)
            assertTrue(ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!.isSelected)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun returnAnswerChangesAtTheNextHourWhileHomeStaysOpen() {
        val app = RuntimeEnvironment.getApplication()
        val date = ScreenshotSupport.today()
        val start = date.atTime(10, 59, 59).atZone(ScreenshotSupport.TOKYO).toInstant().toEpochMilli()
        var clock = start
        MainActivity.nowMillis = { clock }
        val forecast = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = forecast.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val wet = (0 until times.length()).first { times.getString(it).startsWith("${date}T10:") }
        hourly.getJSONArray("precipitation").put(wet, 2.0)
        app.getSharedPreferences("tenki_prefs", 0).edit()
            .putBoolean("skymotion", false)
            .putString("cache_大阪", forecast.toString()).putLong("cache_at_大阪", start - 60_000).apply()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            ScreenshotSupport.awaitSettled(activity)
            fun rainRow() = activity.window.decorView.findViewWithTag<android.view.View>("answer/umbrella").contentDescription.toString()
            org.junit.Assert.assertTrue(rainRow().startsWith("帰宅までの傘、雨傘、"))
            clock += 1_000
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
            assertNotNull(ScreenshotSupport.findByText(activity.window.decorView, "今から22時の帰宅まで▾"))
            org.junit.Assert.assertTrue(rainRow().contains("雨傘は不要"))
        } finally {
            controller.pause().stop().destroy()
            ScreenshotSupport.repinClock()
        }
    }

    @Test fun manualChoiceSurvivesRecreationAndExpiresAtTheNextAutomaticPeriod() {
        val city = RuntimeEnvironment.getApplication().getSharedPreferences("date-selection-test", 0)
        val f = WeatherApi.parse(org.json.JSONObject(ScreenshotSupport.sunnyCacheJson()))
        val date = ScreenshotSupport.today()
        val hours = OutingHours()
        val selection = ForecastDaySelection(city)
        selection.resolve(f, date, java.time.LocalTime.of(18, 59), hours)
        selection.choose(date)
        val recreated = ForecastDaySelection(city)
        assertEquals(date, recreated.resolve(f, date, java.time.LocalTime.of(18, 59), hours).selected)
        assertEquals(date.plusDays(1), recreated.resolve(f, date, java.time.LocalTime.of(19, 0), hours).selected)
        val night = OutingHours(22, 2)
        selection.resolve(f, date, java.time.LocalTime.of(23, 59), night)
        selection.choose(date.plusDays(1))
        assertEquals(date.plusDays(1), recreated.resolve(f, date.plusDays(1), java.time.LocalTime.of(1, 0), night).selected)
    }

    @Test fun rainChartRendersZeroMissingAndPositiveWhenTemperatureHasAGap() {
        val response = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = response.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val start = (0 until times.length()).first { times.getString(it) == "${ScreenshotSupport.today()}T22:00" }
        hourly.getJSONArray("precipitation_probability").apply {
            put(start, 0)
            put(start + 1, org.json.JSONObject.NULL)
            put(start + 2, 85)
        }
        hourly.getJSONArray("apparent_temperature").put(start + 2, org.json.JSONObject.NULL)
        val decor = launch(overnight = true, cache = response.toString()).window.decorView
        tap(decor, "今日の天気を見る")
        tap(decor, "予報")
        val chart = ScreenshotSupport.allViews(decor).single { it.contentDescription?.startsWith("時間別のグラフ") == true }
        assertTrue(chart.contentDescription.contains("22時は0%、23時は未取得、翌0時は85%"))
        ScreenshotSupport.drawToBitmap(chart).captureRoboImage(ScreenshotSupport.goldenFile("rain_chart_mixed.png"))
    }

    @Test fun detailIncludesNextCalendarDaysReturnHoursAndPressure() {
        val forecast = org.json.JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = forecast.getJSONObject("hourly")
        val time = hourly.getJSONArray("time")
        val midnight = (0 until time.length()).first { time.getString(it) == "${ScreenshotSupport.today().plusDays(1)}T00:00" }
        hourly.getJSONArray("precipitation_probability").put(midnight + 1, org.json.JSONObject.NULL)
        hourly.getJSONArray("precipitation").put(midnight + 1, 0.04)
        hourly.keys().forEach { hourly.getJSONArray(it).remove(midnight) }
        val decor = launch(overnight = true, cache = forecast.toString()).window.decorView
        tap(decor, "予報")
        // v0.1.47: the full hourly table lives in the 体感・UVと時間別の数値 fold.
        val header = ScreenshotSupport.findByContentDescription(decor, "体感・UVと時間別の数値")!!
        val scroll = ScreenshotSupport.allViews(decor).filterIsInstance<ScrollView>().single()
        // Upper content can grow with font metrics and the acquisition row. Bring the control
        // into view before focusing it, as a keyboard user would.
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        header.isFocusableInTouchMode = true
        assertTrue(header.requestFocus())
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(header.isFocused && header.getGlobalVisibleRect(android.graphics.Rect()))
        val position = scroll.scrollY
        assertTrue(position > 0)
        tap(decor, "体感・UVと時間別の数値")
        assertTrue(header.isFocused)
        assertEquals(position, scroll.scrollY)
        fun row(label: String) = ScreenshotSupport.findByText(decor, label)!!.parent as android.view.ViewGroup
        val missing = row("翌0時")
        assertEquals(List(6) { "未取得" }, ScreenshotSupport.textViews(missing).drop(1).map { it.text.toString() })
        val one = row("翌1時")
        val values = ScreenshotSupport.textViews(one).map { it.text.toString() }
        assertEquals("未取得", values[3])
        assertEquals("0.1未満", values[4])
        assertEquals("1016.0", values[5])
        assertTrue(one.contentDescription.contains("降水確率 未取得、雨量 0.1 mm未満"))
        tap(decor, "体感・UVと時間別の数値")
        assertNull(ScreenshotSupport.findByText(decor, "翌0時"))
        assertTrue(header.isFocused)
    }

    @Test fun settingsKeepsSelectedControlInView() {
        val activity = launch()
        val decor = activity.window.decorView
        tap(decor, "設定")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "設定")!!.isSelected)
        val scroller = decor.findViewWithTag<ScrollView>("settings-scroll")
        val button = decor.findViewWithTag<View>("空の動き/オフ")
        button.isFocusableInTouchMode = true
        assertTrue(button.requestFocus())
        scroller.scrollTo(0, 200)
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val updated = decor.findViewWithTag<View>("空の動き/オフ")
        assertTrue(updated.isSelected)
        assertEquals(200, decor.findViewWithTag<ScrollView>("settings-scroll").scrollY)
    }
}
