package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import org.junit.After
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

/** 小さい画面でも、スクロール前に「今日の人」の全身（と日傘の説明）が下タブの上に見える。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class MainActivityPersonFitTest {

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
    }

    @After
    fun tearDown() {
        RuntimeEnvironment.setFontScale(1.0f)
    }

    private fun day(
        code: Int = 0, prob: Int = 0, prec: Double = 0.0, base: Double = 20.0, uv: Double = 3.0,
        falling: Boolean = false, wind: Double = 2.0
    ): String {
        val body = ScreenshotSupport.weatherCacheJson(
            code, prob, prec, base, 3.0, uv,
            listOf(base + 3, base + 4, base + 3), listOf(base - 4, base - 3, base - 4),
            listOf(uv, uv, uv),
            pressure = { h -> if (falling) 1030.0 - h * 1.1 else 1015.0 }
        )
        return body.replace(Regex("\"wind_speed_10m\":\\[[^]]*]")) { it.value.replace("2.0", "$wind") }
    }

    private val days = mapOf(
        "日傘と気圧" to ScreenshotSupport.fallingCacheJson(),
        "日傘" to ScreenshotSupport.sunnyCacheJson(),
        "雨傘" to day(code = 63, prob = 80, prec = 2.5, base = 11.0, uv = 0.5),
        "雨傘と気圧" to day(code = 63, prob = 80, prec = 2.5, base = 11.0, uv = 0.5, falling = true),
        "雪とニット帽" to day(code = 73, prob = 70, prec = 1.2, base = -0.5, uv = 0.3),
        "帽子" to day(uv = 7.0),
        "強風の髪" to day(wind = 12.0),
        "最長の文言" to ScreenshotSupport.longestCacheJson()
    )

    private fun assertWholeFigureVisible(scale: Float) {
        val failures = mutableListOf<String>()
        for ((name, body) in days) {
            RuntimeEnvironment.setFontScale(scale)
            ScreenshotSupport.repinClock()
            RuntimeEnvironment.getApplication().getSharedPreferences("tenki_prefs", 0).edit().clear()
                .putString("cache_大阪", body)
                .putLong("cache_at_大阪", ScreenshotSupport.fixedNowMillis() - 60_000)
                .commit()
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val activity = controller.get()
            shadowOf(Looper.getMainLooper()).idle()
            ScreenshotSupport.awaitSettled(activity)
            ScreenshotSupport.repinClock()
            val decor = activity.window.decorView
            ScreenshotSupport.findByContentDescription(decor, "ホーム")!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            ScreenshotSupport.drawToBitmap(decor)

            val density = activity.resources.displayMetrics.density
            val scroller = ScreenshotSupport.allViews(decor).filterIsInstance<ScrollView>().single()
            val figure = ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single()
            fun top(v: View) = IntArray(2).also(v::getLocationInWindow)[1]
            val viewportBottom = top(scroller) + scroller.height
            val caption = ScreenshotSupport.findByText(decor, "日差し対策の日傘")
            val bottom = caption?.let { top(it) + it.height } ?: (top(figure) + figure.height)
            if (scroller.scrollY != 0) failures += "$name: scrolled"
            if (bottom > viewportBottom) failures += "$name: ${(bottom - viewportBottom) / density}dp hidden"
            if (top(figure) < top(scroller)) failures += "$name: head hidden"
            if (figure.height < HomeScrollView.MIN_PERSON_DP * density) failures += "$name: too small"
            // 詰めても、前日比と気圧の大見出しは画面で一番大きい2つの文字のまま。
            val texts = ScreenshotSupport.textViews(scroller)
            val headlines = texts.filter {
                it.text.toString() == "ほぼ同じ体感" || it.text.startsWith("気圧 ")
            }
            val smallest = headlines.minOf { it.textSize }
            if (headlines.size != 2 || texts.any { it !in headlines && it.textSize >= smallest }) {
                failures += "$name: headline"
            }
            controller.pause().stop().destroy()
        }
        assertTrue("fontScale $scale: $failures", failures.isEmpty())
    }

    @Test
    fun h640_defaultFont() = assertWholeFigureVisible(1.0f)

    @Test
    fun h640_largeFont() = assertWholeFigureVisible(1.3f)

    /** 360x640dp の実機で3ボタンのナビバーがある場合に近い高さ。 */
    @Test
    @Config(qualifiers = "w360dp-h568dp-xhdpi")
    fun h568_defaultFont() = assertWholeFigureVisible(1.0f)
}
