package com.taigashinohara.tenkinokotae

import android.app.Activity
import android.content.res.Configuration
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.net.HttpURLConnection
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Presentation follows docs/ART_DIRECTION.md (確定 2026-11-18) and the
 * Simple Glass skill (v0.1.4 で正本どおりに実装、v0.1.5 で再照合):
 * - Accent is "その日の色" — one color per day, chosen by today's daytime
 *   average apparent temperature. Used only for the conclusion, card chips /
 *   labels, the selected tab and the primary button. (Color roles are
 *   ART_DIRECTION's domain and are NOT changed by the glass pass.)
 * - Base = 標準の土台: 3-point same-hue gradient + 3 lights of the day's
 *   tint drawn as radial gradients whose edges fully dissolve (plain Views
 *   have no backdrop blur; the lights' blur is substituted this way, and
 *   the reading glass keeps the density that separates it from the
 *   background color alone, per the skill's no-backdrop-filter rule).
 * - Surfaces = 色付きガラス (v0.1.6): the reading glass carries the day's
 *   tint itself instead of white alpha — on a dark base, white 19→13%
 *   rendered as colorless grey slabs on the real device (user feedback),
 *   so the face is now the day's tint at high alpha (light: tint lightened
 *   30% @82% → tint @73%; dark: tint lightened 10% @69% → tint @59%),
 *   with the same specular edge: a 1dp ring whose gradient runs top white
 *   75%→bottom 15% (dark 38%→6%). Small text sits on solid tint only.
 *   The skill sanctions colored faces ("色付きの面はブランド色の淡色を
 *   そのまま使い、透過で馴染ませる"); the contrast gates were re-scanned
 *   for the colored faces (see ART_DIRECTION.md §3 v0.1.6 追記).
 * - Type scale: 34 (conclusion) / 20 (heading) / 16 (body) / 14 (card sub) /
 *   13 (aux). Spacing scale: 4/8/12/16/24/32. Touch targets >= 48dp.
 * - v0.1.7 (minimal-information pass, docs/INFO_REVIEW_v0.1.7.md): only
 *   the amount and placement of information changed — constant texts
 *   (dates, "今日") removed, duplicated screen titles removed, hourly
 *   columns cut to the ones the answers use, error text down to one
 *   sentence, and Home stages its elements in on fresh data. Colors,
 *   glass surfaces and all Rules output are unchanged.
 * - v0.1.8 (minimal-information pass 2, docs/INFO_REVIEW_v0.1.8.md):
 *   the user asked for bold changes ("がんがんかえていいよ") after
 *   seeing v0.1.7 on a real device. Detail stops *listing* numbers:
 *   the always-visible layer is now figures (hero 体感 + 最高/最低/UV)
 *   and shapes (a 体感温度 line + rain bars chart, a pressure
 *   sparkline), and the full numeric record — summary rows and the
 *   hourly table, now with aligned columns — folds away under
 *   "くわしい数値". Settings drops radio buttons: 体感/感度 become
 *   segmented controls (the tab-bar pattern) and 地点 becomes a chip
 *   grid; descriptions shrink to one short line each. Home is
 *   unchanged (already at its floor; see the review doc).
 * - v0.1.9 (生きている空 + アイコン体系, docs/REVIEW_v0.1.9.md): the
 *   user's instruction — "背景で天気と時間が分かるようにアニメー
 *   ションさせて。アイコンや図形をふんだんに使って". The static
 *   BaseBackground is replaced by SkyView: the sky of the selected
 *   place right now (phase gradient from sunrise/sunset, sun/moon
 *   arc, clouds, rain, snow, fog, stars), driven only by data the
 *   app already fetched. The day's tint keeps its roles (glass,
 *   chips, conclusion, ambient glow). Every sky state was re-scanned
 *   for the text contrast gates before a single color was chosen.
 *   Line icons (Icons.kt, one stroke style, drawn in code) now lead
 *   each action card, the evening/tomorrow lines, and the Detail /
 *   Settings headings — pictures first, the Rules sentences stay.
 * - v0.1.10 (visual-calm pass, docs/INFO_REVIEW_v0.1.10.md): the same
 *   minimal-information skill, aimed at *visual* readability rather
 *   than text count. The sky stays but competes less (SkyView), the
 *   card icons align to the top of the main line so the left column
 *   keeps one rhythm down the stack, the fold header returns to the
 *   radius / spacing tokens, the Detail stat icons grow to the small-
 *   icon family size, and the Detail pressure heading follows the
 *   same level as Home's pressure card. Logic and Rules text are
 *   again untouched.
 * - v0.1.11 (bug-fix pass, docs/FIX_v0.1.11.md): the strict review's
 *   重大1件＋中・確実7件. Partial days stop pretending to be full
 *   days (Rules judges only the hours that exist; the 前日比 compares
 *   matched hours; Detail labels a remaining-hours average and a
 *   partial-day 最高/最低 as what they are), pressure drops are
 *   measured between real hours and can be *unmeasured*, loads are
 *   generation-guarded, rotation / theme flips no longer recreate
 *   the activity, the all-failed path is time-budgeted, and the
 *   Detail fold keeps the scroll position.
 * - v0.1.12 (fetch-hardening pass, docs/FIX_v0.1.12.md): the fetch
 *   review's six 中・確実 items. Response bodies are size-capped,
 *   superseded generations have their live connections disconnected
 *   (and retry hammering is guarded), a fresh cache shows instantly
 *   and refreshes behind itself, one attempt's connect+read timeouts
 *   now sum inside the remaining budget, 408/429 retry with
 *   Retry-After honored, and a slow primary is hedged by the backup
 *   in parallel (first success shows; the primary still wins last).
 * - v0.1.13 (editorial Home, docs/LAYOUT_v0.1.13.md): Home drops its
 *   cards for the B5 pattern the user picked from generated mockups.
 *   The conclusion is set in display type (one block per sentence,
 *   auto-stepped size, a soft halo for contrast) directly on the
 *   living sky; the three answers become a row of bare chips at the
 *   bottom (icon + label + short answer); pressure / evening /
 *   tomorrow and the backup / stale notes are small lines under the
 *   chips. The root is fixed-height with a weighted spacer, so Home
 *   always fits one screen without scrolling. The full answer
 *   sentences (main + sub) moved to a 今日の答え card at the top of
 *   Detail. Rules / fetch are untouched.
 * - v0.1.14 (今日の人 + widget, docs/FEATURE_v0.1.14.md): the user
 *   asked for a human figure so the way to go out reads at a glance
 *   ("寒そうだったり、暖かそうだったり") and for a home-screen
 *   widget. A line-drawn person (PersonFigure.kt) now stands on Home
 *   wearing the day's clothing rank, holding the day's umbrella and
 *   a hat on strong-UV days; the variation is a pure function with
 *   its own tests. Home also saves a widget snapshot on every
 *   display, and TenkiWidgetProvider renders it (the person drawn
 *   into a Bitmap by the same routine) — the widget never fetches.
 * - v0.1.15 (real-device fix pass, docs/FIX_v0.1.15.md): the user's
 *   screenshot of v0.1.14 showed the person as a stick figure at the
 *   bottom right, the no-umbrella chip icon reading as a flower, and
 *   the down chip icon as a bag. PersonDrawer is redrawn around
 *   per-rank silhouettes with thicker strokes and a wrapped scarf;
 *   the person grows (148/128/112dp) and moves up to stand directly
 *   under the conclusion, as one cluster with it; the umbrella-none
 *   and down icons are redrawn and the bottle family widened in
 *   Icons.kt. The one-screen budget is re-added and still fits.
 * - v0.1.16 (person as generated assets, docs/FEATURE_v0.1.16.md):
 *   the user asked for the person as generated imagery (「人は画像
 *   にしよう。組み合わせて使えるように」). PersonDrawer (the line
 *   drawing) is deleted; PersonComposer lays a generated rank
 *   portrait under the day's props (open / folded umbrella, hat) at
 *   fixed anchors, in Home and the widget alike. PersonFigure.spec
 *   and its thresholds are unchanged; the shiver / sweat signs are
 *   baked into the portraits.
 * - v0.1.17 (real-device layout fixes, docs/FIX_v0.1.17.md): the
 *   user's v0.1.16 screenshot (night, rank 6) asked for two fixes.
 *   The person moves from the right end to the horizontal center of
 *   the screen. And the conclusion's display size is no longer
 *   guessed from character counts — it is fitted by measuring the
 *   sentences (fitConclusion), so the conclusion lands on two lines
 *   (one sentence per line, one shared size) instead of wrapping
 *   mid-word into four.
 * - v0.1.18 (vertical balance, docs/FIX_v0.1.18.md): the user's
 *   v0.1.17 screenshot showed the conclusion + person hugging the
 *   top of the screen with a quarter of it empty below the person
 *   ("調整して"). The person is no longer a fixed step by screen
 *   height: PersonFigure.heightDp sizes it from the room the day's
 *   fixed parts leave in the column (60% of the leftover, clamped
 *   to 150..230dp), and the single weighted spacer under the person
 *   becomes two — one above, one below — so the leftover splits
 *   evenly and the figure floats at the center of the gap between
 *   the conclusion and the chips.
 * - v0.1.36 (night mode, docs/FEATURE_v0.1.36.md): the user asked
 *   that opening the app at night show tomorrow ("夜見たときは明日
 *   の天気を見れるように"). From Rules.NIGHT_SWITCH_HOUR (19:00)
 *   Home's main display — conclusion, the three answers, the α
 *   line, the person — is generated from tomorrow, compared
 *   against today; a dated 「明日 M/d（曜）」 label and a one-tap
 *   「今日を見る」 in the header keep the days unmistakable, and
 *   tonight survives as one small line. With no tomorrow data,
 *   Home stays on today and says why. Detail gains a dated
 *   明日の要点 card. The sky and the widget stay on today.
 * - v0.1.37 (concept-A redesign, docs/FEATURE_v0.1.37.md): the user
 *   picked design concept A （そらグラデーション) from a board of
 *   twelve and the whole app was re-skinned to it. The sky is now a
 *   fixed sky palette (pale blue -> warm peach horizon in light
 *   mode, deep sky navy in dark) instead of the day's tint; text is
 *   deep sky navy (light) / pale sky (dark) set directly on the
 *   sky; the glass is the skill's white reading glass again (light
 *   62->54% / dark 19->13%) — the v0.1.6 colored glass retires
 *   together with the tinted sky it was tuned for. Home's three
 *   answers are frosted-glass cards again (the B5 stack itself is
 *   unchanged), and the tab bar floats as a rounded glass pill
 *   with icon-led tabs, the selected tab a solid navy pill. The
 *   day's color survives only as the widget headline's color.
 *   Every text pair was re-scanned against the new grounds
 *   (weakest: sub on the light night sky top, 4.58:1).
 * - v0.1.38 (the sky follows the weather, docs/FEATURE_v0.1.38.md):
 *   at the user's request — "keep this mood, but let it change
 *   with the weather and the time" — the fixed palette now takes
 *   a weather cast on top of the phase mixes: seven groups
 *   (clear / partly / cloudy / rain / snow / thunder / fog, from
 *   the current hour's weather code, shared with the widget via
 *   SkyView's skyGroupForCode) pull each stop toward a scanned
 *   anchor, and the conclusion's glow thins as the cast deepens.
 *   A clear sky renders exactly as v0.1.37. The widget's face
 *   follows too (day / wet-day / night / wet-night variants).
 *   Re-scanned: no group falls below the clear-sky baseline on
 *   any text pair (docs/FEATURE_v0.1.38.md).
 * - v0.1.39 (the sky breathes, docs/FEATURE_v0.1.39.md): the user
 *   asked for the weather itself to animate — "リアルでヌルヌル
 *   動く雨や、日差し". The frame loop now runs at the display's
 *   vsync (the ~30 fps cap is gone), every particle position is a
 *   pure function of SkyView's animation clock, the sun/moon glow
 *   breathes, stars twinkle on slow swells, rain fades at the top
 *   and the ground — and Settings gains 空の動き， the user's own
 *   off switch next to the system's reduced-motion fallback. All
 *   animation modulations only dim from the scanned static values,
 *   so the v0.1.38 contrast guarantees hold for every frame.
 * - v0.1.40 (snow means snow only, docs/FIX_v0.1.40.md): the
 *   precipitation fallback in skyWeather no longer lights the
 *   rain layer on snow hours — snowy hours carry precipitation,
 *   so streaks were drawn over the snowflakes.
 * - v0.1.41 (the scene is the sky's own, docs/FEATURE_v0.1.41.md):
 *   the user's real-device screenshot (a dark-mode phone, 14:29,
 *   rain) showed the whole app in midnight navy, because the
 *   light/dark palette followed the device's uiMode. The user
 *   decided: 「空は時間と天気で決める」. The scene is now a
 *   continuous sceneDark (0 = light, 1 = dark) driven by dayness
 *   and the weather cast; the sky's stops, glow and particles
 *   blend by it across dawn / dusk, and the UI tokens (ink / sub /
 *   glass / accent / halo) follow the scene side, flipping once
 *   deep in the crossing where the re-scan shows both sides pass.
 *   uiMode is no longer read anywhere.
 * - v0.1.42 (one glass material for both scenes, docs/
 *   FEATURE_v0.1.42.md): the user's real-device follow-up to
 *   v0.1.41 — 「色が変わるのはいいけど、質感とかは揃えて」. The
 *   reading glass is now a single material: the same fill profile
 *   (alpha 158 -> 138) and the same specular ring on both sides,
 *   differing only in tint (white by day, the sky's mid navy
 *   #1B3350 by night). The chip faces and the ghost pressed veil
 *   use the same material step; the crossing thickening is one
 *   shared curve peaking at the token flip. Sky, tokens, logic
 *   and the widget are unchanged.
 * - v0.1.43 (pressure becomes the fourth answer, docs/
 *   FEATURE_v0.1.43.md): the user's word — 「気圧も天気や気温と
 *   同じくらいの重要度で表示するようにして」. Pressure leaves
 *   the α-frame small line (where it appeared only on unsettled
 *   days) and joins Home's answers as a fourth glass card: the
 *   cards are now a 2x2 grid of equal heights (clothing /
 *   umbrella / sunscreen / pressure). The card answers with the
 *   day's state word (急降下 / 下がり気味 / 少し下がり気味 /
 *   上がり気味 / 安定, Rules.PressureAdvice.state) every day —
 *   raw hPa stays on Detail, per the concept — and carries the
 *   体調のひとこと as a note line on the days the sensitivity
 *   setting surfaces it (the old α visibility gate, kept).
 *   Rules' thresholds and the sensitivity semantics are
 *   unchanged; the icon family grows PRESSURE_RISE /
 *   PRESSURE_STABLE. The grid's second row is paid for by the
 *   person's variable height, per the budget in
 *   homeFixedHeightDp.
 * - v0.1.44 (pressure advice also at the top; card text always
 *   fits, docs/FEATURE_v0.1.44.md): two follow-ups from the user.
 *   (1) 「画面上部にも気圧のアドバイスをして」 — on the days the
 *   pressure card carries its 体調のひとこと, the conclusion block
 *   also gains an icon-led advice line in the sentence form (the
 *   α-line's wording, Rules' title), under the gap note. Quiet
 *   days gain nothing at the top; the line's wrapped height joins
 *   homeFixedHeightDp like every other fixed part. (2) The card
 *   texts are now fitted by measurement (fitAnswerTextSize /
 *   fitNoteTextSize): one shared answer size, shrunk from 15sp
 *   toward a 12sp floor until every answer wraps to two lines,
 *   and the card line heights scale with the fitted size and the
 *   device font scale instead of sitting at a fixed 20dp — at a
 *   large system font size the v0.1.43 cards could outgrow their
 *   budgeted height and clip. Ellipsis stays on as a last-resort
 *   guard that the fitting makes unreachable in the tests. The
 *   same fixture exposed a standing budget bug: homeFixedHeightDp
 *   counted conclusion *entries*, so a sentence fitConclusion had
 *   broken at a phrase boundary was underpaid by one line and the
 *   stack's last small line sank behind the tab bar — it now
 *   counts rendered lines, and the header / small-line terms grow
 *   with the font scale like the card terms do.
 * - v0.1.46 (the day-before difference and the pressure become the
 *   two biggest texts, docs/FEATURE_v0.1.46.md): the user's word —
 *   「まずは昨日より暑いか寒いか。気圧は高いか低いか。を一番大きな
 *   テキスト表示してほしい」 — with an approved mock. The home
 *   hierarchy is rebuilt around two headlines: an intro line
 *   (「昨日より」) over the day-before difference at up to 62sp
 *   (Rules.diffHeadline splits diffWord's phrase into intro + big
 *   word; on days with no yesterday the intro is 「${dispWord}は」
 *   and the big word is Rules.feelWord), then the pressure as
 *   「気圧 低め／高め／安定」 at up to 46sp (PressureAdvice
 *   .headline) with its 体調のひとこと kept as the small line
 *   under it. The v0.1.44 sentence-form pressure advice line
 *   leaves the home (its full text stays on Detail); the pressure
 *   card retires into the headline, and the bottom row is the
 *   mock's three cards — clothing (icon + title, moved out of the
 *   old headline), umbrella, sunscreen. Both headlines are fitted
 *   by the same measurement discipline as the cards (fitHeadline),
 *   and the card line counts are now taken from a real layout
 *   (renderedLines: StaticLayout with the views' own break
 *   strategy, phrase word style and Japanese locale — the raw
 *   width count underpaid the sunscreen answer's phrase-broken
 *   third line and the note-day stack overflowed by ~18dp,
 *   measured in the v0.1.46 diagnostics).
 * - v0.1.47 (the detail screen grows an ordinary weather face,
 *   docs/FEATURE_v0.1.47.md): the user's word — the numbers screen
 *   should feel like a normal weather app, with icons and hourly
 *   information; as it stood it was hard to read. Detail now leads
 *   with an hourly strip from now (time / weather icon / temp /
 *   precipitation per hour, through tomorrow), a daily list (one
 *   row per day the fetch holds — the primary fetch grew to
 *   forecast_days=7), the precipitation chart as its own card and
 *   the pressure card; this app's own reading (outing feel, the
 *   full numeric table) folds into くわしく underneath. The sky
 *   and glass are unchanged; the new weather icons join Icons.kt
 *   in the same line style, mapped from the shared SkyGroup table.
 * Logic (Rules / WeatherApi / MetApi) is untouched by the design pass.
 */
class MainActivity : Activity() {

    // ---------- design tokens (ART_DIRECTION.md) ----------

    // Keep the daylight rule for both the paper and the forecast disc, independent of uiMode.
    private var sceneSunriseMin = 360
    private var sceneSunsetMin = 1080

    /** The scene's darkness at a moment: 0 = light scene, 1 = dark. */
    private fun sceneDarkAt(nowMin: Float, sunriseMin: Int, sunsetMin: Int): Float =
        1f - smoothstepF(0.10f, 0.55f, daynessAt(nowMin, sunriseMin, sunsetMin))

    private val sceneDarkNow: Float
        get() = sceneDarkAt(nowMinutesFloat(), sceneSunriseMin, sceneSunsetMin)

    /** The token side of the scene: which palette the UI is baked with. */
    private val isDark: Boolean
        get() = sceneDarkNow >= 0.90f

    private val ink: Int get() = if (isDark) rgb(0xED, 0xF3, 0xFB) else rgb(0x1E, 0x2C, 0x5F)
    private val sub: Int get() = if (isDark) rgb(0xC9, 0xD9, 0xEC) else rgb(0x2E, 0x3C, 0x72)
    private val paper: Int get() = if (isDark) Himekuri.NIGHT else Himekuri.PAPER
    private val accent: Int get() = if (isDark) Himekuri.PAPER else ink
    private val vermilion: Int get() = if (isDark) 0xFFFFAC92.toInt() else Himekuri.SEAL

