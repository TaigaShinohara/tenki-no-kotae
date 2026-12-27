package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The headline and the three answer rows must fit at each font scale (v0.1.53). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityCardFitTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedLongestCache(app)
    }

    @After
    fun tearDown() {
        // The font scale is a device-wide knob; hand it back at the
        // default so no other class in this JVM inherits the 1.3.
        RuntimeEnvironment.setFontScale(1.0f)
    }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        val home = ScreenshotSupport.findByContentDescription(activity.window.decorView, "ホーム")
        assertNotNull("home tab not found", home)
        home!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // Force one full draw so every TextView carries its Layout.
        ScreenshotSupport.drawToBitmap(activity.window.decorView)
        return activity
    }

    private fun rows(decor: View): List<ViewGroup> =
        listOf("clothing", "umbrella", "sunscreen").map {
            requireNotNull(decor.findViewWithTag<ViewGroup>("answer/$it")) { "row $it not found" }
        }

    /** Every text line of [tv] lies within the view, untruncated. */
    private fun assertTextFits(tv: TextView, what: String) {
        val layout = tv.layout
        assertNotNull("$what: no layout", layout)
        val avail = tv.width - tv.paddingLeft - tv.paddingRight
        for (i in 0 until layout.lineCount) {
            assertTrue(
                "$what: line $i is ${layout.getLineWidth(i)}px wide, view fits ${avail}px",
                layout.getLineWidth(i) <= avail + 1f
            )
            assertEquals(
                "$what: line $i was ellipsized", 0, layout.getEllipsisCount(i)
            )
        }
    }

    private fun assertRowsFit(decor: View) {
        for (row in rows(decor)) {
            ScreenshotSupport.textViews(row).forEach { assertTextFits(it, "${row.tag} '${it.text}'") }
        }
    }

    private fun assertStackFits(activity: MainActivity) {
        val decor = activity.window.decorView
        val returnAdvice = rows(decor).last()
        val home = ScreenshotSupport.findByContentDescription(decor, "ホーム")
        assertNotNull("home tab not found", home)
        val scroller = ScreenshotSupport.allViews(decor).filterIsInstance<android.widget.ScrollView>().single()
        val day = ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!
        val before = IntArray(2).also(day::getLocationInWindow)
        scroller.scrollTo(0, scroller.getChildAt(0).height)
        val after = IntArray(2).also(day::getLocationInWindow)
        assertTrue("selected date must remain visible while reading the return advice", day.isSelected && before.contentEquals(after))
        val tabLoc = IntArray(2)
        home!!.getLocationInWindow(tabLoc)
        val lineLoc = IntArray(2)
        returnAdvice.getLocationInWindow(lineLoc)
        assertTrue(
            "帰り line bottom (${lineLoc[1] + returnAdvice.height}) must stay above " +
                "the tab bar top (${tabLoc[1]})",
            lineLoc[1] + returnAdvice.height <= tabLoc[1]
        )
        scroller.scrollTo(0, 0)
    }

    private fun assertLongestDayShown(decor: View) {
        assertNotNull(
            "the longest clothing answer should be up",
            ScreenshotSupport.textViews(decor).singleOrNull { it.text.toString().replace("\n", "") == "トレーナーか薄手ニット＋ライトアウター" }?.also { assertTextFits(it, "clothes") }
        )
        assertNotNull(
            "the strongest sunscreen answer should be up",
            ScreenshotSupport.findByText(decor, "必須")
        )
        val headline = decor.findViewWithTag<TextView>("home-headline")
        assertEquals("予定は軽めに", headline.text.toString())
        assertTextFits(headline, "headline")
        assertTextFits(decor.findViewWithTag(("home-subline")), "sub line")
        val note = ScreenshotSupport.findByText(decor, "頭痛・だるさが出やすいかも")
        assertNotNull("the pressure note should be up", note)
        assertTextFits(note!!, "pressure note")
    }

    @Test
    fun cards_longestTexts_fitAtDefaultFontScale() {
        RuntimeEnvironment.setFontScale(1.0f)
        val activity = launch()
        val decor = activity.window.decorView
        assertLongestDayShown(decor)
        assertRowsFit(decor)
        assertStackFits(activity)
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_cardfit.png")
        ScreenshotSupport.captureGolden(bitmap, "home_cardfit.png")
    }

    @Test
    @Config(qualifiers = "w411dp-h918dp-420dpi")
    fun roomyPhoneKeepsCalendarAtFontScale13() {
        RuntimeEnvironment.setFontScale(1.3f)
        val activity = launch()
        val decor = activity.window.decorView
        assertTrue(decor.findViewWithTag<TextView>("home-headline") is VerticalCaption)
        assertRowsFit(decor)
        assertStackFits(activity)
    }

    @Test
    fun cards_longestTexts_fitAtFontScale13() {
        RuntimeEnvironment.setFontScale(1.3f)
        val activity = launch()
        val decor = activity.window.decorView
        assertEquals(
            "font scale 1.3 should be in effect",
            1.3f, activity.resources.configuration.fontScale, 0.01f
        )
        assertLongestDayShown(decor)
        assertRowsFit(decor)
        assertStackFits(activity)
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_cardfit_bigfont.png")
        ScreenshotSupport.captureGolden(bitmap, "home_cardfit_bigfont.png")
    }

    @Test
    fun strongSunWithRainKeepsSunProtectionAlternatives() {
        RuntimeEnvironment.setFontScale(1.3f)
        ScreenshotSupport.seedCache(RuntimeEnvironment.getApplication(), ScreenshotSupport.weatherCacheJson(
            code = 63, prob = 80, prec = 2.5, base = 27.5, amp = 3.5, uvPeak = 9.2,
            dailyMax = List(3) { 32.0 }, dailyMin = List(3) { 22.0 }, dailyUv = List(3) { 9.2 }
        ))
        val decor = launch().window.decorView
        assertNotNull(ScreenshotSupport.findByText(decor, "雨傘"))
        assertNotNull(ScreenshotSupport.findByText(decor, "必須＋帽子か日傘も"))
        assertRowsFit(decor)
    }

    @Test
    fun everyCardAndTabCanBeReadAtDoubleFontScale() {
        RuntimeEnvironment.setFontScale(2.0f)
        val activity = launch()
        val decor = activity.window.decorView
        assertLongestDayShown(decor)
        assertRowsFit(decor)
        assertStackFits(activity)
        for (name in listOf("ホーム", "数値で見る", "設定")) {
            val label = ScreenshotSupport.findByText(decor, name)!!
            assertTextFits(label, name)
            assertTrue(label.height >= label.layout.height)
        }
    }
}
