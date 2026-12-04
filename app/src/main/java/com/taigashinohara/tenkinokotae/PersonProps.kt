package com.taigashinohara.tenkinokotae

import android.graphics.Path

internal fun Figure.umbrella() {
    val sun = spec.held == PersonHeld.PARASOL
    val pole = if (sun) 0xff647a9a.toInt() else ink
    stroke(path { moveTo(42f, -132f); lineTo(gx, gy); quadTo(gx + 9, gy + 45, gx - 9, gy + 42) }, pole, 7f)
    val canopy = path {
        moveTo(-231f, -16f)
        cubicTo(-194f, -105f, -66f, -154f, 40f, -149f)
        cubicTo(164f, -146f, 280f, -98f, 315f, -5f)
        quadTo(279f, -17f, 248f, -6f)
        quadTo(202f, -23f, 151f, -12f)
        quadTo(96f, -29f, 40f, -16f)
        quadTo(-16f, -29f, -67f, -16f)
        quadTo(-112f, -31f, -163f, -15f)
        quadTo(-196f, -28f, -231f, -16f)
        close()
    }
    fill(canopy, if (sun) 0xffe7f1fa.toInt() else 0xff354a82.toInt(), 7f)
    val rib = if (sun) 0xff859bb9.toInt() else 0xff263661.toInt()
    for (edge in listOf(-163f, -67f, 40f, 151f, 248f)) {
        stroke(path { moveTo(40f, -147f); quadTo((edge + 40f) / 2 + 14, -113f, edge, -17f) }, rib, 3f)
    }
}

internal fun Figure.folded() = saved {
    canvas.translate(gx, gy)
    canvas.rotate(-18f)
    stroke(path { moveTo(-7f, -4f); cubicTo(-20f, -39f, 15f, -38f, 2f, 24f) }, ink, 6f)
    fill(path {
        moveTo(-13f, 20f)
        quadTo(-2f, 13f, 13f, 20f)
        lineTo(25f, 111f)
        lineTo(17f, 120f)
        lineTo(10f, 117f)
        lineTo(3f, 126f)
        lineTo(-6f, 120f)
        lineTo(-13f, 123f)
        lineTo(-24f, 113f)
        close()
    }, 0xff415b89.toInt(), 6f)
    stroke(path { moveTo(-4f, 25f); lineTo(-13f, 117f) }, 0xff849cb7.toInt(), 3.5f)
    stroke(path { moveTo(3f, 26f); lineTo(10f, 114f) }, ink, 3f)
    stroke(path { moveTo(-18f, 65f); lineTo(17f, 62f) }, ink, 9f)
}

// Silhouette in person_rank5.png source pixels. The open neckline and the gap
// between the two tails exclude the original skin, coat collar and buttons.
private val woolOutline = Path().apply {
    moveTo(153f, 305f)
    quadTo(134f, 307f, 134f, 327f)
    quadTo(123f, 343f, 134f, 356f)
    cubicTo(125f, 379f, 113f, 433f, 117f, 462f)
    quadTo(117f, 470f, 140f, 471f)
    quadTo(155f, 474f, 167f, 471f)
    quadTo(168f, 420f, 180f, 381f)
    quadTo(201f, 385f, 222f, 381f)
    cubicTo(237f, 427f, 240f, 486f, 235f, 537f)
    quadTo(256f, 544f, 287f, 535f)
    cubicTo(294f, 486f, 292f, 422f, 268f, 361f)
    quadTo(284f, 342f, 271f, 326f)
    quadTo(271f, 309f, 251f, 305f)
    quadTo(243f, 305f, 232f, 314f)
    quadTo(203f, 335f, 173f, 315f)
    quadTo(163f, 307f, 153f, 305f)
    close()
}

/** The muffler: a chosen knit, or the one cut from the winter portrait. */
internal fun Figure.muffler() {
    if (spec.neck == PersonNeck.NONE) return
    saved {
        canvas.translate(0f, if (rain) 351f else 322f)
        if (rain) canvas.scale(0.91f, 0.89f)
        if (spec.scarf.art != 0) {
            val knit = bitmap(spec.scarf.art)
            val height = 220f
            val width = knit.width * height / knit.height
            image(knit, -width / 2, -19f, width, height)
            return@saved
        }
        // Register the knitted wrap to the neckline.
        canvas.scale(0.97f, 0.97f)
        canvas.translate(-202.5f, -322f)
        canvas.clipPath(woolOutline)
        val coat = bitmap(R.drawable.person_rank5)
        image(coat, 0f, 0f, coat.width.toFloat(), coat.height.toFloat())
    }
}
