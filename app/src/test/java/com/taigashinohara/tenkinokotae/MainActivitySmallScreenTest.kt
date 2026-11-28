package com.taigashinohara.tenkinokotae

import android.os.Looper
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
 * The minimum-screen guard (v0.1.43): Home on a 360x640dp screen —
 * the small-phone end of the supported range — under the falling
 * fixture, the day's most demanding fixed stack (the pressure card
 * carries its note, the conclusion carries its gap note). The 2x2
 * answer grid added a second card row in v0.1.43; this test proves
 * the B5 stack still fits one screen with nothing clipped: the
 * last small line （明日） must end above the tab bar, and the
 * golden records the whole fit for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class MainActivitySmallScreenTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedFallingCache(app)
    }

    @Test
    fun home_smallScreen_nothingClipped() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        val home = ScreenshotSupport.findByContentDescription(decor, "ホーム")
        assertNotNull("home tab not found", home)
        home!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        // The pressure card is up in full, note included.
        assertNotNull(
            "pressure card should answer with its state word",
            ScreenshotSupport.findByText(decor, "下がり気味")
        )
        assertNotNull(
            "pressure card should carry the 体調のひとこと note",
            ScreenshotSupport.findByText(decor, "頭が重くなりやすいかも")
        )
        // The stack's last line （明日） ends above the tab bar: the
        // tab's own top edge is the line nothing may cross.
        val tomorrow = ScreenshotSupport.textViews(decor).firstOrNull {
            it.text?.toString()?.startsWith("明日：") == true
        }
        assertNotNull("the 明日 small line should be present", tomorrow)
        val tabLoc = IntArray(2)
        home.getLocationInWindow(tabLoc)
        val lineLoc = IntArray(2)
        tomorrow!!.getLocationInWindow(lineLoc)
        assertTrue(
            "明日 line bottom (${lineLoc[1] + tomorrow.height}) must stay above " +
                "the tab bar top (${tabLoc[1]})",
            lineLoc[1] + tomorrow.height <= tabLoc[1]
        )

        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_small.png")
        ScreenshotSupport.captureGolden(bitmap, "home_small.png")
    }
}
