package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.roundToInt

/**
 * 着せ替えは服の形を変えず、天気で決まる服の「生地」だけを選んだ色と柄にする。
 * 柄は人物の座標（鼻が x=0、絵の上端が y=0）に固定するので、どの服でも同じ色・同じ大きさになる。
 */
internal object DressFabric {
    /** The garment's flat colour in one source picture, and how far a pixel may stray from it. */
    private class Cloth(val base: Int, val ink: Int, val tolerance: Int, val bottom: Int)

    private val cloths = mapOf(
        R.drawable.person_rank0 to Cloth(0xfff9fbfc.toInt(), 0xff101860.toInt(), 22, 720),
        R.drawable.person_rank1 to Cloth(0xffa1c9ec.toInt(), 0xff101860.toInt(), 22, 720),
        R.drawable.person_rank2 to Cloth(0xff789ab8.toInt(), 0xff101860.toInt(), 22, 720),
        R.drawable.person_rank3 to Cloth(0xffd3c4b4.toInt(), 0xff101860.toInt(), 22, 720),
        // The overcoat is barely lighter than its ink and the trousers.
        R.drawable.person_rank4 to Cloth(0xff242f6a.toInt(), 0xff101858.toInt(), 14, 790),
        R.drawable.coat_front to Cloth(0xff20377e.toInt(), 0xff101044.toInt(), 22, Int.MAX_VALUE),
        R.drawable.down_front to Cloth(0xff24367f.toInt(), 0xff101044.toInt(), 22, Int.MAX_VALUE)
    )

    private val tiles = HashMap<DressTop, Bitmap>()
    private val dyed = HashMap<Pair<Int, DressTop>, Bitmap>()

    fun tile(top: DressTop): Bitmap = synchronized(tiles) {
        tiles.getOrPut(top) { weave(top) }
    }

    private fun weave(top: DressTop): Bitmap {
        val (w, h) = when (top) {
            DressTop.STRIPE -> 8 to 56
            DressTop.CABLE -> 60 to 80
            DressTop.QUILT -> 52 to 72
            else -> 8 to 8
        }
        val tile = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        canvas.drawColor(top.color)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = top.detail
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
        when (top) {
            DressTop.STRIPE -> {
                paint.style = Paint.Style.FILL
                canvas.drawRect(0f, 19f, w.toFloat(), 38f, paint)
            }
            DressTop.CABLE -> {
                paint.strokeWidth = 7f
                for (side in listOf(-1f, 1f)) canvas.drawPath(Path().apply {
                    moveTo(30f, 0f)
                    cubicTo(30f + side * 18, 10f, 30f + side * 18, 30f, 30f, 40f)
                    cubicTo(30f - side * 18, 50f, 30f - side * 18, 70f, 30f, 80f)
                }, paint)
                paint.strokeWidth = 3f
                for (x in listOf(4f, 56f)) canvas.drawLine(x, 0f, x, h.toFloat(), paint)
            }
            DressTop.QUILT -> {
                paint.strokeWidth = 4f
                canvas.drawLine(0f, 0f, w.toFloat(), h.toFloat(), paint)
                canvas.drawLine(w.toFloat(), 0f, 0f, h.toFloat(), paint)
            }
            else -> Unit
        }
        return tile
    }

    /** For the sleeves, hems and shoulders the composer draws itself. */
    fun shader(top: DressTop): Shader {
        val tile = tile(top)
        return BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setTranslate(-tile.width / 2f, 0f) })
        }
    }

    /**
     * [source] with only its garment dyed. [left], [top2], [scaleX] and [scaleY] place the
     * source picture in portrait coordinates, so the pattern continues into the drawn parts.
     */
    fun dye(
        id: Int, design: DressTop, source: Bitmap,
        left: Float, top2: Float, scaleX: Float, scaleY: Float
    ): Bitmap {
        val cloth = cloths[id] ?: return source
        return synchronized(dyed) {
            dyed.getOrPut(id to design) { paint(cloth, tile(design), source, left, top2, scaleX, scaleY) }
        }
    }

    private fun paint(
        cloth: Cloth, tile: Bitmap, source: Bitmap,
        left: Float, top: Float, scaleX: Float, scaleY: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val limit = cloth.tolerance * cloth.tolerance
        val flat = BooleanArray(w * h) { i ->
            val y = i / w
            pixels[i] ushr 24 >= 200 && (cloth.bottom == Int.MAX_VALUE || y in 300..cloth.bottom) &&
                distance(pixels[i], cloth.base) <= limit
        }
        // 1 = the inside of the cloth; 2..5 = its edge, within four pixels. Requiring a full
        // 3x3 block skips the one-pixel blends along other outlines that merely match in colour.
        val reach = IntArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if ((-1..1).all { dy -> (-1..1).all { dx -> flat[i + dy * w + dx] } }) reach[i] = 1
        }
        for (step in 2..5) for (i in pixels.indices) {
            if (reach[i] != 0 || pixels[i] ushr 24 == 0 || !onEdge(pixels[i], cloth, limit * 2)) continue
            val x = i % w
            val near = (x > 0 && reach[i - 1] == step - 1) || (x < w - 1 && reach[i + 1] == step - 1) ||
                (i >= w && reach[i - w] == step - 1) || (i + w < pixels.size && reach[i + w] == step - 1)
            if (near) reach[i] = step
        }
        val inkLight = light(cloth.ink)
        val range = light(cloth.base) - inkLight
        val low = inkLight + range * 0.3f
        val high = inkLight + range * 0.85f
        for (i in pixels.indices) {
            if (reach[i] == 0) continue
            val pixel = pixels[i]
            val amount = if (reach[i] == 1 || flat[i]) 1f else ((light(pixel) - low) / (high - low)).coerceIn(0f, 1f)
            if (amount == 0f) continue
            val tx = Math.floorMod((left + (i % w) * scaleX + tile.width / 2f).roundToInt(), tile.width)
            val ty = Math.floorMod((top + (i / w) * scaleY).roundToInt(), tile.height)
            val color = tile.getPixel(tx, ty)
            fun mix(shift: Int): Int {
                val from = cloth.ink shr shift and 255
                return (from + ((color shr shift and 255) - from) * amount).roundToInt() shl shift
            }
            pixels[i] = (pixel and 0xff000000.toInt()) or mix(16) or mix(8) or mix(0)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Whether [pixel] is a blend of this cloth and its outline, not skin or another garment. */
    private fun onEdge(pixel: Int, cloth: Cloth, limit: Int): Boolean {
        var dot = 0f
        var length = 0f
        for (shift in intArrayOf(16, 8, 0)) {
            val axis = (cloth.base shr shift and 255) - (cloth.ink shr shift and 255)
            dot += ((pixel shr shift and 255) - (cloth.ink shr shift and 255)) * axis
            length += axis * axis
        }
        val t = (dot / length).coerceIn(0f, 1f)
        var off = 0f
        for (shift in intArrayOf(16, 8, 0)) {
            val from = cloth.ink shr shift and 255
            val d = (pixel shr shift and 255) - (from + ((cloth.base shr shift and 255) - from) * t)
            off += d * d
        }
        return off <= limit
    }

    private fun light(color: Int) =
        0.299f * (color shr 16 and 255) + 0.587f * (color shr 8 and 255) + 0.114f * (color and 255)

    private fun distance(a: Int, b: Int): Int {
        val r = (a shr 16 and 255) - (b shr 16 and 255)
        val g = (a shr 8 and 255) - (b shr 8 and 255)
        val blue = (a and 255) - (b and 255)
        return r * r + g * g + blue * blue
    }
}
