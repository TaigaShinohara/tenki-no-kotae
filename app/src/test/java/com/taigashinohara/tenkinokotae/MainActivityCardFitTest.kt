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

/**
 * The card-fit guard (v0.1.44): the user's real-device report —
 * card text not sitting inside the cards — answered by fitting the
 * card text sizes by measurement and scaling the line heights
 * with the fitted size and the device font scale. This test drives
 * the longest-text day (ScreenshotSupport.longestCacheJson: the
 * longest clothing answer, the strongest sunscreen answer, the
 * steepest pressure fall with its longest note) at the default
 * font scale and at font scale 1.3, and asserts at the layout
 * level that every line of every card text lies inside its card:
 * no line wider than the text view, no ellipsized line, no child
 * extending past the card's bottom edge, and all four cards one
 * height. The 1.3 golden records the shrunk form for the eye.
 */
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

    /** The four answer cards, found through their labels. */
    private fun cards(decor: View): List<ViewGroup> =
        listOf("服装", "帰宅までの雨傘", "日焼け止め", "気圧").map { label ->
            val labelView = ScreenshotSupport.findByText(decor, label)
            assertNotNull("card label $label not found", labelView)
            labelView!!.parent as ViewGroup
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

    private fun assertCardsFit(decor: View) {
        val cards = cards(decor)
        val heights = cards.map { it.height }
        assertTrue(
            "the four cards must share one height, got $heights",
            heights[0] == heights[1] && heights[2] == heights[3]
        )
        for ((i, card) in cards.withIndex()) {
            for (j in 0 until card.childCount) {
                val child = card.getChildAt(j)
                assertTrue(
                    "card $i child $j bottom (${child.bottom}) must stay inside " +
                        "the card (height ${card.height})",
                    child.bottom <= card.height + 1
                )
                if (child is TextView) {
                    assertTextFits(child, "card $i text '${child.text}'")
                }
            }
        }
    }

    /**
     * The whole stack must still fit: the last small line （帰り）
     * ends above the tab bar — the guard the SmallScreenTest runs
     * at 360x640, repeated here because the longest day is also the
     * tallest stack (broken conclusion + top pressure line +
     * three-line answers + note).
     */
    private fun assertStackFits(activity: MainActivity) {
        val decor = activity.window.decorView
        val returnAdvice = ScreenshotSupport.textViews(decor).firstOrNull {
            it.text?.toString()?.startsWith("帰り") == true
        }
        assertNotNull("the 帰り small line should be present", returnAdvice)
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
        returnAdvice!!.getLocationInWindow(lineLoc)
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
            ScreenshotSupport.findByText(decor, "トレーナー／薄手ニット＋ライトアウター")
        )
        assertNotNull(
            "the strongest sunscreen answer should be up",
            ScreenshotSupport.findByText(decor, "必須＋帽子か日傘も")
        )
        assertNotNull(
            "the pressure card should answer 急降下",
            ScreenshotSupport.findByText(decor, "急降下")
        )
        val topLine = ScreenshotSupport.textViews(decor).firstOrNull {
            it.text.toString().contains("時に低下") && it.text.toString().contains("休憩")
        }
        assertNotNull("the top pressure advice line should be up", topLine)
        assertTextFits(topLine!!, "top pressure advice line")
    }

    @Test
    fun cards_longestTexts_fitAtDefaultFontScale() {
        RuntimeEnvironment.setFontScale(1.0f)
        val activity = launch()
        val decor = activity.window.decorView
        assertLongestDayShown(decor)
        assertCardsFit(decor)
        assertStackFits(activity)
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_cardfit.png")
        ScreenshotSupport.captureGolden(bitmap, "home_cardfit.png")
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
        assertCardsFit(decor)
        assertStackFits(activity)
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_cardfit_bigfont.png")
        ScreenshotSupport.captureGolden(bitmap, "home_cardfit_bigfont.png")
    }

    @Test
    fun everyCardAndTabCanBeReadAtDoubleFontScale() {
        RuntimeEnvironment.setFontScale(2.0f)
        val activity = launch()
        val decor = activity.window.decorView
        assertLongestDayShown(decor)
        assertCardsFit(decor)
        assertStackFits(activity)
        for (name in listOf("ホーム", "数値で見る", "設定")) {
            val label = ScreenshotSupport.findByText(decor, name)!!
            assertTextFits(label, name)
            assertTrue(label.height >= label.layout.height)
        }
    }
}
