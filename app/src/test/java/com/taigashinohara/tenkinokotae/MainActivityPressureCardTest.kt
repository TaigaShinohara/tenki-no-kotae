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

/** Actionable pressure changes appear once on Home. Stable pressure stays on Detail. */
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
    fun home_pressureFalling_showsActionOnce() {
        val activity = launchWith { ScreenshotSupport.seedFallingCache(it) }
        val decor = activity.window.decorView
        assertNull(ScreenshotSupport.findByText(decor, "頭が重くなりやすいかも"))
        assertNotNull(ScreenshotSupport.textViews(decor).firstOrNull {
            it.text.toString().contains("時に低下") && it.text.toString().contains("予定")
        })
        assertNotNull(ScreenshotSupport.findByText(decor, "帰宅までの雨傘"))
        capture(activity, "home_pressure.png")
    }

    @Test
    fun home_pressureStable_keepsHomeQuiet() {
        val activity = launchWith { ScreenshotSupport.seedSunnyCache(it) }
        val decor = activity.window.decorView
        assertNull(
            "neutral pressure should stay in detail",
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
