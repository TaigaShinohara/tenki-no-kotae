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

/** Keep return advice and all essential controls readable on a 360dp-wide small phone. */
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

        // v0.1.46: the pressure headline and its note, not the old
        // sentence-form advice line, ride the small screen too.
        assertTrue(ScreenshotSupport.textViews(decor).any { it.text.toString() == "気圧 低め" })
        assertTrue(ScreenshotSupport.textViews(decor).any { it.text.toString() == "頭が重くなりやすいかも" })
        val figure = ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single()
        assertTrue(figure.height >= (108 * activity.resources.displayMetrics.density).toInt())
        val returnAdvice = ScreenshotSupport.textViews(decor).first { it.text.toString() == "帰宅までの雨傘" }
        val scroller = ScreenshotSupport.allViews(decor).filterIsInstance<android.widget.ScrollView>().single()
        scroller.scrollTo(0, scroller.getChildAt(0).height)
        val tabLoc = IntArray(2)
        home.getLocationInWindow(tabLoc)
        val lineLoc = IntArray(2)
        returnAdvice.getLocationInWindow(lineLoc)
        assertTrue(
            "帰り line bottom (${lineLoc[1] + returnAdvice.height}) must stay above " +
                "the tab bar top (${tabLoc[1]})",
            lineLoc[1] + returnAdvice.height <= tabLoc[1]
        )

        scroller.scrollTo(0, 0)
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_small.png")
        ScreenshotSupport.captureGolden(bitmap, "home_small.png")
    }
}
