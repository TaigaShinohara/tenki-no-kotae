package com.taigashinohara.tenkinokotae

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** The font's global bounds include tall alternate glyphs unrelated to the headings. */
internal fun TextView.useMincho() {
    typeface = resources.getFont(R.font.noto_serif_jp_bold)
    includeFontPadding = false
}

internal object Himekuri {
    const val PAPER = 0xFFFFF9EC.toInt()
    const val NIGHT = 0xFF192440.toInt()
    const val SEAL = 0xFFBD4027.toInt()

    class DialogPalette(val dark: Boolean) {
        val paper = if (dark) NIGHT else PAPER
        val ink = if (dark) PAPER else 0xFF1E2C5F.toInt()
        val sub = if (dark) 0xFFC9D9EC.toInt() else 0xFF2E3C72.toInt()
        val field = if (dark) 0xFF293859.toInt() else Color.WHITE
        val error = if (dark) 0xFFFFAC92.toInt() else 0xFFA62626.toInt()

        fun surface(dp: (Int) -> Int) = GradientDrawable().apply {
            setColor(paper)
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), blend(paper, ink, 0.35f))
        }
    }

    private fun blend(a: Int, b: Int, fraction: Float): Int {
        fun channel(x: Int, y: Int) = (x + (y - x) * fraction).roundToInt()
        return Color.rgb(channel(Color.red(a), Color.red(b)), channel(Color.green(a), Color.green(b)),
            channel(Color.blue(a), Color.blue(b)))
    }

    fun discColor(group: SkyGroup?, month: Int, warmth: Float, darkness: Float): Int {
        val base = color(group ?: SkyGroup.CLOUDY)
        val season = when (month) {
            in 3..5 -> 0xFFFFBCC5
            in 6..8 -> 0xFF92E6DB
            in 9..11 -> 0xFFF6A554
            else -> 0xFFD6E3FF
        }
        val seasonal = blend(base, season.toInt(), if (month == 0) 0f else 0.14f)
        val day = blend(seasonal, 0xFFFFB184.toInt(), warmth * 0.45f)
        return blend(day, blend(0xFF41588A.toInt(), seasonal, 0.14f), darkness)
    }

    /** A small repeatable tile, generated once per paper change, outside the sky animation. */
    fun paperDrawable(resources: Resources, paper: Int): BitmapDrawable {
        val side = 192
        val random = kotlin.random.Random(29)
        val pixels = IntArray(side * side) {
            val delta = random.nextInt(-3, 4)
            fun grain(c: Int) = (c + delta).coerceIn(0, 255)
            Color.rgb(grain(Color.red(paper)), grain(Color.green(paper)), grain(Color.blue(paper)))
        }
        val tile = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
        return BitmapDrawable(resources, tile).apply { setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }

    fun disc(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    fun color(group: SkyGroup) = when (group) {
        SkyGroup.CLEAR -> 0xFFFFDA81
        SkyGroup.PARTLY -> 0xFFF9DFAC
        SkyGroup.RAIN -> 0xFFB4D4EF
        SkyGroup.SNOW -> 0xFFC3C9ED
        SkyGroup.THUNDER -> 0xFFC1B6DF
        SkyGroup.CLOUDY -> 0xFFC9D4DC
        SkyGroup.FOG -> 0xFFD2E1DC
    }.toInt()

    fun seal(group: SkyGroup) = when (group) {
        SkyGroup.CLEAR, SkyGroup.PARTLY -> "晴"
        SkyGroup.CLOUDY -> "曇"
        SkyGroup.RAIN -> "雨"
        SkyGroup.SNOW -> "雪"
        SkyGroup.THUNDER -> "雷"
        SkyGroup.FOG -> "霧"
    }
}

/** Keep the original sentence in TextView for accessibility. Hours occupy one upright cell. */
// MainActivity uses the platform Material theme, not an AppCompat inflater.
// The cells are painted directly and require no support-library tinting.
// Both custom views take runtime forecast data and are never inflated from XML.
@SuppressLint("AppCompatCustomView", "ViewConstructor")
internal class VerticalCaption(context: Context, value: String, size: Float, ink: Int, private val title: Boolean) :
    TextView(context) {
    private val cells = Regex("[0-9]{1,2}|.").findAll(value).map { it.value }.toList()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ink
    }

    init {
        text = value
        textSize = size
        setTextColor(ink)
        if (title) {
            useMincho()
            tag = "home-headline"
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }
        brush.typeface = typeface
    }

    private val textColumn = 24 * resources.displayMetrics.density

    val minimumColumnHeight: Int
        get() = (cells.size * textSize * if (title) 0.60f else 0.94f).roundToInt()

    override fun onDraw(canvas: Canvas) {
        val step = minOf(height / cells.size.toFloat(), textSize * 1.14f)
        val size = minOf(textSize, step * 0.94f, (if (title) width.toFloat() else textColumn) * 0.94f)
        cells.forEachIndexed { i, cell ->
            brush.textSize = if (cell.length == 2) size * 0.85f else size
            // The hours column is wider than its text so that it can be tapped.
            val x = if (title) width * 0.5f else textColumn / 2
            val y = step * (i + 0.5f)
            canvas.save()
            if (cell == "〜" || cell == "ー") canvas.rotate(90f, x, y)
            canvas.drawText(cell, x, y - (brush.ascent() + brush.descent()) / 2, brush)
            canvas.restore()
        }
    }
}

