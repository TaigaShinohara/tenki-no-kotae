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
            ScreenshotSupport.findByContentDescription(decor, "外出時の服装と持ち物")
        )
        assertNotNull(ScreenshotSupport.findByText(decor, "天気に合わせて、服装や表情が変わります"))
        val dress = decor.findViewWithTag<android.view.View>("dress-up")
        assertTrue(dress.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue(dialog.isShowing)
        val sheet = dialog.window!!.decorView
        sheet.findViewWithTag<android.view.View>("服/セージグリーン").performClick()
        ScreenshotSupport.findByText(sheet, "閉じる")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().spec.top == DressTop.SAGE)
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
