package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v0.1.47: the detail screen's ordinary forecast blocks — the
 * hourly strip from now and the daily list — against a full week
 * of fixture data. The shared fixtures hold three days; this one
 * generates eight (yesterday plus the seven the extended fetch
 * returns), one weather code per day so the daily icons vary.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MainActivityDetailForecastTest {

    /** An Open-Meteo-shaped response: yesterday + 7 days ahead. */
    private fun weekJson(): String {
        val today = ScreenshotSupport.today()
        val dates = (-1..6).map { today.plusDays(it.toLong()) }
        val codes = listOf(0, 0, 1, 3, 63, 71, 95, 45)
        fun arr(v: List<String>) = v.joinToString(",", "[", "]")
        val time = mutableListOf<String>()
        val temp = mutableListOf<String>()
        val app = mutableListOf<String>()
        val prob = mutableListOf<String>()
        val prec = mutableListOf<String>()
        val code = mutableListOf<String>()
        val pres = mutableListOf<String>()
        val wind = mutableListOf<String>()
        val hum = mutableListOf<String>()
        val uv = mutableListOf<String>()
        for ((d, date) in dates.withIndex()) {
            for (h in 0..23) {
                time.add("\"${date}T${"%02d".format(h)}:00\"")
                val t = 12.0 + 4.0 * kotlin.math.sin((h - 9) / 24.0 * 2 * Math.PI) + d
                temp.add("%.1f".format(t))
                app.add("%.1f".format(t + 1.0))
                prob.add("10")
                prec.add("0.0")
                code.add(codes[d].toString())
                pres.add("1013.0")
                wind.add("2.0")
                hum.add("45")
                uv.add("0.0")
            }
        }
        val dailyTime = dates.joinToString(",", "[", "]") { "\"$it\"" }
        val dMax = dates.indices.joinToString(",", "[", "]") { "${15 + it}.0" }
        val dMin = dates.indices.joinToString(",", "[", "]") { "${5 + it}.0" }
        val dUv = dates.indices.joinToString(",", "[", "]") { "3.0" }
        val sunrise = dates.joinToString(",", "[", "]") { "\"${it}T06:00\"" }
        val sunset = dates.joinToString(",", "[", "]") { "\"${it}T18:10\"" }
        return """
        {"hourly":{"time":${arr(time)},"temperature_2m":${arr(temp)},
          "apparent_temperature":${arr(app)},"precipitation_probability":${arr(prob)},
          "precipitation":${arr(prec)},"weather_code":${arr(code)},
          "pressure_msl":${arr(pres)},"wind_speed_10m":${arr(wind)},
          "relative_humidity_2m":${arr(hum)},"uv_index":${arr(uv)}},
         "daily":{"time":$dailyTime,"temperature_2m_max":$dMax,"temperature_2m_min":$dMin,
          "apparent_temperature_max":$dMax,"uv_index_max":$dUv,
          "sunrise":$sunrise,"sunset":$sunset}}
        """.trimIndent()
    }

    private fun launchDetail(): View {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
        app.getSharedPreferences("tenki_prefs", 0).edit()
            .putString("city", "大阪")
            .putString("cache_大阪", weekJson())
            .putLong("cache_at_大阪", ScreenshotSupport.fixedNowMillis() - 60_000)
            .apply()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(activity)
        ScreenshotSupport.repinClock()
        val decor = activity.window.decorView
        tap(decor, "数値で見る")
        return decor
    }

    private fun tap(decor: View, label: String) {
        assertTrue(label, ScreenshotSupport.findByContentDescription(decor, label)!!.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun hourlyStripStartsNowAndRunsIntoTomorrow() {
        val decor = launchDetail()
        assertNotNull(ScreenshotSupport.findByText(decor, "これからの時間ごと予報"))
        assertNotNull(ScreenshotSupport.findByText(decor, "体感温度と降水"))
        assertNotNull(
            "the strip opens at the current hour",
            ScreenshotSupport.findByText(decor, "現在")
        )
        assertNotNull(ScreenshotSupport.findByText(decor, "11時"))
        assertNotNull(
            "the strip continues into tomorrow's hours",
            ScreenshotSupport.findByText(decor, "0時")
        )
        // Switching to tomorrow syncs the hourly strip title to tomorrow.
        tap(decor, "明日の天気を見る")
        assertNotNull(ScreenshotSupport.findByText(decor, "明日の時間ごと予報"))
    }

    @Test
    fun dailyListShowsTheWholeWeekTheDataHolds() {
        val decor = launchDetail()
        assertNotNull(ScreenshotSupport.findByText(decor, "7日間の予報"))
        // The last day of the week (today + 6) is listed by its date.
        val last = ScreenshotSupport.today().plusDays(6)
        assertNotNull(
            ScreenshotSupport.findByText(decor, "${last.monthValue}/${last.dayOfMonth}")
        )
        // Yesterday is not part of the forward list.
        val yesterday = ScreenshotSupport.today().minusDays(1)
        assertNull(
            ScreenshotSupport.textViews(decor).firstOrNull {
                it.text?.toString() == "${yesterday.monthValue}/${yesterday.dayOfMonth}"
            }
        )
    }
}
