package com.taigashinohara.tenkinokotae

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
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

private const val DIALOG_INK_NAVY = 0xFF1E2C5F.toInt()
private const val DIALOG_SUB_NAVY = 0xFF2E3C72.toInt()
private const val DIALOG_ERROR_TEXT = 0xFFA62626.toInt()

internal fun showOutingHoursPicker(context: Context, current: OutingHours, save: (OutingHours) -> Unit) {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun dialogSurfaceBg(): LayerDrawable {
        val edge = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xE6FFFFFF.toInt(), 0x66FFFFFF.toInt())
        ).apply { cornerRadius = dp(28).toFloat() }
        val fill = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFFF5F9FF.toInt(), 0xFFE8F1FC.toInt())
        ).apply { cornerRadius = dp(27).toFloat() }
        return LayerDrawable(arrayOf(edge, fill)).apply {
            val inset = dp(1)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    fun fieldCardBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(0xD9FFFFFF.toInt())
        setStroke(dp(1), 0x261E2C5F)
    }

    fun primaryPillBg(): StateListDrawable {
        val normal = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF24346E.toInt(), 0xFF192550.toInt())
        ).apply { cornerRadius = dp(24).toFloat() }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF1C2959.toInt(), 0xFF131D40.toInt())
        ).apply { cornerRadius = dp(24).toFloat() }
        val disabled = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0x4D1E2C5F)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), disabled)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun secondaryPillBg(): StateListDrawable {
        val normal = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0xB3FFFFFF.toInt())
            setStroke(dp(1), 0x331E2C5F)
        }
        val pressed = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0x261E2C5F)
            setStroke(dp(1), 0x4D1E2C5F)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = dialogSurfaceBg()
        setPadding(dp(22), dp(22), dp(22), dp(20))
    }

    root.addView(TextView(context).apply {
        text = "外出する時間"
        textSize = 18f
        setTypeface(null, Typeface.BOLD)
        setTextColor(DIALOG_INK_NAVY)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    })

    root.addView(TextView(context).apply {
        text = "帰宅が出発より早い時間なら、翌日の帰宅になります。"
        textSize = 13f
        setTextColor(DIALOG_SUB_NAVY)
        setPadding(0, dp(6), 0, dp(16))
        setLineSpacing(dp(2).toFloat(), 1f)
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
                    setTextColor(DIALOG_INK_NAVY)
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
                    setTextColor(DIALOG_INK_NAVY)
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = dp(48)
                    setPadding(dp(20), dp(12), dp(20), dp(12))
                    setBackgroundColor(0xFFF5F9FF.toInt())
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
            setTypeface(null, Typeface.BOLD)
            setTextColor(DIALOG_SUB_NAVY)
            labelFor = spinner.id
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val spinnerWrap = FrameLayout(context).apply {
            addView(spinner, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL
            ))
            addView(TextView(context).apply {
                text = "▾"
                textSize = 14f
                setTextColor(DIALOG_SUB_NAVY)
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

    val start = pickerRow("出発", current.start, 0)
    val end = pickerRow("帰宅", current.end, 12)

    val helperNote = TextView(context).apply {
        text = "出発と帰宅は別の時間を選んでください"
        textSize = 13f
        setTextColor(DIALOG_ERROR_TEXT)
        setPadding(dp(4), dp(10), dp(4), 0)
        visibility = View.GONE
    }
    root.addView(helperNote)

    lateinit var dialog: AlertDialog

    val cancelButton = Button(context).apply {
        text = "キャンセル"
        textSize = 15f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(DIALOG_SUB_NAVY)
        background = secondaryPillBg()
        minHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { dialog.dismiss() }
    }

    val saveButton = Button(context).apply {
        text = "保存"
        textSize = 15f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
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

    dialog = AlertDialog.Builder(context).setView(root).create()
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dialog.show()
}
