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

    private var moods = listOf(
        PersonMood.RAIN to "③ 傘が必要",
        PersonMood.COLDER to "④ 寒くなった",
        PersonMood.WARMER to "④ 暑くなった",
        PersonMood.HOT to "⑤ 猛暑",
        PersonMood.FREEZING to "⑤ 厳寒"
    )

    /** The clothes and umbrella each state really comes with. */
    private fun rankFor(mood: PersonMood, rank: Int) = when (mood) {
        PersonMood.HOT -> 0
        PersonMood.FREEZING -> maxOf(rank, 5)
        else -> rank
    }

    private fun spec(mood: PersonMood, uv: Double, rank: Int = 1) =
        PersonFigure.spec(rankFor(mood, rank),
            if (mood == PersonMood.RAIN) Rules.UmbrellaLevel.NEED else Rules.UmbrellaLevel.NONE,
            uvMax = uv).copy(mood = mood)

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
        (dp * (1f + moods.maxOf { PersonFigure.padTopRatio(spec(it.first, uv, rank)) }) * 3).toInt() + 90

    private val homeRows = listOf("230dp（最大）" to 230, "150dp" to 150, "108dp（小画面の下限）" to 108)

    /** Every outfit, held item and a dress-up top, to catch broken layering. */
    private fun outfitSheet(mood: PersonMood) {
        val none = Rules.UmbrellaLevel.NONE
        val specs = (0..6).map { "服装$it" to PersonFigure.spec(it, none, 3.0) } +
            listOf(
                "雨傘" to PersonFigure.spec(2, Rules.UmbrellaLevel.NEED, 1.0),
                "折りたたみ" to PersonFigure.spec(4, Rules.UmbrellaLevel.FOLDING, 1.0),
                "日傘" to PersonFigure.spec(1, none, 9.0),
                "雪" to PersonFigure.spec(6, Rules.UmbrellaLevel.NEED, 1.0, snow = true),
                "着せ替え半袖" to PersonFigure.spec(0, none, 3.0).copy(top = DressTop.STRIPE),
                "着せ替え長袖" to PersonFigure.spec(2, none, 3.0).copy(top = DressTop.SAGE),
                "着せ替えコート" to PersonFigure.spec(5, none, 3.0).copy(top = DressTop.CABLE)
            )
        val bitmap = Bitmap.createBitmap(7 * 360, 2 * 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffc2dcf5.toInt())
        text.textSize = 32f
        specs.forEachIndexed { i, (label, spec) ->
            val x = (i % 7) * 360f
            val y = (i / 7) * 640f
            canvas.drawText(label, x + 12, y + 36, text)
            PersonComposer.draw(canvas, RuntimeEnvironment.getApplication(), spec.copy(mood = mood),
                x, y + 50, 360f, 580f)
        }
        val dir = File("build/outputs/prototype").apply { mkdirs() }
        File(dir, "outfits_${mood.name.lowercase()}.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun comparisonSheets() {
        for ((mood, _) in moods) outfitSheet(mood)
        sheet("states_home.png", homeRows, uv = 3.0)
        sheet("states_zoom.png", listOf("拡大" to 330), uv = 3.0)
        sheet("states_cap.png", listOf("帽子の日 230dp" to 230, "帽子の日 150dp" to 150), uv = 6.0)
    }
}
