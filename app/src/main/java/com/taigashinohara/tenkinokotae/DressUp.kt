package com.taigashinohara.tenkinokotae

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** 服の形は天気が決める。選べるのは色と柄（[DressFabric]）だけ。 */
enum class DressTop(val label: String, val color: Int = 0, val detail: Int = 0, val displayLabel: String = label) {
    AUTO("標準"),
    STRIPE("生成りのボーダー", 0xfff4e4c9.toInt(), 0xff576484.toInt(), "生成りの\nボーダー"),
    SAGE("セージグリーン", 0xff9aab8d.toInt(), displayLabel = "セージ\nグリーン"),
    CABLE("レンガ色のケーブル柄", 0xffb65f3e.toInt(), 0xff814630.toInt(), "レンガ色の\nケーブル柄"),
    QUILT("紺のキルト柄", 0xff3b4c78.toInt(), 0xff8799b7.toInt())
}

enum class DressScarf(val label: String, val art: Int = 0, val displayLabel: String = label) {
    AUTO("天気に合わせる", displayLabel = "天気に\n合わせる"), NONE("なし"),
    MILK("ミルクの太リブ", R.drawable.scarf_milk, "ミルクの\n太リブ"),
    BERRY("木いちごチェック", R.drawable.scarf_berry, "木いちご\nチェック"),
    SKY("空色ツートン", R.drawable.scarf_sky),
    MUSTARD("からしの玉編み", R.drawable.scarf_mustard, "からしの\n玉編み")
}

/** Hairstyles follow the weather (PersonMood); the user does not pick them. Position of each bare head in the original portrait, relative to the nose. */
enum class DressHair(val art: Int = 0, val left: Float = 0f, val top: Float = 0f) {
    ORIGINAL,
    /** 入道雲リーゼント（猛暑） */
    CUMULUS(R.drawable.hair_cumulus, -196f, -6f),
    /** 雨だれボブ（雨） */
    RAINDROP(R.drawable.hair_raindrop, -138f, 82f),
    /** 風速30メートル（強風） */
    GALE(R.drawable.hair_gale, -138f, 21f)
}