    /** Fixed sky blue for the Detail chart's area fill (was the day's tint). */
    private val skyTint: Int get() = rgb(0x7F, 0xA8, 0xE0)

    /** Text color on an accent fill: dark accents take white, light (dark-mode) accents take ink. */
    private fun onAccent(accent: Int): Int {
        fun lin(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        val lum = 0.2126 * lin(Color.red(accent)) + 0.7152 * lin(Color.green(accent)) +
            0.0722 * lin(Color.blue(accent))
        return if (lum > 0.35) rgb(0x1E, 0x2C, 0x5F) else Color.WHITE
    }

    private fun rgb(r: Int, g: Int, b: Int): Int = Color.rgb(r, g, b)
    private fun argb(a: Int, r: Int, g: Int, b: Int): Int = Color.argb(a, r, g, b)

    private fun mix(c: Int, other: Int, ratio: Float): Int {
        val r = (Color.red(c) + (Color.red(other) - Color.red(c)) * ratio).toInt()
        val g = (Color.green(c) + (Color.green(other) - Color.green(c)) * ratio).toInt()
        val b = (Color.blue(c) + (Color.blue(other) - Color.blue(c)) * ratio).toInt()
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(c: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))

    private fun rule(color: Int = ink, bottom: Boolean = false, weight: Int = 1): Drawable {
        val line = GradientDrawable().apply {
            setColor(color)
            setSize(-1, dp(weight))
        }
        return LayerDrawable(arrayOf(line)).apply {
            setLayerGravity(0, Gravity.FILL_HORIZONTAL or if (bottom) Gravity.BOTTOM else Gravity.TOP)
        }
    }

    private fun solidBgStates(accent: Int, radiusDp: Int): StateListDrawable {
        fun face(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), face(mix(accent, paper, 0.2f)))
            addState(intArrayOf(android.R.attr.state_focused), face(accent).apply { setStroke(dp(2), vermilion) })
            addState(intArrayOf(), face(accent))
        }
    }

    private fun ghostBg(radiusDp: Int): StateListDrawable {
        val highlight = GradientDrawable().apply {
            setColor(withAlpha(ink, 32))
            cornerRadius = dp(radiusDp).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), highlight)
            addState(intArrayOf(android.R.attr.state_focused), highlight)
            addState(intArrayOf(), GradientDrawable().apply { setColor(Color.TRANSPARENT) })
        }
    }

    private fun smoothstepF(a: Float, b: Float, x: Float): Float {
        val u = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    /** 0 at night, 1 in full day; ramps across sunrise / sunset. */
    private fun daynessAt(nowMin: Float, sunriseMin: Int, sunsetMin: Int): Float {
        val up = smoothstepF(sunriseMin - 40f, sunriseMin + 50f, nowMin)
        val down = 1f - smoothstepF(sunsetMin - 50f, sunsetMin + 40f, nowMin)
        return up * down
    }

    /** Dawn / dusk warmth: gaussian bumps (width 60 min) at sunrise+15 and sunset-15. */
    private fun warmAt(nowMin: Float, sunriseMin: Int, sunsetMin: Int): Float {
        fun g(c: Float): Float {
            val dd = (nowMin - c) / 60f
            return kotlin.math.exp(-(dd * dd).toDouble()).toFloat()
        }
        return maxOf(g(sunriseMin + 15f), g(sunsetMin - 15f)).coerceIn(0f, 1f)
    }

    /** "2026-11-19T06:35" -> minutes of day; fallback when the source has none. */
    private fun minutesOf(iso: String, fallback: Int): Int {
        if (iso.length < 16) return fallback
        val hh = iso.substring(11, 13).toIntOrNull() ?: return fallback
        val mm = iso.substring(14, 16).toIntOrNull() ?: return fallback
        return hh * 60 + mm
    }

    companion object {
        internal const val ACTION_REFRESH_WIDGET = "com.taigashinohara.tenkinokotae.REFRESH_WIDGET"
        internal const val EXTRA_OUTING_DATE = "com.taigashinohara.tenkinokotae.OUTING_DATE"

        /**
         * Test seam, the same pattern as SkyView.clockMillis: the
         * funnel through which the screen logic reads "now" (hour,
         * minutes, date). Production always runs with the default —
         * the real clock — so behaviour is unchanged; the screen
         * tests pin it because in this environment Robolectric's
         * clock controls (SystemClock / scheduler) do not reach
         * System.currentTimeMillis or LocalDate.now (measured; see
         * docs/FEATURE_v0.1.38.md and docs/FIX_TEST_CLOCK.md).
         * Cache stamps and freshness checks keep reading the real
         * clock directly: they are compared against real timestamps
         * and never displayed.
         */
        internal var nowMillis: () -> Long = System::currentTimeMillis

        internal var fetchForecast: (ForecastSource, City, () -> Boolean, (HttpURLConnection) -> Unit) -> String =
            { source, city, cancelled, register ->
                when (source) {
                    ForecastSource.PRIMARY -> WeatherApi.fetchText(city, cancelled, register)
                    ForecastSource.BACKUP -> MetApi.fetchText(city, cancelled, register)
                }
            }

        /**
         * Test seam (v0.1.51), the same pattern as [nowMillis]: the
         * factory for the on-device AI client behind Home's
         * 「今日のひとこと」. Production always builds the ML Kit
         * client; the screen tests substitute a fake so the AI line's
         * present / absent forms render deterministically without
         * AICore (docs/FEATURE_v0.1.51.md).
         */
        internal var aiClientFactory: () -> OnDeviceTextClient = { MlKitNanoClient() }

        /** Today in Asia/Tokyo, as read through the [nowMillis] seam. */
        private fun nowTokyo() = Instant.ofEpochMilli(nowMillis()).atZone(WidgetSnapshot.tokyo).toLocalDateTime()
        internal fun todayTokyo(): LocalDate = nowTokyo().toLocalDate()
    }

    private fun nowMinutesFloat(): Float {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tokyo")).apply {
            timeInMillis = nowMillis()
        }
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60f +
            cal.get(java.util.Calendar.MINUTE) + cal.get(java.util.Calendar.SECOND) / 60f
    }

    /** Current hour of day in Asia/Tokyo — the night-mode switch reads it. */
    private fun nowHourTokyo(): Int {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tokyo")).apply {
            timeInMillis = nowMillis()
        }
        return cal.get(java.util.Calendar.HOUR_OF_DAY)
    }

    private data class SkyWeather(
        val cloudiness: Float, val cloudDark: Float,
        val rainLevel: Int, val snow: Boolean, val fog: Boolean,
        val group: SkyGroup? = null
    )

    /**
     * Weather -> sky elements, from the selected forecast hour.
     * cloudiness drives how many clouds are awake, cloudDark how grey
     * they are, rainLevel 0..3 the streak density; snow / fog get
     * their own layers. WMO weather codes (Open-Meteo); the backup
     * source maps its symbols onto the same codes (MetApi), so one
     * table drives both. With no data the sky is time-only.
     * v0.1.38: the same row also names the palette group (via
     * [skyGroupForCode], shared with the widget).
     */
    private fun skyWeather(e: HourEntry?): SkyWeather {
        if (e == null) return SkyWeather(0f, 0f, 0, snow = false, fog = false)
        var cloud = 0.4f
        var dark = 0.15f
        var rain = 0
        var snow = false
        var fog = false
        when (e.weatherCode) {
            0 -> { cloud = 0.06f; dark = 0.0f }
            1 -> { cloud = 0.25f; dark = 0.05f }
            2 -> { cloud = 0.5f; dark = 0.15f }
            3 -> { cloud = 0.85f; dark = 0.35f }
            45, 48 -> { cloud = 0.7f; dark = 0.3f; fog = true }
            51, 53, 55, 56, 57 -> { cloud = 0.8f; dark = 0.45f; rain = 1 }
            61 -> { cloud = 0.85f; dark = 0.5f; rain = 1 }
            63 -> { cloud = 0.9f; dark = 0.6f; rain = 2 }
            65 -> { cloud = 0.95f; dark = 0.7f; rain = 3 }
            66, 67 -> { cloud = 0.9f; dark = 0.6f; rain = 2 }
            71, 73, 75, 77 -> { cloud = 0.85f; dark = 0.4f; snow = true }
            80 -> { cloud = 0.7f; dark = 0.4f; rain = 1 }
            81 -> { cloud = 0.8f; dark = 0.5f; rain = 2 }
            82 -> { cloud = 0.9f; dark = 0.65f; rain = 3 }
            85, 86 -> { cloud = 0.8f; dark = 0.4f; snow = true }
            95 -> { cloud = 0.95f; dark = 0.7f; rain = 2 }
            96, 99 -> { cloud = 1.0f; dark = 0.75f; rain = 3 }
        }
        // v0.1.40: the precipitation fallback must not fire on snow
        // hours — a snowy hour carries precipitation too, and lighting
        // rain=1 there drew rain streaks over the snow layer. Snow
        // codes mean snow only. (Fog 45/48 keeps the fallback on
        // purpose: foggy hours can genuinely rain. See FIX_v0.1.40.)
        if (!snow && rain == 0 && e.precip >= 0.1) rain = 1
        if (!snow && rain in 1..2 && e.precip >= 2.0) rain = 3
        val group = e.discCode().takeIf { it >= 0 }?.let(::skyGroupForCode)
        return SkyWeather(cloud, dark, rain, snow, fog, group)
    }

    private fun applyBackground() {
        val today = forecast?.day(todayStr())
        val sunriseMin = today?.let { minutesOf(it.sunrise, 360) } ?: 360
        val sunsetMin = today?.let { minutesOf(it.sunset, 1080) } ?: 1080
        // The scene tokens (isDark / sceneDarkNow) read these, so
        // they are stored before anything below touches a color.
        sceneSunriseMin = sunriseMin
        sceneSunsetMin = sunsetMin
        val now = nowMinutesFloat()
        val dayness = daynessAt(now, sunriseMin, sunsetMin)
        val warm = warmAt(now, sunriseMin, sunsetMin)
        // Keep the ambient light tied to the clock, and the precipitation tied to the selected outing.
        val observedAt = nowTokyo()
        val selected = forecast?.let { dates(it, observedAt).selected }
        val hour = selected?.let { forecast?.discHour(it, prefs.outingHours(), observedAt) }
        val w = skyWeather(hour)
        val sd = sceneDarkAt(now, sunriseMin, sunsetMin)
        skyView.skyState = SkyView.State(
            sd, warm,
            sunriseMin, sunsetMin, dayness,
            w.cloudiness, w.cloudDark, w.rainLevel, w.snow, w.fog, w.group,
            hour?.hour, (selected ?: observedAt.toLocalDate()).monthValue
        )
        if (appliedPaper != paper) {
            rootLayout.background = Himekuri.paperDrawable(resources, paper)
            appliedPaper = paper
        }
        window.statusBarColor = paper
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                if (isDark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                if (isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }

    // ---------- state ----------

    private var appliedPaper: Int? = null
    private lateinit var rootLayout: LinearLayout
    private lateinit var skyView: SkyView
    private lateinit var content: FrameLayout
    private lateinit var tabBar: LinearLayout
    /** One tab of the floating bar: its clickable row, mark, and label. */
    private class TabButton(
        val root: LinearLayout, val icon: IconView, val label: TextView
    )

    private lateinit var tabButtons: List<TabButton>
    private val prefs by lazy { ForecastStore.preferences(this) }

    // ---------- 端末AI (v0.1.51) ----------
    // The one AI surface: Home's 「今日のひとこと」 line and the
    // Settings section that prepares / tests the model. Everything
    // runs on this scope (cancelled in onDestroy); every failure
    // lands as "no line" on Home, never as an error screen.
    private val aiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val aiBackend by lazy {
        OnDeviceAiBackend(aiClientFactory(), SharedPrefsAiStore(prefs))
    }
    /** Invalidates a pending AI line when Home is rebuilt. */
    private var homeGen = 0
    /** Invalidates a pending AI explanation when Detail is rebuilt. */
    private var detailGen = 0
    /** Invalidates pending Settings AI updates when the screen is rebuilt. */
    private var settingsGen = 0

    private var forecast: Forecast? = null
    private var displayedDates: ForecastDates? = null
    private var forecastError: String? = null
    private var loading = false
    private var currentTab = 0
    private enum class SubScreen { NONE, PERSON_INTRO, PERSON_TEST, AREA }
    private var subScreen = SubScreen.NONE
    private var backCallbackRegistered = false
    private val backInvokedCallback: Any? by lazy {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedCallback { handleBackNavigation() }
        } else null
    }

    private fun shouldInterceptBack(): Boolean =
        if (subScreen == SubScreen.AREA) ForecastStore.city(prefs) != null
        else subScreen != SubScreen.NONE || currentTab != 0

    private fun updateBackCallback() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val cb = backInvokedCallback as? android.window.OnBackInvokedCallback ?: return
        val want = shouldInterceptBack()
        if (want && !backCallbackRegistered) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb
            )
            backCallbackRegistered = true
        } else if (!want && backCallbackRegistered) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
            backCallbackRegistered = false
        }
    }

    private fun handleBackNavigation(): Boolean = when {
        subScreen == SubScreen.PERSON_INTRO -> { showScreen(0); true }
        subScreen == SubScreen.PERSON_TEST -> { showScreen(2); true }
        // 初回の地域選びからは、戻る先が無いのでアプリを閉じる。
        subScreen == SubScreen.AREA && ForecastStore.city(prefs) != null -> { showScreen(currentTab); true }
        subScreen == SubScreen.AREA -> false
        currentTab != 0 -> { showScreen(0); true }
        else -> false
    }

    @Deprecated("Fallback for API < 33 and Robolectric onBackPressed tests")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!handleBackNavigation()) {
            super.onBackPressed()
        }
    }
    /** Keep the hourly disclosure open across screen rebuilds within the session. */
    private var detailExpanded = false
    /** Home and Detail share the selected departure date for this outing. */
    private val forecastSelection by lazy { ForecastDaySelection(prefs) }

    /**
     * 見た目テスト (v0.1.19) slot overrides: -1 is 自動 (the day's own
     * spec), anything else pins that slot by hand. Plain fields, never
     * persisted — leaving the screen discards them, and they never
     * reach Home or the widget.
     */
    private var testOutfit = -1 // 0..6 = rank
    private var testHead = -1 // 0 = なし, 1 = 帽子, 2 = ニット帽
    private var testHeld = -1 // 0 = なし, 1 = 傘, 2 = 折りたたみ, 3 = 日傘
    private var testNeck = -1 // 0 = なし, 1 = マフラー
    private var testSky = 0 // 0 = 現在, 1 = 昼, 2 = 夕方, 3 = 夜
    /** True while [forecast] comes from the backup source (MET Norway). */
    private var backupMode = false
    /** Yesterday borrowed from a cached Open-Meteo response (backup mode only). */
    private var backupYesterday: DayForecast? = null
    /**
     * True while the on-screen forecast is a cache entry whose
     * background refresh has failed (FETCH_REVIEW #3): Home then shows
     * a quiet "前回のデータを表示しています" note. Set only when the
     * refresh actually fails — while it is still running, the cache
     * shows without the note.
     */
    private var staleCache = false
    private var forecastFetchedAt = 0L
    private var lastAttemptAt = 0L
    private var resumed = false
    private var lastCalendarDate: LocalDate? = null
    private var lastOutingDate: LocalDate? = null
    private var lastForecastHour: Int? = null
    private var lastNight = false
    private val clockHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val checkTime = Runnable { checkForecastTime() }
    private val applySharedForecast = Runnable {
        if (resumed && !loadInFlight) {
            val previousTime = forecastFetchedAt
            val previousSource = backupMode
            val previousDays = displayedDates
            val area = ForecastStore.city(prefs) ?: return@Runnable
            val available = showCachedForecast(area)
            if (forecastFetchedAt != previousTime || backupMode != previousSource || displayedDates != previousDays) {
                if (!available) {
                    loadWeather()
                    return@Runnable
                }
                staleCache = false
                forecastError = null
                if (currentTab != 2) refreshScreen()
            }
        }
    }
    private val cacheListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val name = ForecastStore.city(prefs)?.name
        if (key == "cache_at_$name" || key == "metcache_at_$name") {
            clockHandler.removeCallbacks(applySharedForecast)
            clockHandler.post(applySharedForecast)
        }
    }
    /**
     * A load generation is still fetching (FETCH_REVIEW #2): plain
     * loadWeather calls (the error screen's retry button) are ignored
     * while one is in flight, so hammering retry cannot stack parallel
     * downloads onto the free APIs. A city change passes force and
     * supersedes the in-flight load instead. Set on the UI thread,
     * released inside the settling UI update; @Volatile because the
     * fetch threads read the generation state around it.
     */
    @Volatile private var loadInFlight = false
    /** Detail scroll position carried across a scene or clock rebuild. */
    private var detailScrollY = 0
    /** The Detail screen's ScrollView, while it is on screen. */
    private var detailScrollView: ScrollView? = null
    /**
     * The token side the current screen was baked with (v0.1.41).
     * The scene can cross its flip while the app sits in the
     * background (dusk falls); onResume compares and rebuilds so
     * the baked colors never lag the sky by a whole evening.
     */
    private var bakedSceneDark: Boolean? = null

    /** 選ばれた地域。選ぶ前の画面は [showAreaPicker] だけなので、ここへは来ない。 */
    private fun city(): City = checkNotNull(ForecastStore.city(prefs)) { "地域が選ばれていません" }
    private fun feelOffset(): Int = prefs.getInt("feel", 0)
    private fun sensitivity(): Int = prefs.getInt("sens", 1)

    /** 空の動き (v0.1.39): the app's own motion escape hatch, on unless the user turns it off. */
    private fun skyMotion(): Boolean = prefs.getBoolean("skymotion", true)

    /** Applies the 空の動き setting to the live sky at once (the settings toggle calls this). */
    private fun motionAllowed(): Boolean =
        skyMotion() && android.animation.ValueAnimator.areAnimatorsEnabled() &&
            getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode != true

    private fun applySkyMotion() {
        if (!::skyView.isInitialized) return
        skyView.motionEnabled = skyMotion()
        if (skyMotion()) skyView.startAnimation() else skyView.stopAnimation()
        skyView.invalidate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) selectWidgetOuting(intent)
        rootLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content = FrameLayout(this)
        rootLayout.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val stackedTabs = fontScale() >= 1.4f || resources.configuration.screenWidthDp / fontScale() < 265
        val tabWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(2), dp(12), dp(4))
        }
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = rule(withAlpha(ink, 100))
        }
        val names = listOf("ホーム", "予報", "設定")
        val tabIcons = listOf(IconKind.HOME, IconKind.CHART, IconKind.SLIDERS)
        tabButtons = names.mapIndexed { i, name ->
            val label = TextView(this).apply {
                text = name
                textSize = 14f
                gravity = Gravity.CENTER
                if (stackedTabs) setPadding(0, dp(2), 0, 0) else setPadding(dp(6), 0, 0, 0)
            }
            val icon = IconView(this, tabIcons[i], sub)
            val root = LinearLayout(this).apply {
                orientation = if (stackedTabs) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                if (stackedTabs) setPadding(dp(4), dp(4), dp(4), dp(4))
                contentDescription = name
                isClickable = true
                isFocusable = true
                setOnClickListener { showScreen(i) }
            }
            root.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))
            root.addView(label)
            TabButton(root, icon, label)
        }
        tabButtons.forEach { button ->
            tabBar.addView(button.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        tabWrap.addView(tabBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        rootLayout.addView(tabWrap)
        // The living sky sits behind everything, full-bleed (it also
        // paints behind the system bars); the UI column floats on it.
        skyView = SkyView(this)
        setContentView(rootLayout)
        // Edge-to-edge (enforced at targetSdk 35): keep content clear of
        // the system bars. The sky behind the root still draws
        // full-bleed behind the bars; only the children are inset. Without this the
        // header (city name) slid under the status bar and collided with
        // the clock on the real device (v0.1.6 fix).
        rootLayout.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom
            )
            insets
        }
        rootLayout.requestApplyInsets()
        applyBackground()

        loadWeather(reuseFresh = intent.action != ACTION_REFRESH_WIDGET)
    }

    private fun selectWidgetOuting(intent: Intent): Boolean {
        val displayed = intent.getStringExtra(EXTRA_OUTING_DATE) ?: return false
        val now = nowTokyo()
        val hours = prefs.outingHours()
        val active = hours.activeDate(now.toLocalDate(), now.toLocalTime())
        // 帰宅後のウィジェットは翌日の外出を見せている。
        val date = listOf(active, active.plusDays(1)).firstOrNull { it.toString() == displayed } ?: return false
        // Store the explicit choice in the same selection period as a tap on the day switch.
        forecastSelection.preferredDate(now.toLocalDate(), now.toLocalTime(), hours)
        forecastSelection.choose(date)
        return true
    }

    private var settingsDialog: android.app.Dialog? = null

    private fun trackSettingsDialog(dialog: android.app.Dialog, onClose: () -> Unit = {}) {
        settingsDialog = dialog
        dialog.setOnDismissListener {
            if (settingsDialog === dialog) {
                settingsDialog = null
                onClose()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_OUTING_DATE) || intent.action == ACTION_REFRESH_WIDGET) {
            settingsDialog?.dismiss()
        }
        if (ForecastStore.city(prefs) == null) return
        if (intent.hasExtra(EXTRA_OUTING_DATE)) {
            selectWidgetOuting(intent)
            val available = showCachedForecast(city())
            showScreen(0)
            if (!available) loadWeather()
        } else if (intent.action == ACTION_REFRESH_WIDGET) {
            showScreen(0)
            loadWeather()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (currentTab != 2 && subScreen == SubScreen.NONE && forecast != null) refreshScreen()
    }

    override fun onResume() {
        super.onResume()
        // The sky animates only while the app is in front of the user
        // (battery discipline, ART_DIRECTION §6); SkyView itself also
        // honors reduced-motion / battery-saver by staying a still
        // picture. Re-applying the background refreshes the phase for
        // the current time after a long background stay.
        resumed = true
        if (::skyView.isInitialized) {
            applyBackground()
            applySkyMotion()
            prefs.registerOnSharedPreferenceChangeListener(cacheListener)
            applySharedForecast.run()
            checkForecastTime()
        }
    }

    /** Re-evaluate the selected date at midnight, 19:00 and the end of an overnight outing. */
    private fun checkForecastTime() {
        if (!resumed || ForecastStore.city(prefs) == null) return
        val now = nowMillis()
        val local = Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo)
        val calendarDate = local.toLocalDate()
        val activeDate = prefs.outingHours().activeDate(calendarDate, local.toLocalTime())
        val night = local.hour >= Rules.NIGHT_SWITCH_HOUR
        val calendarChanged = lastCalendarDate != null && lastCalendarDate != calendarDate
        val boundary = lastCalendarDate != null && (activeDate != lastOutingDate || night != lastNight)
        val hourChanged = lastForecastHour != null && lastForecastHour != local.hour
        lastForecastHour = local.hour
        lastCalendarDate = calendarDate
        lastOutingDate = activeDate
        lastNight = night

        val expired = forecast != null && !ForecastStore.valid(forecastFetchedAt, now)
        val refreshDue = now - maxOf(forecastFetchedAt, lastAttemptAt) >= ForecastStore.REFRESH_MS
        applyBackground()
        val reload = (calendarChanged || expired || refreshDue) && !loadInFlight
        val lostCoverage = !reload && (boundary || hourChanged) && !showCachedForecast(city())
        if (reload || lostCoverage) {
            loadWeather()
        } else if (calendarChanged || boundary || (hourChanged && currentTab != 2) || bakedSceneDark?.let { it != isDark } == true) {
            refreshScreen(keepPosition = !boundary && !calendarChanged)
        }
        clockHandler.removeCallbacks(checkTime)
        val nextHour = local.withMinute(0).withSecond(0).withNano(0).plusHours(1)
        val deadlines = listOf(nextHour.toInstant().toEpochMilli() - nowMillis(),
            maxOf(forecastFetchedAt, lastAttemptAt) + ForecastStore.REFRESH_MS - now,
            forecastFetchedAt + ForecastStore.EXPIRY_MS - now)
        clockHandler.postDelayed(checkTime, deadlines.filter { it > 0 }.minOrNull() ?: 60_000L)
    }

    override fun onPause() {
        resumed = false
        prefs.unregisterOnSharedPreferenceChangeListener(cacheListener)
        clockHandler.removeCallbacks(applySharedForecast)
        clockHandler.removeCallbacks(checkTime)
        if (::skyView.isInitialized) skyView.stopAnimation()
        super.onPause()
    }

    override fun onDestroy() {
        settingsDialog?.dismiss()
        if (android.os.Build.VERSION.SDK_INT >= 33 && backCallbackRegistered) {
            (backInvokedCallback as? android.window.OnBackInvokedCallback)?.let {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it)
            }
            backCallbackRegistered = false
        }
        ++loadGeneration
        for (gen in liveConnections.keys.toList()) stopGeneration(gen)
        aiScope.cancel()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ---------- data loading ----------

    /**
     * Monotonic load generation (BUG_REVIEW #3): every loadWeather call
     * bumps it, and only the newest generation may write caches or touch
     * the UI. A slow fetch that finishes after the user has already
     * switched city (or hammered retry) discards its result instead of
     * overwriting the newer screen with a stale city.
     */
    @Volatile private var loadGeneration = 0

    /**
     * Live connections per load generation (FETCH_REVIEW #2): every
     * fetch attempt registers its HttpURLConnection here, and starting
     * a new generation disconnects the previous generations'
     * connections. That is what actually *stops* a superseded fetch
     * mid-flight — the generation check alone only discarded its
     * result after it had run to completion.
     */
    private val liveConnections =
        ConcurrentHashMap<Int, MutableSet<HttpURLConnection>>()

    private fun registerConnection(gen: Int, conn: HttpURLConnection) {
        if (gen != loadGeneration) {
            // Registered after its generation was already superseded:
            // stop this connection at once instead of tracking it.
            try { conn.disconnect() } catch (ignored: Exception) {}
            return
        }
        liveConnections.getOrPut(gen) { ConcurrentHashMap.newKeySet() }.add(conn)
    }

    /** Disconnects and forgets every live connection of [gen]. */
    private fun stopGeneration(gen: Int) {
        liveConnections.remove(gen)?.forEach { conn ->
            try { conn.disconnect() } catch (ignored: Exception) {}
        }
    }

    /** How long the primary source gets before the backup hedges in (FETCH_REVIEW #6). */
    private val hedgeDelayMs = 8_000L

    /** Only an explicit city change supersedes an in-flight request. */
    private fun loadWeather(force: Boolean = false, reuseFresh: Boolean = false) {
        if (ForecastStore.city(prefs) == null) {
            showAreaPicker()
            return
        }
        if (loadInFlight && !force) return
        val target = city()
        val requestedAt = nowMillis()
        val cachedShown = showCachedForecast(target)
        if (reuseFresh && cachedShown && requestedAt - forecastFetchedAt < 10 * 60_000L &&
            displayedDates?.let { it.activeAvailable && it.nextAvailable } == true) {
            loading = false
            refreshScreen()
            return
        }
        val gen = ++loadGeneration
        for (old in liveConnections.keys.toList()) {
            if (old != gen) stopGeneration(old)
        }
        loadInFlight = true
        forecastError = null
        staleCache = false
        lastAttemptAt = requestedAt
        loading = !cachedShown
        if (!cachedShown) {
            forecast = null
            forecastFetchedAt = 0L
        }
        refreshScreen(keepPosition = !force)

        thread { runFetch(gen, target, requestedAt) }
    }

    private fun showCachedForecast(target: City): Boolean {
        val now = nowMillis()
        val (days, record) = forecastSelection.load(target, now) ?: run {
            forecast = null
            displayedDates = null
            forecastFetchedAt = 0L
            return false
        }
        displayedDates = days
        forecast = record.forecast
        forecastFetchedAt = record.fetchedAt
        backupMode = record.source == ForecastSource.BACKUP
        backupYesterday = if (backupMode) {
            ForecastStore.previousDay(prefs, target, todayTokyo(), now)
        } else null
        return true
    }

    private data class Response(val source: ForecastSource, val result: Result<String>)

    /** Try the secondary source immediately on unusable data, or concurrently if the primary is slow. */
    private fun runFetch(gen: Int, target: City, requestedAt: Long) {
        val responses = LinkedBlockingQueue<Response>()
        val cancelled = { gen != loadGeneration }
        val register = { connection: HttpURLConnection -> registerConnection(gen, connection) }
        fun start(source: ForecastSource) = thread {
            val response = try {
                Result.success(fetchForecast(source, target, cancelled, register))
            } catch (e: Exception) {
                Result.failure(e)
            }
            responses.offer(Response(source, response))
        }

        var primaryError: String? = null
        var alternativeSaved = false
        fun accept(response: Response): Boolean {
            if (cancelled()) return false
            val saved = try {
                ForecastStore.saveForOuting(prefs, target, response.source, response.result.getOrThrow(),
                    requestedAt, nowMillis())
            } catch (e: Exception) {
                if (response.source == ForecastSource.PRIMARY) primaryError = e.message
                return false
            }
            alternativeSaved = !saved.preferredAvailable
            return saved.preferredAvailable
        }

        fun render(done: Boolean) = runOnUiThread {
            if (cancelled()) return@runOnUiThread
            val available = showCachedForecast(target)
            if (!done && !available) return@runOnUiThread
            loadInFlight = !done
            loading = false
            staleCache = done && available && forecastFetchedAt < requestedAt
            forecastError = if (available) null else primaryError ?: "外出時間の予報がありません"
            if (currentTab != 2) refreshScreen()
            if (available) TenkiWidgetProvider.requestUpdate(this)
        }

        try {
            start(ForecastSource.PRIMARY)
            val early = responses.poll(hedgeDelayMs, TimeUnit.MILLISECONDS)
            if (cancelled()) return
            if (early != null && accept(early)) {
                render(done = true)
                return
            }
            if (cancelled()) return
            start(ForecastSource.BACKUP)
            if (alternativeSaved) render(done = false)
            if (early == null) {
                val first = responses.take()
                val usable = accept(first)
                if (cancelled()) return
                if (usable && first.source == ForecastSource.PRIMARY) {
                    render(done = true)
                    // A late backup can still help tomorrow. The store respects request ordering.
                    responses.poll(25, TimeUnit.SECONDS)?.let(::accept)
                    return
                }
                render(done = false)
            }
            if (cancelled()) return
            accept(responses.take())
            render(done = true)
        } finally {
            stopGeneration(gen)
        }
    }

    private fun todayStr(): String =
        todayTokyo().format(DateTimeFormatter.ISO_LOCAL_DATE)

    // ---------- state screens ----------

    /** Update the existing header in place so keyboard and accessibility focus stay on it. */
    private fun disclosure(
        label: String, initiallyOpen: Boolean = false, onChange: (Boolean) -> Unit = {},
        body: () -> View
    ): LinearLayout {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
        }
        val button = Button(this).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setTextColor(ink)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = ghostBg(24)
        }
        section.addView(button)
        var open = initiallyOpen
        fun update() {
            button.text = "$label　${if (open) "▴" else "▾"}"
            val state = if (open) "展開中" else "折りたたみ"
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                button.contentDescription = label
                button.stateDescription = state
            } else {
                button.contentDescription = "$label、$state"
            }
            if (open) section.addView(body())
            else if (section.childCount > 1) section.removeViewAt(1)
        }
        button.setOnClickListener {
            open = !open
            update()
            onChange(open)
        }
        update()
        return section
    }

    private fun showError(msg: String, network: Boolean = true) {
        content.removeAllViews()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        col.addView(TextView(this).apply {
            text = if (network) "${city().name}の予報を取得できません" else "${city().name}の予報がまだありません"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        })
        col.addView(primaryButton("もう一度試す") { loadWeather() })
        col.addView(TextView(this).apply {
            text = "地点を変更"
            textSize = 14f
            setTextColor(ink)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(20), 0, dp(20), 0)
            setTypeface(null, Typeface.BOLD)
            background = ghostBg(4)
            contentDescription = "地点を変更、${city().name}"
            isClickable = true
            isFocusable = true
            setOnClickListener { showAreaPicker() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        if (network) {
            col.addView(disclosure("エラーの詳細") {
                sectionDesc(msg)
            })
        }
        content.addView(scrollOf(col).apply { isFillViewport = true })
    }

    private fun showLoading() {
        content.removeAllViews()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val pb = ProgressBar(this)
        pb.indeterminateDrawable?.setColorFilter(accent, PorterDuff.Mode.SRC_IN)
        col.addView(pb, LinearLayout.LayoutParams(dp(36), dp(36)))
        col.addView(TextView(this).apply {
            text = "${city().name}の予報を取得中…"
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            textSize = 16f
            setTextColor(sub)
            setPadding(0, dp(16), 0, 0)
        })
        content.addView(col)
    }

    private fun primaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(onAccent(accent))
            background = solidBgStates(accent, 26)
            minHeight = dp(52)
            setPadding(dp(32), 0, dp(32), 0)
            setOnClickListener { onClick() }
        }

    // ---------- screens ----------

    /** 新しい予報や時刻の変化で描き直す。地域を選んでいる途中の画面は閉じない。 */
    private fun refreshScreen(keepPosition: Boolean = true) {
        if (subScreen != SubScreen.NONE) return
        val homeY = content.findViewWithTag<ScrollView>("home-scroll")?.scrollY ?: 0
        if (currentTab == 1) detailScrollY = if (keepPosition) detailScrollView?.scrollY ?: 0 else 0
        val horizontal = listOf("hourly-strip", "hourly-table").associateWith {
            content.findViewWithTag<View>(it)?.scrollX
        }
        showScreen(currentTab)
        if (keepPosition) {
            content.findViewWithTag<View>("home-scroll")?.takeIf { homeY > 0 }?.let { it.post { it.scrollTo(0, homeY) } }
            horizontal.forEach { (tag, x) ->
                if (x != null) content.findViewWithTag<View>(tag)?.let { it.post { it.scrollTo(x, 0) } }
            }
        }
    }

    private fun showScreen(idx: Int) {
        (skyView.parent as? ViewGroup)?.removeView(skyView)
        currentTab = idx
        subScreen = SubScreen.NONE
        (tabBar.parent as View).visibility = View.VISIBLE
        updateBackCallback()
        // The saved Detail scroll position belongs to the Detail visit
        // that produced it; leaving the tab ends that visit.
        if (idx != 1) {
            detailScrollY = 0
            detailScrollView = null
        }
        applyBackground()
        // Everything baked below reads the scene as of this moment.
        bakedSceneDark = isDark
        tabBar.background = rule(withAlpha(ink, 100))
        tabButtons.forEachIndexed { i, b ->
            b.root.isSelected = i == idx
            if (i == idx) {
                b.root.background = solidBgStates(accent, 28)
                b.label.setTextColor(onAccent(accent))
                b.label.setTypeface(null, Typeface.BOLD)
                b.icon.iconColor = onAccent(accent)
            } else {
                b.root.background = ghostBg(28)
                b.label.setTextColor(sub)
                b.label.setTypeface(null, Typeface.NORMAL)
                b.icon.iconColor = sub
            }
        }
        val f = forecast
        when {
            idx == 2 -> showSettings()
            loading -> showLoading()
            f == null -> showError(forecastError ?: "まだ取得していません", network = forecastError != null)
            idx == 0 -> showHome(f)
            else -> showDetail(f)
        }
    }

    private fun scrollOf(inner: LinearLayout): ScrollView {
        val sv = ScrollView(this)
        sv.addView(inner)
        return sv
    }

    private fun column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(24), dp(20), dp(24))
    }

    /** The device font scale (1.0 = the system default size). */
    private fun fontScale(): Float {
        val dm = resources.displayMetrics
        return if (dm.density > 0f) dm.scaledDensity / dm.density else 1f
    }

    /** カードの本文の行の高さ（px）。 */
    private fun lineHeightPx(sizeSp: Float): Int =
        ((sizeSp * fontScale() * 1.33f) * resources.displayMetrics.density)
            .toInt().coerceAtLeast(1)

    /** ホームの答え1行：絵・答え・短い補足。長い補足や大きな文字では下の段へ置く。 */
    private fun answerRow(
        key: String, icon: IconKind, label: String, answer: String, note: String, quiet: Boolean
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(6), 0, dp(6))
            tag = "answer/$key"
            isFocusable = true
            contentDescription = listOfNotNull(label.takeUnless { answer.startsWith(it) }, answer, note)
                .filter { it.isNotEmpty() }.joinToString("、")
        }
        val iv = IconView(this, icon, if (quiet) sub else accent).apply {
            if (quiet) alpha = 0.86f
        }
        iv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        row.addView(iv, LinearLayout.LayoutParams(dp(24), dp(24)))
        fun text(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (quiet) alpha = 0.86f
            textLocale = java.util.Locale.JAPANESE
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val main = text(answer, 16f, if (quiet) sub else ink).apply {
            if (!quiet) setTypeface(null, Typeface.BOLD)
        }
        val noteView = if (note.isNotEmpty()) text(note, 13f, sub) else null
        val words = LinearLayout(this).apply {
            // Allow a short note beside its answer at the user's actual font size.
            // Subtract page and list insets, icon, gap and rounding allowance.
            val availPx = resources.displayMetrics.widthPixels - dp(36 + 8 + 24 + 12 + 4)
            if (key == "clothing" && answersBeforePortrait() && main.paint.measureText(answer) > availPx) {
                // Break between garments, keeping the unbroken wording for accessibility.
                main.text = answer.replace("＋", "＋\n").lines().joinToString("\n") {
                    if (main.paint.measureText(it) > availPx) it.replace("か", "か\n") else it
                }
            }
            val beside = noteView != null &&
                (main.paint.measureText(answer) + noteView.paint.measureText(note) + dp(8) <= availPx)
            orientation = if (beside) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(
                main,
                if (beside) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            noteView?.let {
                if (beside) it.setPadding(dp(8), 0, 0, 0)
                addView(it)
            }
        }
        row.addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun umbrellaIcon(level: Rules.UmbrellaLevel): IconKind = when (level) {
        Rules.UmbrellaLevel.NEED -> IconKind.UMBRELLA_OPEN
        Rules.UmbrellaLevel.FOLDING -> IconKind.UMBRELLA_FOLDED
        Rules.UmbrellaLevel.NONE -> IconKind.UMBRELLA_NONE
    }

    /** UV strength -> bottle picture; the strongest sun adds the parasol. */
    private fun sunscreenIcon(uvMax: Double): IconKind = when {
        uvMax < 3.0 -> IconKind.BOTTLE_SLASH
        uvMax < 6.0 -> IconKind.BOTTLE
        uvMax < 8.0 -> IconKind.BOTTLE_SUN
        else -> IconKind.BOTTLE_SHADE
    }

    /**
     * The pressure state's picture (v0.1.43): the falling family by
     * level, plus the two states the always-shown card added —
     * rising (mirrored arrow) and steady (wave + level arrow).
     * Detail's pressure heading reads the same advice, so both
     * screens draw the same state (the v0.1.10 rule).
     */
    private fun pressureIcon(pres: Rules.PressureAdvice): IconKind = when {
        pres.state == "急降下" -> IconKind.PRESSURE_STEEP
        pres.state == "下がり気味" -> IconKind.PRESSURE_FALL
        pres.state == "少し下がり気味" -> IconKind.PRESSURE_SLIGHT
        pres.state.endsWith("上がり気味") -> IconKind.PRESSURE_RISE
        else -> IconKind.PRESSURE_STABLE
    }

    /**
     * A small icon-led line on the sky (気圧 / 帰り / 明日 on Home,
     * v0.1.13): 18dp mark + 14sp text, no face. The celestial marks
     * still arrive before the words (v0.1.9): the moon says "tonight"
     * and the sun says "tomorrow" before the line is read.
     */
    private fun smallLine(
        icon: IconKind, desc: String, text: String, color: Int
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iv = IconView(this, icon, color)
        iv.contentDescription = desc
        row.addView(iv, LinearLayout.LayoutParams(dp(18), dp(18)))
        row.addView(TextView(this).apply {
            this.text = text
            textSize = 14f; setTextColor(color)
            setPadding(dp(8), 0, 0, 0)
            if (fontScale() <= 1f) lineHeight = dp(22)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    /** The small pill that names an AI-written surface's source. */
    private fun aiBadge(): TextView = TextView(this).apply {
        text = "端末AI"
        textSize = 10.5f
        setTextColor(sub)
        setTypeface(null, Typeface.BOLD)
        background = GradientDrawable().apply {
            cornerRadius = dp(999).toFloat()
            setColor(withAlpha(accent, 30))
        }
        setPadding(dp(7), dp(2), dp(7), dp(2))
    }

    /** Home's AI line holder: the sentence plus its source badge. */
    private class HitokotoRow(val root: LinearLayout, val text: TextView)

    /**
     * The 「今日のひとこと」 row (v0.1.51): one quiet line in the
     * small-line voice, with a small 端末AI pill that names where
     * the sentence came from. Starts GONE — it only ever appears
     * carrying a real, validated AI sentence.
     */
    private fun hitokotoRow(): HitokotoRow {
        val sentence = TextView(this).apply {
            textSize = 14f
            setTextColor(ink)
            if (fontScale() <= 1f) lineHeight = dp(22)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
            addView(
                sentence,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                aiBadge(),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(8) }
            )
        }
        return HitokotoRow(root, sentence)
    }

    /**
     * Fills the AI row for [facts]: instantly from the backend's
     * sentence cache when this day was already written, otherwise
     * asynchronously — and only onto the row if Home has not been
     * rebuilt since (a stale sentence never lands on a new day).
     */
    private fun loadAiComment(facts: DayFacts, row: HitokotoRow) {
        aiBackend.cachedComment(facts)?.let { cached ->
            row.text.text = cached
            row.root.visibility = View.VISIBLE
            return
        }
        val gen = ++homeGen
        aiScope.launch {
            val result = aiBackend.generateComment(facts)
            if (gen != homeGen || currentTab != 0) return@launch
            if (result is OnDeviceAiBackend.CommentResult.Generated) {
                row.text.text = result.text
                row.root.visibility = View.VISIBLE
            }
        }
    }

    /** Detail's AI explanation card holder: the card and its body text. */
    private class ExplainCard(val root: LinearLayout, val body: TextView)

    /** The heading identifies the source, so only Home needs a separate AI badge. */
    private fun aiExplainCard(): ExplainCard {
        val card = paperSection(12)
        card.addView(sectionHeading(IconKind.CHART, "端末AIの解説"))
        val body = TextView(this).apply {
            text = "生成中…"
            textSize = 15f; setTextColor(sub)
            setPadding(0, dp(8), 0, 0)
            if (fontScale() <= 1f) lineHeight = dp(24)
        }
        card.addView(body)
        return ExplainCard(card, body)
    }

    // Use only the same remaining outing that determined the clothes on Home.
    private fun detailFacts(
        date: LocalDate, day: DayForecast, advice: OutingAdvice, pres: Rules.PressureAdvice
    ): DayDetailFacts {
        val feelTemps = advice.decisionEntries.map { it.apparent }.filter(Double::isFinite)
        val baseWord = comparisonBase(date, nowTokyo())
        val base = DayFacts(
            dayWord = dayWord(date),
            baseWord = baseWord,
            diffWord = advice.comparisonPhrase
                ?: feelTemps.takeIf { it.isNotEmpty() }?.average()?.let(Rules::feelWord)
                ?: "不明",
            weatherWord = dayWeatherCode(day)?.let(::weatherWordForCode) ?: "不明",
            feelMinC = feelTemps.minOrNull()?.roundToInt(),
            feelMaxC = feelTemps.maxOrNull()?.roundToInt(),
            rain = when {
                advice.umbrella == null -> "不明"
                advice.umbrella.level == Rules.UmbrellaLevel.NONE -> "なし"
                else -> advice.umbrella.note.ifEmpty { "雨の予報" }
            },
            pressureWord = pres.headline,
            uvWord = when (val uv = advice.uvMax) {
                null -> "不明"
                else -> when {
                    uv < 3.0 -> "弱い"
                    uv < 6.0 -> "ふつう"
                    uv < 8.0 -> "強い"
                    else -> "とても強い"
                }
            }
        )
        val diffDetail = advice.comparisonDiff?.takeIf { it.isFinite() }?.let { d ->
            val r = Math.round(Math.abs(d)).toInt()
            when {
                r == 0 -> "${baseWord}の同じ時間帯と体感はほぼ同じ"
                d > 0 -> "${baseWord}の同じ時間帯より体感が平均で約${r}℃高い"
                else -> "${baseWord}の同じ時間帯より体感が平均で約${r}℃低い"
            }
        }
        return DayDetailFacts(
            base = base,
            clothingWord = advice.clothing?.let { "${it.title}（${it.lead}）" },
            feelTimeline = DetailTimelines.feelTimeline(advice.decisionEntries),
            diffDetail = diffDetail
        )
    }

    /**
     * Fills the explanation card for [facts]: instantly from the
     * backend's cache when this day was already written, otherwise
     * asynchronously — and if the day cannot be written after all,
     * the card leaves the screen again, so Detail settles back to
     * exactly its pre-AI shape (the v0.1.51 fallback, one screen
     * over). A stale result never lands on a rebuilt screen.
     */
    private fun loadAiExplanation(facts: DayDetailFacts, card: ExplainCard) {
        aiBackend.cachedExplanation(facts)?.let { cached ->
            card.body.text = cached
            card.body.setTextColor(ink)
            return
        }
        val gen = detailGen
        aiScope.launch {
            val result = aiBackend.generateExplanation(facts)
            if (gen != detailGen || currentTab != 1) return@launch
            if (result is OnDeviceAiBackend.CommentResult.Generated) {
                card.body.text = result.text
                card.body.setTextColor(ink)
            } else {
                (card.root.parent as? ViewGroup)?.removeView(card.root)
            }
        }
    }

    private data class ConclusionFit(val sizeSp: Float, val text: String)

    /**
     * Fit a display headline to the column width by measurement
     * (the v0.1.44 fitting discipline, generalized in v0.1.46 for
     * the two big home headlines): the largest size in
     * [minSp]..[maxSp] at which [text] measures inside the width;
     * below [minSp] the sentence is broken at a phrase boundary
     * instead (at a large device font scale Android wraps it).
     */
    private fun fitHeadline(text: String, maxSp: Float, minSp: Float): ConclusionFit {
        val available = (resources.displayMetrics.widthPixels - dp(40)) * 0.98f
        val paint = boldPaint(100f)
        val width = paint.measureText(text)
        val fit = if (available > 0 && width > 0) 100f * available / width else maxSp
        val out = if (fit < minSp && fontScale() < 1.5f) breakSentence(paint, text) else text
        return ConclusionFit(fit.coerceIn(minSp, maxSp), out)
    }

    private val HEADLINE_SIZE_MAX_SP = 40f
    private val HEADLINE_SIZE_MIN_SP = 26f

    /** 余裕がある画面での「今日の人」の高さ。足りなければ HomeScrollView が縮める。 */
    private val HOME_PERSON_DP = 400

    /** 全身が収まらない画面で、大見出しに掛ける縮小率（それでも画面で最も大きい）。 */
    private val COMPACT_HEADLINE_SCALE = 0.75f
    private val COMPACT_MAX_FONT_SCALE = 1.5f

    // At double size a portrait can leave less than one line for the outfit.
    private fun answersBeforePortrait() = fontScale() >= 1.8f && resources.configuration.screenHeightDp < 620

    /**
     * Breaks one sentence into two lines at a phrase boundary: the
     * split that best balances the two halves' measured widths,
     * preferring (within 15% of the best balance) a split right
     * after a bunsetsu-ending character (は／が／を／に／の／な／と／
     * も／＋／／), so the break never lands mid-word when a natural
     * boundary is nearly as balanced — e.g. 「トレーナー＋｜ライト
     * アウターで。」 and 「昨日とは別世界な｜くらい暖かい。」.
     */
    private fun breakSentence(paint: Paint, s: String): String {
        if (s.length < 4) return s
        val boundary = setOf('は', 'が', 'を', 'に', 'の', 'な', 'と', 'も', '＋', '／')
        var best = Float.MAX_VALUE
        val scores = FloatArray(s.length)
        for (i in 2..s.length - 2) {
            val l = paint.measureText(s.substring(0, i))
            val r = paint.measureText(s.substring(i))
            scores[i] = maxOf(l, r)
            if (scores[i] < best) best = scores[i]
        }
        val limit = best * 1.15f
        var pick = -1
        for (i in 2..s.length - 2) {
            if (scores[i] <= limit && s[i - 1] in boundary) { pick = i; break }
        }
        if (pick < 0) {
            for (i in 2..s.length - 2) if (scores[i] == best) { pick = i; break }
        }
        if (pick < 0) return s
        return s.substring(0, pick) + "\n" + s.substring(pick)
    }

    /** The bold face the headline renders in, at [sizeSp]. */
    private fun boldPaint(sizeSp: Float): Paint = Paint().apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = sizeSp * resources.displayMetrics.scaledDensity
    }

    /** The clothing rank's picture, for the 服装 answer card (v0.1.46). */
    private fun clothingIcon(rank: Int): IconKind = when (rank) {
        0 -> IconKind.TEE
        1 -> IconKind.SHIRT_MID
        2 -> IconKind.SHIRT_LONG
        3 -> IconKind.SWEATER
        4 -> IconKind.COAT
        5 -> IconKind.COAT_SCARF
        else -> IconKind.DOWN
    }

    private fun dates(f: Forecast, now: LocalDateTime = nowTokyo()): ForecastDates =
        displayedDates?.takeIf { f === forecast }
            ?: forecastSelection.resolve(f, now.toLocalDate(), now.toLocalTime(), prefs.outingHours())

    private fun dayWord(date: LocalDate): String = when (date) {
        todayTokyo() -> "今日"
        todayTokyo().plusDays(1) -> "明日"
        else -> "昨夜から"
    }

    private fun forecastHeader(days: ForecastDates): LinearLayout {
        val largeType = fontScale() >= 1.5f
        val width = resources.configuration.screenWidthDp / fontScale()
        val stacked = largeType && (days.active < todayTokyo() || width < 180 || city().name.length > 3)
        val bar = LinearLayout(this).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cityButton = TextView(this).apply {
            text = "${city().name} ▾"
            textSize = 14f; setTextColor(sub)
            minWidth = dp(48); minHeight = dp(54); gravity = Gravity.CENTER
            // Same face as Settings' city chips: a visible edge says
            // "this is a button" (the ghost face is transparent at rest).
            setTypeface(null, Typeface.BOLD)
            background = ghostBg(4)
            contentDescription = "地点を変更、${city().name}"
            isFocusable = true
            setOnClickListener { showAreaPicker() }
        }
        cityButton.setPadding(dp(4), 0, dp(8), 0)
        bar.addView(cityButton)
        val options = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val today = todayTokyo()
        val afterMidnight = days.active < today
        val hours = prefs.outingHours()
        // Measure both dates in bold. Switching days must never move the tap boundary.
        val dates = listOf(days.active, days.next)
        cityButton.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val inlineWidth = resources.displayMetrics.widthPixels - dp(54) - cityButton.measuredWidth
        val datePaint = boldPaint(14f)
        fun calendar(date: LocalDate) = Rules.dateLabel(date.toString()).replace('（', '(').replace('）', ')')
        val twoLines = largeType || dates.any {
            datePaint.measureText("${dayWord(it)} ${calendar(it)}") + dp(8) > inlineWidth / 2
        }
        val shortDate = dates.any { datePaint.measureText(calendar(it)) + dp(8) > inlineWidth / 2 }
        for (date in dates) {
            val chosen = date == days.selected
            val enabled = if (date == days.active) days.activeAvailable else days.nextAvailable
            val word = when {
                !afterMidnight -> dayWord(date)
                date == days.active -> "帰宅まで"
                else -> "次の外出"
            }
            val dateLabel = if (afterMidnight) {
                val time = if (date == days.active) "${hours.end}時帰宅" else "${hours.start}時出発"
                "今日 ${today.monthValue}/${today.dayOfMonth}${if (largeType) "\n" else " "}$time"
            } else "$word ${Rules.dateLabel(date.toString())}"
            val button = TextView(this).apply {
                text = when {
                    afterMidnight -> "$word\n${if (date == days.active) "${hours.end}時帰宅" else "${hours.start}時出発"}"
                    shortDate -> "$word\n${date.monthValue}/${date.dayOfMonth}"
                    twoLines -> "$word\n${calendar(date)}"
                    else -> "$word ${calendar(date)}"
                }
                textSize = 14f
                setTextColor(if (chosen) ink else sub)
                setTypeface(null, if (chosen) Typeface.BOLD else Typeface.NORMAL)
                alpha = if (enabled) 1f else 0.45f
                gravity = Gravity.CENTER; minHeight = dp(48); minWidth = dp(48)
                val edge = dp(2)
                setPadding(edge, 0, edge, 0)
                background = ghostBg(4)
                if (chosen) foreground = rule(vermilion, bottom = true, weight = 3)
                contentDescription = if (afterMidnight) "${dateLabel.replace('\n', ' ')}の天気を見る" else "${word}の天気を見る"
                if (!afterMidnight && android.os.Build.VERSION.SDK_INT >= 30) {
                    stateDescription = Rules.dateLabel(date.toString())
                }
                tag = "forecast-day/$date"
                isSelected = chosen; isFocusable = true
                isEnabled = enabled
                setOnClickListener {
                    if (chosen) return@setOnClickListener
                    val accessibilityFocus = isAccessibilityFocused
                    val restoreFocus = isFocused || accessibilityFocus
                    forecastSelection.choose(date)
                    showCachedForecast(city())
                    detailScrollY = 0
                    showScreen(currentTab)
                    if (motionAllowed()) {
                        // Turn the new sheet about its top edge. The tabs remain fixed.
                        content.getChildAt(0)?.let { sheet ->
                            sheet.pivotY = 0f
                            sheet.rotationX = if (date > days.selected) -9f else 9f
                            sheet.alpha = 0.72f
                            sheet.animate().rotationX(0f).alpha(1f).setDuration(205L).start()
                        }
                    }
                    if (restoreFocus) window.decorView.findViewWithTag<View>("forecast-day/$date")?.let { updated ->
                        if (accessibilityFocus) updated.performAccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                        else updated.requestFocus()
                    }
                }
            }
            options.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        // A short city name and both dates may fit even at double size. Measure
        // the actual tap targets before spending a whole row on the city.
        if (stacked && !afterMidnight && answersBeforePortrait()) {
            val buttons = List(options.childCount) { options.getChildAt(it) }
            val widthNeeded = 2 * buttons.maxOf {
                it.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                it.measuredWidth
            } + cityButton.measuredWidth + options.paddingLeft + options.paddingRight + dp(8)
            if (widthNeeded <= resources.displayMetrics.widthPixels - dp(40)) {
                bar.orientation = LinearLayout.HORIZONTAL
                cityButton.layoutParams.width = ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        if (bar.orientation == LinearLayout.HORIZONTAL) {
            bar.addView(options, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            })
        } else {
            bar.addView(options, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
        }
        bar.background = rule(bottom = true)
        if (days.selected == days.preferred) return bar
        val missing = when {
            afterMidnight && !days.activeAvailable -> "帰宅まで"
            afterMidnight -> "次の外出"
            else -> dayWord(days.preferred)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(TextView(this@MainActivity).apply {
                text = "${missing}の予報がないため、${dayWord(days.selected)}の予報を表示中"
                textSize = 14f
                setTextColor(ink)
                setPadding(0, dp(6), 0, dp(6))
            })
        }
    }

    /** ホームが表示する日の判定。着せ替えのプレビューも同じものを使う。 */
    private fun homeAdvice(f: Forecast, now: LocalDateTime): OutingAdvice {
        val date = dates(f, now).selected
        val comparison = backupYesterday?.takeIf { f.day(it.date) == null }?.let { Forecast(f.days + it) } ?: f
        return outingAdvice(comparison, date, prefs.outingHours(), feelOffset(), comparisonBase(date, now), now)
    }

    private fun comparisonBase(date: LocalDate, now: LocalDateTime): String = comparisonBase(date, now.toLocalDate())

    /** ホームの「今日の人」の天気側の姿。予報が無ければ null。 */
    private fun homePerson(): PersonSpec? {
        val f = forecast ?: return null
        val now = nowTokyo()
        val day = f.displayDay(dates(f, now).selected, prefs.outingHours()) ?: return null
        return homeAdvice(f, now).moodSpec(Rules.pressure(day, sensitivity()))
    }

    private fun freshness() = TextView(this).apply {
        val at = DateTimeFormatter.ofPattern("M/d H:mm", java.util.Locale.JAPAN)
            .withZone(WidgetSnapshot.tokyo).format(Instant.ofEpochMilli(forecastFetchedAt))
        val status = when {
            loadInFlight -> "更新中…"
            staleCache -> "更新失敗・再試行"
            else -> "更新"
        }
        text = listOfNotNull("${at}取得", "予備の予報".takeIf { backupMode }, status).joinToString(" ・ ")
        tag = "home-freshness"
        isFocusable = true
        minHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL
        background = ghostBg(8)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        textSize = 13f
        setTextColor(if (staleCache) ink else sub)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        if (!loadInFlight) setOnClickListener { loadWeather() }
    }

    private fun showHome(f: Forecast) {
        val now = nowTokyo()
        val hours = prefs.outingHours()
        val days = dates(f, now)
        val date = days.selected
        val dispWord = dayWord(date)
        val advice = homeAdvice(f, now)
        val base = comparisonBase(date, now)
        val disp = f.displayDay(date, hours)
            ?: run { showError("外出の予報がありません", network = false); return }
        val clothing = advice.clothing
        val umb = advice.umbrella
        val sun = advice.sunscreen
        val pres = Rules.pressure(disp, sensitivity())
        val gapNoteText = advice.layerNote
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), 0)
            addView(forecastHeader(days))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        // 全身が収まらないときに順に詰める手順（HomeScrollView が使う）。
        val tighten = mutableListOf<() -> Unit>()
        val shrinkHeadlines = mutableListOf<() -> Unit>()
        val dropIcons = mutableListOf<() -> Unit>()
        fun View.topPadding(value: Int) = setPadding(paddingLeft, dp(value), paddingRight, paddingBottom)

        // ---- 見出しと答え (v0.1.53): 人物が主役。その下に、今日いちばん
        // 知らせたいことを大きく1つ、服・傘・日焼け止めを3行で置く
        // （docs/FEATURE_v0.1.53.md）。 ----
        val scope = when {
            advice.remainingTrip -> "今から${advice.returnHourLabel}の帰宅まで"
            advice.finished -> "${hours.label}の外出"
            else -> "${dispWord}の外出　${hours.label}"
        }
        val clothingTitle = clothing?.title?.replace(" ＋ ", "＋")?.replace(" ／ ", "か")?.replace("／", "か")
        val diffHeadline = advice.diffHeadline(base)
        val weatherPerson = advice.moodSpec(pres)
        val personSpec = DressUp.load(this).wear(weatherPerson ?: PersonFigure.spec(3, Rules.UmbrellaLevel.NONE, 0.0))
        val showParasol = weatherPerson != null && personSpec.held == PersonHeld.PARASOL
        val headline = advice.headline(pres, weatherPerson, base, dispWord)

        fun centered(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            textLocale = java.util.Locale.JAPANESE
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
            }
        }
        val config = resources.configuration
        // A short vertical title frees two rows for the figure on a roomy phone,
        // even with enlarged text. Long titles still use the horizontal layout.
        val roomyColumn = config.screenWidthDp >= 390 && config.screenHeightDp >= 800 &&
            fontScale() <= 1.3f && headline.big.length <= 7
        val vertical = weatherPerson != null && (fontScale() <= 1.2f || roomyColumn) &&
            config.screenWidthDp >= 320 && config.screenHeightDp >= 600 &&
            (headline.big.length <= 7 || config.screenHeightDp >= 710)
        // 答えはすべてこの時間で決まるので、その場で変えられるようにする。
        fun TextView.opensHours() = apply {
            tag = "home-hours"
            contentDescription = "$scope、外出する時間を変更"
            isClickable = true
            isFocusable = true
            setOnClickListener { pickOutingHours(returnTo = 0) }
        }
        if (!vertical) col.addView(centered("$scope ▾", 14f, sub).apply {
            if (paint.measureText(text.toString()) > resources.displayMetrics.widthPixels - dp(36)) {
                text = if (advice.remainingTrip) "今から${advice.returnHourLabel}まで ▾" else "${hours.label} ▾"
            }
            minHeight = dp(48)
            setPadding(0, dp(6), 0, 0)
            tighten.add { topPadding(0) }
            opensHours()
        })

        val person = PersonView(this, personSpec)
        // Tapping the figure opens its introduction (v0.1.50).
        person.foreground = ghostBg(24)
        weatherPerson?.let { outfit ->
            person.setOnClickListener { showPersonIntro(outfit, date, clothingTitle) }
        }
        person.contentDescription = buildString {
            append("${scope}の服装：").append(clothingTitle)
            if (personSpec.top != DressTop.AUTO) append("、").append(personSpec.top.label)
            if (personSpec.scarf.art != 0) append("、").append(personSpec.scarf.label).append("のマフラー")
            when (personSpec.held) {
                PersonHeld.OPEN -> append("、雨傘を持っている")
                PersonHeld.FOLDED -> append("、折りたたみ傘を持っている")
                PersonHeld.PARASOL -> append("、日傘をさしている")
                PersonHeld.NONE -> Unit
            }
            if (personSpec.mood != PersonMood.NONE) append("、").append(personSpec.mood.description)
            when (personSpec.visibleHead.takeIf { personSpec.mood != PersonMood.WIND } ?: PersonHead.NONE) {
                PersonHead.CAP -> append("、帽子をかぶっている")
                PersonHead.KNITCAP -> append("、ニット帽をかぶっている")
                PersonHead.NONE -> Unit
            }
            if (personSpec.mood == PersonMood.WIND && personSpec.visibleHead != PersonHead.NONE) append("、帽子が風に飛ばされている")
            append("、人物と着せ替えを見る")
        }
        val padRatio = PersonFigure.padTopRatio(personSpec)
        val portrait = weatherPerson?.let {
            val group = skyView.skyState?.group
            CalendarPortrait(
                this, person, skyView,
                if (vertical) VerticalCaption(this, headline.big, 36f, ink, true) else null,
                if (vertical) VerticalCaption(this, "$scope▾", 13f, sub, false).apply { opensHours() } else null,
                group?.let(Himekuri::seal), ink
            )
        }
        if (portrait != null && !answersBeforePortrait()) col.addView(portrait)

        // On a short screen with large type the full outfit can serve as the heading.
        // Keep a distinct headline whenever it conveys another decision or warning.
        val clothingLeads = fontScale() >= COMPACT_MAX_FONT_SCALE && config.screenHeightDp < 620 &&
            clothing != null && headline.big == clothingHeadline(clothing.rank)
        val headlineFit = fitHeadline(headline.big, HEADLINE_SIZE_MAX_SP, HEADLINE_SIZE_MIN_SP)
        if (!vertical && !clothingLeads) col.addView(centered(headlineFit.text, headlineFit.sizeSp, ink).apply {
            tag = "home-headline"
            useMincho()
            setPadding(0, dp(8), 0, 0)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            tighten.add { topPadding(0) }
            shrinkHeadlines.add { textSize = headlineFit.sizeSp * COMPACT_HEADLINE_SCALE }
        })
        val headlineGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // A pressure-led headline needs its reason alongside it. On rainy days keep
        // the timing directly below the portrait, ahead of secondary pressure context.
        val pressureLeads = pres.note.isNotEmpty() && umb?.level != Rules.UmbrellaLevel.NEED
        val answersFirst = (fontScale() >= COMPACT_MAX_FONT_SCALE && config.screenHeightDp < 800) ||
            (!pressureLeads && advice.weatherNote == null && gapNoteText == null)
        headlineGroup.addView(centered(headline.sub, 15f, sub).apply {
            tag = "home-subline"
            setPadding(0, dp(2), 0, 0)
            // With large text the two facts take a line each instead of breaking mid-phrase.
            val available = resources.displayMetrics.widthPixels - dp(40)
            if (paint.measureText(headline.sub) > available) text = headline.sub.replace("・", "\n")
        })
        if (pres.note.isNotEmpty()) {
            headlineGroup.addView(centered(pres.note, 15f, ink).apply {
                setPadding(0, dp(2), 0, 0)
            })
        }
        val reassurance = "帰りまでこの服で大丈夫".takeIf { advice.settled && pres.note.isEmpty() }
        listOfNotNull(advice.weatherNote, gapNoteText).forEach { note ->
            headlineGroup.addView(centered(note, 16f, accent).apply {
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(4), 0, 0)
                tighten.add { topPadding(0) }
            })
        }
        // Only a validated sentence may appear below the rule-based answers.
        val feelTemps = advice.decisionEntries.map { it.apparent }.filter(Double::isFinite)
        val facts = DayFacts(
            dayWord = dispWord,
            baseWord = base,
            diffWord = diffHeadline?.big ?: advice.feelWord,
            weatherWord = dayWeatherCode(disp)?.let(::weatherWordForCode) ?: "不明",
            feelMinC = feelTemps.minOrNull()?.roundToInt(),
            feelMaxC = feelTemps.maxOrNull()?.roundToInt(),
            rain = when {
                umb == null -> "不明"
                umb.level == Rules.UmbrellaLevel.NONE -> "なし"
                else -> umb.note.ifEmpty { "雨の予報" }
            },
            pressureWord = pres.headline,
            uvWord = when (val uv = advice.uvMax) {
                null -> "不明"
                else -> when {
                    uv < 3.0 -> "弱い"
                    uv < 6.0 -> "ふつう"
                    uv < 8.0 -> "強い"
                    else -> "とても強い"
                }
            },
            answer = listOfNotNull(headline.big, clothingTitle).joinToString("、")
        )
        if (!answersFirst) col.addView(headlineGroup)

        val rainTiming = umb?.takeIf { it.level != Rules.UmbrellaLevel.NONE }?.note.orEmpty()
        val sunChip = (sun?.title ?: "UVは未取得").removePrefix("日焼け止めは").removePrefix("日焼け止め")
            .replace(" ＋ ", "＋")
            .let { if (showParasol) it.removeSuffix("＋帽子か日傘も") else it }
        val noSunscreen = advice.uvMax?.let { it < 3.0 } == true
        val umbrellaLabel = if (advice.remainingTrip) "帰宅までの傘" else "傘"
        val umbrellaAnswer = when {
            umb?.level == Rules.UmbrellaLevel.NEED -> if (advice.snow) "傘" else "雨傘"
            umb?.level == Rules.UmbrellaLevel.FOLDING -> "折りたたみ傘"
            showParasol -> "日傘"
            umb == null -> "雨傘は予報が不足"
            else -> "雨傘は不要"
        }
        val umbrellaNote = when {
            showParasol && umb == null -> "雨の予報は不足"
            showParasol -> "雨傘は不要"
            else -> rainTiming
        }
        val answers = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rule()
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE or LinearLayout.SHOW_DIVIDER_END
            dividerDrawable = GradientDrawable().apply {
                setColor(withAlpha(ink, 65))
                setSize(-1, dp(1))
            }
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        fun addAnswer(row: LinearLayout) {
            answers.addView(row)
            tighten.add {
                row.minimumHeight = 0
                row.setPadding(0, dp(2), 0, dp(2))
            }
            dropIcons.add { row.getChildAt(0).visibility = View.GONE }
        }
        addAnswer(answerRow(
            "clothing", clothing?.let { clothingIcon(it.rank) } ?: IconKind.CHART, "服装",
            clothingTitle ?: "服装は予報が不足",
            if (advice.clothingPartial) "服装は一部の予報からの目安" else "", quiet = false
        ).apply {
            if (clothingLeads && android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        addAnswer(answerRow(
            "umbrella",
            if (showParasol) IconKind.UMBRELLA_OPEN else umb?.let { umbrellaIcon(it.level) } ?: IconKind.CHART,
            umbrellaLabel, umbrellaAnswer, umbrellaNote,
            quiet = !showParasol && umb?.level == Rules.UmbrellaLevel.NONE
        ))
        addAnswer(answerRow(
            "sunscreen", advice.uvMax?.let(::sunscreenIcon) ?: IconKind.CHART, "日焼け止め",
            when {
                noSunscreen -> "日焼け止めは不要"
                sun == null -> "UVは未取得"
                else -> "日焼け止め"
            },
            if (noSunscreen || sun == null) "" else sunChip, quiet = noSunscreen
        ))
        val answersLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
        col.addView(answers, answersLp)
        if (answersFirst) col.addView(headlineGroup)
        if (portrait != null && answersBeforePortrait()) col.addView(portrait)
        tighten.add {
            answers.setPadding(dp(4), dp(2), dp(4), dp(2))
            answersLp.topMargin = dp(4)
        }
        if (reassurance != null) col.addView(centered(reassurance, 15f, sub).apply {
            setPadding(0, dp(6), 0, 0)
            tighten.add { topPadding(0) }
        })
        advice.returnContrast?.let {
            val line = smallLine(IconKind.MOON, "帰宅時", it, ink)
            line.setPadding(0, dp(8), 0, 0)
            col.addView(line)
        }

        // ---- small lines: notes, evening, tomorrow ----
        val lines = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        var lineCount = 0
        fun addLine(v: View) {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (lineCount > 0) lp.topMargin = dp(5)
            v.layoutParams = lp
            lines.addView(v)
            lineCount++
        }
        addLine(freshness())
        advice.coverageNote?.let { addLine(smallLine(IconKind.CHART, "予報の範囲", it, sub)) }
        if (lineCount > 0) {
            lines.setPadding(0, dp(6), 0, 0)
            tighten.add { lines.setPadding(0, dp(2), 0, 0) }
        }
        col.addView(lines)
        // A late AI comment must not push the packing list out of reach.
        val hitokoto = hitokotoRow()
        col.addView(hitokoto.root)
        loadAiComment(facts, hitokoto)

        val homeScroll = HomeScrollView(
            this, col, person,
            if (weatherPerson == null) null else minOf(
                HOME_PERSON_DP, ((config.screenWidthDp - if (vertical) 134 else 36) / 0.66f).toInt()
            ),
            padRatio,
            // With enlarged text keep the font size and all tap targets. In the
            // compact outfit layout reclaim only the non-interactive spacing.
            when {
                fontScale() < COMPACT_MAX_FONT_SCALE -> listOf(tighten, shrinkHeadlines, dropIcons)
                clothingLeads -> listOf(tighten)
                else -> emptyList()
            },
            supplement = hitokoto.root
        )
        page.addView(homeScroll.apply {
            addView(col)
            isFillViewport = true
            tag = "home-scroll"
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.removeAllViews()
        content.addView(page)
        if (resumed) {
            applySkyMotion()
        }

    }

    /**
     * 「今日の人」の紹介 (v0.1.50): Home で人物をタップすると開く。
     * その日の姿のまま大きな全身像で迎え、要点だけを短い行で置く。
     * 戻る操作と常設のホームタブから元の日付へ戻れる。
     * 空はホームのものをそのまま引き継ぐ。
     */
    private fun showPersonIntro(weather: PersonSpec, date: LocalDate, clothingTitle: String?) {
        val spec = DressUp.load(this).wear(weather)
        subScreen = SubScreen.PERSON_INTRO
        updateBackCallback()
        val col = column()
        col.addView(TextView(this).apply {
            text = if (date == todayTokyo().plusDays(1)) "明日の人" else "今日の人"
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            textSize = 30f
            setTextColor(ink)
            useMincho()
            setPadding(0, dp(4), 0, 0)
        })
        // The day's own figure, large: the same layered spec Home
        // is wearing right now, composer pad included.
        val figureH = 260
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        row.background = portraitDisc()
        val pv = PersonView(this, spec)
        pv.contentDescription = "外出時の服装と持ち物"
        row.addView(
            pv,
            LinearLayout.LayoutParams(
                dp((figureH * 0.66f).roundToInt()),
                dp((figureH * (1f + PersonFigure.padTopRatio(spec))).roundToInt())
            )
        )
        col.addView(row)
        if (clothingTitle != null) col.addView(TextView(this).apply {
            text = clothingTitle
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(sub)
            setPadding(0, dp(16), 0, dp(12))
        })
        col.addView(settingsActionRow(IconKind.TEE, "人物の着せ替え", "色と柄", tag = "dress-up") {
            openDressUp(weather) { pv.spec = DressUp.load(this).wear(weather) }
        })
        content.removeAllViews()
        content.addView(scrollOf(col).apply { tag = "person-intro-scroll" })
    }

    private fun measured(v: Double, unit: String) = if (v.isFinite()) fmt(v) + unit else "未取得"

    private fun fmt(v: Double): String = if (v.isFinite()) String.format("%.1f", v) else "未取得"

    private fun detailRow(parent: LinearLayout, label: String, value: String) {
        if (fontScale() >= 1.3f) { detailRowStacked(parent, label, value); return }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(sub)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = value; textSize = 16f; setTextColor(ink)
        })
        parent.addView(row)
    }

    /**
     * Stacked variant of [detailRow] for values too long to sit beside
     * their label. On the real device the 気圧の6時間最大低下 row's
     * label wrapped mid-word and collided with its value (v0.1.7
     * screenshot); stacking keeps both intact.
     */
    private fun detailRowStacked(parent: LinearLayout, label: String, value: String): LinearLayout {
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        block.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(sub)
        })
        block.addView(TextView(this).apply {
            text = value; textSize = 16f; setTextColor(ink)
            setPadding(0, dp(2), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1.1f)
        })
        parent.addView(block)
        return block
    }

    private fun addHourlyForecast(parent: LinearLayout, day: DayForecast, hours: IntRange) {
        val stacked = fontScale() >= 1.3f
        val table = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val labels = listOf("気温", "体感", "降水確率", "雨量", "気圧", "風")
        val units = listOf("℃", "℃", "%", " mm", " hPa", " m/s")
        if (!stacked) {
            table.minimumWidth = (420 * resources.displayMetrics.scaledDensity).toInt()
            table.addView(hourlyRow(listOf("時", "気温℃", "体感℃", "確率%", "雨量mm", "気圧hPa", "風m/s"), true))
        }
        for (offset in hours) {
            val hour = day.hour(offset)
            val time = forecastHour(offset)
            val rain = hour?.precip?.takeIf { it.isFinite() && it >= 0.0 }
            val traceRain = rain != null && rain > 0.0 && rain < 0.1
            val values = listOf(
                hour?.temp?.let(::fmt), hour?.apparent?.let(::fmt),
                hour?.precipProb?.takeIf { it in 0..100 }?.toString(),
                if (traceRain) "0.1未満" else rain?.let(::fmt),
                hour?.pressure?.let(::fmt), hour?.wind?.let(::fmt)
            ).map { it ?: "未取得" }
            val readings = labels.mapIndexed { i, label ->
                val value = when {
                    values[i] == "未取得" -> "未取得"
                    i == 3 && traceRain -> "0.1 mm未満"
                    else -> values[i] + units[i]
                }
                "$label $value"
            }
            val row = if (stacked) {
                val perLine = if (fontScale() >= 1.5f || resources.configuration.screenWidthDp < 350) 1 else 2
                detailRowStacked(table, time, readings.chunked(perLine).joinToString("\n") { it.joinToString("　") })
            } else {
                hourlyRow(listOf(time) + values, false).also { table.addView(it) }
            }
            row.isFocusable = true
            row.contentDescription = (listOf(time) + readings).joinToString("、")
            for (i in 0 until row.childCount) {
                row.getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        if (stacked) {
            parent.addView(table)
        } else {
            parent.addView(android.widget.HorizontalScrollView(this).apply {
                tag = "hourly-table"
                isFillViewport = true
                addView(table)
            })
        }
    }

    /** One row of the folded hourly table: fixed-weight columns, units live in the header row. */
    private fun hourlyRow(cells: List<String>, header: Boolean): LinearLayout {
        val weights = floatArrayOf(1.02f, 1.0f, 1.0f, 0.88f, 1.22f, 1.28f, 0.95f)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        cells.forEachIndexed { i, s ->
            row.addView(TextView(this).apply {
                text = s
                textSize = 13f
                setTextColor(if (header) sub else ink)
                if (header) setTypeface(null, Typeface.BOLD)
                gravity = if (i == 0) Gravity.START else Gravity.END
                maxLines = 1
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weights[i]))
        }
        return row
    }

    private fun paperSection(topMarginDp: Int): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(16), dp(4), dp(12))
            background = rule(withAlpha(ink, 150))
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(topMarginDp)
        card.layoutParams = lp
        return card
    }

    private fun statBlock(label: String, value: String, icon: IconKind): LinearLayout {
        val b = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iv = IconView(this, icon, sub)
        iv.contentDescription = label
        // 16dp (v0.1.10, was 14): the stat icons join the small-icon
        // family (18/20dp) instead of sitting one size below it, where
        // the scaled stroke thinned to ~1.2dp and read fainter than
        // every other icon on the screen.
        labelRow.addView(iv, LinearLayout.LayoutParams(dp(16), dp(16)))
        labelRow.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(sub)
            setPadding(dp(4), 0, 0, 0)
        })
        b.addView(labelRow)
        b.addView(TextView(this).apply {
            text = value; textSize = 16f; setTextColor(ink)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
        })
        return b
    }

    /** A single spoken heading. The adjacent mark repeats the label visually. */
    private fun sectionHeading(icon: IconKind?, title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (icon != null) {
                addView(IconView(this@MainActivity, icon, vermilion).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(dp(20), dp(20)))
            }
            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 16f
                useMincho()
                setTextColor(ink)
                if (icon != null) setPadding(dp(8), 0, 0, 0)
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

    /** Hours from the current hour through the end of tomorrow, for the detail strip. */
    private fun upcomingHours(f: Forecast): List<Pair<DayForecast, HourEntry>> {
        val todayDate = todayTokyo()
        val nowH = nowHourTokyo()
        val out = mutableListOf<Pair<DayForecast, HourEntry>>()
        f.day(todayDate.toString())?.let { d ->
            d.hours.filter { it.hour >= nowH }.sortedBy { it.hour }.forEach { out.add(d to it) }
        }
        f.day(todayDate.plusDays(1).toString())?.let { d ->
            d.hours.sortedBy { it.hour }.forEach { out.add(d to it) }
        }
        return out.take(36)
    }

    /** Days from today forward that the forecast actually holds — never padded with days we do not have. */
    private fun upcomingDays(f: Forecast): List<DayForecast> {
        val from = todayTokyo().toString()
        return f.days.filter { it.date >= from }.sortedBy { it.date }.take(10)
    }

    /** Whether an hour of [day] falls between its sunrise and sunset (the backup source has neither: fixed daylight hours). */
    private fun isDaytime(day: DayForecast, hour: Int): Boolean {
        val rise = minutesOf(day.sunrise, -1)
        val set = minutesOf(day.sunset, -1)
        if (rise < 0 || set < 0) return hour in 6..17
        val m = hour * 60
        return m >= rise && m < set
    }

    /**
     * The hourly strip (v0.1.47): one column per hour — time, weather
     * icon, temperature, precipitation — in a horizontal scroller.
     * The shape every weather app teaches its users to read; the
     * numbers behind it are the same hours the folded table lists
     * in full.
     */
    private fun hourlyStrip(entries: List<Pair<DayForecast, HourEntry>>, departure: Int?): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(8))
        }
        val now = nowTokyo()
        val today = now.toLocalDate().toString()
        val firstDate = if (departure == null) today else now.toLocalDate().plusDays(1).toString()
        entries.forEachIndexed { i, (day, e) ->
            val current = departure == null && day.date == today && e.hour == now.hour
            val prefix = when {
                day.date == firstDate -> ""
                departure != null -> "翌"
                else -> "明日"
            }
            val dayStarts = prefix.isNotEmpty() && entries.getOrNull(i - 1)?.first?.date != day.date
            row.addView(hourCell(day, e, current, prefix, dayStarts))
        }
        return android.widget.HorizontalScrollView(this).apply {
            tag = "hourly-strip"
            isScrollbarFadingEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(12))
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_INSET
            addView(row)
            if (departure != null) {
                val start = entries.indexOfFirst { (day, entry) -> day.date > firstDate || entry.hour >= departure }
                // Keep a glimpse of the preceding hour. Earlier forecasts remain reachable.
                val index = if (start < 0) entries.lastIndex else start
                if (index > 0) post {
                    val first = row.getChildAt(index)
                    scrollTo(first.left - row.getChildAt(index - 1).width * 2 / 5, 0)
                }
            }
        }
    }

    private fun hourCell(day: DayForecast, e: HourEntry, now: Boolean, prefix: String, dayStarts: Boolean): LinearLayout {
        val timeLabel = when {
            now -> "現在"
            dayStarts -> "$prefix${e.hour}時"
            else -> "${e.hour}時"
        }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        cell.addView(TextView(this).apply {
            text = timeLabel; textSize = 13f; setTextColor(sub)
            gravity = Gravity.CENTER
        })
        val iv = if (e.weatherCode >= 0) IconView(this, weatherIconForCode(e.weatherCode, isDaytime(day, e.hour)), ink)
        else TextView(this).apply {
            text = "—"
            gravity = Gravity.CENTER
            setTextColor(sub)
        }
        cell.addView(iv, LinearLayout.LayoutParams(dp(30), dp(30)).apply {
            topMargin = dp(6); bottomMargin = dp(6)
        })
        cell.addView(TextView(this).apply {
            text = if (e.temp.isFinite()) "${Math.round(e.temp)}°" else "—"
            textSize = 16f; setTextColor(ink)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        cell.addView(TextView(this).apply {
            text = precipCellText(e)
            textSize = 12f; setTextColor(sub)
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        })
        // Keep normal columns tight. A date boundary or a long amount can grow naturally.
        cell.minimumWidth = dp((58 * fontScale().coerceAtLeast(1f)).roundToInt())
        cell.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cell.isFocusable = true
        cell.contentDescription = buildString {
            if (!dayStarts) append(prefix)
            append(timeLabel)
            append("、").append(if (e.weatherCode >= 0) weatherWordForCode(e.weatherCode) else "天気は未取得")
            if (e.temp.isFinite()) append("、気温").append(fmt(e.temp)).append("度")
            append("、降水").append(precipDescription(e))
        }
        for (i in 0 until cell.childCount) {
            cell.getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        return cell
    }

    // Do not put "0%" under a rain icon when the amount itself triggers the umbrella rule.
    // The expanded table keeps both original measurements.
    private fun stripProbability(e: HourEntry) = e.precipProb?.takeIf {
        it in 0..100 && !(it < 30 && e.precip.isFinite() && e.precip >= 0.1)
    }

    private fun precipCellText(e: HourEntry): String {
        stripProbability(e)?.let { return "$it%" }
        val p = e.precip
        return when {
            !p.isFinite() -> "—"
            p <= 0.0 -> "0mm"
            p < 0.1 -> "<0.1mm"
            else -> "${fmt(p)}mm"
        }
    }

    private fun precipDescription(e: HourEntry): String {
        stripProbability(e)?.let { return "確率$it%" }
        val p = e.precip
        return when {
            !p.isFinite() -> "は未取得"
            p <= 0.0 -> "なし"
            p < 0.1 -> "量0.1ミリ未満"
            else -> "量${fmt(p)}ミリ"
        }
    }

    /** A day's representative weather code: the hour nearest midday, its most typical face. */
    private fun dayWeatherCode(day: DayForecast): Int? =
        day.hours.filter { it.weatherCode >= 0 }.minByOrNull { kotlin.math.abs(it.hour - 12) }?.weatherCode

    /** One row of the daily list: day word + date, weather icon, precipitation, high / low. */
    private fun dailyRow(day: DayForecast): LinearLayout {
        val label = Rules.dateLabel(day.date) // "11/25（水）"
        val datePart = label.substringBefore('（')
        val dowPart = label.substringAfter('（', "").removeSuffix("）")
        val word = when (day.date) {
            todayTokyo().toString() -> "今日"
            todayTokyo().plusDays(1).toString() -> "明日"
            else -> dowPart
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val stacked = resources.configuration.screenWidthDp / fontScale() < 270
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = dp(44)
        }
        left.addView(TextView(this).apply {
            text = word; textSize = 15f; setTextColor(ink)
            setTypeface(null, Typeface.BOLD)
        })
        left.addView(TextView(this).apply {
            text = datePart; textSize = 12f; setTextColor(sub)
        })
        row.addView(left, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(12)
        })
        val code = dayWeatherCode(day)
        if (code != null) {
            val iv = IconView(this, weatherIconForCode(code, daytime = true), ink)
            iv.contentDescription = weatherWordForCode(code)
            row.addView(iv, LinearLayout.LayoutParams(dp(26), dp(26)))
        } else {
            row.addView(View(this), LinearLayout.LayoutParams(dp(26), dp(26)))
        }
        val prob = day.hours.mapNotNull { it.precipProb }.maxOrNull()
        val values = if (stacked) LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            row.addView(this, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else row
        values.addView(TextView(this).apply {
            text = prob?.let { "$it%" } ?: "—"
            textSize = 14f; setTextColor(sub)
            gravity = Gravity.END
        }, if (stacked) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        else LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val temps = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        temps.addView(TextView(this).apply {
            text = if (day.tempMax.isFinite()) "${Math.round(day.tempMax)}°" else "—"
            textSize = 16f; setTextColor(ink)
            setTypeface(null, Typeface.BOLD)
        })
        temps.addView(TextView(this).apply {
            text = " / "; textSize = 14f; setTextColor(sub)
        })
        temps.addView(TextView(this).apply {
            text = if (day.tempMin.isFinite()) "${Math.round(day.tempMin)}°" else "—"
            textSize = 15f; setTextColor(sub)
        })
        values.addView(temps, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (!stacked) leftMargin = dp(12)
        })
        row.isFocusable = true
        row.contentDescription = buildString {
            append(label)
            append("、").append(code?.let(::weatherWordForCode) ?: "天気は未取得")
            append("、降水確率").append(prob?.let { "$it%" } ?: "未取得")
            append("、最高").append(if (day.tempMax.isFinite()) "${fmt(day.tempMax)}度" else "未取得")
            append("、最低").append(if (day.tempMin.isFinite()) "${fmt(day.tempMin)}度" else "未取得")
        }
        for (i in 0 until row.childCount) {
            row.getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        return row
    }

    /**
     * Show the detail screen (v0.1.47): the ordinary weather face
     * first (hourly strip, daily list, precipitation chart, pressure),
     * then the optional table, UV data and commentary.
     */
    private fun showDetail(f: Forecast) {
        detailGen++
        val days = dates(f)
        val outing = prefs.outingHours()
        val today = f.displayDay(days.selected, outing) ?: run { showError("外出の予報がありません", network = false); return }
        val crossesMidnight = outing.end < outing.start
        val col = column().apply { setPadding(dp(18), dp(6), dp(18), dp(24)) }
        col.addView(forecastHeader(days))
        col.addView(freshness())
        val nowHour = when (todayTokyo()) {
            days.selected -> nowHourTokyo()
            days.selected.plusDays(1) -> if (crossesMidnight) nowHourTokyo() + 24 else -1
            else -> -1
        }
        val cur = today.hour(nowHour)
        val advice = outingAdvice(
            f, days.selected, outing, feelOffset(),
            comparisonBase(days.selected, nowTokyo()), nowTokyo()
        )
        val outingAverage = advice.decisionEntries.map { it.apparent }.filter { it.isFinite() }.average()
        val pres = Rules.pressure(today, sensitivity())
        val sortedHours = today.hours.sortedBy { it.hour }

        // ---- 1時間ごとの予報 (v0.1.47): synced with selected day when tomorrow is chosen ----
        val tomorrowSelected = days.selected == todayTokyo().plusDays(1)
        val selectedDayHours = if (tomorrowSelected) {
            val calendarDays = if (crossesMidnight) 0..1 else 0..0
            calendarDays.flatMap { offset ->
                f.day(days.selected.plusDays(offset.toLong()).toString())?.let { d ->
                    d.hours.filter { offset == 0 || it.hour <= outing.end }.sortedBy { it.hour }.map { d to it }
                }.orEmpty()
            }
        } else emptyList()
        val stripHours = if (tomorrowSelected) selectedDayHours else upcomingHours(f)
        val stripTitle = if (tomorrowSelected) "明日の時間別予報" else "これからの予報"
        if (stripHours.isNotEmpty()) {
            val stripCard = paperSection(0).apply { background = null }
            val stripHeading = sectionHeading(IconKind.CLOCK, stripTitle)
            if (tomorrowSelected) stripHeading.addView(TextView(this).apply {
                text = if (fontScale() >= 1.5f) "${outing.start}時発" else outing.label
                textSize = 13f
                setTextColor(sub)
            })
            stripCard.addView(stripHeading)
            stripCard.addView(hourlyStrip(stripHours, outing.start.takeIf { tomorrowSelected }))
            col.addView(stripCard)
        }

        // ---- 日ごとの予報 (v0.1.47): one row per day the data
        // actually holds — never padded with days we do not have ----
        val dailyDays = upcomingDays(f)
        if (dailyDays.isNotEmpty()) {
            val dailyCard = paperSection(12)
            dailyCard.addView(sectionHeading(IconKind.CALENDAR, "${dailyDays.size}日間の予報"))
            for (day in dailyDays) dailyCard.addView(dailyRow(day))
            col.addView(dailyCard)
        }

        // ---- 要点 (hero): the outing's feel + the day's extremes.
        // The hourly table and UV details sit under the
        // ordinary blocks; the chart that shared this card moved to
        // the 降水 card below. ----
        val heroCard = paperSection(8)
        val heroLabel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heroIv = IconView(this, IconKind.THERMOMETER, sub)
        heroIv.contentDescription = "体感温度"
        heroLabel.addView(heroIv, LinearLayout.LayoutParams(dp(18), dp(18)))
        heroLabel.addView(TextView(this).apply {
            text = if (advice.remainingTrip) "体感温度（帰宅までの平均）" else "体感温度（外出中の平均）"
            textSize = 13f; setTextColor(sub)
            setPadding(dp(6), 0, 0, 0)
        })
        heroCard.addView(heroLabel)
        heroCard.addView(TextView(this).apply {
            text = if (outingAverage.isFinite()) "${fmt(outingAverage)}℃" else "未取得"
            textSize = 34f; setTextColor(ink)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(4), 0, 0)
        })
        val stats = LinearLayout(this).apply {
            orientation = if (fontScale() >= 1.5f) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        listOf(
            Triple("最高気温", measured(today.tempMax, "℃"), IconKind.ARROW_UP),
            Triple("最低気温", measured(today.tempMin, "℃"), IconKind.ARROW_DOWN),
            Triple("UV最大", fmt(today.uvMax), IconKind.SUN)
        ).forEach { (label, value, icon) ->
            stats.addView(
                statBlock(label, value, icon),
                if (stats.orientation == LinearLayout.HORIZONTAL) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        heroCard.addView(stats)
        if (crossesMidnight || Rules.isPartialDay(today)) {
            // Partial day (the backup source's "today" starts at the
            // fetch hour): 最高/最低 are the extremes of the hours that
            // exist, not of the whole day — say so where they stand
            // instead of presenting them as the day's values
            // (BUG_REVIEW #1).
            heroCard.addView(TextView(this).apply {
                text = if (crossesMidnight) "外出時間 ${outing.label} の予報" else "最高・最低は、取得できた時間の範囲での値です"
                textSize = 13f; setTextColor(sub)
                setPadding(0, dp(8), 0, 0)
                if (fontScale() <= 1f) lineHeight = dp(21)
            })
        }
        val detailHourRange = if (crossesMidnight) outing.offsets else 0..23
        val series = DetailChartSeries(detailHourRange, sortedHours)

        // ---- 体感温度と降水カード (v0.1.47): the day's shape — feel line +
        // rain bars — as its own block, out of the hero card ----
        val rainCard = paperSection(12)
        val selectedLabel = if (days.selected < todayTokyo()) "帰宅まで" else dayWord(days.selected)
        rainCard.addView(sectionHeading(IconKind.CLOUD_RAIN, "${selectedLabel}の体感温度と降水"))
        rainCard.addView(TextView(this).apply {
            text = series.legend(largeType = fontScale() >= 1.3f)
            textSize = 13f; setTextColor(sub)
            setPadding(0, dp(10), 0, dp(4))
        })
        val chart = TempChartView(
            this, series, nowHour,
            lineColor = ink,
            fillColor = withAlpha(skyTint, if (isDark) 95 else 115),
            barColor = sub,
            labelColor = sub,
            paperColor = paper
        )
        chart.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (series.warmest == null) dp(52) + 2 * lineHeightPx(13f) else dp(108) + 4 * lineHeightPx(13f)
        )
        chart.contentDescription = series.description
        chart.isFocusable = true
        rainCard.addView(chart)
        col.addView(rainCard)

        // ---- 気圧カード: current value + sparkline + one line ----
        val presCard = paperSection(12)
        val pressureTitle = sectionHeading(pressureIcon(pres), "気圧")
        val presHead = if (fontScale() >= 1.5f) LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(pressureTitle)
        } else pressureTitle
        if (cur != null) {
            presHead.addView(TextView(this).apply {
                text = measured(cur.pressure, " hPa")
                textSize = 20f; setTextColor(ink)
                setTypeface(null, Typeface.BOLD)
            })
        }
        presCard.addView(presHead)
        presCard.addView(TextView(this).apply {
            text = listOf(pres.state, pres.timingNote, pres.action.takeIf { pres.visible }.orEmpty())
                .filter { it.isNotEmpty() }.joinToString("。")
            textSize = 16f; setTextColor(ink)
            setPadding(0, dp(8), 0, 0)
        })
        val spark = PressureSparkView(this, sortedHours.map { it.pressure }.filter { it.isFinite() }, lineColor = ink)
        spark.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(8) }
        // When no real 6-hour pair exists in the data (partial day),
        // the drop is *unmeasured*, not 0.0 — the card and the
        // accessibility text say 未測定 instead of printing a measured-
        // looking number (BUG_REVIEW #2).
        val changeSummary = when {
            !pres.dropMeasured -> "6時間の変化は未測定"
            pres.maxDrop6h >= 1.5 -> "6時間で最大 ${fmt(pres.maxDrop6h)} hPa 下降"
            pres.maxRise6h >= 3.0 -> "6時間で最大 ${fmt(pres.maxRise6h)} hPa 上昇"
            else -> "6時間で大きな変化はありません"
        }
        val pressureSummary = "最低 ${measured(pres.minPressure, " hPa")} ・ $changeSummary"
        spark.contentDescription = "${dayWord(days.selected)}の気圧のグラフ。$pressureSummary"
        presCard.addView(spark)
        presCard.addView(TextView(this).apply {
            text = pressureSummary
            textSize = 13f; setTextColor(sub)
            setPadding(0, dp(8), 0, 0)
            if (fontScale() <= 1f) lineHeight = dp(21)
        })
        col.addView(presCard)

        // ---- Hourly table: this app's own reading of the day —
        // the outing's feel, then the full numeric table — folded
        // under the ordinary forecast blocks ----
        col.addView(disclosure("体感・UVと時間別の数値", detailExpanded, { detailExpanded = it }) {
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            wrap.addView(heroCard)
            val card = paperSection(8)
            card.setPadding(dp(12), dp(8), dp(12), dp(8))
            card.addView(sectionHeading(null, "${selectedLabel}の時間別予報"))
            addHourlyForecast(card, today, detailHourRange)
            // The pressure card already reports the largest significant change.
            if (pres.dropMeasured && pres.maxDrop6h < 1.5) {
                detailRowStacked(card, "気圧の6時間最大低下", "${fmt(pres.maxDrop6h)} hPa")
            }
            if (pres.dropMeasured && pres.maxDrop6h >= 1.5 && pres.maxRise6h >= 3.0) {
                detailRowStacked(card, "気圧の6時間最大上昇", "${fmt(pres.maxRise6h)} hPa")
            }
            if (!crossesMidnight) {
                val sunrise = today.sunrise.substringAfter('T').ifBlank { "未取得" }
                val sunset = today.sunset.substringAfter('T').ifBlank { "未取得" }
                detailRow(card, "日の出 ／ 日の入り", "$sunrise ／ $sunset")
            }
            wrap.addView(card)
            wrap
        })

        // ---- 端末AIの解説 (v0.1.52): the day's facts retold as a
        // few sentences of reasoning and advice, under the blocks
        // that show the facts themselves. The card joins only when
        // the on-device AI can actually write it: a cached text
        // shows at once, a live generation shows 生成中 while it
        // runs, and a device already settled as unusable (or with
        // no model yet) never shows the card at all — the pre-AI
        // detail screen is the fallback, unchanged. Home's short
        // line is untouched; this is the detailed surface
        // (docs/FEATURE_v0.1.52.md). ----
        val explainFacts = detailFacts(days.selected, today, advice, pres)
        val knownAi = aiBackend.knownStatus()
        if (advice.clothing != null && !advice.clothingPartial && !advice.finished &&
            (aiBackend.cachedExplanation(explainFacts) != null ||
                (knownAi != OnDeviceStatus.UNAVAILABLE && knownAi != OnDeviceStatus.NEEDS_DOWNLOAD))
        ) {
            val explainCard = aiExplainCard()
            col.addView(explainCard.root)
            loadAiExplanation(explainFacts, explainCard)
        }

        col.addView(TextView(this).apply {
            text = if (backupMode) {
                "データ： MET Norway（CC BY 4.0）"
            } else {
                "データ： Open-Meteo（CC BY 4.0）"
            }
            textSize = 13f; setTextColor(sub)
            setPadding(0, dp(16), 0, 0)
        })
        content.removeAllViews()
        val sv = scrollOf(col)
        detailScrollView = sv
        content.addView(sv)
        // Restore after layout so the scroll range reflects the new content.
        if (detailScrollY > 0) {
            val y = detailScrollY
            sv.post { sv.scrollTo(0, y) }
        }
    }

    /** One unit per chart and one slot per clock hour, including omitted rows. */
    internal class DetailChartSeries(val range: IntRange, entries: List<HourEntry>) {
        private val samples = entries.associateBy { it.hour }.filterKeys { it in range }
        val probability = samples.values.any { it.precipProb != null && it.precipProb in 0..100 }
        val rain = range.associateWith { hour ->
            val entry = samples[hour]
            if (probability) entry?.precipProb?.takeIf { it in 0..100 }?.toDouble()
            else entry?.precip?.takeIf { it.isFinite() && it >= 0.0 }
        }
        val peakRain = rain.mapNotNull { (hour, value) -> value?.let { hour to it } }.maxByOrNull { it.second }
        val temperatureRuns: List<List<HourEntry>> = buildList {
            var run = mutableListOf<HourEntry>()
            for (hour in range) {
                val entry = samples[hour]
                if (entry != null && entry.apparent.isFinite()) {
                    if (run.isEmpty()) add(run)
                    run.add(entry)
                } else if (run.isNotEmpty()) {
                    run = mutableListOf()
                }
            }
        }
        private val temperatures = temperatureRuns.flatten()
        val warmest = temperatures.maxByOrNull { it.apparent }
        val coolest = temperatures.minByOrNull { it.apparent }

        fun rainText(value: Double): String = when {
            probability -> "${value.toInt()}%"
            value == 0.0 -> "0 mm"
            value < 0.1 -> "0.1 mm未満"
            else -> "%.1f mm".format(value)
        }

        fun legend(largeType: Boolean = false): String = buildString {
            val separator = if (largeType) "\n" else "　"
            append(if (warmest == null) "体感温度は未取得" else "線＝体感（℃）")
            append('\n')
            if (peakRain == null) {
                append("×＝降水データ未取得（全時間）")
            } else {
                append(if (probability) "棒＝降水確率（%）" else "棒＝雨量（mm）")
                if (rain.containsValue(0.0)) append("${separator}─＝${rainText(0.0)}")
                val missing = rain.filterValues { it == null }.keys
                if (missing.isNotEmpty()) {
                    append("${separator}×＝未取得")
                    if ((largeType || rain.size > 6) && missing.size <= 2) {
                        append(missing.joinToString("・", "（", "）", transform = ::forecastHour))
                    }
                }
            }
        }

        val description: String get() = buildString {
            append("時間別のグラフ。")
            if (warmest != null && coolest != null) {
                append("体感温度は最高 %.1f℃（%s）、最低 %.1f℃（%s）。".format(
                    warmest.apparent, forecastHour(warmest.hour), coolest.apparent, forecastHour(coolest.hour)))
            } else append("体感温度は全時間未取得。")
            if (peakRain == null) {
                append("降水データは全時間未取得。")
            } else {
                append(if (probability) "降水確率。" else "雨量。")
                // Report values and times for short series. For a variable 24-hour day,
                // report the peak and missing count; the hourly table has every value.
                val groups = mutableListOf<IntRange>()
                for (hour in range) {
                    if (hour == range.first || rain[hour] != rain[hour - 1]) groups.add(hour..hour)
                    else groups[groups.lastIndex] = groups.last().first..hour
                }
                if (groups.size <= 6) {
                    append(groups.joinToString("、") { hours ->
                        val end = if (hours.first == hours.last) "" else "から${forecastHour(hours.last)}"
                        val value = rain[hours.first]?.let(::rainText) ?: "未取得"
                        "${forecastHour(hours.first)}${end}は$value"
                    })
                } else {
                    append("${forecastHour(peakRain.first)}に最大${rainText(peakRain.second)}")
                    val missing = rain.values.count { it == null }
                    if (missing > 0) append("、未取得は${missing}時間")
                }
                append("。")
            }
            append("各時刻の値は「時間別の予報」で確認できます。")
        }
    }

    private inner class TempChartView(
        ctx: Context,
        private val series: DetailChartSeries,
        private val nowHour: Int,
        private val lineColor: Int,
        private val fillColor: Int,
        private val barColor: Int,
        private val labelColor: Int,
        private val paperColor: Int
    ) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (series.range.isEmpty() || width == 0 || height == 0) return
            val d = resources.displayMetrics.density
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = labelColor
                textSize = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
            }
            val textH = textPaint.descent() - textPaint.ascent()
            val labelY = height - textPaint.descent() - 2f * d
            val rainBase = labelY + textPaint.ascent() - 9f * d
            val rainH = 32f * d
            val tempTop = textH + 5f * d
            val tempBase = rainBase - rainH - textH - 12f * d

            val pitch = width.toFloat() / series.range.count()
            fun x(hour: Int) = (hour - series.range.first + 0.5f) * pitch
            fun labelLeft(label: String, hour: Int) =
                (x(hour) - textPaint.measureText(label) / 2f)
                    .coerceIn(0f, (width - textPaint.measureText(label)).coerceAtLeast(0f))
            fun drawLabel(label: String, hour: Int, y: Float) {
                canvas.drawText(label, labelLeft(label, hour), y, textPaint)
            }

            val warm = series.warmest
            val cool = series.coolest
            if (warm != null && cool != null && tempBase > tempTop) {
                val pad = if (warm.apparent - cool.apparent < 2.0) 1.0 else 0.7
                val span = warm.apparent - cool.apparent + 2 * pad
                fun y(e: HourEntry) = tempTop + ((warm.apparent + pad - e.apparent) / span).toFloat() * (tempBase - tempTop)
                val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineColor }
                val linePaint = Paint(inkPaint).apply {
                    style = Paint.Style.STROKE; strokeWidth = 2f * d
                    strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
                for (run in series.temperatureRuns) {
                    val first = run.first()
                    if (run.size == 1) {
                        canvas.drawCircle(x(first.hour), y(first), 2.5f * d, inkPaint)
                        continue
                    }
                    val path = Path().apply {
                        moveTo(x(first.hour), y(first))
                        for (i in 1 until run.size) lineTo(x(run[i].hour), y(run[i]))
                    }
                    val area = Path(path).apply {
                        lineTo(x(run.last().hour), tempBase); lineTo(x(first.hour), tempBase); close()
                    }
                    canvas.drawPath(area, fillPaint)
                    canvas.drawPath(path, linePaint)
                }
                fun labelPoint(e: HourEntry, baseline: Float) {
                    canvas.drawCircle(x(e.hour), y(e), 3f * d, inkPaint)
                    drawLabel("${fmt(e.apparent)}℃", e.hour, baseline)
                }
                val highLabelY = y(warm) - textPaint.descent() - 4f * d
                labelPoint(warm, highLabelY)
                if (cool.hour != warm.hour) {
                    labelPoint(cool, maxOf(highLabelY + textH, y(cool) - textPaint.descent() - 4f * d))
                }
                series.temperatureRuns.firstNotNullOfOrNull { run -> run.find { it.hour == nowHour } }?.let { e ->
                    canvas.drawCircle(x(e.hour), y(e), 4.5f * d, Paint(inkPaint).apply { color = paperColor })
                    canvas.drawCircle(x(e.hour), y(e), 2.4f * d, inkPaint)
                }
            }

            // The separate rain band keeps the zero and unavailable marks clear of the temperature fill.
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = barColor; strokeWidth = 1.7f * d; strokeCap = Paint.Cap.ROUND
            }
            val zeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(barColor, 76); strokeWidth = 1.1f * d; strokeCap = Paint.Cap.ROUND
            }
            val halfBar = minOf(6f * d, pitch * 0.29f)
            val cross = minOf(3f * d, pitch * 0.25f)
            val peak = series.peakRain
            val ceiling = if (series.probability) 100.0 else peak?.second ?: 0.0
            fun barHeight(value: Double) = maxOf(4f * d, (value / ceiling).toFloat() * rainH)
            // Short outings have room to read each value directly above its mark.
            val labelEveryValue = series.rain.size <= 6 && series.rain.all { (hour, rain) ->
                val value = rain?.let(series::rainText) ?: "未取得"
                maxOf(textPaint.measureText(value), textPaint.measureText(forecastHour(hour))) + 8f * d <= pitch
            }
            for ((hour, rain) in series.rain) {
                val cx = x(hour)
                when (rain) {
                    null -> {
                        canvas.drawLine(cx - cross, rainBase - 2 * cross, cx + cross, rainBase, paint)
                        canvas.drawLine(cx + cross, rainBase - 2 * cross, cx - cross, rainBase, paint)
                    }
                    0.0 -> canvas.drawLine(cx - halfBar * 0.7f, rainBase, cx + halfBar * 0.7f, rainBase, zeroPaint)
                    else -> canvas.drawRect(cx - halfBar, rainBase - barHeight(rain), cx + halfBar, rainBase, paint)
                }
                if (labelEveryValue) {
                    val value = rain?.let(series::rainText) ?: "未取得"
                    val markHeight = if (rain != null && rain > 0.0) barHeight(rain) else 2 * cross
                    drawLabel(value, hour, rainBase - markHeight - textPaint.descent() - 3f * d)
                }
            }
            if (!labelEveryValue && peak != null && peak.second > 0.0) {
                drawLabel("${forecastHour(peak.first)} ${series.rainText(peak.second)}", peak.first,
                    rainBase - barHeight(peak.second) - textPaint.descent() - 3f * d)
            }

            val lastHour = series.range.last
            val lastLeft = labelLeft(forecastHour(lastHour), lastHour)
            var right = -8f * d
            for (hour in series.range) {
                if (series.range.count() > 6 && hour != series.range.first && hour != lastHour && hour % 6 != 0) continue
                val label = forecastHour(hour)
                val left = labelLeft(label, hour)
                val edge = left + textPaint.measureText(label)
                if (left < right + 6f * d ||
                    (hour != series.range.first && hour != lastHour && edge + 6f * d > lastLeft)) continue
                canvas.drawText(label, left, labelY, textPaint)
                right = edge
            }
        }
    }

    /** Pressure sparkline (v0.1.8): the day's pressure as one quiet line, dot at the lowest point. */
    private inner class PressureSparkView(
        ctx: Context,
        private val values: List<Double>,
        private val lineColor: Int
    ) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (values.size < 2) return
            val d = resources.displayMetrics.density
            val padX = 4f * d
            val padY = 6f * d
            val plotW = width - padX * 2
            val plotH = height - padY * 2
            if (plotW <= 0f || plotH <= 0f) return
            var minV = values.minOrNull() ?: 0.0
            var maxV = values.maxOrNull() ?: 0.0
            if (maxV - minV < 8.0) {
                val mid = (minV + maxV) / 2.0
                minV = mid - 4.0
                maxV = mid + 4.0
            } else {
                maxV += 0.3
                minV -= 0.3
            }
            fun x(i: Int): Float = padX + i / (values.size - 1).toFloat() * plotW
            fun y(v: Double): Float =
                padY + ((maxV - v) / (maxV - minV)).toFloat() * plotH
            val path = Path()
            values.forEachIndexed { i, v ->
                if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = lineColor; style = Paint.Style.STROKE
                strokeWidth = 1.6f * d
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            })
            val minIdx = values.indices.minByOrNull { values[it] } ?: 0
            canvas.drawCircle(
                x(minIdx), y(values[minIdx]), 3f * d,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineColor }
            )
        }
    }

    /**
     * Settings (v0.1.8): radio buttons are gone. The selected radio
     * rendered as an unexplained black disc on the real device, and a
     * list of circles + labels is a *reading* UI, not an operating one.
     * 体感/感度 are now segmented controls — the tab bar's own pattern
     * (solid pill = selected) — and 地点 is a chip grid, which turns
     * eight 48dp rows into two 48dp rows. Descriptions shrink to one
     * short line that names only what changes at the extremes; the
     * middle option is inferable. The screen still stays put when a
     * value changes (v0.1.5): its job is 申告, and the control itself
     * shows the new state.
     */
    private var settingsAnchor: String? = null
    private var settingsAnnouncement: String? = null

    private fun settingChanged(key: String, message: String) {
        settingsAnchor = key
        settingsAnnouncement = message
    }

    private fun accessibilityFocus(v: View): View? {
        if (v.isAccessibilityFocused) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            accessibilityFocus(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun settingsSectionCard(
        title: String,
        icon: IconKind,
        desc: String? = null,
        topMarginDp: Int = 12,
        body: LinearLayout.() -> Unit
    ): LinearLayout {
        val card = paperSection(topMarginDp)
        card.addView(sectionHeading(icon, title))
        if (desc != null) card.addView(sectionDesc(desc))
        val contentWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
            body()
        }
        card.addView(contentWrap)
        return card
    }

    private fun settingsActionRow(
        icon: IconKind,
        label: String,
        value: String,
        tag: String? = null,
        onClick: () -> Unit
    ): LinearLayout {
        val stacked = fontScale() >= 1.5f
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            background = rule(withAlpha(ink, 150))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(8), 0, dp(8))
            background = ghostBg(16)
            isClickable = true
            isFocusable = true
            if (tag != null) this.tag = tag
            contentDescription = "$label、$value"
            setOnClickListener { onClick() }
        }
        val iv = IconView(this, icon, vermilion).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(iv, LinearLayout.LayoutParams(dp(20), dp(20)))
        val labelView = TextView(this).apply {
            text = label
            textSize = 16f
            setTextColor(ink)
            useMincho()
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val valueView = TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(sub)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (stacked) {
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), 0, dp(8), 0)
                addView(labelView)
                addView(valueView.apply { setPadding(0, dp(2), 0, 0) })
            }
            row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            row.addView(
                labelView.apply { setPadding(dp(8), 0, dp(8), 0) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(valueView)
        }
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 18f
            setTextColor(sub)
            setPadding(dp(6), 0, 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        card.addView(row)
        return card
    }

    private fun openDressUp(
        weather: PersonSpec = homePerson() ?: PersonFigure.spec(3, Rules.UmbrellaLevel.NONE, 0.0),
        onClose: () -> Unit = {}
    ) {
        val dialog = showDressUp(this, weather,
            skyView.skyState?.discColor ?: Himekuri.color(SkyGroup.CLOUDY), isDark)
        trackSettingsDialog(dialog, onClose)
    }

    private fun showSettings() {
        val previous = content.findViewWithTag<ScrollView>("settings-scroll")
        val oldY = previous?.scrollY ?: 0
        val oldFocus = previous?.findFocus()?.tag as? String
        val oldA11y = previous?.let(::accessibilityFocus)?.tag as? String
        val col = column()
        // No screen title (v0.1.7): the selected tab below already says 設定.
        col.addView(settingsActionRow(IconKind.PIN, "地点", city().name, tag = "area") { showAreaPicker() })

        val hours = prefs.outingHours()
        col.addView(settingsActionRow(IconKind.CLOCK, "外出する時間", hours.label, tag = "outing-hours") {
            pickOutingHours(returnTo = 2)
        })

        val feelValues = listOf(1, 0, -1)
        col.addView(settingsSectionCard("服装の目安", IconKind.SHIRT_LONG, "寒がりは厚め、暑がりは薄め") {
            addView(segmentedControl(
                listOf("寒がり", "ふつう", "暑がり"),
                feelValues.indexOf(feelOffset()).coerceAtLeast(0), "服装の目安"
            ) { i ->
                prefs.edit().putInt("feel", feelValues[i]).apply()
                TenkiWidgetProvider.requestUpdate(this@MainActivity)
                showScreen(2)
            })
        })

        val sensValues = listOf(0, 1, 2)
        col.addView(settingsSectionCard("気圧の注意", IconKind.PRESSURE_FALL, "多めなら小さな低下も表示") {
            addView(segmentedControl(
                listOf("少なめ", "ふつう", "多め"),
                sensValues.indexOf(sensitivity()).coerceAtLeast(0), "気圧の注意"
            ) { i ->
                prefs.edit().putInt("sens", sensValues[i]).apply()
                TenkiWidgetProvider.requestUpdate(this@MainActivity)
                showScreen(2)
            })
        })

        // 空の動き (v0.1.39): the user's own off switch for the living sky.
        val motionValues = listOf(true, false)
        col.addView(settingsSectionCard("空の動き", IconKind.SUN) {
            addView(segmentedControl(
                listOf("オン", "オフ"),
                motionValues.indexOf(skyMotion()).coerceAtLeast(0), "空の動き"
            ) { i ->
                prefs.edit().putBoolean("skymotion", motionValues[i]).apply()
                applySkyMotion()
                showScreen(2)
            })
        })

        col.addView(settingsActionRow(IconKind.TEE, "人物の着せ替え", "色と柄", tag = "dress-up") {
            openDressUp()
        })

        // Show diagnostic actions only after the model status is known.
        val aiStatusText = TextView(this).apply {
            text = "状態を確認しています…"
            textSize = 14f; setTextColor(ink)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        val aiNoteText = TextView(this).apply {
            textSize = 13f; setTextColor(sub)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(8), 0, 0)
        }
        val aiErrorText = TextView(this).apply {
            textSize = 12f; setTextColor(sub)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(4), 0, 0)
        }
        lateinit var diagFold: LinearLayout
        lateinit var prepareAiButton: Button
        lateinit var tryAiButton: Button
        fun refreshAiError() {
            val detail = aiBackend.lastErrorDetail?.let { "直近のエラー（診断用）: $it" }.orEmpty()
            aiErrorText.text = detail
            aiErrorText.visibility = if (detail.isEmpty()) View.GONE else View.VISIBLE
        }
        fun refreshAiStatus() {
            val gen = ++settingsGen
            aiScope.launch {
                val check = aiBackend.status()
                if (gen != settingsGen || currentTab != 2) return@launch
                aiStatusText.text = check.reason
                diagFold.visibility = if (check.status == OnDeviceStatus.UNAVAILABLE &&
                    aiBackend.lastErrorDetail == null) View.GONE else View.VISIBLE
                tryAiButton.isEnabled = true
                tryAiButton.visibility = if (check.status == OnDeviceStatus.AVAILABLE ||
                    check.status == OnDeviceStatus.CHECK_FAILED) View.VISIBLE else View.GONE
                prepareAiButton.isEnabled =
                    check.status == OnDeviceStatus.NEEDS_DOWNLOAD ||
                        check.status == OnDeviceStatus.CHECK_FAILED
                prepareAiButton.visibility = if (prepareAiButton.isEnabled) View.VISIBLE else View.GONE
                refreshAiError()
            }
        }
        prepareAiButton = primaryButton("モデルを準備") {
            val gen = ++settingsGen
            prepareAiButton.isEnabled = false
            tryAiButton.isEnabled = false
            aiNoteText.text = "ダウンロードを始めます…"
            aiScope.launch {
                val ok = aiBackend.prepareModel { event ->
                    if (gen != settingsGen || currentTab != 2) return@prepareModel
                    aiNoteText.text = when (event) {
                        is DownloadEvent.Started -> "ダウンロード中…"
                        is DownloadEvent.Progress -> {
                            val pct = if (event.totalBytes > 0) {
                                (event.downloadedBytes * 100 / event.totalBytes).toInt()
                            } else {
                                -1
                            }
                            if (pct >= 0) "ダウンロード中… $pct%" else "ダウンロード中…"
                        }
                        is DownloadEvent.Completed -> "準備ができました"
                        is DownloadEvent.Failed -> "ダウンロードできませんでした"
                    }
                }
                if (gen != settingsGen || currentTab != 2) return@launch
                if (ok) aiNoteText.text = "準備ができました"
                refreshAiError()
                refreshAiStatus()
            }
        }
        tryAiButton = primaryButton("生成を試す") {
            val gen = ++settingsGen
            tryAiButton.isEnabled = false
            prepareAiButton.isEnabled = false
            aiNoteText.text = "生成しています…"
            aiScope.launch {
                val outcome = try {
                    "生成できました: ${aiBackend.verifyGeneration()}"
                } catch (e: AiException) {
                    "生成できませんでした"
                }
                if (gen != settingsGen || currentTab != 2) return@launch
                aiNoteText.text = outcome
                refreshAiStatus()
            }
        }
        prepareAiButton.visibility = View.GONE
        tryAiButton.visibility = View.GONE
        val aiDiagBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
            addView(
                prepareAiButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                tryAiButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            )
            addView(aiNoteText)
            addView(aiErrorText)
        }
        col.addView(settingsSectionCard(
            "端末AI",
            IconKind.CHART,
            "予報にひとことや解説を添えます"
        ) {
            addView(aiStatusText)
            diagFold = disclosure("設定・診断") {
                (aiDiagBody.parent as? ViewGroup)?.removeView(aiDiagBody)
                aiDiagBody
            }.apply {
                visibility = View.GONE
                setPadding(0, dp(6), 0, 0)
            }
            addView(diagFold)
        })
        refreshAiError()
        refreshAiStatus()

        col.addView(TextView(this).apply {
            text = "天気のこたえ v${packageManager.getPackageInfo(packageName, 0).versionName}"
            textSize = 13f; setTextColor(sub)
            setPadding(0, dp(24), 0, 0)
            if (fontScale() <= 1f) lineHeight = dp(21)
            // 見た目テストの隠し入口: 版表示の長押し。
            tag = "version"
            minHeight = dp(72)
            setOnLongClickListener { showPersonTest(); true }
        })
        content.removeAllViews()
        val scroller = scrollOf(col).apply { tag = "settings-scroll" }
        content.addView(scroller)
        val changed = settingsAnchor
        val announcement = settingsAnnouncement
        settingsAnchor = null
        settingsAnnouncement = null
        if (previous != null) scroller.post {
            // Restore the same input mode. A touch adjustment should not steal keyboard focus.
            val keyboard = oldFocus?.let { scroller.findViewWithTag<View>(changed ?: it) }
            keyboard?.requestFocus()
            val a11y = oldA11y?.let { scroller.findViewWithTag<View>(changed ?: it) }
            a11y?.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            scroller.scrollTo(0, oldY)
            if (announcement != null) scroller.announceForAccessibility(announcement)
        }
    }

    private fun portraitDisc(): Drawable = LayerDrawable(arrayOf(
        Himekuri.disc(skyView.skyState?.discColor ?: Himekuri.color(SkyGroup.CLOUDY))
    )).apply {
        setLayerSize(0, dp(220), dp(220))
        setLayerGravity(0, Gravity.CENTER)
    }

    private fun previewWeather(today: DayForecast?, autoRank: Int) = PersonFigure.spec(
        autoRank,
        today?.let { Rules.umbrella(it).level } ?: Rules.UmbrellaLevel.NONE,
        today?.uvMax ?: 0.0,
        snow = today?.hours?.any { it.weatherCode in PersonFigure.SNOW_CODES } ?: false
    )

    /**
     * 見た目テスト (v0.1.19): a sandbox for the layered person. The
     * top half is the day's sky (its time of day switchable) with the
     * person composited by the very same [PersonComposer] at Home's
     * size language; below, one segmented control per slot — 服装 /
     * 頭 / 首 / 持ち物 — each with 自動 first, meaning "whatever
     * today's data says". Every tap rebuilds the screen (the app's
     * settings pattern), so the preview is always the current
     * selection. Nothing here is persisted and Home never reads it.
     */
    private fun showPersonTest() {
        subScreen = SubScreen.PERSON_TEST
        updateBackCallback()
        val today = forecast?.day(todayStr())
        val autoRank = today?.let { Rules.clothing(it, feelOffset()).rank } ?: 3
        val auto = previewWeather(today, autoRank)
        val spec = testSpec(auto)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // ---- sky + person preview: rounded sky window so there is no hard horizontal seam ----
        val previewRadius = dp(24).toFloat()
        val preview = FrameLayout(this).apply {
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, previewRadius)
                }
            }
            clipToOutline = true
            foreground = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = previewRadius
                setStroke(dp(1), argb(140, 255, 255, 255))
            }
        }
        val sky = SkyView(this)
        sky.skyState = testSkyState(today)
        preview.addView(
            sky,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val personH = 240
        val pv = PersonView(this, spec)
        pv.contentDescription = "見た目テストのプレビュー"
        val pLp = FrameLayout.LayoutParams(
            dp((personH * 0.66f).roundToInt()),
            dp((personH * (1f + PersonFigure.padTopRatio(spec))).roundToInt())
        )
        pLp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        pLp.bottomMargin = dp(8)
        preview.addView(pv, pLp)
        root.addView(
            preview,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(310)).apply {
                leftMargin = dp(16)
                rightMargin = dp(16)
                topMargin = dp(12)
            }
        )

        // ---- slot controls ----
        val col = column().apply { setPadding(dp(20), dp(12), dp(20), dp(24)) }
        fun control(
            title: String, labels: List<String>, selected: Int, perRow: Int = labels.size,
            onSelect: (Int) -> Unit
        ) {
            val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            labels.chunked(perRow).forEachIndexed { row, part ->
                val start = row * perRow
                rows.addView(
                    segmentedControl(part, selected - start) { onSelect(start + it) },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { if (row > 0) topMargin = dp(8) }
                )
            }
            col.addView(paperSection(if (col.childCount == 0) 0 else 12).apply {
                addView(sectionHeading(null, title))
                addView(rows, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) })
            })
        }

        control("空の時刻", listOf("現在", "昼", "夕方", "夜"), testSky) {
            testSky = it; showPersonTest()
        }

        control("服装", listOf("自動", "半袖T", "長袖シャツ", "カーディガン", "薄手アウター", "コート", "冬コート", "ダウン"),
            testOutfit + 1, perRow = 2
        ) { testOutfit = it - 1; showPersonTest() }

        control("頭", listOf("自動", "なし", "帽子", "ニット帽"), testHead + 1, perRow = 2) {
            testHead = it - 1; showPersonTest()
        }

        control("首", listOf("自動", "なし", "マフラー"), testNeck + 1, perRow = 2) {
            testNeck = it - 1; showPersonTest()
        }

        control("持ち物", listOf("自動", "なし", "傘", "折りたたみ", "日傘"),
            testHeld + 1, perRow = 2
        ) { testHeld = it - 1; showPersonTest() }

        val back = primaryButton("設定にもどる") { showScreen(2) }
        val backLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        backLp.topMargin = dp(28)
        back.layoutParams = backLp
        col.addView(back)

        root.addView(
            scrollOf(col),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        content.removeAllViews()
        content.addView(
            root,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /** The day's auto spec with the test screen's pinned slots laid over it. */
    private fun testSpec(auto: PersonSpec): PersonSpec {
        var s = auto
        if (testOutfit >= 0) {
            val r = testOutfit
            // The outfit-linked elements are re-derived from the
            // picked outfit (v0.1.20), not inherited from the day's
            // auto spec — a hand-picked summer outfit no longer
            // keeps the cold day's muffler. The neck lands here from the outfit; an
            // explicit 首 pin below still wins over it, and putting
            // 首 back to 自動 returns it to the outfit.
            val linked = PersonFigure.outfitLinked(r)
            s = s.copy(
                garment = PersonFigure.garmentOf(r),
                neck = linked.neck,
                mittens = linked.mittens,
                shiver = linked.shiver,
                sweat = linked.sweat
            )
        }
        if (testHead >= 0) {
            val h = when (testHead) {
                1 -> PersonHead.CAP
                2 -> PersonHead.KNITCAP
                else -> PersonHead.NONE
            }
            s = s.copy(head = h)
        }
        if (testNeck >= 0) {
            s = s.copy(neck = if (testNeck == 1) PersonNeck.MUFFLER else PersonNeck.NONE)
        }
        if (testHeld >= 0) {
            val held = when (testHeld) {
                1 -> PersonHeld.OPEN
                2 -> PersonHeld.FOLDED
                3 -> PersonHeld.PARASOL
                else -> PersonHeld.NONE
            }
            s = s.copy(held = held)
        }
        return s
    }

    /** The test preview's sky: the day's weather at the chosen time of day. */
    private fun testSkyState(today: DayForecast?): SkyView.State {
        val sunriseMin = today?.let { minutesOf(it.sunrise, 360) } ?: 360
        val sunsetMin = today?.let { minutesOf(it.sunset, 1080) } ?: 1080
        val minutes = when (testSky) {
            1 -> 720f
            2 -> (sunsetMin - 30).toFloat()
            3 -> 1410f
            else -> nowMinutesFloat()
        }
        val dayness = daynessAt(minutes, sunriseMin, sunsetMin)
        val warm = warmAt(minutes, sunriseMin, sunsetMin)
        val hour = nowHourTokyo()
        val w = skyWeather(today?.hours?.minByOrNull { kotlin.math.abs(it.hour - hour) })
        // The preview's scene follows its chosen time of day, not
        // the wall clock (v0.1.41): 昼 is the light scene and 夜 the
        // dark one whatever the device's mode or the real hour is.
        val sd = sceneDarkAt(minutes, sunriseMin, sunsetMin)
        return SkyView.State(
            sd, warm,
            sunriseMin, sunsetMin, dayness,
            w.cloudiness, w.cloudDark, w.rainLevel, w.snow, w.fog, w.group
        )
    }

    private fun segmentedControl(
        labels: List<String>,
        selected: Int,
        group: String? = null,
        onSelect: (Int) -> Unit
    ): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                setColor(withAlpha(ink, 14))
                cornerRadius = dp(8).toFloat()
            }
        }
        labels.forEachIndexed { i, label ->
            val tv = TextView(this).apply {
                text = label
                textSize = 16f
                gravity = Gravity.CENTER
                contentDescription = if (group != null) "$group、$label" else label
                isClickable = true
                isFocusable = true
                minHeight = dp(48)
                isSelected = i == selected
                if (group != null) tag = "$group/$label"
                if (i == selected) {
                    background = solidBgStates(accent, 8)
                    setTextColor(onAccent(accent))
                    setTypeface(null, Typeface.BOLD)
                } else {
                    background = ghostBg(24)
                    setTextColor(sub)
                    setTypeface(null, Typeface.NORMAL)
                }
                setOnClickListener {
                    if (group != null && i == selected) return@setOnClickListener
                    if (group != null) settingChanged("$group/$label", "$group を $label に変更しました")
                    onSelect(i)
                }
            }
            bar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    /**
     * 地域選び。初めて開いたときは予報より先にこれだけを見せ、選んだ街の予報を取りに行く。
     * あとからはホームの地域名と設定から開く。
     */
    private fun showAreaPicker() {
        val selected = ForecastStore.city(prefs)?.name
        subScreen = SubScreen.AREA
        updateBackCallback()
        (tabBar.parent as View).visibility = if (selected == null) View.GONE else View.VISIBLE
        val col = column()
        val heading = TextView(this).apply {
            text = "予報地点を選ぶ"
            textSize = 26f
            setTextColor(ink)
            useMincho()
            if (paint.measureText(text.toString()) > resources.displayMetrics.widthPixels - dp(40)) {
                text = "予報地点を\n選ぶ"
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }
        col.addView(heading)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val clear = TextView(this).apply {
            tag = "area-clear"
            text = "×"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = ghostBg(8)
            contentDescription = "検索をクリア"
            isFocusable = true
            visibility = View.GONE
        }
        val search = android.widget.EditText(this).apply {
            tag = "area-search"
            hint = if (fontScale() >= 1.5f) "都道府県・地点名" else "都道府県・代表地点で検索"
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(sub)
            setSingleLine()
            minHeight = dp(48)
            background = null
            setPadding(0, dp(8), 0, dp(8))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                    fillAreas(list, s?.toString().orEmpty(), selected)
                }
            })
        }
        clear.setOnClickListener {
            search.text.clear()
            search.requestFocus()
        }
        col.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rule(bottom = true)
            addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(clear, LinearLayout.LayoutParams(dp(48), dp(48)))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        col.addView(list)
        fillAreas(list, "", selected)
        // The field takes focus only when tapped, so the keyboard never covers the list on arrival.
        col.isFocusableInTouchMode = true
        content.removeAllViews()
        content.addView(scrollOf(col).apply {
            tag = "area-picker"
            // A smooth focus scroll towards the old position can outlive the
            // keyboard resize and move the field entirely above the screen.
            isSmoothScrollingEnabled = false
            // adjustResize also works on Android 11 devices where the child does
            // not receive IME insets. Compare the visible window, not list height:
            // removing the tabs increases the list height and must not toggle it back.
            val visible = android.graphics.Rect()
            fun keyboardOpen(): Boolean {
                getWindowVisibleDisplayFrame(visible)
                val typing = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                } else false
                return typing || (visible.height() > 0 &&
                    resources.displayMetrics.heightPixels - visible.height() > dp(100))
            }
            // Keep the same stations in view when the title comes back. The
            // platform may scroll to the cursor before the resize is delivered.
            var listOffset = -1
            setOnScrollChangeListener { _, _, y, _, _ ->
                if (heading.visibility == View.GONE && keyboardOpen()) listOffset = y - list.top
            }
            list.addOnLayoutChangeListener { _, _, top, _, _, _, oldTop, _, _ ->
                if (heading.visibility == View.VISIBLE && top > oldTop && listOffset >= 0) {
                    scrollTo(0, top + listOffset)
                    listOffset = -1
                }
            }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (subScreen != SubScreen.AREA) return@addOnLayoutChangeListener
                val compact = keyboardOpen()
                // The system may already have scrolled to the old field position.
                // Reset only on opening the keyboard, never while browsing results.
                if (compact && heading.visibility == View.VISIBLE) {
                    listOffset = -1
                    post { scrollTo(0, 0) }
                } else if (!compact && listOffset >= 0 && search.hasFocus()) {
                    col.requestFocus()
                }
                heading.visibility = if (compact) View.GONE else View.VISIBLE
                col.setPadding(dp(20), if (compact) 0 else dp(24), dp(20), dp(24))
                (tabBar.parent as View).visibility = if (compact || selected == null) View.GONE else View.VISIBLE
            }
        })
    }

    private fun fillAreas(list: LinearLayout, query: String, selected: String?) {
        list.removeAllViews()
        val matches = Cities.grouped(query)
        val groups = matches.ifEmpty { Cities.grouped() }
        if (matches.isEmpty()) list.addView(TextView(this).apply {
            text = "該当なし。全${Cities.list.size}地点を表示"
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            textSize = 15f
            setTextColor(sub)
            setPadding(0, dp(8), 0, 0)
        })
        val columns = if (fontScale() >= 1.3f) 2 else 3
        for ((region, cities) in groups) {
            if (region != "北海道" && (query.isBlank() || groups.size > 1)) list.addView(TextView(this).apply {
                text = region
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(sub)
                setPadding(0, dp(20), 0, 0)
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            })
            for (rowCities in cities.chunked(columns)) {
                // Align the boxes, not the first baselines of one- and two-line labels.
                val row = LinearLayout(this).apply { isBaselineAligned = false }
                for (i in 0 until columns) {
                    val cell = rowCities.getOrNull(i)?.let { areaChip(it, it.name == selected) } ?: View(this)
                    row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (i > 0) leftMargin = dp(8)
                    })
                }
                list.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) })
            }
        }
    }

    private fun areaChip(area: City, selected: Boolean) = TextView(this).apply {
        val pref = area.prefecture
        // Show the prefecture when the city alone would require local knowledge.
        text = if (pref.dropLast(1) == area.name || area.name == "さいたま") area.name else {
            android.text.SpannableString("$pref\n${area.name}").apply {
                setSpan(android.text.style.RelativeSizeSpan(0.8f), 0, pref.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        textSize = 16f
        gravity = Gravity.CENTER
        contentDescription = "${area.name}、${area.prefecture}"
        tag = "地点/${area.name}"
        isSelected = selected
        isClickable = true
        isFocusable = true
        minHeight = dp(48)
        background = if (selected) solidBgStates(accent, 8) else chipGhostBg()
        setTextColor(if (selected) onAccent(accent) else ink)
        setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        setOnClickListener {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
            if (selected) {
                showScreen(currentTab)
                return@setOnClickListener
            }
            prefs.edit().putString("city", area.name).apply()
            TenkiWidgetProvider.requestUpdate(this@MainActivity)
            if (WidgetRefreshWorker.installed(this@MainActivity)) {
                WidgetRefreshWorker.refresh(this@MainActivity, replace = true)
            }
            // 選んだ街の答えをすぐ見せる。A city change supersedes any in-flight load (FETCH_REVIEW #2).
            currentTab = 0
            subScreen = SubScreen.NONE
            loadWeather(force = true)
            // 初回は地域が決まるまで時刻の見張りを始めていない。
            checkForecastTime()
        }
    }

    /** ホームの「今から22時の帰宅まで」と設定から開く、外出する時間の選択。 */
    private fun pickOutingHours(returnTo: Int) {
        val hours = prefs.outingHours()
        showOutingHoursPicker(this, hours, isDark) { selected ->
            settingChanged("outing-hours", "外出する時間を${selected.label}に変更しました")
            prefs.edit().putInt("outingStart", selected.start).putInt("outingEnd", selected.end).apply()
            TenkiWidgetProvider.requestUpdate(this)
            val available = showCachedForecast(city())
            showScreen(returnTo)
            if (!available) loadWeather()
            checkForecastTime()
        }.also { trackSettingsDialog(it) }
    }

    private fun chipGhostBg(): StateListDrawable = StateListDrawable().apply {
        fun face(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), withAlpha(sub, 120))
        }
        addState(intArrayOf(android.R.attr.state_pressed), face(withAlpha(ink, 40)))
        addState(intArrayOf(android.R.attr.state_focused), face(withAlpha(ink, 28)))
        addState(intArrayOf(), face(Color.TRANSPARENT))
    }

    private fun sectionDesc(text: String): TextView = TextView(this).apply {
        textSize = 13f; setTextColor(sub)
        this.text = if (paint.measureText(text) > resources.displayMetrics.widthPixels - dp(48)) {
            text.replace("、", "\n")
        } else text
        setPadding(0, dp(4), 0, 0)
        setLineSpacing(0f, 1.15f)
    }
}
