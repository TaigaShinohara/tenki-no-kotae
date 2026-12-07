package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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
 * The Detail screen's 「端末AIの解説」 (v0.1.52): with a working
 * on-device AI (a fake client through the aiClientFactory seam)
 * the card appears under the forecast blocks carrying the
 * explanation; on a device without one the detail screen is
 * exactly the pre-AI screen — no card, no placeholder. The
 * AI-present card is written out as an actual for visual
 * inspection (not a golden: the text is device-dependent by
 * design, so there is nothing stable to pin).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityAiExplainTest {

    private class FakeAiClient(
        private val status: OnDeviceStatus,
        private val text: String = EXPLANATION
    ) : OnDeviceTextClient {
        override suspend fun checkStatus(): OnDeviceStatus = status
        override suspend fun download(onEvent: (DownloadEvent) -> Unit) {
            onEvent(DownloadEvent.Completed)
        }
        override suspend fun generate(prompt: String): String = text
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

    private fun launchDetail(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        val tab = ScreenshotSupport.findByContentDescription(activity.window.decorView, "数値で見る")
        assertNotNull("detail tab not found", tab)
        tab!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    /** Pumps the main looper until [text] shows on screen (the explanation lands asynchronously). */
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

    /** Pumps until no view carries [text] anymore (a removed card settles asynchronously too). */
    private fun awaitAbsent(activity: MainActivity, text: String, timeoutMs: Long = 20_000) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val found = ScreenshotSupport.textViews(activity.window.decorView)
                .firstOrNull { it.text?.toString() == text && it.isShown }
            if (found == null) return
            Thread.sleep(50)
        }
    }

    @Test
    fun detail_aiAvailable_cardShowsExplanation() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.AVAILABLE) }
        val activity = launchDetail()
        val body = awaitText(activity, EXPLANATION)
        assertNotNull("the explanation should land on the card", body)
        assertNotNull(
            "the card title should be on screen",
            ScreenshotSupport.findByText(activity.window.decorView, "端末AIの解説")
        )
        assertNotNull(
            "the pre-AI detail blocks are untouched",
            ScreenshotSupport.findByText(activity.window.decorView, "気圧")
        )

        // Capture the card itself as the actual for visual
        // inspection: title TextView -> head row -> the card.
        val title = ScreenshotSupport.textViews(activity.window.decorView)
            .first { it.text?.toString() == "端末AIの解説" }
        val card = (title.parent as ViewGroup).parent as View
        val bitmap = ScreenshotSupport.drawToBitmap(card)
        ScreenshotSupport.assertNotBlank(bitmap, "detail_ai_card")
        val outDir = File("build/outputs/roborazzi").apply { mkdirs() }
        File(outDir, "detail_ai_actual.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun detail_aiUnavailable_noCard() {
        MainActivity.aiClientFactory = { FakeAiClient(OnDeviceStatus.UNAVAILABLE) }
        val activity = launchDetail()
        awaitAbsent(activity, "端末AIの解説")
        val decor = activity.window.decorView
        assertNull(
            "no AI card on an unavailable device",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString() == "端末AIの解説" && it.isShown
            }
        )
        assertNull(
            "no explanation text either",
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString() == EXPLANATION && it.isShown
            }
        )
        assertNotNull(
            "the pre-AI detail screen is intact",
            ScreenshotSupport.findByText(decor, "気圧")
        )
        assertTrue(
            "no stray TextView is left generating",
            ScreenshotSupport.textViews(decor).none { it.text?.toString() == "生成中…" }
        )
    }

    companion object {
        /**
         * A valid explanation for the seeded sunny day whatever its
         * numbers: no digits at all (nothing to invent), no
         * forbidden words, comfortably over the validator's floor.
         * (Home's one-liner validator refuses it for length, which
         * is fine — this test's surface is Detail.)
         */
        const val EXPLANATION =
            "朝の空気はひんやりしていても、日が昇るにつれて体感は穏やかに持ち上がります。" +
                "昼間は日差しが届いて、朝の服装のままでも寒さは和らぎます。" +
                "夕方からは空気が少しずつゆるむので、帰り道は朝ほど身構えなくて大丈夫です。" +
                "気圧は落ち着いた動きで、体調への負担は小さめかもしれません。"
    }
}