internal data class DressUp(
    val top: DressTop = DressTop.AUTO,
    val scarf: DressScarf = DressScarf.AUTO
) {
    /** A muffler pattern only shows when the weather itself wraps one; 「なし」 always takes it off. */
    fun wear(weather: PersonSpec): PersonSpec = weather.copy(
        top = top,
        scarf = if (weather.neck == PersonNeck.MUFFLER) scarf else DressScarf.AUTO,
        neck = if (scarf == DressScarf.NONE) PersonNeck.NONE else weather.neck
    )

    fun save(context: Context) {
        preferences(context).edit().putString("top", top.name).putString("scarf", scarf.name)
            .remove("hair").apply()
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

/** 着せ替え画面。[weather] はホームの人物と同じ判定、[sky] は天気の円の色。 */
internal fun showDressUp(context: Context, weather: PersonSpec, sky: Int, dark: Boolean): AlertDialog {
    val inkNavy = 0xFF1E2C5F.toInt()
    val palette = Himekuri.DialogPalette(dark)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun closePillBg(): StateListDrawable {
        val normal = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF24346E.toInt(), 0xFF192550.toInt())
        ).apply { cornerRadius = dp(9).toFloat() }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF1C2959.toInt(), 0xFF131D40.toInt())
        ).apply { cornerRadius = dp(9).toFloat() }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    var selection = DressUp.load(context)
    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = palette.surface(::dp)
        setPadding(dp(18), dp(20), dp(18), dp(18))
    }

    root.addView(TextView(context).apply {
        text = "着せ替え"
        textSize = 18f
        useMincho()
        setTextColor(palette.ink)
        setPadding(dp(4), 0, dp(4), dp(12))
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    })

    val preview = PersonView(context, selection.wear(weather))
    preview.contentDescription = "ホームの今日の人のプレビュー"
    // Leave room for the choices on a short screen.
    val screenDp = context.resources.displayMetrics.run { heightPixels / density }
    val personH = (screenDp * 0.22f).roundToInt().coerceIn(120, 170)
    val previewFrame = FrameLayout(context).apply {
        background = LayerDrawable(arrayOf(Himekuri.disc(sky))).apply {
            setLayerSize(0, dp(personH), dp(personH))
            setLayerGravity(0, Gravity.CENTER)
        }
        setPadding(0, dp(8), 0, dp(8))
        addView(preview, FrameLayout.LayoutParams(
            dp((personH * 0.66f).roundToInt()),
            dp((personH * (1f + PersonFigure.padTopRatio(selection.wear(weather)))).roundToInt()),
            Gravity.CENTER
        ))
    }
    // Keep the controls reachable even in a short landscape window.
    val config = context.resources.configuration
    val scrollPreview = config.screenHeightDp < 480 || config.fontScale >= 1.6f
    val columns = if (config.screenWidthDp < 350 || config.fontScale >= 1.3f) 2 else 3
    if (!scrollPreview) root.addView(previewFrame)
    val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        if (scrollPreview) addView(previewFrame, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setPadding(0, 0, 0, dp(4))
    }
    val refresh = mutableListOf<() -> Unit>()
    fun choose(new: DressUp) {
        if (selection == new) return
        selection = new
        preview.spec = new.wear(weather)
        refresh.forEach { it() }
        new.save(context)
        TenkiWidgetProvider.requestUpdate(context)
    }
    fun picker(
        title: String, group: String, names: List<Pair<String, String>>, selected: () -> Int,
        picture: (Int) -> View, pick: (Int) -> Unit
    ) {
        col.addView(TextView(context).apply {
            text = title
            textSize = 13f
            useMincho()
            setTextColor(palette.sub)
            setPadding(dp(4), dp(16), 0, dp(8))
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        var row: LinearLayout? = null
        names.forEachIndexed { i, (name, display) ->
            if (i % columns == 0) row = LinearLayout(context).also { col.addView(it) }
            val labelView = TextView(context).apply {
                text = display
                textSize = 12f
                minLines = 2
                // Keeps two-line labels the same height whatever font draws them.
                if (Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = false
                gravity = Gravity.CENTER
                // The tile stays light in every theme, so the navy line art reads.
                setTextColor(inkNavy)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                minimumHeight = dp(48)
                tag = "$group/$name"
                contentDescription = "$group、$name"
                isClickable = true
                isFocusable = true
                addView(picture(i).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(dp(56), dp(64)))
                addView(labelView)
                setOnClickListener { pick(i) }
            }
            fun mark() {
                val on = selected() == i
                tile.isSelected = on
                labelView.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
                tile.background = GradientDrawable().apply {
                    cornerRadius = dp(7).toFloat()
                    if (on) {
                        setColor(0xEBFFFFFF.toInt())
                        setStroke(dp(3), Himekuri.SEAL)
                    } else {
                        setColor(0xB8FFFFFF.toInt())
                        setStroke(dp(1), 0x261E2C5F)
                    }
                }
            }
            mark()
            refresh.add(::mark)
            row!!.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        // Keep the tiles of a short last row as wide as the others.
        repeat((columns - names.size % columns) % columns) {
            row!!.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }
    // Keep the original outfit visible as the reset choice. Dye only the full preview,
    // never a row of full-resolution portraits during the dialog's first frame.
    val plain = weather.copy(
        held = PersonHeld.NONE, head = PersonHead.NONE,
        mood = PersonMood.NONE, sweat = false, shiver = false
    )
    picker("服の色と柄（形は天気に合わせます）", "服", DressTop.entries.map { it.label to it.displayLabel }, { selection.top.ordinal },
        { index ->
            val top = DressTop.entries[index]
            if (top == DressTop.AUTO) PersonView(context, plain.copy(top = DressTop.AUTO))
            else FabricSample(context, top)
        }) {
        choose(selection.copy(top = DressTop.entries[it]))
    }
    val cold = PersonFigure.spec(5, Rules.UmbrellaLevel.NONE, 0.0).copy(shiver = false)
    picker("マフラー（柄は寒い日だけ）", "マフラー", DressScarf.entries.map { it.label to it.displayLabel }, { selection.scarf.ordinal },
        { NeckView(context, DressUp(scarf = DressScarf.entries[it]).wear(cold)) }) {
        choose(selection.copy(scarf = DressScarf.entries[it]))
    }
    root.addView(ScrollView(context).apply { addView(col) },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    lateinit var dialog: AlertDialog
    root.addView(Button(context).apply {
        text = "閉じる"
        textSize = 15f
        isAllCaps = false
        useMincho()
        setTextColor(Color.WHITE)
        background = closePillBg()
        if (dark) background.setTint(0xFF40598D.toInt())
        minHeight = dp(48)
        setPadding(dp(24), 0, dp(24), 0)
        setOnClickListener { dialog.dismiss() }
    }, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(12) })

    dialog = AlertDialog.Builder(context).setView(root).create()
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dialog.show()
    return dialog
}

/** Same fabric as the portrait, enlarged enough to distinguish the weave. */
@SuppressLint("ViewConstructor") // The picker supplies a runtime pattern. No XML inflation.
private class FabricSample(context: Context, top: DressTop) : View(context) {
    private val pattern = DressFabric.shader(top)
    private val fabric = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = pattern }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = minOf(w, h) / 220f
        pattern.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(w / 2f, h / 2f)
        })
    }

    override fun onDraw(canvas: Canvas) {
        val inset = width * 0.08f
        val y = (height - width) / 2f + inset
        canvas.drawRoundRect(inset, y, width - inset, height - y, inset, inset, fabric)
    }
}

/** The neckline and chest only, large enough to compare muffler patterns. */
private class NeckView(context: Context, private val spec: PersonSpec) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Portrait rows 310..560 fill the view; PersonComposer centres 1036 rows in the height it gets.
        val scale = height / 250f
        canvas.clipRect(0, 0, width, height)
        PersonComposer.draw(canvas, context, spec, width / 2f - 300f * scale, -316f * scale, 600f * scale, 1036f * scale)
    }
}
