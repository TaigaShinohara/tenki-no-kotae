package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.TextView
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * First launch asks for an area before any forecast. A city that was
 * already saved (including one of the original eight) is kept.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class AreaPickerTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("tenki_prefs", 0)
    private var controller: ActivityController<MainActivity>? = null

    @Before fun clearSavedArea() {
        ScreenshotSupport.repinClock()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        prefs.edit().clear().commit()
        MainActivity.holdLoading = false
        MainActivity.failFetch = false
        MainActivity.slowLoadAfterMs = 8_000L
        RuntimeEnvironment.setFontScale(1.0f)
    }

    @After fun resetSeams() {
        controller?.pause()?.stop()?.destroy()
        controller = null
        MainActivity.holdLoading = false
        MainActivity.failFetch = false
        MainActivity.slowLoadAfterMs = 8_000L
        RuntimeEnvironment.setFontScale(1.0f)
        ScreenshotSupport.repinClock()
    }

    private fun launch(night: Boolean = false): MainActivity {
        controller?.pause()?.stop()?.destroy()
        if (night) ScreenshotSupport.repinNightClock() else ScreenshotSupport.repinClock()
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller!!.get()
    }

    private fun capture(activity: MainActivity, name: String, night: Boolean) {
        if (night) ScreenshotSupport.repinNightClock() else ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = if (night) ScreenshotSupport::fixedNightMillis else ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, name)
        ScreenshotSupport.captureGolden(bitmap, name)
    }

    @Test fun firstLaunchExplainsTheAppAndDoesNotFetchOsaka() {
        val activity = launch()
        val decor = activity.window.decorView
        assertNotNull(ScreenshotSupport.findByText(decor, "天気のこたえ"))
        assertNotNull(ScreenshotSupport.findByText(decor, "数字ではなく、きょうの答えを伝えます。"))
        assertNotNull(ScreenshotSupport.findByText(decor, "まずは、住んでいるところを\n選んでください。"))
        assertNotNull(ScreenshotSupport.findByText(decor, "位置情報は使いません。\n選んだ街の予報を、インターネットで取ります。"))
        assertNotNull(decor.findViewWithTag<View>("area-search"))
        assertNotNull(decor.findViewWithTag<View>("地点/札幌"))
        assertNull(ScreenshotSupport.findByText(decor, "予報を取得しています"))
        assertFalse(prefs.contains("city"))
        assertFalse(prefs.contains("cache_大阪"))
        capture(activity, "area_first.png", night = false)
    }

    @Test fun firstLaunchAtNightUsesTheSameWordsOnTheNightSky() {
        val activity = launch(night = true)
        val decor = activity.window.decorView
        assertNotNull(ScreenshotSupport.findByText(decor, "まずは、住んでいるところを\n選んでください。"))
        capture(activity, "area_night.png", night = true)
    }

    @Test fun searchFindsACapitalAndChoosingItBecomesTheSavedArea() {
        ScreenshotSupport.seedCache(app, ScreenshotSupport.sunnyCacheJson(), "京都")
        prefs.edit().remove("city").commit()
        MainActivity.failFetch = true
        val activity = launch()
        val decor = activity.window.decorView
        val search = decor.findViewWithTag<EditText>("area-search")
        search.setText("京都")
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(decor.findViewWithTag<View>("地点/京都"))
        assertNull(decor.findViewWithTag<View>("地点/札幌"))
        assertNotNull(ScreenshotSupport.findByText(decor, "京都　京都府"))
        search.setText("ない街")
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "その名前の街は見当たりません。県の名前でも探せます。"))
        search.setText("宮城")
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(decor.findViewWithTag<View>("地点/仙台"))
        search.setText("京都")
        shadowOf(Looper.getMainLooper()).idle()
        decor.findViewWithTag<View>("地点/京都")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        assertEquals("京都", prefs.getString("city", null))
        assertNotNull(ScreenshotSupport.findByContentDescription(decor, "地点を変更、京都"))
        assertNull(ScreenshotSupport.findByText(decor, "まずは、住んでいるところを\n選んでください。"))
        assertFalse(prefs.contains("cache_大阪"))
    }

    @Test fun aPreviouslySavedCityIsKeptAndOpensThatForecast() {
        ScreenshotSupport.seedCache(app, ScreenshotSupport.sunnyCacheJson(), "仙台")
        MainActivity.failFetch = true
        val activity = launch()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        assertEquals("仙台", prefs.getString("city", null))
        assertNotNull(ScreenshotSupport.findByContentDescription(decor, "地点を変更、仙台"))
        assertNull(decor.findViewWithTag<View>("area-picker"))
        assertNull(ScreenshotSupport.findByText(decor, "まずは、住んでいるところを\n選んでください。"))
        ScreenshotSupport.findByContentDescription(decor, "地点を変更、仙台")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(decor.findViewWithTag<View>("area-picker"))
        assertNotNull(ScreenshotSupport.findByText(decor, "いまは仙台です。"))
    }

    @Test fun loadingTextIsCenteredAndASlowFetchOffersRetry() {
        prefs.edit().putString("city", "大阪").commit()
        MainActivity.holdLoading = true
        MainActivity.slowLoadAfterMs = 0L
        val activity = launch()
        shadowOf(Looper.getMainLooper()).idle()
        val decor = activity.window.decorView
        val slow = ScreenshotSupport.findByText(decor, "少し時間がかかっています")
        assertNotNull(slow)
        assertNotNull(ScreenshotSupport.findByText(decor, "もう一度試す"))
        assertTrue(slow!!.gravity and Gravity.CENTER_HORIZONTAL != 0)
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        val layout = slow.layout
        assertNotNull(layout)
        assertEquals(1, layout!!.lineCount)
        val mid = layout.getLineLeft(0) + layout.getLineWidth(0) / 2f
        assertTrue("loading text sits in the middle", abs(mid - slow.width / 2f) < 12f)
        assertTrue(slow.width > decor.width / 2)
        ScreenshotSupport.assertNotBlank(bitmap, "loading_slow.png")
        ScreenshotSupport.captureGolden(bitmap, "loading_slow.png")
    }

    @Test fun aFailedFetchShowsAFriendlyRetry() {
        prefs.edit().putString("city", "大阪").commit()
        MainActivity.failFetch = true
        val activity = launch()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        val title = ScreenshotSupport.findByText(decor, "予報を取れませんでした")
        assertNotNull(title)
        assertNotNull(ScreenshotSupport.findByText(decor, "もう一度試すか、地域を変えてみてください。"))
        assertNotNull(ScreenshotSupport.findByText(decor, "もう一度試す"))
        assertNotNull(ScreenshotSupport.findByContentDescription(decor, "地点を変更、大阪"))
        assertTrue(title!!.gravity and Gravity.CENTER_HORIZONTAL != 0)
        capture(activity, "forecast_error.png", night = false)
        val night = launch(night = true)
        ScreenshotSupport.awaitSettled(night)
        assertNotNull(ScreenshotSupport.findByText(night.window.decorView, "予報を取れませんでした"))
        capture(night, "forecast_error_night.png", night = true)
    }

    @Test fun dateButtonsStayOnOneLineAtLargeTypeInDayAndNight() {
        ScreenshotSupport.seedCache(app, ScreenshotSupport.sunnyCacheJson(), "大阪")
        MainActivity.failFetch = true
        RuntimeEnvironment.setFontScale(1.3f)
        val activity = launch()
        ScreenshotSupport.awaitSettled(activity)
        assertEquals(1.3f, activity.resources.configuration.fontScale, 0.01f)
        assertDateFits(activity, "home_date_large.png", night = false)
        val night = launch(night = true)
        ScreenshotSupport.awaitSettled(night)
        assertDateFits(night, "home_date_large_night.png", night = true)
    }

    @Test fun settingsUsesPlainPressureWordsInDayAndNight() {
        ScreenshotSupport.seedCache(app, ScreenshotSupport.sunnyCacheJson(), "大阪")
        MainActivity.failFetch = true
        val activity = launch()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "大きな変化だけ"))
        assertNotNull(ScreenshotSupport.findByText(decor, "ふつう"))
        assertNotNull(ScreenshotSupport.findByText(decor, "小さな変化も"))
        assertNotNull(ScreenshotSupport.findByText(decor, "気圧の変化を、どのくらい知らせるか"))
        assertNull(ScreenshotSupport.findByText(decor, "弱い"))
        assertNull(ScreenshotSupport.findByText(decor, "敏感"))
        assertNotNull(ScreenshotSupport.findByText(decor, "天気のこたえ v0.1.55（プロトタイプ）"))
        assertEquals("大阪", decor.findViewWithTag<View>("地点").contentDescription?.toString()?.substringAfter("、"))
        capture(activity, "settings_pressure.png", night = false)
        ScreenshotSupport.findByContentDescription(decor, "数値で見る")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val legend = ScreenshotSupport.allViews(decor).firstOrNull {
            it.contentDescription?.toString()?.contains("線は体感温度") == true
        }
        assertNotNull(legend)
        val spoken = legend!!.contentDescription.toString()
        assertTrue(spoken.contains("棒は雨の確率"))
        assertNull(ScreenshotSupport.findByText(decor, "線＝体感温度（℃）"))
        val night = launch(night = true)
        ScreenshotSupport.awaitSettled(night)
        val nightDecor = night.window.decorView
        ScreenshotSupport.findByContentDescription(nightDecor, "設定")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(nightDecor, "大きな変化だけ"))
        capture(night, "settings_pressure_night.png", night = true)
    }

    private fun assertDateFits(activity: MainActivity, golden: String, night: Boolean) {
        val decor = activity.window.decorView
        val today = ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る") as TextView
        val tomorrow = ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る") as TextView
        capture(activity, golden, night)
        for (button in listOf(today, tomorrow)) {
            assertFalse(button.text.contains('\n'))
            val layout = button.layout
            assertNotNull("${button.text} has no layout", layout)
            assertEquals("${button.text} wrapped", 1, layout!!.lineCount)
            val avail = button.width - button.paddingLeft - button.paddingRight
            assertTrue(
                "${button.text} is wider than its button",
                layout.getLineWidth(0) <= avail + 1f
            )
            assertEquals(0, layout.getEllipsisCount(0))
        }
    }
}
