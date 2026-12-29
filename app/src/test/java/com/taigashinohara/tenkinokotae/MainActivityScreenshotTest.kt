package com.taigashinohara.tenkinokotae

import android.os.Looper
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
 * Screenshot tests for the main screens (Robolectric + Roborazzi,
 * native graphics) — the no-emulator pre-delivery standard
 * (docs/VERIFICATION_SETUP.md). Goldens live in src/test/roborazzi;
 * record with -Droborazzi.test.record=true, verify (default in the
 * runner) with -Droborazzi.test.verify=true.
 *
 * Coverage: the first screen after launch (home, from a seeded cache),
 * the detail and settings tabs, and the 見た目テスト screen that hosts
 * the 「今日の人」 figure. This app has no onboarding flow, so the
 * launch home screen is the entry screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityScreenshotTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        // Freeze the living sky: with the animator scale at 0 the app
        // itself treats the sky as a still picture (SkyView's
        // reduced-motion path), so goldens don't depend on how many
        // choreographer frames happened to run before the capture.
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedSunnyCache(app)
    }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        // Let the background fetch settle (and apply its re-render)
        // before interacting, so it cannot clobber a later screen.
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        return activity
    }

    /**
     * Captures the decor view as a bitmap golden. The bitmap is drawn
     * directly on this thread (no Espresso sync pumping the scheduler
     * clock mid-capture), and compared with ScreenshotSupport's
     * sky-tolerant golden compare — SkyView draws the sun/moon from
     * the wall clock at draw time, and Robolectric's clock cannot be
     * held to the second (see ScreenshotSupport.captureGolden).
     */
    private fun capture(activity: MainActivity, golden: String) =
        captureWith(activity, golden, night = false)

    private fun captureWith(activity: MainActivity, golden: String, night: Boolean) {
        if (night) ScreenshotSupport.repinNightClock() else ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis =
                if (night) ScreenshotSupport::fixedNightMillis
                else ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, golden)
        ScreenshotSupport.captureGolden(bitmap, golden)
    }

    private fun clickTab(activity: MainActivity, name: String) {
        // Re-pin BEFORE the click: showScreen re-bakes the sky state
        // (sun position, "from now" averages) from the wall clock, and
        // Robolectric's paused clock drifts while its scheduler is
        // pumped — the pin must be the last thing before the re-bake.
        ScreenshotSupport.repinClock()
        val tab = ScreenshotSupport.findByContentDescription(activity.window.decorView, name)
        assertNotNull("tab $name not found", tab)
        tab!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun home_firstScreenAfterLaunch() {
        val activity = launch()
        // Re-selecting the home tab re-bakes the screen with the
        // pinned clock (the settle re-render used the drifted clock).
        clickTab(activity, "ホーム")
        val decor = activity.window.decorView
        // The seeded sunny day puts the parasol figure on the home screen.
        assertTrue(
            "home should host the PersonView figure",
            ScreenshotSupport.hasInstance(decor, PersonView::class.java)
        )
        assertNotNull(ScreenshotSupport.findByText(decor, "日傘を持って"))
        assertNotNull(ScreenshotSupport.findByText(decor, "日傘"))
        val sunscreen = decor.findViewWithTag<android.view.View>("answer/sunscreen")
        assertEquals("日焼け止め、必須", sunscreen.contentDescription.toString())
        val title = decor.findViewWithTag<android.widget.TextView>("home-headline")
        assertTrue(title is VerticalCaption)
        val sky = ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().single()
        assertTrue(sky.width == sky.height && sky.width > 0)
        assertNotNull(ScreenshotSupport.findByText(decor, "晴"))
        capture(activity, "home.png")
    }

    @Test
    fun home_nightShowsTomorrow() {
        val activity = launch()
        // Move the sandbox clock to 20:00 — past the 19:00 switch —
        // and re-show Home: the main display becomes tomorrow's.
        ScreenshotSupport.repinNightClock()
        val decor = activity.window.decorView
        val home = ScreenshotSupport.findByContentDescription(decor, "ホーム")
        assertNotNull("home tab not found", home)
        home!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val label = ScreenshotSupport.textViews(decor).firstOrNull {
            it.text?.toString()?.startsWith("明日 ") == true
        }
        assertNotNull("night home should carry the dated tomorrow label", label)
        assertNotNull(
            "night home should offer the back-to-today toggle",
            ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")
        )
        assertTrue(ScreenshotSupport.textViews(decor).any { it.text.startsWith("明日の外出") })
        assertNotNull(decor.findViewWithTag<android.view.View>("answer/umbrella"))
        org.junit.Assert.assertFalse(ScreenshotSupport.textViews(decor).any { it.text.startsWith("今夜") })
        captureWith(activity, "home_night.png", night = true)
        // The toggle pins today for this display session: the label
        // and the toggle both go away, the 帰り line returns.
        ScreenshotSupport.findByContentDescription(decor, "今日の天気を見る")!!
            .performClick()
        shadowOf(Looper.getMainLooper()).idle()
        org.junit.Assert.assertNull(
            "after the toggle, the tomorrow label should be gone",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString()?.startsWith("明日 ") == true
            }
        )
        assertNotNull(
            "after the toggle, the evening line should be back",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text.toString() == "今から22時の帰宅まで▾"
            }
        )
    }

    @Test
    fun detail_numbersTab() {
        val activity = launch()
        clickTab(activity, "予報")
        val decor = activity.window.decorView
        // v0.1.47: the ordinary weather face leads — the hourly
        // strip from now, then the daily list (the sunny fixture
        // holds today and tomorrow ahead, so the list counts two).
        assertNotNull(
            "detail should show the hourly strip",
            ScreenshotSupport.findByText(decor, "これからの予報")
        )
        assertNotNull(
            "detail should show the daily list",
            ScreenshotSupport.findByText(decor, "2日間の予報")
        )
        assertNotNull(
            "the strip should open at the current hour",
            ScreenshotSupport.findByText(decor, "現在")
        )
        assertTrue(requireNotNull(ScreenshotSupport.findByText(decor, "気圧")).isAccessibilityHeading)
        capture(activity, "detail.png")
        // This app's own figures live in the 体感・UVと時間別の数値 fold now.
        val fold = ScreenshotSupport.findByContentDescription(decor, "体感・UVと時間別の数値")
        assertNotNull("detail should carry the 体感・UVと時間別の数値 fold", fold)
        fold!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(
            "detail should show the UV最大 stat",
            ScreenshotSupport.findByText(decor, "UV最大")
        )
    }

    @Test
    fun detail_dailyList() {
        val activity = launch()
        clickTab(activity, "予報")
        val decor = activity.window.decorView
        val title = ScreenshotSupport.findByText(decor, "2日間の予報")
        assertNotNull("daily list title", title)
        // Scroll the daily card into the viewport, then capture the
        // middle of the screen (the report asks for both states).
        val sv = ScreenshotSupport.allViews(decor)
            .filterIsInstance<android.widget.ScrollView>().single()
        var y = 0
        var v: android.view.View = title!!
        while (v.parent is android.view.View && v.parent !== sv) {
            y += v.top
            v = v.parent as android.view.View
        }
        sv.scrollTo(0, maxOf(0, y - 120))
        shadowOf(Looper.getMainLooper()).idle()
        capture(activity, "detail_days.png")
    }

    @Test
    fun settings_tab() {
        val activity = launch()
        clickTab(activity, "設定")
        assertNotNull(
            "settings should show the 地点 section",
            ScreenshotSupport.findByText(activity.window.decorView, "地点")
        )
        val decor = activity.window.decorView
        val heading = requireNotNull(ScreenshotSupport.findByText(decor, "服装の目安"))
        assertTrue(heading.isAccessibilityHeading)
        assertTrue(ScreenshotSupport.allViews(decor).none { it.contentDescription == heading.text })
        capture(activity, "settings.png")
    }

    @Test
    fun personTest_figurePlayground() {
        val activity = launch()
        clickTab(activity, "設定")
        ScreenshotSupport.repinClock() // showPersonTest re-bakes the sky too
        activity.window.decorView.findViewWithTag<android.view.View>("version").performLongClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(
            "person test should host the PersonView figure",
            ScreenshotSupport.hasInstance(activity.window.decorView, PersonView::class.java)
        )
        capture(activity, "person_test.png")
    }
}
