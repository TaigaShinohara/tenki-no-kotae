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
    AUTO("標準"),
    STRIPE("生成りのボーダー", R.drawable.dress_stripe_rest, R.drawable.dress_stripe_carry, R.drawable.dress_stripe_open),
    SAGE("セージグリーン", R.drawable.dress_sage_rest, R.drawable.dress_sage_carry, R.drawable.dress_sage_open),
    CABLE("レンガ色のケーブル柄", R.drawable.dress_cable_rest, R.drawable.dress_cable_carry, R.drawable.dress_cable_open),
    QUILT("紺のキルト柄", R.drawable.dress_quilt_rest, R.drawable.dress_quilt_carry, R.drawable.dress_quilt_open)
}

enum class DressScarf(val label: String, val art: Int = 0) {
    AUTO("天気に合わせる"), NONE("なし"),
    MILK("ミルクの太リブ", R.drawable.scarf_milk),
    BERRY("木いちごチェック", R.drawable.scarf_berry),
    SKY("空色ツートン", R.drawable.scarf_sky),
    MUSTARD("からしの玉編み", R.drawable.scarf_mustard)
}

/** Position of each bare head in the original portrait, relative to the nose. */
enum class DressHair(val label: String, val art: Int = 0, val left: Float = 0f, val top: Float = 0f) {
    ORIGINAL("いつもの髪型"),
    CUMULUS("入道雲リーゼント", R.drawable.hair_cumulus, -196f, -6f),
    RAINDROP("雨だれボブ", R.drawable.hair_raindrop, -138f, 82f),
    CYCLONE("台風の目", R.drawable.hair_cyclone, -232f, -3f),
    GALE("風速30メートル", R.drawable.hair_gale, -138f, 21f)
}

internal data class DressUp(
    val top: DressTop = DressTop.AUTO,
    val scarf: DressScarf = DressScarf.AUTO,
    val hair: DressHair = DressHair.ORIGINAL
) {
    /** A muffler pattern only shows when the weather itself wraps one; 「なし」 always takes it off. */
    fun wear(weather: PersonSpec): PersonSpec = weather.copy(
        top = top, hair = hair,
        scarf = if (weather.neck == PersonNeck.MUFFLER) scarf else DressScarf.AUTO,
        neck = if (scarf == DressScarf.NONE) PersonNeck.NONE else weather.neck
    )

    fun save(context: Context) {
        preferences(context).edit().putString("top", top.name).putString("scarf", scarf.name)
            .putString("hair", hair.name).apply()
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("person_dress_up", Context.MODE_PRIVATE)

        fun load(context: Context): DressUp {
            val saved = preferences(context).all
            return DressUp(
                DressTop.entries.find { it.name == saved["top"] } ?: DressTop.AUTO,
                DressScarf.entries.find { it.name == saved["scarf"] } ?: DressScarf.AUTO,
                DressHair.entries.find { it.name == saved["hair"] } ?: DressHair.ORIGINAL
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
    fun previewSpec(outfit: DressUp): PersonSpec {
        val dressed = outfit.wear(weather)
        if (outfit.hair == DressHair.ORIGINAL) return dressed
        return dressed.copy(
            head = PersonHead.NONE, hat = false, mask = false, sunglasses = false,
            held = PersonHeld.NONE, umbrella = PersonUmbrella.NONE
        )
    }
    val preview = PersonView(context, previewSpec(selection))
    col.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(182)))
    fun choose(new: DressUp) {
        if (selection == new) return
        selection = new
        preview.spec = previewSpec(new)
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
    picker("服のデザイン（厚さは天気に合わせます）", DressTop.entries.map { it.label }, selection.top.ordinal) {
        choose(selection.copy(top = DressTop.entries[it]))
    }
    picker("マフラー（柄は寒い日だけ）", DressScarf.entries.map { it.label }, selection.scarf.ordinal) {
        choose(selection.copy(scarf = DressScarf.entries[it]))
    }
    picker("髪型（帽子なし）", DressHair.entries.map { it.label }, selection.hair.ordinal) {
        choose(selection.copy(hair = DressHair.entries[it]))
    }
    if (weather.head != PersonHead.NONE) {
        col.addView(TextView(context).apply {
            text = "ホームでは、帽子をかぶっていないときに選んだ髪型が見えます。"
            setPadding(dp(4), dp(4), dp(4), 0)
        })
    }
    AlertDialog.Builder(context).setTitle("着せ替え")
        .setView(ScrollView(context).apply { addView(col) })
        .setPositiveButton("閉じる", null).show()
}
