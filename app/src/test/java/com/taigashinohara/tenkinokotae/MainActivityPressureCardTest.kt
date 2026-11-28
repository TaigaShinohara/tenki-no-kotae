package com.taigashinohara.tenkinokotae

import android.os.Looper
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Screenshot tests for the v0.1.43 pressure answer card: pressure
 * joined Home's answers as the fourth card (2x2 grid), shown every
 * day with its state word, and carrying the 体調のひとこと note on
 * the days the sensitivity setting surfaces it.
 *
 * The falling fixture is the sunny day with a level-1 pressure
 * slide, so its golden isolates the note-day form of the grid. The
 * stable form is the shared sunny fixture — the same screen as
 * MainActivityScreenshotTest's home.png — asserted here for the
 * 安定 state word and the absence of both the note and the old
 * α-frame small line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityPressureCardTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedSunnyCache(app)
    }

    private fun launchWith(seed: (android.content.Context) -> Unit): MainActivity {
        seed(RuntimeEnvironment.getApplication())
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        val home = ScreenshotSupport.findByContentDescription(activity.window.decorView, "ホーム")
        assertNotNull("home tab not found", home)
        home!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun capture(activity: MainActivity, golden: String) {
        ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, golden)
        ScreenshotSupport.captureGolden(bitmap, golden)
    }

    @Test
    fun home_pressureFalling_cardCarriesNote() {
        val activity = launchWith { ScreenshotSupport.seedFallingCache(it) }
        val decor = activity.window.decorView
        assertNotNull(
            "pressure card should answer with its state word",
            ScreenshotSupport.findByText(decor, "下がり気味")
        )
        assertNotNull(
            "pressure card should carry the 体調のひとこと note",
            ScreenshotSupport.findByText(decor, "頭が重くなりやすいかも")
        )
        // v0.1.44: the same day also puts the advice at the top, in
        // the conclusion block, in the α-line's sentence form.
        assertNotNull(
            "the top pressure advice line should be up",
            ScreenshotSupport.findByText(decor, "気圧が下がり気味。頭が重くなりやすいかも")
        )
        // And the taller stack still fits: the last small line
        // （明日） ends above the tab bar.
        val tomorrow = ScreenshotSupport.textViews(decor).firstOrNull {
            it.text?.toString()?.startsWith("明日：") == true
        }
        assertNotNull("the 明日 small line should be present", tomorrow)
        val home = ScreenshotSupport.findByContentDescription(decor, "ホーム")
        assertNotNull("home tab not found", home)
        val tabLoc = IntArray(2)
        home!!.getLocationInWindow(tabLoc)
        val lineLoc = IntArray(2)
        tomorrow!!.getLocationInWindow(lineLoc)
        org.junit.Assert.assertTrue(
            "明日 line bottom (${lineLoc[1] + tomorrow.height}) must stay above " +
                "the tab bar top (${tabLoc[1]})",
            lineLoc[1] + tomorrow.height <= tabLoc[1]
        )
        capture(activity, "home_pressure.png")
    }

    @Test
    fun home_pressureStable_cardShowsStableWithoutNote() {
        val activity = launchWith { ScreenshotSupport.seedSunnyCache(it) }
        val decor = activity.window.decorView
        assertNotNull(
            "pressure card should answer 安定 on a steady day",
            ScreenshotSupport.findByText(decor, "安定")
        )
        assertNull(
            "a steady day carries no 体調のひとこと note",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString()?.contains("やすいかも") == true
            }
        )
        assertNull(
            "the α-frame pressure small line is gone (v0.1.43)",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString()?.startsWith("気圧が") == true ||
                    it.text?.toString()?.startsWith("気圧は") == true
            }
        )
    }
}
