package com.taigashinohara.tenkinokotae

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.view.View
import java.time.LocalTime
import java.time.LocalDate
import kotlin.math.roundToInt

internal fun SharedPreferences.outingHours() =
    OutingHours(getInt("outingStart", 7).coerceIn(0, 23), getInt("outingEnd", 22).coerceIn(0, 23))

internal fun OutingHours.activeDate(today: LocalDate, time: LocalTime): LocalDate =
    if (end < start && time < LocalTime.of(end, 0)) today.minusDays(1) else today

internal fun OutingAdvice.personSpec(): PersonSpec? {
    val rank = clothing?.rank ?: return null
    val rain = umbrella?.level ?: return null
    return PersonFigure.spec(
        rank, rain, uvMax ?: 0.0, snow = decisionEntries.any { it.weatherCode in PersonFigure.SNOW_CODES },
        daytimeFeelAvg = decisionEntries.map { it.apparent }.filter { it.isFinite() }.takeIf { it.isNotEmpty() }?.average(),
        daytimeHumidityAvg = decisionEntries.map { it.humidity }.filter { it in 0..100 }.takeIf { it.isNotEmpty() }?.average()
    )
}

/** [personSpec] に、その日の一番強い状態を乗せたもの（ホームとウィジェット）。 */
internal fun OutingAdvice.moodSpec(pressure: Rules.PressureAdvice?): PersonSpec? = personSpec()?.copy(
    mood = PersonMood.of(
        pressureNotice = pressure?.visible == true,
        maxWind = decisionEntries.map { it.wind }.filter(Double::isFinite).maxOrNull(),
        umbrella = umbrella?.level,
        comparisonDiff = comparisonDiff,
        clothingRank = clothing?.rank
    )
)

internal fun showOutingHoursPicker(context: Context, current: OutingHours, save: (OutingHours) -> Unit) {
    val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (24 * resources.displayMetrics.density).roundToInt()
        setPadding(pad, pad / 2, pad, 0)
    }
    fun picker(label: String, initial: Int): Spinner {
        val spinner = Spinner(context).apply {
            id = View.generateViewId()
            prompt = label
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, (0..23).map { "${it}:00" })
            setSelection(initial)
        }
        col.addView(TextView(context).apply { text = label; labelFor = spinner.id })
        col.addView(spinner)
        return spinner
    }
    val start = picker("出発", current.start)
    val end = picker("帰宅", current.end)
    AlertDialog.Builder(context).setTitle("外出する時間").setView(col)
        .setMessage("帰宅が出発より早い時間なら、翌日の帰宅になります。")
        .setNegativeButton("キャンセル", null)
        .setPositiveButton("保存") { _, _ -> save(OutingHours(start.selectedItemPosition, end.selectedItemPosition)) }
        .show()
}
