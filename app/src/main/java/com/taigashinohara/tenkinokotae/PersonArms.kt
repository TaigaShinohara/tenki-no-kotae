package com.taigashinohara.tenkinokotae

import android.graphics.Path

/** The sleeve and hand share one wrist. The short sleeve stops above the elbow. */
internal fun Figure.arm(raised: Boolean) {
    val broad = cut == Cut.DOWN
    val width = when (cut) {
        Cut.DOWN -> 70f
        Cut.WOOL, Cut.OVERCOAT, Cut.RAIN -> 43f
        else -> 38f
    }
    val sx = if (winter) 80f else 68f
    val sy = if (rain) 393f else 378f
    val wx = if (raised) gx - 10f else 128f + puff
    val wy = if (raised) gy + 9f else 619f
    val elbowY = if (umbrella && raised) 508f else 544f
    val center = path {
        moveTo(sx, sy)
        cubicTo(sx + 19, sy + 6, 104f + puff, elbowY - 54, 120f + puff, elbowY - 10)
        quadTo(128f + puff, elbowY + 14, wx, wy)
    }
    if (cut == Cut.TEE) {
        stroke(center, ink, 42f)
        stroke(center, skin, 31f)
        if (!raised) {
            val short = path { moveTo(sx, sy); quadTo(87f, 389f, 101f, 446f) }
            stroke(short, ink, 50f)
            clothStroke(short, 40f)
        }
    } else {
        stroke(center, ink, width + 10)
        clothStroke(center, width)
        if (raised) {
            // A seam perpendicular to the forearm separates the cuff from the fist.
            val dx = wx - 128f - puff
            val dy = wy - (elbowY + 14f)
            val length = kotlin.math.hypot(dx, dy)
            val ux = dx / length
            val uy = dy / length
            val cx = wx - ux * 12
            val cy = wy - uy * 12
            val radius = width * 0.43f
            stroke(path {
                moveTo(cx - uy * radius, cy + ux * radius)
                lineTo(cx + uy * radius, cy - ux * radius)
            }, ink, 3.5f)
        }
    }
    if (broad) {
        // Quilted segments, so the sleeve reads as padded.
        for ((x, y) in listOf(122f to 438f, 144f to 506f)) {
            stroke(path { moveTo(x - 26, y); quadTo(x, y + 14, x + 28, y - 4) }, ink, 5f)
        }
    }
}

internal fun Figure.hand(x: Float, y: Float, gripping: Boolean) = saved {
    canvas.translate(x, y)
    val mitten = spec.mittens && !rain
    val w = if (mitten) 19f else 15f
    val h = if (gripping) 20f else 26f
    fill(path {
        moveTo(-w, 2f)
        quadTo(-w - 3, -h + 2, -3f, -h)
        quadTo(w - 1, -h - 3, w, -6f)
        quadTo(w + 4, 8f, w - 4, h - 2)
        quadTo(-3f, h + 8, -w, 12f)
        close()
    }, if (mitten) glove else skin, 5f)
    stroke(path { moveTo(-w + 2, 0f); quadTo(-4f, -8f, 4f, -4f) }, ink, 3.5f)
    if (gripping && !mitten) stroke(path { moveTo(4f, 4f); quadTo(10f, 6f, 14f, 3f) }, ink, 2.5f)
}

/** Hands pressed to the temples, elbows down and out. */
internal fun Figure.holdHead() {
    val width = when (cut) {
        Cut.DOWN -> 62f
        Cut.WOOL, Cut.OVERCOAT, Cut.RAIN -> 43f
        else -> 38f
    }
    val sx = if (winter) 80f else 68f
    val sy = 378f
    val elbowX = 134f + puff * 0.6f
    val elbowY = 442f
    mirrored(aching) { _ ->
        val center = path {
            moveTo(sx, sy)
            cubicTo(sx + 26f, sy + 12f, elbowX + 10f, elbowY - 20f, elbowX, elbowY)
            cubicTo(elbowX - 10f, elbowY + 14f, 114f + puff * 0.3f, 332f, 88f, 240f)
        }
        if (cut == Cut.TEE) {
            stroke(center, ink, 42f)
            stroke(center, skin, 31f)
            val short = path {
                moveTo(sx, sy)
                cubicTo(sx + 20f, sy + 10f, sx + 38f, sy + 26f, sx + 50f, sy + 46f)
            }
            stroke(short, ink, 50f)
            clothStroke(short, 40f)
        } else {
            stroke(center, ink, width + 10f)
            clothStroke(center, width)
            // Cuff seam near the wrist, perpendicular to the forearm.
            val half = width * 0.44f
            stroke(path { moveTo(92f - half * 0.94f, 256f + half * 0.34f); lineTo(92f + half * 0.94f, 256f - half * 0.34f) }, ink, 3.5f)
            if (cut == Cut.DOWN) {
                stroke(path { moveTo(100f, 344f); quadTo(124f, 354f, 146f, 336f) }, ink, 5f)
            }
        }
        saved {
            canvas.translate(82f, 218f)
            canvas.rotate(-22f)
            canvas.scale(1.18f, 1.18f)
            hand(0f, 0f, gripping = false)
        }
    }
}

/** Shoulders drawn up toward the ears, with the neck sunk between them. */
internal fun Figure.shrug() {
    mirrored { side ->
        fun top() = path {
            moveTo(22f, 340f)
            cubicTo(46f, 336f, 52f, 306f, 82f, 304f)
            cubicTo(112f, 304f, 118f, 360f, 122f, 446f)
        }
        clothFill(top().apply { lineTo(96f, 446f); quadTo(92f, 384f, 22f, 352f); close() })
        stroke(top(), ink, 6f)
        // Motion ticks above the raised shoulder.
        stroke(path { moveTo(112f, 296f); lineTo(134f, 274f) }, ink, 7f)
        stroke(path { moveTo(126f, 322f); lineTo(154f, 312f) }, ink, 7f)
    }
}

/** Both arms wrapped across the chest against the cold. */
internal fun Figure.hugSelf() {
    mirrored(aching) { side ->
        val y = if (side > 0) 486f else 530f
        val thick = if (cut == Cut.DOWN) 14f else 0f
        val arm = path {
            moveTo(86f, 392f)
            cubicTo(122f + puff, 440f, 140f + puff, y + 12f, 100f + puff, y + 16f)
            quadTo(40f, y + 12f, -44f, y - 24f)
        }
        stroke(arm, ink, 52f + thick)
        if (cut == Cut.TEE) stroke(arm, skin, 40f) else clothStroke(arm, 40f + thick)
        if (cut == Cut.TEE) {
            val short = path { moveTo(74f, 378f); quadTo(100f, 400f, 112f, 438f) }
            stroke(short, ink, 52f)
            clothStroke(short, 40f)
        }
        hand(-52f, y - 28f, gripping = false)
    }
}

internal fun Figure.tremble() {
    mirrored { side ->
        for ((x, y) in listOf(150f to 250f, 168f + puff to 610f)) {
            stroke(path { moveTo(x, y); lineTo(x - 12, y + 20); lineTo(x + 8, y + 30); lineTo(x - 4, y + 52) },
                0xff4a628c.toInt(), 9f)
        }
    }
}
