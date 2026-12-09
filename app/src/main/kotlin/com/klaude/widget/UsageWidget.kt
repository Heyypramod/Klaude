package com.klaude.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.klaude.MainActivity
import com.klaude.Prefs
import com.klaude.R
import com.klaude.Usage
import com.klaude.env.EnvStore
import com.klaude.pet.PetHost
import com.klaude.security.SafeLog
import com.klaude.sync.ClaudeSync
import com.klaude.clawd.ClawdStage
import com.mochi.android.CanvasRenderer
import com.mochi.art.Recorder
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import com.mochi.env.HeartsArt
import com.mochi.env.SkyState
import com.mochi.env.Theme
import java.time.Instant

class SquareWidget : UsageWidget()
class LargeWidget : UsageWidget()

/**
 * The home-screen widget (spec §13): provider and hearts, the large session percentage, Clawd
 * standing on the session bar in front of a quiet sky, and the weekly meter. RemoteViews cannot
 * animate cheaply, so each update draws one still pose; updates are driven by events (a tap, new
 * data, a quota reset alarm) plus the system's 30-minute refresh and a 15-minute job.
 */
open class UsageWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PET -> background(context) { app ->
                val frame = refresh(app, PetEvent.Tap)
                // Return to the baseline pose when the reaction ends, if that is soon.
                val wait = frame?.plan?.refreshAt?.let { it.toEpochMilli() - System.currentTimeMillis() }
                if (wait != null && wait in 1..MAX_WAIT_MS) { Thread.sleep(wait + 50); refresh(app) }
            }
            TICK -> background(context) { app -> refresh(app) }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = background(context) { app ->
        WidgetClock.updateSchedule(app, true) // again after a restart: the job is not persisted
        refresh(app)
        if (EnvStore.refreshIfDue(app)) refresh(app)
        ClaudeSync.sync(app)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        background(context) { app -> refresh(app) }

    override fun onEnabled(context: Context) = WidgetClock.updateSchedule(context, true)

    override fun onDisabled(context: Context) {
        if (allIds(context, AppWidgetManager.getInstance(context)).isEmpty()) WidgetClock.sync(context, widgets = false)
    }

    private fun background(context: Context, work: (Context) -> Unit) {
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try { work(app) } catch (e: Exception) { SafeLog.warn("Widget update failed", e) } finally { pending.finish() }
        }.start()
    }

    /** Everything one update draws, shared by all placed widgets. */
    internal class Frame(val model: WidgetModel, val plan: RenderPlan?, val hearts: Float, val sky: SkyState, val now: Instant)

    companion object {
        internal const val PET = "com.klaude.PET"
        internal const val TICK = "com.klaude.TICK"
        private const val MAX_WAIT_MS = 8_000L
        private const val MAX_BITMAP_W = 900f

        private val TEXT = intArrayOf(R.id.widget_status, R.id.session_percent, R.id.weekly_percent, R.id.session_label, R.id.weekly_label)

        internal fun allIds(context: Context, manager: AppWidgetManager) =
            listOf(UsageWidget::class.java, SquareWidget::class.java, LargeWidget::class.java)
                .flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }

        /** Reads the current state, feeds [event] to Clawd and redraws every placed widget. Blocking. */
        internal fun refresh(context: Context, event: PetEvent = PetEvent.QuotaChanged): Frame? {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return null
            val ids = allIds(app, manager)
            if (ids.isEmpty()) return null
            val frame = frame(app, event, Instant.now())
            for (id in ids) {
                val o = manager.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 300
                val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 150
                val layout = when (WidgetShape.of(w, h)) {
                    WidgetShape.SQUARE -> R.layout.widget_square
                    WidgetShape.LARGE -> R.layout.widget_large
                    WidgetShape.WIDE -> R.layout.usage_widget
                }
                manager.updateAppWidget(id, views(app, layout, w, h, frame, Prefs.themeMode(app), interactive = true))
            }
            scheduleReset(app, frame)
            return frame
        }

        fun refreshAsync(context: Context, event: PetEvent = PetEvent.QuotaChanged) {
            val app = context.applicationContext
            Thread { runCatching { refresh(app, event) }.onFailure { SafeLog.warn("Widget update failed", it) } }.start()
        }

        fun showDisconnected(context: Context) { runCatching { refresh(context) } }

        internal fun frame(context: Context, event: PetEvent, now: Instant): Frame {
            val disconnected = Prefs.disconnected(context)
            val usage = Usage.current(context, now)
            val base = WidgetModel.of(usage, now, disconnected)
            // A Claude incident shows on the status line; anything else stays quiet.
            val issue = if (usage.provider == com.klaude.usage.Provider.CLAUDE && !disconnected)
                ClaudeSync.status(context)?.takeIf { !it.ok } else null
            val model = if (issue != null) base.copy(status = base.status + " · Service issue") else base
            val plan = if (disconnected) null else PetHost.send(context, event, now)
            // Clawd's tile always shows the time of day; "Show environment" adds weather, sun and moon positions.
            val sky = if (Prefs.ambient(context)) EnvStore.sky(context, now)
                else SkyState.at(now, java.time.ZoneId.systemDefault(), null, com.mochi.engine.WeatherKind.CLEAR)
            return Frame(model, plan, plan?.hearts ?: PetHost.hearts(context, now), sky, now)
        }

        /** An inexact alarm just after the next real reset, so the widget does not show a finished window. */
        private fun scheduleReset(context: Context, frame: Frame) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = PendingIntent.getBroadcast(context, 3, Intent(context, UsageWidget::class.java).setAction(TICK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val next = Usage.current(context, frame.now).snapshot?.windows?.values?.mapNotNull { it.resetsAt }
                ?.filter { it.isAfter(frame.now) }?.minOrNull()
            if (next == null) alarms.cancel(pi) else alarms.set(AlarmManager.RTC, next.toEpochMilli() + 5_000, pi)
        }

        /**
         * Builds the widget for a layout and size in dp. Used for placed widgets, the in-app preview and
         * the test captures. Colours are Material 3 tokens: dynamic (wallpaper) on Android 12+, Klaude's
         * scheme before; the System theme follows dark mode, Light and Dark fix it.
         */
        internal fun views(
            context: Context, layout: Int, widthDp: Int, heightDp: Int, frame: Frame,
            mode: Prefs.ThemeMode, interactive: Boolean,
        ): RemoteViews = RemoteViews(context.packageName, layout).apply {
            val m = frame.model
            // The Claude logo stands for "Claude Usage"; only a state after it ("Disconnected", "Service issue") is text.
            val state = m.status.substringAfter(" · ", "")
            setTextViewText(R.id.widget_status, state)
            setViewVisibility(R.id.widget_status, if (state.isEmpty() || layout == R.layout.widget_square) View.GONE else View.VISIBLE)
            setContentDescription(R.id.widget_logo, if (state.isEmpty()) "Claude usage" else "Claude usage, $state")
            // After the logo, in serif: "Late night, plenty left". A state ("Disconnected") replaces it; stale or
            // missing numbers drop the second half, so the line never describes usage it doesn't know.
            // Launchers can't load an app's fonts, so the line is drawn into a bitmap in Newsreader; its text
            // is the image's content description.
            var headline: Triple<String, String?, Float>? = null
            if (layout != R.layout.widget_square) {
                var greeting = if (state.isEmpty()) Headline.greeting(frame.now.atZone(java.time.ZoneId.systemDefault()).hour) else ""
                var room = if (state.isEmpty()) Headline.room(m) else null
                // Drop what doesn't fit rather than cut it to "…": first the room phrase, then the greeting
                // when "Updated …" needs the row.
                val large = layout == R.layout.widget_large
                val (padDp, _) = radii(context)
                val tileDp = sizes(layout, widthDp, heightDp, padDp.toInt()).first
                val avail = (if (large) widthDp - 2 * padDp - 4 else widthDp - tileDp - 2 * padDp - 12) - (if (large) 20 else 18) - 7
                val sp = (if (large) 17f else 16f) * context.resources.configuration.fontScale
                fun width(text: String, font: Int, size: Float) = android.graphics.Paint().apply {
                    typeface = context.resources.getFont(font); textSize = size }.measureText(text)
                if (room != null && width("$greeting,", R.font.newsreader, sp) + HEADLINE_GAP + width(room, R.font.newsreader_italic, sp) > avail) room = null
                if (m.updated.isNotEmpty() && greeting.isNotEmpty() &&
                    width(greeting, R.font.newsreader, sp) + 6 + width(m.updated, R.font.inter, 12f * context.resources.configuration.fontScale) > avail) greeting = ""
                if (greeting.isNotEmpty()) headline = Triple(if (room != null) "$greeting," else greeting, room, sp)
                setViewVisibility(R.id.widget_headline, if (headline == null) View.GONE else View.VISIBLE)
                setContentDescription(R.id.widget_headline, headline?.let { listOfNotNull(it.first, it.second).joinToString(" ") })
            }
            setTextViewText(R.id.session_percent, m.sessionPercent)
            setTextViewText(R.id.session_label, m.sessionLabel)
            setTextViewText(R.id.session_reset, m.sessionReset)
            setTextViewText(R.id.weekly_label, m.weeklyLabel)
            setTextViewText(R.id.weekly_percent, m.weeklyPercent)
            setTextViewText(R.id.weekly_reset, m.weeklyReset)
            setTextViewText(R.id.widget_updated, m.updated)
            setViewVisibility(R.id.widget_updated, if (m.updated.isEmpty()) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.widget_quotas, if (m.disconnected) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.hearts, if (frame.plan == null) View.GONE else View.VISIBLE)
            setContentDescription(R.id.hearts, HeartsArt.describe(frame.hearts))
            setContentDescription(R.id.stage, "Clawd, ${HeartsArt.describe(frame.hearts)}" + if (interactive) ". Tap to pet." else "")

            val density = context.resources.displayMetrics.density
            val (pad, inner) = radii(context)
            val size = sizes(layout, widthDp, heightDp, pad.toInt())
            val square = layout == R.layout.widget_square
            if (Build.VERSION.SDK_INT >= 31) {
                // Material 3: padding = background radius − inner radius, so the picture tile's corners are
                // concentric with the card's. Android 12+ launchers choose both radii.
                val padPx = (pad * density).toInt()
                setViewPadding(R.id.usage, padPx, padPx, padPx, padPx)
                for (id in CORNERS) {
                    setViewLayoutWidth(id, inner, android.util.TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(id, inner, android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
                // The picture tile stays square beside the text in the wide widget.
                if (layout == R.layout.usage_widget)
                    setViewLayoutWidth(R.id.tile, size.first.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
            }
            // Bitmaps (bars, hearts) are drawn in the Material 3 scheme; with the System theme on Android 12+
            // a light and a dark copy go to the launcher, which shows the one for the current mode.
            val follow = mode == Prefs.ThemeMode.SYSTEM
            val dual = follow && Build.VERSION.SDK_INT >= 31
            val themes = if (dual) listOf(Theme.LIGHT, Theme.DARK) else listOf(Prefs.theme(context, mode))
            val schemes = themes.map { scheme(context, it) }
            setImageViewBitmap(R.id.stage, stage(context, size.first, size.second, density, frame))
            val hearts = schemes.map { hearts(size.third, density, frame.hearts, it) }
            val barW = if (square) 3 else 4; val barH = if (square) 16 else 36
            val sessionBar = schemes.map { bar(barW, barH, density, m.sessionFraction, m.stale, it, it.session) }
            val weeklyBar = schemes.map { bar(barW, barH, density, m.weeklyFraction, m.stale, it, it.weekly) }
            val headlines = headline?.let { (first, room, sp) -> schemes.map { headlineArt(context, first, room, sp, density, it) } }
            if (dual) {
                fun icon(b: Bitmap) = Icon.createWithBitmap(b)
                if (headlines != null) setIcon(R.id.widget_headline, "setImageIcon", icon(headlines[0]), icon(headlines[1]))
                setIcon(R.id.hearts, "setImageIcon", icon(hearts[0]), icon(hearts[1]))
                setIcon(R.id.session_meter, "setImageIcon", icon(sessionBar[0]), icon(sessionBar[1]))
                setIcon(R.id.weekly_meter, "setImageIcon", icon(weeklyBar[0]), icon(weeklyBar[1]))
            } else {
                if (headlines != null) setImageViewBitmap(R.id.widget_headline, headlines[0])
                setImageViewBitmap(R.id.hearts, hearts[0])
                setImageViewBitmap(R.id.session_meter, sessionBar[0])
                setImageViewBitmap(R.id.weekly_meter, weeklyBar[0])
            }
            // Card, text and tile corners use the colour tokens straight from resources. With the System theme
            // the layout's own tokens already follow dark mode (and the wallpaper on Android 12+). A fixed
            // Light or Dark theme points them at that half of the scheme.
            if (!follow) {
                val dark = themes.single() == Theme.DARK
                setInt(android.R.id.background, "setBackgroundResource",
                    if (dark) R.drawable.widget_background_dark else R.drawable.widget_background_light)
                val text = if (square) intArrayOf(R.id.widget_status, R.id.session_percent, R.id.weekly_percent) else TEXT
                val meta = if (square) intArrayOf(R.id.session_reset, R.id.weekly_reset, R.id.session_label, R.id.weekly_label)
                    else intArrayOf(R.id.session_reset, R.id.weekly_reset)
                val onSurface = if (dark) R.color.m3_dark_on_surface else R.color.m3_light_on_surface
                val onSurfaceVariant = if (dark) R.color.m3_dark_on_surface_variant else R.color.m3_light_on_surface_variant
                val card = if (dark) R.color.m3_dark_widget_background else R.color.m3_light_widget_background
                fun color(id: Int, res: Int) = if (Build.VERSION.SDK_INT >= 31) setColorStateList(id, "setTextColor", res)
                    else setTextColor(id, context.getColor(res))
                for (id in text) color(id, onSurface)
                for (id in meta) color(id, onSurfaceVariant)
                if (square) {
                    setInt(R.id.widget_updated, "setBackgroundResource", if (dark) R.drawable.widget_chip_dark else R.drawable.widget_chip_light)
                    color(R.id.widget_updated, if (dark) R.color.m3_dark_on_primary_container else R.color.m3_light_on_primary_container)
                } else color(R.id.widget_updated, if (dark) R.color.m3_dark_secondary else R.color.m3_light_secondary)
                for (id in CORNERS) if (Build.VERSION.SDK_INT >= 31) setColorStateList(id, "setImageTintList", card)
                    else setInt(id, "setColorFilter", context.getColor(card))
            }
            if (interactive) {
                setOnClickPendingIntent(R.id.usage, PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java).putExtra("overview", true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                setOnClickPendingIntent(R.id.stage, PendingIntent.getBroadcast(context, 1,
                    Intent(context, UsageWidget::class.java).setAction(PET), PendingIntent.FLAG_IMMUTABLE))
            }
        }

        private val CORNERS = intArrayOf(R.id.corner_tl, R.id.corner_tr, R.id.corner_bl, R.id.corner_br)

        /** Space between the greeting and the room phrase, in dp. */
        private const val HEADLINE_GAP = 4

        /**
         * The headline as an image: the greeting in Newsreader on the label colour, the room phrase in
         * Newsreader italic on the secondary colour. Its density is set so that a wrap_content ImageView in
         * the launcher shows it at [sp] whatever the screen.
         */
        private fun headlineArt(context: Context, first: String, room: String?, sp: Float, density: Float, p: GlassArt.Palette): Bitmap {
            fun paint(font: Int, color: Int) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                typeface = context.resources.getFont(font); textSize = sp * density; this.color = color
            }
            val a = paint(R.font.newsreader, p.label)
            val b = paint(R.font.newsreader_italic, p.secondary)
            val fm = a.fontMetrics
            val wa = a.measureText(first)
            val gap = HEADLINE_GAP * density
            val w = kotlin.math.ceil(wa + (room?.let { gap + b.measureText(it) } ?: 0f)).toInt().coerceAtLeast(1)
            val h = kotlin.math.ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                it.density = kotlin.math.round(android.util.DisplayMetrics.DENSITY_DEFAULT * density).toInt()
                val c = Canvas(it)
                c.drawText(first, 0f, -fm.ascent, a)
                if (room != null) c.drawText(room, wa + gap, -fm.ascent, b)
            }
        }

        /**
         * The widget's Material 3 colour scheme for one appearance, read from resources: the wallpaper's
         * dynamic colours on Android 12+, Klaude's own scheme before (widget_colors.xml in res/values and res/values-v31).
         * Session bar = primary, weekly bar = tertiary, the 90% warning = error.
         */
        internal fun scheme(context: Context, theme: Theme): GlassArt.Palette {
            val dark = theme == Theme.DARK
            fun c(light: Int, night: Int) = context.getColor(if (dark) night else light)
            val primary = c(R.color.m3_light_primary, R.color.m3_dark_primary)
            val outline = c(R.color.m3_light_outline_variant, R.color.m3_dark_outline_variant)
            return GlassArt.Palette(
                dark = dark,
                label = c(R.color.m3_light_on_surface, R.color.m3_dark_on_surface),
                secondary = c(R.color.m3_light_on_surface_variant, R.color.m3_dark_on_surface_variant),
                accent = primary, session = primary,
                weekly = c(R.color.m3_light_tertiary, R.color.m3_dark_tertiary),
                warn = c(R.color.m3_light_error, R.color.m3_dark_error),
                track0 = outline, track1 = outline,
                heartEmpty = ClawdStage.palette(theme).heartEmpty, // hearts sit on the sky, not the card
                card = c(R.color.m3_light_widget_background, R.color.m3_dark_widget_background),
            )
        }

        /** Card padding and picture-tile corner radius in dp, from the Material 3 widget radii. */
        private fun radii(context: Context): Pair<Float, Float> {
            val r = context.resources
            val d = r.displayMetrics.density
            val background = r.getDimension(R.dimen.app_widget_background_radius) / d
            val inner = r.getDimension(R.dimen.app_widget_inner_radius) / d
            val pad = (background - inner).coerceIn(6f, 16f)
            return pad to (background - pad).coerceAtLeast(4f)
        }

        /** Picture tile width × height and hearts width, in dp, for a layout at a widget size. */
        private fun sizes(layout: Int, w: Int, h: Int, pad: Int): Triple<Int, Int, Int> = when (layout) {
            R.layout.widget_square -> Triple(w - 2 * pad, h - 2 * pad - 52, 40)
            R.layout.widget_large -> Triple(w - 2 * pad, h - 2 * pad - 104, 58)
            // Wide: the tile fills the height and is at most square, leaving the text about 150 dp. On a tall
            // 4×2 cell (224 dp on a Pixel-size phone) it becomes a portrait picture instead of a stretched one.
            else -> Triple(minOf(h - 2 * pad, w - 2 * pad - 162).coerceIn(72, 200), h - 2 * pad, 46)
        }.let { (sw, sh, hw) -> Triple(sw.coerceAtLeast(60), sh.coerceAtLeast(48), hw) }

        private fun scale(widthDp: Int, density: Float) = minOf(density, MAX_BITMAP_W / widthDp)

        private fun render(w: Int, h: Int, draw: (Recorder) -> Unit): Bitmap {
            val rec = Recorder(w.toFloat(), h.toFloat())
            draw(rec)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { CanvasRenderer.draw(Canvas(it), rec.build()) }
        }

        private fun stage(context: Context, wDp: Int, hDp: Int, density: Float, frame: Frame): Bitmap {
            val s = minOf(density, MAX_BITMAP_W / maxOf(wDp, hDp))
            val w = (wDp * s).toInt(); val h = (hDp * s).toInt()
            val drift = (frame.now.epochSecond % 3600) / 60f
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                ClawdStage.draw(context, Canvas(it), w.toFloat(), h.toFloat(), frame.plan, frame.sky, time = drift, rich = hDp >= 64,
                    rounded = false) // the layout's corner mask rounds the tile at any size
            }
        }

        private fun hearts(wDp: Int, density: Float, hearts: Float, p: GlassArt.Palette): Bitmap {
            val w = (wDp * density).toInt(); val h = (wDp * density * 0.3f).toInt().coerceAtLeast(1)
            return render(w, h) { rec -> GlassArt.hearts(rec, w.toFloat(), h.toFloat(), p, hearts) }
        }

        private fun bar(wDp: Int, hDp: Int, density: Float, fraction: Float?, stale: Boolean, p: GlassArt.Palette, color: Int): Bitmap {
            val w = (wDp * density).toInt().coerceAtLeast(2); val h = (hDp * density).toInt().coerceAtLeast(4)
            return render(w, h) { rec -> GlassArt.bar(rec, w.toFloat(), h.toFloat(), p, color, fraction, stale) }
        }
    }
}
