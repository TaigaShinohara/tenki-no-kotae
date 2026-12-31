package com.taigashinohara.tenkinokotae

import android.os.Looper
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Robolectric screen-transition tests: tab navigation must swap the
 * content screen each time, and no screen may collapse to zero height
 * (the layout-collapse failure mode the JVM verification standard
 * exists to catch before delivery).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityNavigationTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedSunnyCache(app)
    }

    private fun clickTab(activity: MainActivity, name: String) {
        val tab = ScreenshotSupport.findByContentDescription(activity.window.decorView, name)
        assertNotNull("tab $name not found", tab)
        tab!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertLaidOut(activity: MainActivity, what: String) {
        val decor = activity.window.decorView
        assertTrue("$what: decorView has no height", decor.height > 0)
        val figure = ScreenshotSupport.allViews(decor)
            .firstOrNull { it is PersonView }
        if (figure != null) {
            assertTrue("$what: PersonView collapsed to zero height", figure.height > 0)
        }
    }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        return activity
    }

    @Test
    fun tabs_switchScreens_andBack() {
        val activity = launch()
        val decor = activity.window.decorView

        // Home: the figure is the home marker.
        assertTrue(
            "home should host the figure",
            ScreenshotSupport.hasInstance(decor, PersonView::class.java)
        )
        assertLaidOut(activity, "home")

        // Detail: v0.1.47 leads with the hourly strip; the 体感温度
        // hero + UV最大 stat live in the 体感・UVと時間別の数値 fold. No figure.
        clickTab(activity, "予報")
        assertNotNull(ScreenshotSupport.findByText(decor, "これからの予報"))
        val fold = ScreenshotSupport.findByContentDescription(decor, "体感・UVと時間別の数値")
        assertNotNull("detail should carry the 体感・UVと時間別の数値 fold", fold)
        fold!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(
            ScreenshotSupport.findByContentDescription(decor, "体感温度")
        )
        assertNotNull(ScreenshotSupport.findByText(decor, "UV最大"))
        assertNull(
            "detail should not host the home figure",
            ScreenshotSupport.allViews(decor).firstOrNull { it is PersonView }
        )
        assertLaidOut(activity, "detail")

        // Settings: 地点 section.
        clickTab(activity, "設定")
        assertNotNull(ScreenshotSupport.findByText(decor, "地点"))
        assertLaidOut(activity, "settings")

        // Back home: figure returns; re-tapping the same tab is stable.
        clickTab(activity, "ホーム")
        assertTrue(
            "home again should host the figure",
            ScreenshotSupport.hasInstance(decor, PersonView::class.java)
        )
        clickTab(activity, "ホーム")
        assertTrue(
            "home re-tap should keep the figure",
            ScreenshotSupport.hasInstance(decor, PersonView::class.java)
        )
        assertLaidOut(activity, "home again")
    }

    @Test
    fun settings_personTest_andBack() {
        val activity = launch()
        clickTab(activity, "設定")
        assertNotNull(ScreenshotSupport.findByText(activity.window.decorView, "人物の着せ替え"))
        // 利用者向けの入口は無い。版表示の長押しだけが隠し入口。
        assertNull(ScreenshotSupport.findByText(activity.window.decorView, "見た目テストを開く"))
        assertNull(ScreenshotSupport.findByContentDescription(activity.window.decorView, "開発者向け"))
        val version = activity.window.decorView.findViewWithTag<android.view.View>("version")
        version.performClick()
        assertNotNull(ScreenshotSupport.findByText(activity.window.decorView, "地点"))
        version.performLongClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(
            "person test should host the figure",
            ScreenshotSupport.hasInstance(activity.window.decorView, PersonView::class.java)
        )
        val decor = activity.window.decorView
        assertNotNull(ScreenshotSupport.findByText(decor, "ニット帽"))
        assertNull(ScreenshotSupport.findByText(decor, "雨"))
        ScreenshotSupport.findByText(decor, "薄手アウター")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "ニット帽"))
        ScreenshotSupport.drawToBitmap(decor)
        for (label in listOf("自動", "長袖シャツ", "カーディガン", "折りたたみ")) {
            for (option in ScreenshotSupport.textViews(decor).filter { it.text.toString() == label }) {
                org.junit.Assert.assertEquals("$label must stay on one line", 1, option.lineCount)
            }
        }
        val back = ScreenshotSupport.findByText(activity.window.decorView, "設定にもどる")
        assertNotNull("person test should offer a way back", back)
        back!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(
            "back should return to settings",
            ScreenshotSupport.findByText(activity.window.decorView, "地点")
        )
    }

    @Test
    fun manualNeckChoiceIsVisibleOnWinterCoats() {
        val decor = launch().window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        decor.findViewWithTag<android.view.View>("version").performLongClick()
        for (outfit in listOf("冬コート", "ダウン")) {
            ScreenshotSupport.findByText(decor, outfit)!!.performClick()
            val pictures = listOf("なし", "マフラー").map { choice ->
                val neckControls = ScreenshotSupport.findByText(decor, "マフラー")!!.parent.parent as android.view.ViewGroup
                ScreenshotSupport.findByText(neckControls, choice)!!.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                val figure = ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single()
                ScreenshotSupport.drawToBitmap(figure)
            }
            assertTrue("Both neck selections must be visible on outfit $outfit",
                !pictures[0].sameAs(pictures[1]))
            pictures.forEach { it.recycle() }
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun systemBack_returnsFromSubScreensAndTabs_andAnswersStayPut() {
        val activity = launch()
        val decor = activity.window.decorView

        // Reading or touching the packing list must not change tabs.
        val answerRow = decor.findViewWithTag<android.view.View>("answer/clothing")
        assertTrue(!(answerRow.parent as android.view.View).performClick())
        assertTrue(ScreenshotSupport.hasInstance(decor, PersonView::class.java))
        clickTab(activity, "予報")
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "これからの予報"))

        // Back from Detail returns to Home.
        activity.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(ScreenshotSupport.hasInstance(decor, PersonView::class.java))

        // Back from PersonIntro returns to Home.
        ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "今日の人"))
        activity.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(ScreenshotSupport.findByText(decor, "今日の人"))
        assertTrue(ScreenshotSupport.hasInstance(decor, PersonView::class.java))

        // Back from PersonTest returns to Settings; back from Settings returns to Home.
        clickTab(activity, "設定")
        decor.findViewWithTag<android.view.View>("version").performLongClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "設定にもどる"))
        activity.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(ScreenshotSupport.findByText(decor, "地点"))
        activity.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(ScreenshotSupport.hasInstance(decor, PersonView::class.java))
    }
}
