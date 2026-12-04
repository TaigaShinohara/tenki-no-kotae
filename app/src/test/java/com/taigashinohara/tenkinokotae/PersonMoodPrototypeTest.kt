package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 「今日の人」の試作を見比べる画像を build/outputs/prototype に出力する (not a golden test).
 * xxhdpi, so 1dp = 3px; each Home cell uses Home's own view size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "xxhdpi")
class PersonMoodPrototypeTest {

    private val moods = listOf(
        PersonMood.PRESSURE to "① 気圧がつらい",
        PersonMood.WIND to "② 強風",
        PersonMood.NONE to "③ 何もない"
    )

    private fun spec(mood: PersonMood, uv: Double, rank: Int = 1) =
        PersonFigure.spec(rank, Rules.UmbrellaLevel.NONE, uvMax = uv).copy(mood = mood)

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff1e2c5f.toInt() }

    private fun sheet(name: String, rows: List<Pair<String, Int>>, uv: Double, rank: Int = 1) {
        val cell = 600
        val width = cell * moods.size
        val height = 90 + rows.sumOf { rowHeight(it.second, uv, rank) }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffc2dcf5.toInt())
        text.textSize = 48f
        moods.forEachIndexed { i, (_, label) -> canvas.drawText(label, i * cell + 60f, 62f, text) }
        var top = 90
        for ((label, dp) in rows) {
            text.textSize = 36f
            canvas.drawText(label, 24f, top + 40f, text)
            moods.forEachIndexed { i, (mood, _) ->
                val s = spec(mood, uv, rank)
                val w = dp * 0.66f * 3
                val h = dp * (1f + PersonFigure.padTopRatio(s)) * 3
                PersonComposer.draw(canvas, RuntimeEnvironment.getApplication(), s,
                    i * cell + (cell - w) / 2, top + 60f, w, h)
            }
            top += rowHeight(dp, uv, rank)
        }
        val dir = File("build/outputs/prototype").apply { mkdirs() }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun rowHeight(dp: Int, uv: Double, rank: Int) =
        (dp * (1f + PersonFigure.padTopRatio(spec(PersonMood.NONE, uv, rank))) * 3).toInt() + 90

    private val homeRows = listOf("230dp（最大）" to 230, "150dp" to 150, "108dp（小画面の下限）" to 108)

    @Test
    fun comparisonSheets() {
        sheet("mood_home.png", homeRows, uv = 3.0)
        sheet("mood_zoom.png", listOf("拡大" to 330), uv = 3.0)
        sheet("mood_cap.png", listOf("帽子の日 230dp" to 230, "帽子の日 150dp" to 150), uv = 6.0)
        sheet("mood_tee.png", listOf("半袖の日 230dp" to 230), uv = 3.0, rank = 0)
    }
}
