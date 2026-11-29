package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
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
    private fun launch(overnight: Boolean = false): MainActivity {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ScreenshotSupport.seedSunnyCache(app)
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
        tap(decor, "数値で見る")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る")!!.isSelected)
        tap(decor, "今日の天気を見る")
        tap(decor, "ホーム")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!.isSelected)
        tap(decor, "明日の天気を見る")
        tap(decor, "数値で見る")
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る")!!.isSelected)
        assertNotNull(ScreenshotSupport.findByText(decor, "体感温度（外出中の平均）"))
        assertNotNull(ScreenshotSupport.findByText(decor, "最高気温"))
        assertNotNull(ScreenshotSupport.findByText(decor, "最低気温"))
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

    @Test fun detailIncludesNextCalendarDaysReturnHoursAndPressure() {
        val decor = launch(overnight = true).window.decorView
        tap(decor, "数値で見る")
        tap(decor, "くわしい数値")
        val one = ScreenshotSupport.findByText(decor, "翌1時")!!
        val row = one.parent as android.view.ViewGroup
        val values = ScreenshotSupport.textViews(row).map { it.text.toString() }
        assertEquals("1016.0", values[5])
    }

    @Test fun cityHeaderOpensSettingsAndKeepsSelectedControlInView() {
        val activity = launch()
        val decor = activity.window.decorView
        tap(decor, "地点を変更、大阪")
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
