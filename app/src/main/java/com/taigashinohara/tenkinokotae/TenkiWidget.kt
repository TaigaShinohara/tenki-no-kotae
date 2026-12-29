package com.taigashinohara.tenkinokotae

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.widget.RemoteViews
import android.os.Bundle
import android.view.View
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Answers are derived from the same dated, per-city forecast used by the activity. */
object WidgetSnapshot {
    internal val tokyo = ZoneId.of("Asia/Tokyo")
    private val accentByRank = intArrayOf(
        0xFFFFA183.toInt(), 0xFFFFAB7A.toInt(), 0xFFDEC978.toInt(), 0xFF93D18D.toInt(),
        0xFF63C7D4.toInt(), 0xFF7CC7F0.toInt(), 0xFF8FB9F5.toInt()
    )

    data class Data(
        val city: String,
        val headline: String,
        val umbrella: String,
        val sunscreen: String,
        val clothing: String,
        val figure: PersonSpec?,
        val compactAnswers: String,
        val accentDark: Int,
        // v0.1.38: the sky the widget's face follows — the outing
        // hour’s weather code (-1 = unknown) and today's sunrise /
        // sunset in minutes.
        val weatherCode: Int = -1,
        val forecastHour: Int? = null,
        val sunriseMin: Int = 360,
        val sunsetMin: Int = 1080,
        val updatedAt: Long,
        val outingDate: LocalDate,
        val rainWindow: String = "",
        /** 傘の1行。要る日は降る時刻、要らない日は確かめた時間帯。 */
        val umbrellaAnswer: String = "",
        /** 帰りの冷えや足元など、出る前に足す備え。無い日は空。 */
        val careNote: String = "",
        val partial: Boolean = false,
        val finished: Boolean = false,
        val activeReturnHour: String? = null
    )

    internal fun load(ctx: Context, now: Long): Data? {
        val prefs = ForecastStore.preferences(ctx)
        val city = ForecastStore.city(prefs) ?: return null
        val (days, stored) = ForecastDaySelection(prefs).load(city, now, widget = true) ?: return null
        val local = Instant.ofEpochMilli(now).atZone(tokyo)
        val date = days.selected
        val hours = prefs.outingHours()
        // The same borrowed yesterday as Home, so the day-over-day state agrees with its headline.
        val comparison = ForecastStore.previousDay(prefs, city, local.toLocalDate(), now)
            ?.takeIf { stored.source == ForecastSource.BACKUP && stored.forecast.day(it.date) == null }
            ?.let { Forecast(stored.forecast.days + it) } ?: stored.forecast
        val advice = outingAdvice(comparison, date, hours, prefs.getInt("feel", 0),
            comparisonBase(date, local.toLocalDate()), local.toLocalDateTime())
        if (advice.hours.isEmpty()) return null
        val disc = stored.forecast.discHour(date, hours, local.toLocalDateTime())
        val sky = stored.forecast.day(local.toLocalDate().toString())
        fun minutes(iso: String?, fallback: Int): Int =
            iso?.substringAfter("T", "")?.take(5)?.let { runCatching {
                java.time.LocalTime.parse(it).toSecondOfDay() / 60
            }.getOrNull() } ?: fallback
        val rainWindow = advice.decisionWindow
        val outfit = advice.clothing
        val compactClothing = outfit?.let {
            listOf("半袖Tシャツ", "半袖・薄手の長袖", "長袖＋羽織り", "薄手ニット＋上着",
                "ニット＋コート", "冬コート＋マフラー", "ダウン＋防寒小物")[it.rank]
        } ?: "予報不足"
        val clothingAnswer = if (advice.clothingPartial) "服の目安　$compactClothing" else "服　$compactClothing"
        val rainAnswer = when (advice.umbrella?.level) {
            Rules.UmbrellaLevel.NEED -> "必要"
            Rules.UmbrellaLevel.FOLDING -> "折りたたみ"
            Rules.UmbrellaLevel.NONE -> "不要"
            null -> "予報不足"
        }
        val timing = advice.umbrella?.takeIf { it.level != Rules.UmbrellaLevel.NONE }?.note.orEmpty()
        val folding = advice.umbrella?.level == Rules.UmbrellaLevel.FOLDING
        val umbrellaName = if (advice.snow) "傘" else "雨傘"
        val shortTiming = timing.replace("ごろ", "")
        val compactRain = "${if (folding) "折り傘" else umbrellaName} $shortTiming"
            .takeIf { timing.isNotEmpty() && it.length <= COMPACT_RAIN_MAX } ?: "雨傘 $rainWindow $rainAnswer"
        val sunscreen = advice.sunscreen?.title?.removePrefix("日焼け止めは")
            ?.removePrefix("日焼け止め")?.replace(" ＋ ", "＋") ?: "予報不足"
        val compactSun = if ((advice.uvMax ?: 0.0) >= PersonFigure.PARASOL_UV) {
            "日焼け止め＋帽子か日傘"
        } else {
            "日焼け止め　$sunscreen"
        }
        val pressure = stored.forecast.displayDay(date, hours)?.let { Rules.pressure(it, prefs.getInt("sens", 1)) }
        val figure = advice.moodSpec(pressure)
        val answer = pressure?.let {
            val dayWord = when {
                date > local.toLocalDate() -> "明日"
                date == local.toLocalDate() -> "今日"
                else -> "昨夜から"
            }
            advice.headline(it, figure, comparisonBase(date, local.toLocalDate()), dayWord)
        }
        return Data(
            city = city.name, outingDate = date,
            headline = answer?.big ?: "服装は予報不足",
            umbrella = rainAnswer, rainWindow = rainWindow,
            umbrellaAnswer = if (timing.isEmpty()) "雨傘 $rainWindow：$rainAnswer"
                else "${if (folding) "折りたたみ傘" else umbrellaName}　$timing",
            careNote = advice.layerNote ?: advice.weatherNote.orEmpty(),
            sunscreen = sunscreen, clothing = clothingAnswer,
            figure = figure,
            compactAnswers = listOf(
                // 目安であることは、取得時刻の横の「一部予報」が伝える。
                "服　$compactClothing",
                compactRain,
                compactSun
            ).joinToString("\n"),
            accentDark = outfit?.let { accentByRank[it.rank] } ?: Color.rgb(0xF5, 0xF1, 0xEA),
            partial = advice.coverageNote != null, finished = advice.finished,
            activeReturnHour = advice.returnHourLabel.takeIf { advice.remainingTrip },
            weatherCode = disc?.discCode() ?: -1, forecastHour = disc?.hour,
            sunriseMin = minutes(sky?.sunrise, 360), sunsetMin = minutes(sky?.sunset, 1080),
            updatedAt = stored.fetchedAt
        )
    }

