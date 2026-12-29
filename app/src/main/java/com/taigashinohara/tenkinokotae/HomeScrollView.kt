package com.taigashinohara.tenkinokotae

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.roundToInt

/**
 * ホームの本文。スクロールせずに「今日の人」の全身と答えが見えるように、
 * 実際の表示領域を測ってから人物の大きさを決める。最小の大きさでも
 * 入らないときだけ、[steps] を前から順に適用して上の要素を詰める。
 * すべて適用しても入らない場合は最小の大きさのままスクロールで見せる。
 */
internal class HomeScrollView(
    ctx: Context,
    private val column: LinearLayout,
    private val person: View,
    /** 余裕があるときの人物の高さ（dp）。人物を出さない日は null。 */
    private val preferredDp: Int?,
    private val padRatio: Float,
    private val steps: List<List<() -> Unit>>,
    private val supplement: View? = null
) : ScrollView(ctx) {
    private var applied = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val viewport = MeasureSpec.getSize(heightMeasureSpec)
        if (preferredDp != null && viewport > 0) fit(MeasureSpec.getSize(widthMeasureSpec), viewport)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fit(width: Int, viewport: Int) {
        val density = resources.displayMetrics.density
        var room: Float
        while (true) {
            room = (viewport - heightAroundPerson(width)) / density / (1f + padRatio) - SLACK_DP
            if (room >= MIN_PERSON_DP || applied == steps.size) break
            steps[applied++].forEach { it() }
        }
        val dp = minOf(preferredDp!!.toFloat(), room).toInt().coerceAtLeast(MIN_PERSON_DP)
        resize((dp * 0.66f * density).toInt(), ((dp * (1f + padRatio)).roundToInt() * density).toInt())
    }

    /** 人物を高さ0にしたときの列全体の高さ。 */
    private fun heightAroundPerson(width: Int): Int {
        resize(person.layoutParams.width, 0)
        column.forceLayout()
        column.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        var height = column.paddingTop + column.paddingBottom
        for (i in 0 until column.childCount) {
            val child = column.getChildAt(i)
            if (child === supplement || child.visibility == View.GONE) continue
            val margins = child.layoutParams as LinearLayout.LayoutParams
            height += child.measuredHeight + margins.topMargin + margins.bottomMargin
        }
        return height
    }

    private fun resize(width: Int, height: Int) {
        val params = person.layoutParams
        if (params.width == width && params.height == height) return
        params.width = width
        params.height = height
        person.layoutParams = params
    }

    companion object {
        const val MIN_PERSON_DP = 108
        private const val SLACK_DP = 1f
    }
}
