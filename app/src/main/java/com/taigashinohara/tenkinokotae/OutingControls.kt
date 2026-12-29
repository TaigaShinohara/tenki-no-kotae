package com.taigashinohara.tenkinokotae

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

internal fun SharedPreferences.outingHours() =
    OutingHours(getInt("outingStart", 7).coerceIn(0, 23), getInt("outingEnd", 22).coerceIn(0, 23))

internal fun OutingHours.activeDate(today: LocalDate, time: LocalTime): LocalDate =
    if (end < start && time < LocalTime.of(end, 0)) today.minusDays(1) else today

internal fun OutingAdvice.personSpec(): PersonSpec? {
    val rank = clothing?.rank ?: return null
    val rain = umbrella?.level ?: return null
    return PersonFigure.spec(
        rank, rain, uvMax ?: 0.0, snow = decisionEntries.any { it.weatherCode in PersonFigure.SNOW_CODES }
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

internal fun showOutingHoursPicker(
    context: Context, current: OutingHours, dark: Boolean = false, save: (OutingHours) -> Unit
): AlertDialog {
    val palette = Himekuri.DialogPalette(dark)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun fieldCardBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(7).toFloat()
        setColor(palette.field)
        setStroke(dp(1), 0x261E2C5F)
    }

    fun primaryPillBg(): StateListDrawable {
        val normal = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(0xFF415E96.toInt(), 0xFF354F85.toInt())
            else intArrayOf(0xFF24346E.toInt(), 0xFF192550.toInt())
        ).apply { cornerRadius = dp(9).toFloat() }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF1C2959.toInt(), 0xFF131D40.toInt())
        ).apply { cornerRadius = dp(9).toFloat() }
        val disabled = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(if (dark) 0xFF485065.toInt() else 0x4D1E2C5F)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), disabled)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun secondaryPillBg(): StateListDrawable {
        val normal = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(palette.field)
            setStroke(dp(1), 0x331E2C5F)
        }
        val pressed = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(if (dark) 0xFF40598D.toInt() else 0x261E2C5F)
            setStroke(dp(1), 0x4D1E2C5F)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = palette.surface(::dp)
        setPadding(dp(22), dp(22), dp(22), dp(20))
    }

    root.addView(TextView(context).apply {
        text = "外出する時間"
        textSize = 18f
        useMincho()
        setTextColor(palette.ink)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    })

    val hourLabels = (0..23).map { "${it}:00" }
    fun pickerRow(label: String, initial: Int, topMarginDp: Int): Spinner {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = fieldCardBg()
            setPadding(dp(16), dp(4), dp(8), dp(4))
            minimumHeight = dp(52)
        }
        val adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, hourLabels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = (convertView as? TextView) ?: TextView(context).apply {
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(palette.ink)
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    minHeight = dp(48)
                    setPadding(dp(12), dp(8), dp(26), dp(8))
                }
                tv.text = getItem(position)
                return tv
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = (convertView as? TextView) ?: TextView(context).apply {
                    textSize = 16f
                    setTextColor(palette.ink)
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = dp(48)
                    setPadding(dp(20), dp(12), dp(20), dp(12))
                    setBackgroundColor(palette.paper)
                }
                tv.text = getItem(position)
                return tv
            }
        }
        val spinner = Spinner(context).apply {
            id = View.generateViewId()
            prompt = label
            this.adapter = adapter
            background = ColorDrawable(Color.TRANSPARENT)
            minimumHeight = dp(48)
            setSelection(initial, false)
        }
        row.addView(TextView(context).apply {
            text = label
            textSize = 15f
            useMincho()
            setTextColor(palette.sub)
            labelFor = spinner.id
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val spinnerWrap = FrameLayout(context).apply {
            addView(spinner, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL
            ))
            addView(TextView(context).apply {
                text = "▾"
                textSize = 14f
                setTextColor(palette.sub)
                setPadding(0, 0, dp(8), 0)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            ))
        }
        row.addView(spinnerWrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) })
        return spinner
    }

    val start = pickerRow("出発", current.start, 16)
    val end = pickerRow("帰宅", current.end, 12)

    val overnight = TextView(context).apply {
        textSize = 14f
        setTextColor(palette.ink)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(dp(4), dp(10), dp(4), 0)
    }
    root.addView(overnight)
    val helperNote = TextView(context).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        text = "出発と帰宅は別の時間を選んでください"
        textSize = 13f
        setTextColor(palette.error)
        setPadding(dp(4), dp(10), dp(4), 0)
        visibility = View.GONE
    }
    root.addView(helperNote)

    lateinit var dialog: AlertDialog

    val cancelButton = Button(context).apply {
        text = "キャンセル"
        textSize = 15f
        isAllCaps = false
        useMincho()
        setTextColor(palette.sub)
        background = secondaryPillBg()
        minHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { dialog.dismiss() }
    }

    val saveButton = Button(context).apply {
        text = "保存"
        textSize = 15f
        isAllCaps = false
        useMincho()
        setTextColor(Color.WHITE)
        background = primaryPillBg()
        minHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener {
            val s = start.selectedItemPosition
            val e = end.selectedItemPosition
            if (s == e) return@setOnClickListener
            save(OutingHours(s, e))
            dialog.dismiss()
        }
    }

    fun updateValidation() {
        val same = start.selectedItemPosition == end.selectedItemPosition
        val nextDay = end.selectedItemPosition < start.selectedItemPosition
        overnight.text = if (nextDay) "翌日の${end.selectedItemPosition}時に帰宅" else ""
        overnight.visibility = if (nextDay) View.VISIBLE else View.GONE
        saveButton.isEnabled = !same
        helperNote.visibility = if (same) View.VISIBLE else View.GONE
    }

    val listener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            updateValidation()
        }

        override fun onNothingSelected(parent: AdapterView<*>?) = updateValidation()
    }
    start.onItemSelectedListener = listener
    end.onItemSelectedListener = listener
    updateValidation()

    val actions = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(cancelButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10)
        })
        addView(saveButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    root.addView(actions, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(20) })

    dialog = AlertDialog.Builder(context).setView(android.widget.ScrollView(context).apply { addView(root) }).create()
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dialog.show()
    return dialog
}