    /** 最小のウィジェットで折り返さない、傘の行の長さ。 */
    private const val COMPACT_RAIN_MAX = 14
}

/** The four widget faces (v0.1.38): day phase x wet group. */
enum class WidgetFace { DAY, DAY_WET, NIGHT, NIGHT_WET }

class TenkiWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        WidgetRefreshWorker.schedule(context)
        WidgetRefreshWorker.refresh(context)
    }

    override fun onDisabled(context: Context) {
        WidgetRefreshWorker.cancel(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle
    ) {
        renderAll(context, manager, intArrayOf(id))
    }

    override fun onUpdate(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray
    ) {
        // Also enroll widgets already placed before the scheduling feature was installed.
        WidgetRefreshWorker.schedule(context)
        val snapshot = renderAll(context, appWidgetManager, appWidgetIds)
        if (snapshot == null || System.currentTimeMillis() - snapshot.updatedAt >= ForecastStore.REFRESH_MS) {
            WidgetRefreshWorker.refresh(context)
        }
    }

    companion object {

        private val WIDGET_INK = Color.rgb(0xF5, 0xF1, 0xEA)
        private val WIDGET_CITY_NIGHT = Color.rgb(0xB9, 0xC4, 0xCE)
        private val WIDGET_UPDATED_NIGHT = Color.rgb(0xC7, 0xD2, 0xDE)
        private val WIDGET_INK_DAY = Color.rgb(0x1E, 0x2C, 0x5F)
        private val WIDGET_SUB_DAY = Color.rgb(0x2E, 0x3C, 0x72)

        /** Refresh installed widgets after a weather or dress-up change. */
        fun requestUpdate(context: Context, now: Long = System.currentTimeMillis()) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(
                ComponentName(context, TenkiWidgetProvider::class.java)
            )
            renderAll(context, mgr, ids, now)
        }

        @Synchronized
        private fun renderAll(
            context: Context, mgr: AppWidgetManager, ids: IntArray, now: Long = System.currentTimeMillis()
        ): WidgetSnapshot.Data? {
            if (ids.isEmpty()) return null
            val data = WidgetSnapshot.load(context, now)
            val local = Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo)
            for (id in ids) updateOne(context, mgr, id, data, local)
            return data
        }

        /**
         * Which face the snapshot's sky asks for: the phase comes
         * from the snapshot's sunrise / sunset against the current
         * time in Asia/Tokyo (the app's timezone), the wet flag from
         * the weather group of the snapshot's outing-hour code —
         * the same [skyGroupForCode] mapping the app palette uses.
         * Rain / snow / thunder / fog are wet; cloudy still reads
         * as sky on the day face, so it stays with the clear faces.
         */
        fun faceFor(data: WidgetSnapshot.Data, nowMin: Int): WidgetFace {
            val wet = when (skyGroupForCode(data.weatherCode)) {
                SkyGroup.RAIN, SkyGroup.SNOW, SkyGroup.THUNDER, SkyGroup.FOG -> true
                else -> false
            }
            val day = nowMin >= data.sunriseMin && nowMin < data.sunsetMin
            return when {
                day && wet -> WidgetFace.DAY_WET
                day -> WidgetFace.DAY
                wet -> WidgetFace.NIGHT_WET
                else -> WidgetFace.NIGHT
            }
        }

        private fun outingLabel(departure: LocalDate, today: LocalDate, activeReturnHour: String? = null): String {
            val afterMidnight = departure < today
            val day = if (afterMidnight) today else departure
            val date = day.format(DateTimeFormatter.ofPattern("M/d", Locale.JAPAN))
            return when {
                departure > today -> "明日 ${date}の外出"
                activeReturnHour != null -> "$date ${activeReturnHour}帰宅"
                afterMidnight -> "${date}の帰宅まで"
                else -> "${date}の外出"
            }
        }

        private fun updateOne(
            context: Context, mgr: AppWidgetManager, id: Int, data: WidgetSnapshot.Data?, local: java.time.ZonedDateTime
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_tenki)
            if (data == null) {
                val prefs = ForecastStore.preferences(context)
                val date = ForecastTarget.widget(prefs, local.toInstant().toEpochMilli()).widgetDate
                val city = ForecastStore.city(prefs)
                // A launcher can reapply this layout to a previous day or compact face.
                val padding = (8 * context.resources.displayMetrics.density).toInt()
                views.setViewPadding(R.id.widget_root, padding, padding, padding, padding)
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_bg)
                views.setTextColor(R.id.widget_city, WIDGET_CITY_NIGHT)
                views.setTextColor(R.id.widget_answers, WIDGET_INK)
                views.setTextColor(R.id.widget_updated, WIDGET_UPDATED_NIGHT)
                views.setViewVisibility(R.id.widget_city, if (city == null) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_updated, View.GONE)
                views.setTextViewText(R.id.widget_city, city?.let { "${it.name}　${outingLabel(date, local.toLocalDate())}" }.orEmpty())
                views.setViewVisibility(R.id.widget_headline, View.VISIBLE)
                views.setTextViewText(R.id.widget_headline, if (city == null) "地域を選んでください" else "外出の予報を取得できていません")
                views.setTextViewText(R.id.widget_answers, if (city == null) "タップして選ぶ" else "タップして天気を確認")
                views.setTextViewText(R.id.widget_updated, "")
                views.setTextColor(R.id.widget_headline, WIDGET_INK)
                views.setViewVisibility(R.id.widget_person, View.GONE)
                views.setViewVisibility(R.id.widget_parasol_caption, View.GONE)
            } else {
                // v0.1.38: the face follows the snapshot's sky, and
                // every text color is set explicitly per face (the
                // layout XML carries the night face's colors as its
                // defaults). All four faces were contrast-scanned
                // per zone (docs/FEATURE_v0.1.38.md).
                val options = mgr.getAppWidgetOptions(id)
                val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                    else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                    else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                val scale = context.resources.configuration.fontScale
                val compact = (width > 0 && width < 250 * scale) || (height > 0 && height < 154 * scale)
                // A three-cell phone widget can fit the figure beside the short answers.
                val showFigure = !compact || (width >= 215 * scale && height >= 140 * scale)
                val density = context.resources.displayMetrics.density
                val side = (8 * density).toInt()
                val vertical = if (compact) (3 * density).toInt() else side
                views.setViewPadding(R.id.widget_root, side, vertical, side, vertical)
                val face = faceFor(data, local.toLocalTime().toSecondOfDay() / 60)
                val dayFace = face == WidgetFace.DAY || face == WidgetFace.DAY_WET
                views.setInt(
                    R.id.widget_root, "setBackgroundResource",
                    when (face) {
                        WidgetFace.DAY -> R.drawable.widget_bg_day
                        WidgetFace.DAY_WET -> R.drawable.widget_bg_day_wet
                        WidgetFace.NIGHT -> R.drawable.widget_bg
                        WidgetFace.NIGHT_WET -> R.drawable.widget_bg_night_wet
                    }
                )
                views.setTextColor(
                    R.id.widget_city,
                    if (dayFace) WIDGET_SUB_DAY else WIDGET_CITY_NIGHT
                )
                views.setTextColor(
                    R.id.widget_answers,
                    if (dayFace) WIDGET_INK_DAY else WIDGET_INK
                )
                views.setTextColor(
                    R.id.widget_updated,
                    if (dayFace) WIDGET_SUB_DAY else WIDGET_UPDATED_NIGHT
                )
                val outing = outingLabel(data.outingDate, local.toLocalDate(), data.activeReturnHour)
                views.setViewVisibility(R.id.widget_city, View.VISIBLE)
                views.setViewVisibility(R.id.widget_updated, View.VISIBLE)
                views.setTextViewText(R.id.widget_city, "${data.city}　$outing" + if (data.finished) "（終了）" else "")
                views.setViewVisibility(R.id.widget_headline, if (compact) View.GONE else View.VISIBLE)
                views.setTextViewText(R.id.widget_headline, data.headline)
                // The day's color headlines only the night faces:
                // its light variants top out at 4.04:1 on the day
                // sky's top stop (scan in docs/FEATURE_v0.1.38.md),
                // so the day faces headline in ink navy instead.
                views.setTextColor(
                    R.id.widget_headline,
                    if (dayFace) WIDGET_INK_DAY else data.accentDark
                )
                // 備えの1行は、人物の横で折り返さない幅があるときだけ足す。
                val care = data.careNote.takeIf { it.isNotEmpty() && width >= 300 * scale }?.let { "\n$it" }.orEmpty()
                views.setTextViewText(
                    R.id.widget_answers,
                    if (compact) data.compactAnswers
                    else "${data.clothing}\n${data.umbrellaAnswer}\n日焼け止め：${data.sunscreen}$care"
                )
                val time = DateTimeFormatter.ofPattern("M/d H:mm", Locale.JAPAN)
                    .withZone(WidgetSnapshot.tokyo).format(Instant.ofEpochMilli(data.updatedAt))
                views.setTextViewText(R.id.widget_updated, "$time 取得" + if (data.partial) "・一部予報" else "")
                views.setViewVisibility(R.id.widget_person,
                    if (showFigure && data.figure != null) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_parasol_caption,
                    if (showFigure && data.figure?.held == PersonHeld.PARASOL) View.VISIBLE else View.GONE)
                views.setTextColor(R.id.widget_parasol_caption, if (dayFace) WIDGET_INK_DAY else WIDGET_INK)
                if (showFigure) data.figure?.let { figure ->
                    val description = when (figure.held) {
                        PersonHeld.OPEN -> "雨傘をさした外出の服装"
                        PersonHeld.FOLDED -> "折りたたみの雨傘を持った外出の服装"
                        PersonHeld.PARASOL -> "日差し対策で日傘をさした外出の服装"
                        PersonHeld.NONE -> "外出の服装"
                    }
                    val mood = figure.mood.description
                    val group = data.weatherCode.takeIf { it >= 0 }?.let(::skyGroupForCode)
                    val skyLabel = if (group != null && data.forecastHour != null)
                        "${data.forecastHour}時の天気、${weatherWordForCode(data.weatherCode)}" else ""
                    views.setContentDescription(R.id.widget_person,
                        listOf(description, mood, skyLabel).filter { it.isNotEmpty() }.joinToString("、"))
                    val color = Himekuri.discColor(group, data.outingDate.monthValue, 0f, if (dayFace) 0f else 1f)
                    views.setImageViewBitmap(R.id.widget_person, personBitmap(context, figure, color))
                }
            }
            val outingDate = data?.outingDate?.toString()
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (outingDate == null) action = MainActivity.ACTION_REFRESH_WIDGET
                else putExtra(MainActivity.EXTRA_OUTING_DATE, outingDate)
            }
            val pending = PendingIntent.getActivity(
                context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            mgr.updateAppWidget(id, views)
        }

        /**
         * RemoteViews cannot host the custom PersonView, so the same
         * [PersonComposer] routine renders into a Bitmap instead —
         * one composition, two hosts, never a second implementation.
         */
        private fun personBitmap(context: Context, spec: PersonSpec, color: Int): Bitmap {
            val bmp = Bitmap.createBitmap(192, 384, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val disc = Himekuri.disc(color)
            disc.setBounds(0, 74, 192, 266)
            disc.draw(canvas)
            PersonComposer.draw(canvas, context, DressUp.load(context).wear(spec), 0f, 0f, 192f, 384f)
            return bmp
        }
    }
}
