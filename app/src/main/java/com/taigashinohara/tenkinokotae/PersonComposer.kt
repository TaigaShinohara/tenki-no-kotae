package com.taigashinohara.tenkinokotae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas

/**
 * 「今日の人」の配置：与えられた矩形に人物を中央寄せで収める。描画は役割ごとに分けた
 * PersonFigureDrawing（姿勢と重ね順）、PersonBody、PersonArms、PersonHead、PersonProps（線と塗りは PersonPen）。
 *
 * All tailoring coordinates refer to the original, 1024px-tall portraits, centred on the nose.
 */
object PersonComposer {
    internal const val HEIGHT = 1024f
    private val bitmaps = HashMap<Int, Bitmap>()

    internal fun headroom(spec: PersonSpec): Float = when {
        spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL -> 158f
        spec.visibleHead != PersonHead.NONE -> 55f
        else -> maxOf(0f, -spec.visibleHair.top)
    }

    fun draw(canvas: Canvas, ctx: Context, spec: PersonSpec, left: Float, top: Float, width: Float, height: Float) {
        if (width <= 0 || height <= 0) return
        val above = headroom(spec)
        val halfWidth = when (spec.held) {
            // Leaning into the wind carries the canopy further to the left.
            PersonHeld.OPEN, PersonHeld.PARASOL -> if (spec.mood == PersonMood.WIND) 420f else 327f
            else -> 235f
        }
        fun bitmap(id: Int) = synchronized(bitmaps) {
            bitmaps.getOrPut(id) { BitmapFactory.decodeResource(ctx.resources, id) }
        }
        val hair = spec.visibleHair
        val bareHead = if (hair == DressHair.ORIGINAL) null else bitmap(hair.art)
        val xMin = minOf(-halfWidth, hair.left)
        val xMax = maxOf(halfWidth, hair.left + (bareHead?.width ?: 0))
        val scale = minOf(width / (xMax - xMin + 12), height / (HEIGHT + above + 12))
        val save = canvas.save()
        canvas.translate(left + width / 2 - (xMin + xMax) * scale / 2, top + height / 2 + (above - HEIGHT) * scale / 2)
        canvas.scale(scale, scale)
        try {
            Figure(canvas, spec, bareHead, ::bitmap).draw()
        } finally {
            canvas.restoreToCount(save)
        }
    }
}
