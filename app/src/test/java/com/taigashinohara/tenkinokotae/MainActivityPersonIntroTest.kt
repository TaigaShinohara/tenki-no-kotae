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
import java.io.File

/**
 * 「今日の人」の紹介画面 (v0.1.50): ホームの人物タップで開き、
 * 「ホームにもどる」で戻れること。そして実レンダリングを
 * build/outputs/roborazzi/person_intro_actual.png に残す
 * （ゴールデンは Mac 側の記録に委ねるため、ここでは比較しない）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityPersonIntroTest {

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedSunnyCache(app)
    }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        return activity
    }

    private fun openIntro(activity: MainActivity) {
        val decor = activity.window.decorView
        val figure = ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single()
        figure.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun personTap_opensIntro_andBackReturnsHome() {
        val activity = launch()
        val decor = activity.window.decorView
        openIntro(activity)
        assertNotNull(
            "intro should carry its title",
            ScreenshotSupport.findByText(decor, "今日の人")
        )
        assertNotNull(
            "intro should show the day's whole figure",
            ScreenshotSupport.findByContentDescription(decor, "今日の人の全身像")
        )
        for (point in listOf(
            "毎朝、天気に合わせて着替えて待っている",
            "着ている服が、その日の「どうしたらいいか」の答え",
            "着せ替えで変えられるのは、色と柄だけ。形は天気のまま"
        )) {
            assertNotNull("intro point missing: $point", ScreenshotSupport.findByText(decor, point))
        }
        val back = ScreenshotSupport.findByText(decor, "ホームにもどる")
        assertNotNull("intro should offer a way back", back)
        back!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(
            "back should leave the intro",
            ScreenshotSupport.findByText(decor, "今日の人")
        )
        assertTrue(
            "back should return to the home figure",
            ScreenshotSupport.hasInstance(decor, PersonView::class.java)
        )
    }

    @Test
    fun personIntro_renders() {
        val activity = launch()
        openIntro(activity)
        val decor = activity.window.decorView
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "person_intro")
        val outDir = File("build/outputs/roborazzi").apply { mkdirs() }
        File(outDir, "person_intro_actual.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