/** The figure sets the page height. HomeScrollView measures it once at height zero. */
@SuppressLint("ViewConstructor")
internal class CalendarPortrait(
    context: Context, private val figure: View, private val sky: SkyView,
    private val title: VerticalCaption?, private val scope: VerticalCaption?,
    seal: String?, ink: Int
) : FrameLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private val wet = sky.skyState?.group in listOf(SkyGroup.RAIN, SkyGroup.THUNDER)
    private val shadow = View(context).apply {
        val ground = Himekuri.disc(ink)
        background = if (!wet) ground else {
            val edge = Himekuri.disc(Color.TRANSPARENT).apply { setStroke(dp(1), ink) }
            LayerDrawable(arrayOf(edge, ground)).apply {
                setLayerInset(1, dp(18), dp(6), dp(18), dp(6))
            }
        }
    }
    private val stamp = TextView(context).apply {
        text = seal
        // The seal is a fixed-size mark. The accessible label carries the same weather.
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 18f)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        useMincho()
        val body = GradientDrawable().apply {
            setColor(Himekuri.SEAL)
            cornerRadius = dp(5).toFloat()
        }
        val rim = GradientDrawable().apply {
            setStroke(dp(1), 0xBFFFFFFF.toInt())
            cornerRadius = dp(3).toFloat()
        }
        background = LayerDrawable(arrayOf(body, rim)).apply {
            val inset = dp(2)
            setLayerInset(1, inset, inset, inset, inset)
        }
        rotation = -3f
        contentDescription = sky.skyState?.forecastHour?.let { "${it}時の天気、$seal" } ?: seal
        visibility = if (seal == null) GONE else VISIBLE
    }

    private val time = TextView(context).apply {
        val hour = sky.skyState?.forecastHour
        text = hour?.let { "${it}時" }
        setTextColor(ink)
        textSize = 12f
        maxLines = 1
        val maxDp = (textSize / resources.displayMetrics.density).roundToInt().coerceAtLeast(12)
        setAutoSizeTextTypeUniformWithConfiguration(11, maxDp, 1, android.util.TypedValue.COMPLEX_UNIT_DIP)
        gravity = Gravity.CENTER
        includeFontPadding = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = if (seal != null && hour != null) VISIBLE else GONE
    }

    init {
        addView(sky)
        addView(time)
        addView(shadow)
        addView(figure, LayoutParams(0, 0))
        scope?.let { addView(it) }
        title?.let { addView(it) }
        addView(stamp)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val portraitHeight = figure.layoutParams.height
        val h = if (portraitHeight == 0) dp(38) else maxOf(
            portraitHeight + dp(38),
            (title?.minimumColumnHeight ?: 0) + dp(62),
            (scope?.minimumColumnHeight ?: 0) + dp(24)
        )
        val margin = if (title != null) dp(49) else 0
        val diameter = minOf(w - margin, (h * 0.83f).toInt()).coerceAtLeast(0)
        fun View.fit(x: Int, y: Int) = measure(
            MeasureSpec.makeMeasureSpec(x.coerceAtLeast(0), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(y.coerceAtLeast(0), MeasureSpec.EXACTLY)
        )
        sky.fit(diameter, diameter)
        figure.fit(minOf(figure.layoutParams.width, w - margin * 2), figure.layoutParams.height)
        shadow.fit(diameter / 2, dp(if (wet) 20 else 8))
        title?.fit(dp(46), h - dp(62))
        scope?.fit(dp(48), minOf(h - dp(24), scope.minimumColumnHeight + dp(24)))
        stamp.fit(dp(34), dp(34))
        time.fit(dp(50), dp(26))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val cx = width / 2 - if (title != null) dp(8) else 0
        fun View.place(x: Int, y: Int) = layout(x, y, x + measuredWidth, y + measuredHeight)
        sky.place(cx - sky.measuredWidth / 2, (height - sky.measuredHeight) / 3)
        shadow.place(cx - shadow.measuredWidth / 2, height - dp(19) - shadow.measuredHeight / 2)
        figure.place(cx - figure.measuredWidth / 2, height - dp(19) - figure.measuredHeight)
        scope?.place(0, dp(14))
        title?.place(width - title.measuredWidth, dp(12))
        stamp.place(width - dp(40), height - dp(46))
        time.place(width - dp(84), height - dp(42))
    }
}
