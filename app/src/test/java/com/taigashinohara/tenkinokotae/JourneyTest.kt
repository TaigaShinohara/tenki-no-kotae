package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Exercise real views and the fetch coordinator with no dependency on a weather provider. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class JourneyTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = ForecastStore.preferences(app)
    private val original = MainActivity.fetchForecast
    private val gate = CountDownLatch(1)
    private lateinit var controller: ActivityController<MainActivity>
    private val decor get() = controller.get().window.decorView
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun view(tag: String) = checkNotNull(decor.findViewWithTag<View>(tag)) { tag }
    private fun text(label: String) = ScreenshotSupport.findByText(decor, label)
    private fun tab(label: String) {
        assertTrue(ScreenshotSupport.findByContentDescription(decor, label)!!.performClick())
        idle()
    }
    private fun launch() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    @Before fun prepare() {
        ScreenshotSupport.repinClock()
        prefs.edit().putString("city", "大阪").putBoolean("skymotion", false).commit()
        MainActivity.fetchForecast = { _, _, _, _ -> throw IOException("offline") }
    }

    @After fun close() {
        gate.countDown()
        if (::controller.isInitialized) controller.pause().stop().destroy()
        MainActivity.fetchForecast = original
        RuntimeEnvironment.setFontScale(1f)
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        do {
            idle()
            if (condition()) return
            Thread.sleep(20)
        } while (System.nanoTime() < end)
        fail("UI did not reach the expected state")
    }

    private fun capture(name: String) {
        idle()
        val image = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(image, name)
        val dir = File("build/outputs/roborazzi").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun selectingTomorrowKeepsTheSameTargetsAndOpensAtDeparture() {
        RuntimeEnvironment.setFontScale(1.3f)
        val body = JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = body.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val day = ScreenshotSupport.today().plusDays(1)
        val index = (0 until times.length()).first { times.getString(it) == "${day}T08:00" }
        for (i in index..index + 1) {
            hourly.getJSONArray("weather_code").put(i, 51)
            hourly.getJSONArray("precipitation").put(i, 0.1)
            hourly.getJSONArray("precipitation_probability").put(i, (i - index) * 2)
        }
        ScreenshotSupport.seedCache(app, body.toString())
        launch()
        fun bounds(label: String) = android.graphics.Rect().also {
            assertTrue(ScreenshotSupport.findByContentDescription(decor, label)!!.getGlobalVisibleRect(it))
        }
        val today = bounds("今日の天気を見る")
        val tomorrow = bounds("明日の天気を見る")
        tab("明日の天気を見る")
        assertEquals(today, bounds("今日の天気を見る"))
        assertEquals(tomorrow, bounds("明日の天気を見る"))
        assertTrue(view("answer/umbrella").contentDescription.contains("折りたたみ傘、8〜9時ごろ小雨かも"))
        assertTrue(view("answer/umbrella").getGlobalVisibleRect(android.graphics.Rect()))
        capture("tomorrow_rain")
        tab("予報")
        capture("tomorrow_departure")
        val strip = view("hourly-strip") as android.widget.HorizontalScrollView
        assertTrue(strip.canScrollHorizontally(-1) && strip.canScrollHorizontally(1))
        val cells = strip.getChildAt(0) as android.view.ViewGroup
        val visible = android.graphics.Rect()
        for (h in 7..9) {
            val cell = cells.getChildAt(h)
            assertTrue(cell.getLocalVisibleRect(visible))
            assertEquals(cell.width, visible.width())
            if (h > 7) {
                assertTrue(cell.contentDescription.contains("降水量0.1ミリ"))
                assertNotNull(ScreenshotSupport.findByText(cell, "0.1mm"))
            }
        }
        strip.scrollTo(0, 0)
        assertTrue(cells.getChildAt(0).getLocalVisibleRect(visible))
        tab("今日の天気を見る")
        assertEquals(0, view("hourly-strip").scrollX)
    }

    @Test fun pressureChoicesFitAndAnnounceWhichSettingChanges() {
        RuntimeEnvironment.setFontScale(1.3f)
        ScreenshotSupport.seedSunnyCache(app)
        launch()
        tab("設定")
        for ((index, label) in listOf("少なめ", "ふつう", "多め").withIndex()) {
            val choice = view("気圧の注意/$label") as TextView
            assertEquals(1, choice.lineCount)
            tab("気圧の注意、$label")
            assertTrue(view("気圧の注意/$label").isSelected)
            assertEquals(index, prefs.getInt("sens", -1))
        }
        assertNotNull(text("多めなら小さな低下も表示"))
    }

    @Test fun loadingFailureRetryAndReuse() {
        val calls = AtomicInteger()
        MainActivity.fetchForecast = { _, _, _, _ ->
            gate.await(30, TimeUnit.SECONDS)
            if (calls.incrementAndGet() <= 2) throw IOException("offline")
            ScreenshotSupport.sunnyCacheJson()
        }
        launch()
        assertNotNull(text("大阪の予報を取得中…"))
        capture("loading")
        gate.countDown()
        waitFor { text("もう一度試す") != null }
        assertEquals(2, calls.get())
        capture("offline")
        tab("エラーの詳細")
        assertNotNull(text("offline"))
        text("もう一度試す")!!.performClick()
        waitFor { decor.findViewWithTag<View>("answer/clothing") != null }
        assertEquals(3, calls.get())
        controller.recreate()
        idle()
        assertNotNull(view("answer/clothing"))
        assertEquals(3, calls.get())
    }

    @Test fun cachedRefreshDoesNotInterruptReadingOrAllowRepeatRequests() {
        ScreenshotSupport.seedSunnyCache(app)
        val calls = AtomicInteger()
        MainActivity.fetchForecast = { _, _, _, _ ->
            calls.incrementAndGet()
            gate.await(30, TimeUnit.SECONDS)
            throw IOException("offline")
        }
        launch()
        view("home-freshness").performClick()
        assertFalse(view("home-freshness").performClick())
        tab("予報")
        tab("体感・UVと時間別の数値")
        val scroll = ScreenshotSupport.allViews(decor).filterIsInstance<ScrollView>().single()
        scroll.scrollTo(0, 300)
        val position = scroll.scrollY
        assertTrue(position > 0)
        gate.countDown()
        waitFor { (view("home-freshness") as TextView).text.contains("再試行") }
        assertEquals(2, calls.get())
        assertNotNull(text("UV最大"))
        assertEquals(position, ScreenshotSupport.allViews(decor).filterIsInstance<ScrollView>().single().scrollY)
        tab("ホーム")
        assertTrue((view("home-freshness") as TextView).text.contains("更新失敗"))
        capture("stale")
    }

    @Test fun futureHourIsNotNowAndUnknownWeatherIsNotSunshine() {
        val body = JSONObject(ScreenshotSupport.sunnyCacheJson())
        val hourly = body.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val index = (0 until times.length()).first { times.getString(it) == "${ScreenshotSupport.today()}T10:00" }
        hourly.keys().forEach { hourly.getJSONArray(it).remove(index) }
        hourly.getJSONArray("weather_code").put(index, JSONObject.NULL)
        ScreenshotSupport.seedCache(app, body.toString())
        launch()
        tab("予報")
        assertNull(text("現在"))
        val cell = text("11時")!!.parent as View
        assertTrue(cell.contentDescription.contains("天気は未取得"))
        assertTrue((text("明日0時")!!.parent as View).contentDescription.startsWith("明日0時"))
        capture("missing")
    }

    @Test fun sharedRefreshDoesNotCloseThePortrait() {
        ScreenshotSupport.seedSunnyCache(app)
        launch()
        ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().performClick()
        val now = ScreenshotSupport.fixedNowMillis()
        ForecastStore.save(prefs, Cities.list.first(), ForecastSource.PRIMARY,
            ScreenshotSupport.rainCacheJson(), now, now)
        idle()
        assertNotNull(view("person-intro-scroll"))
        tab("ホーム")
        assertTrue(view("answer/umbrella").contentDescription.contains("雨傘"))
    }

    @Test fun changingDayDuringPortraitKeepsTheSameOutfitUntilReturningHome() {
        val sunny = JSONObject(ScreenshotSupport.sunnyCacheJson())
        val samples = sunny.getJSONObject("hourly")
        val rain = JSONObject(ScreenshotSupport.rainCacheJson()).getJSONObject("hourly")
        val times = samples.getJSONArray("time")
        for (i in 0 until times.length()) {
            if (!times.getString(i).startsWith(ScreenshotSupport.today().plusDays(1).toString())) continue
            samples.keys().forEach { key -> samples.getJSONArray(key).put(i, rain.getJSONArray(key).get(i)) }
        }
        ScreenshotSupport.seedCache(app, sunny.toString())
        var now = ScreenshotSupport.fixedNowMillis() + TimeUnit.MINUTES.toMillis(539) // 18:59 JST
        MainActivity.nowMillis = { now }
        prefs.edit().putLong("cache_at_大阪", now - 60_000L).commit()
        launch()
        ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().performClick()
        idle()
        val originalSpec = ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().spec
        assertTrue(originalSpec.held != PersonHeld.OPEN)
        controller.pause()
        now += 60_000L
        controller.resume()
        idle()
        assertNotNull(text("今日の人"))
        view("dress-up").performClick()
        idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val preview = ScreenshotSupport.allViews(dialog.window!!.decorView).filterIsInstance<PersonView>().first()
        assertEquals(originalSpec, preview.spec)
        dialog.dismiss()
        tab("ホーム")
        assertTrue(view("answer/umbrella").contentDescription.contains("雨傘"))
        ScreenshotSupport.allViews(decor).filterIsInstance<PersonView>().single().performClick()
        idle()
        assertNotNull(text("明日の人"))
    }

    @Test fun cancelHoursLeavesTheOutingAndForecastUntouched() {
        ScreenshotSupport.seedSunnyCache(app)
        launch()
        val original = prefs.outingHours()
        view("home-hours").performClick()
        idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val root = dialog.window!!.decorView
        val picker = ScreenshotSupport.allViews(root).filterIsInstance<android.widget.Spinner>().last()
        picker.setSelection(2)
        idle()
        assertTrue(ScreenshotSupport.findByText(root, "翌日の2時に帰宅")!!.isShown)
        ScreenshotSupport.findByText(root, "キャンセル")!!.performClick()
        idle()
        assertFalse(dialog.isShowing)
        assertEquals(original, prefs.outingHours())
        assertTrue(view("home-hours").contentDescription.contains("22時"))
    }

    @Test fun sameCityIsACancelAndDoesNotFetch() {
        ScreenshotSupport.seedSunnyCache(app)
        val calls = AtomicInteger()
        MainActivity.fetchForecast = { _, _, _, _ -> calls.incrementAndGet(); throw IOException("offline") }
        launch()
        tab("設定")
        view("area").performClick()
        view("地点/大阪").performClick()
        idle()
        assertNotNull(view("settings-scroll"))
        assertEquals(0, calls.get())
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun doubleTextOnShortScreenKeepsWholeGarmentsAndTheUmbrellaAboveTheFold() {
        RuntimeEnvironment.setFontScale(2f)
        ScreenshotSupport.seedCache(app, ScreenshotSupport.weatherCacheJson(
            code = 0, prob = 0, prec = 0.0, base = 4.0, amp = 0.0, uvPeak = 4.0,
            dailyMax = List(3) { 4.0 }, dailyMin = List(3) { 4.0 }, dailyUv = List(3) { 4.0 }
        ))
        launch()
        capture("double_text_cold_day")
        val hours = view("home-hours") as TextView
        assertEquals(1, hours.lineCount)
        assertTrue(hours.contentDescription.contains("帰宅まで"))
        val clothes = view("answer/clothing")
        val outfit = ScreenshotSupport.textViews(clothes).first()
        assertEquals("厚手ニット＋\n冬コート＋\nマフラー", outfit.text.toString())
        assertEquals(3, outfit.lineCount)
        assertFalse(clothes.contentDescription.contains('\n'))
        val umbrella = view("answer/umbrella")
        fun bottom(v: View) = IntArray(2).also(v::getLocationInWindow)[1] + v.height
        assertTrue(bottom(clothes) < bottom(umbrella))
        assertTrue(bottom(umbrella) <= bottom(view("home-scroll")))
        assertTrue(bottom(view("answer/sunscreen")) <= bottom(view("home-scroll")))
        val city = ScreenshotSupport.findByContentDescription(decor, "地点を変更、大阪") as TextView
        val next = ScreenshotSupport.findByContentDescription(decor, "明日の天気を見る") as TextView
        assertEquals(1, city.lineCount)
        assertEquals(2, next.lineCount)
        assertTrue(bottom(city) > bottom(next) - next.height)
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun shortScreenWithLargeTextShowsTheActualOutfitAndUmbrellaTogether() {
        RuntimeEnvironment.setFontScale(1.5f)
        ScreenshotSupport.seedCache(app, ScreenshotSupport.weatherCacheJson(
            code = 0, prob = 0, prec = 0.0, base = 7.0, amp = 0.0, uvPeak = 4.0,
            dailyMax = List(3) { 7.0 }, dailyMin = List(3) { 7.0 }, dailyUv = List(3) { 4.0 }
        ))
        launch()
        capture("first_cold_day")
        val scroll = view("home-scroll")
        fun bottom(v: View) = IntArray(2).also(v::getLocationInWindow)[1] + v.height
        val clothes = view("answer/clothing")
        val umbrella = view("answer/umbrella")
        assertTrue(clothes.isAccessibilityHeading)
        assertTrue(clothes.contentDescription.contains("コート"))
        assertTrue(umbrella.contentDescription.contains("雨傘は不要"))
        assertTrue(bottom(clothes) <= bottom(scroll))
        assertTrue(bottom(umbrella) <= bottom(scroll))
        val sunscreen = view("answer/sunscreen")
        assertTrue(sunscreen.contentDescription.contains("塗ると安心"))
        assertTrue(bottom(sunscreen) <= bottom(scroll))
        assertNull(text("昨日と同じ服で"))
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun enlargedForecastAndSettingsStayReachable() {
        RuntimeEnvironment.setFontScale(1.6f)
        ScreenshotSupport.seedLongestCache(app)
        launch()
        capture("large_home")
        val scroller = view("home-scroll")
        val clothing = view("answer/clothing")
        fun top(v: View) = IntArray(2).also(v::getLocationInWindow)[1]
        assertTrue("the clothing answer should start above the fold", top(clothing) < top(scroller) + scroller.height)
        for (tab in listOf("ホーム", "予報", "設定")) {
            assertEquals(tab, 1, (text(tab) as TextView).lineCount)
        }
        tab("予報")
        capture("large_detail")
        tab("体感・UVと時間別の数値")
        assertNotNull(text("UV最大"))
        tab("設定")
        capture("large_settings")
        assertTrue(view("dress-up").performClick())
        assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing)
    }
}
