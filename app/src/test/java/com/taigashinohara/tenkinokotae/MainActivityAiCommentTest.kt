package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import org.junit.After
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
 * Home's 「今日のひとこと」 (v0.1.51): with a working on-device AI
 * (a fake client through the aiClientFactory seam) the line and
 * its 端末AI badge appear under the headline block; without one
 * the home is exactly the pre-AI home — no line, no placeholder.
 * The AI-present bitmap is written out as an actual for visual
 * inspection (not a golden: the line is device-dependent by
 * design, so there is nothing stable to pin).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityAiCommentTest {

    private class FakeAiClient(
        private val status: OnDeviceStatus,
        private val sentence: String = "強い日差しの下を、ゆっくり歩きたい一日です"
    ) : OnDeviceTextClient {
        override suspend fun checkStatus(): OnDeviceStatus = status
        override suspend fun download(onEvent: (DownloadEvent) -> Unit) {
            onEvent(DownloadEvent.Completed)
        }
        override suspend fun generate(prompt: String): String = sentence
    }

    @Before
    fun setUp() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        ScreenshotSupport.seedSunnyCache(app)
    }

    @After
    fun tearDown() {
        MainActivity.aiClientFactory = { MlKitNanoClient() }
    }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        return activity
    }

    /** Pumps the main looper until [text] shows on screen (the AI line lands asynchronously). */
    private fun awaitText(activity: MainActivity, text: String, timeoutMs: Long = 20_000): View? {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val found = ScreenshotSupport.textViews(activity.window.decorView)
                .firstOrNull { it.text?.toString() == text && it.isShown }
            if (found != null) return found
            Thread.sleep(50)
        }
        return null
    }

    @Test
    fun home_aiAvailable_lineAndBadgeAppear() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.AVAILABLE) }
        val activity = launch()
        val sentence = "強い日差しの下を、ゆっくり歩きたい一日です"
        val line = awaitText(activity, sentence)
        assertNotNull("the AI line should appear", line)
        val badge = awaitText(activity, "端末AI")
        assertNotNull("the source badge should appear with it", badge)
        // The core answers are untouched by the AI's presence.
        assertNotNull(activity.window.decorView.findViewWithTag<android.view.View>("home-subline"))

        ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, "home_ai")
        val outDir = File("build/outputs/roborazzi").apply { mkdirs() }
        File(outDir, "home_ai_actual.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun home_aiUnavailable_noLineNoBadge() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.UNAVAILABLE) }
        val activity = launch()
        // Give the (refused) flow its chance to land, then verify
        // nothing AI-shaped is on screen.
        Thread.sleep(300)
        shadowOf(Looper.getMainLooper()).idle()
        val decor = activity.window.decorView
        assertNull(
            "no AI sentence on an unavailable device",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString() == "強い日差しの下を、ゆっくり歩きたい一日です" && it.isShown
            }
        )
        assertNull(
            "the badge never shows without a sentence",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString() == "端末AI" && it.isShown
            }
        )
        assertNotNull(
            "the pre-AI home is intact",
            decor.findViewWithTag<android.view.View>("home-subline")
        )
    }

    @Test
    fun unsupportedDeviceDoesNotOfferAnEmptyDiagnosticPanel() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.UNAVAILABLE) }
        val activity = launch()
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        assertNotNull(awaitText(activity, "この端末では端末AIが使えません"))
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "設定・診断")?.isShown != true)
    }

    @Test
    fun settings_aiSection_showsStatusAndButtons() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.NEEDS_DOWNLOAD) }
        val activity = launch()
        val settings = ScreenshotSupport.findByContentDescription(activity.window.decorView, "設定")
        assertNotNull("settings tab not found", settings)
        settings!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val status = awaitText(activity, "モデルが未準備です")
        assertNotNull("the AI section reports the status", status)
        assertNotNull(ScreenshotSupport.findByText(activity.window.decorView, "端末AI"))
        val diagFold = ScreenshotSupport.findByContentDescription(activity.window.decorView, "設定・診断")
        assertNotNull("diagnostic controls should fold under 設定・診断", diagFold)
        diagFold!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(
            "only the preparation action is visible before a download",
            ScreenshotSupport.textViews(activity.window.decorView).any { it.text?.toString() == "モデルを準備" && it.isShown } &&
                ScreenshotSupport.textViews(activity.window.decorView).none { it.text?.toString() == "生成を試す" && it.isShown }
        )
    }
}
