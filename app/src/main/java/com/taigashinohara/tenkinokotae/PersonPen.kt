package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

internal val ink = 0xff192052.toInt()
internal val skin = 0xffc3e9fb.toInt()
internal val glove = 0xff344b83.toInt()

/** The few drawing strokes every part of 「今日の人」 is made of. */
internal open class PersonPen(val canvas: Canvas) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    inline fun saved(block: () -> Unit) {
        val n = canvas.save()
        try { block() } finally { canvas.restoreToCount(n) }
    }

    /** Draws [block] once per side, mirrored about the nose (1 = the viewer's right). */
    inline fun mirrored(sides: List<Float> = listOf(-1f, 1f), block: (Float) -> Unit) {
        for (side in sides) saved {
            canvas.scale(side, 1f)
            block(side)
        }
    }

    /** Shears the drawing sideways, keeping the row [y] where it is. */
    fun skewAbout(y: Float, k: Float) {
        canvas.translate(0f, y)
        canvas.skew(k, 0f)
        canvas.translate(0f, -y)
    }

    inline fun path(build: Path.() -> Unit) = Path().apply(build)

    fun stroke(shape: Path, color: Int, width: Float) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        canvas.drawPath(shape, paint)
    }

    fun fill(shape: Path, color: Int, outline: Float = 0f) {
        paint.color = color
        paint.style = Paint.Style.FILL
        canvas.drawPath(shape, paint)
        if (outline > 0f) stroke(shape, ink, outline)
    }

    private fun solid(color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    fun dot(x: Float, y: Float, radius: Float, color: Int = ink) {
        solid(color)
        canvas.drawCircle(x, y, radius, paint)
    }

    fun oval(bounds: RectF, color: Int) {
        solid(color)
        canvas.drawOval(bounds, paint)
    }

    fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        solid(color)
        canvas.drawRect(left, top, right, bottom, paint)
    }

    fun image(img: Bitmap, x: Float, y: Float, w: Float, h: Float, src: Rect? = null) {
        solid(Color.WHITE)
        canvas.drawBitmap(img, src, RectF(x, y, x + w, y + h), paint)
    }
}
