package com.taigashinohara.tenkinokotae

import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import kotlin.math.roundToInt

enum class DressTop(val label: String, val rest: Int = 0, val carry: Int = 0, val open: Int = 0) {
    AUTO("天気に合わせる"),
    STRIPE("ボーダーTシャツ", R.drawable.dress_stripe_rest, R.drawable.dress_stripe_carry, R.drawable.dress_stripe_open),
    SAGE("セージのカーディガン", R.drawable.dress_sage_rest, R.drawable.dress_sage_carry, R.drawable.dress_sage_open),
    CABLE("レンガ色のケーブルニット", R.drawable.dress_cable_rest, R.drawable.dress_cable_carry, R.drawable.dress_cable_open),
    QUILT("紺のキルトジャケット", R.drawable.dress_quilt_rest, R.drawable.dress_quilt_carry, R.drawable.dress_quilt_open)
}

enum class DressScarf(val label: String, val art: Int = 0) {
    AUTO("天気に合わせる"), NONE("なし"),
    MILK("ミルクの太リブ", R.drawable.scarf_milk),
    BERRY("木いちごチェック", R.drawable.scarf_berry),
    SKY("空色ツートン", R.drawable.scarf_sky),
    MUSTARD("からしの玉編み", R.drawable.scarf_mustard)
}

internal data class DressUp(val top: DressTop = DressTop.AUTO, val scarf: DressScarf = DressScarf.AUTO) {
    fun wear(weather: PersonSpec): PersonSpec = weather.copy(
        top = top, scarf = scarf,
        neck = when (scarf) {
            DressScarf.AUTO -> weather.neck
            DressScarf.NONE -> PersonNeck.NONE
            else -> PersonNeck.MUFFLER
        }
    )

    fun save(context: Context) {
        preferences(context).edit().putString("top", top.name).putString("scarf", scarf.name).apply()
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("person_dress_up", Context.MODE_PRIVATE)

        fun load(context: Context): DressUp {
            val saved = preferences(context).all
            return DressUp(
                DressTop.entries.find { it.name == saved["top"] } ?: DressTop.AUTO,
                DressScarf.entries.find { it.name == saved["scarf"] } ?: DressScarf.AUTO
            )
        }
    }
}

internal fun showDressUp(context: Context, weather: PersonSpec) {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    var selection = DressUp.load(context)
    val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), 0, dp(20), dp(8))
    }
    val preview = PersonView(context, selection.wear(weather))
    col.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(182)))
    fun choose(new: DressUp) {
        if (selection == new) return
        selection = new
        preview.spec = new.wear(weather)
        new.save(context)
        TenkiWidgetProvider.requestUpdate(context)
    }
    fun picker(title: String, names: List<String>, selected: Int, pick: (Int) -> Unit) {
        val spinner = Spinner(context, Spinner.MODE_DIALOG).apply {
            id = View.generateViewId()
            prompt = title
            minimumHeight = dp(48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, names).apply {
                setDropDownViewResource(android.R.layout.simple_list_item_single_choice)
            }
            setSelection(selected)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) = pick(position)
                override fun onNothingSelected(parent: AdapterView<*>) = Unit
            }
        }
        col.addView(TextView(context).apply {
            text = title
            labelFor = spinner.id
            setPadding(dp(4), dp(8), 0, 0)
        })
        col.addView(spinner)
    }
    picker("上半身の服", DressTop.entries.map { it.label }, selection.top.ordinal) {
        choose(selection.copy(top = DressTop.entries[it]))
    }
    picker("マフラー", DressScarf.entries.map { it.label }, selection.scarf.ordinal) {
        choose(selection.copy(scarf = DressScarf.entries[it]))
    }
    AlertDialog.Builder(context).setTitle("着せ替え")
        .setView(ScrollView(context).apply { addView(col) })
        .setPositiveButton("閉じる", null).show()
}
