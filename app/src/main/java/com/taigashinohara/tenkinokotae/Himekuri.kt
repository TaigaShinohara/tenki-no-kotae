package com.taigashinohara.tenkinokotae

import android.annotation.SuppressLint
import android.content.Context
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

    fun surface(dp: (Int) -> Int) = GradientDrawable().apply {
        setColor(PAPER)
        cornerRadius = dp(12).toFloat()
        setStroke(dp(1), 0x551E2C5F)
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

    val minimumColumnHeight: Int
        get() = (cells.size * textSize * if (title) 0.60f else 0.94f).roundToInt()

    override fun onDraw(canvas: Canvas) {
        val step = minOf(height / cells.size.toFloat(), textSize * 1.14f)
        val size = minOf(textSize, step * 0.94f, width * 0.94f)
        cells.forEachIndexed { i, cell ->
            brush.textSize = if (cell.length == 2) size * 0.85f else size
            val x = width * 0.5f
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
    private val shadow = View(context).apply { background = Himekuri.disc(ink) }
    private val stamp = TextView(context).apply {
        text = seal
        // The seal is a fixed-size mark. The accessible label carries the same weather.
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 18f)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        useMincho()
        background = GradientDrawable().apply {
            setColor(Himekuri.SEAL)
            cornerRadius = dp(6).toFloat()
        }
        visibility = if (seal == null) GONE else VISIBLE
    }

    init {
        addView(sky)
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
        shadow.fit(diameter / 2, dp(8))
        title?.fit(dp(46), h - dp(62))
        scope?.fit(dp(24), h - dp(24))
        stamp.fit(dp(34), dp(34))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val cx = width / 2 - if (title != null) dp(8) else 0
        fun View.place(x: Int, y: Int) = layout(x, y, x + measuredWidth, y + measuredHeight)
        sky.place(cx - sky.measuredWidth / 2, (height - sky.measuredHeight) / 3)
        shadow.place(cx - shadow.measuredWidth / 2, height - dp(23))
        figure.place(cx - figure.measuredWidth / 2, height - dp(19) - figure.measuredHeight)
        scope?.place(0, dp(14))
        title?.place(width - title.measuredWidth, dp(12))
        stamp.place(width - dp(40), height - dp(46))
    }
}
