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
 * The pressure's big display (v0.1.46): every day carries the
 * second-largest headline 「気圧 低め／高め／安定」 under the
 * day-over-day diff, and the 体調のひとこと joins it as a small
 * line only on the days the sensitivity setting surfaces it. The
 * v0.1.44 sentence-form advice line (timing + action) is gone from
 * Home — Detail keeps the full sentence.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityPressureHeadlineTest {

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
    fun home_pressureFalling_bigWordAndNote() {
        val activity = launchWith { ScreenshotSupport.seedFallingCache(it) }
        val decor = activity.window.decorView
        // The diff headline leads (the falling fixture shares the
        // sunny temperatures: +2 degrees on yesterday, level 0).
        assertNotNull(
            "the diff headline should be up",
            ScreenshotSupport.findByText(decor, "ほぼ同じ体感")
        )
        assertNotNull(
            "the pressure big word should read 低め",
            ScreenshotSupport.findByText(decor, "気圧 低め")
        )
        assertNotNull(
            "the 体調のひとこと should sit under the pressure headline",
            ScreenshotSupport.findByText(decor, "頭が重くなりやすいかも")
        )
        assertNull(
            "the v0.1.44 sentence-form advice line is gone",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text.toString().contains("時に低下")
            }
        )
        assertNotNull(ScreenshotSupport.findByText(decor, "帰宅までの雨傘"))
        capture(activity, "home_pressure.png")
    }

    @Test
    fun home_pressureStable_bigWordNoNote() {
        val activity = launchWith { ScreenshotSupport.seedSunnyCache(it) }
        val decor = activity.window.decorView
        assertNotNull(
            "a stable day still carries the pressure headline",
            ScreenshotSupport.findByText(decor, "気圧 安定")
        )
        assertNull(
            "a steady day carries no 体調のひとこと note",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString()?.contains("やすいかも") == true
            }
        )
    }
}
