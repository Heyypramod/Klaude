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
 * data, music, a quota reset alarm) plus the system's 30-minute refresh and a 15-minute job.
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
        private val META = intArrayOf(R.id.session_reset, R.id.weekly_reset, R.id.widget_updated)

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
                val layout = when {
                    w <= 175 -> R.layout.widget_square
                    h >= 215 -> R.layout.widget_large
                    else -> R.layout.usage_widget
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
         * the test captures. With the System theme on Android 12+, both light and dark versions are
         * attached and the launcher picks one; otherwise the resolved theme is drawn.
         */
        internal fun views(
            context: Context, layout: Int, widthDp: Int, heightDp: Int, frame: Frame,
            mode: Prefs.ThemeMode, interactive: Boolean,
        ): RemoteViews = RemoteViews(context.packageName, layout).apply {
            val m = frame.model
            setTextViewText(R.id.widget_status, m.status)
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

            val size = sizes(layout, widthDp, heightDp)
            val density = context.resources.displayMetrics.density
            val square = layout == R.layout.widget_square
            // The picture tile stays square beside the text in the wide widget (Android 12+ can set its width).
            if (layout == R.layout.usage_widget && Build.VERSION.SDK_INT >= 31)
                setViewLayoutWidth(R.id.tile, size.first.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
            val dual = mode == Prefs.ThemeMode.SYSTEM && Build.VERSION.SDK_INT >= 31
            val themes = if (dual) listOf(Theme.LIGHT, Theme.DARK) else listOf(Prefs.theme(context, mode))
            val stage = stage(context, size.first, size.second, density, frame)
            val hearts = themes.map { t -> hearts(size.third, density, frame.hearts, t) }
            val barW = if (square) 3 else 4; val barH = if (square) 16 else 36
            val sessionBar = themes.map { t -> bar(barW, barH, density, m.sessionFraction, m.stale, t, weekly = false) }
            val weeklyBar = themes.map { t -> bar(barW, barH, density, m.weeklyFraction, m.stale, t, weekly = true) }
            val text = if (square) intArrayOf(R.id.widget_status, R.id.session_percent, R.id.weekly_percent) else TEXT
            val meta = if (square) intArrayOf(R.id.session_reset, R.id.weekly_reset, R.id.session_label, R.id.weekly_label) else META
            setImageViewBitmap(R.id.stage, stage)
            // The tile's corners are concentric with the widget's: its radius is the widget's corner radius
            // minus the padding between them, so the two curves stay parallel.
            val inner = tileRadius(context, layout)
            if (Build.VERSION.SDK_INT >= 31) for (id in CORNERS) {
                setViewLayoutWidth(id, inner, android.util.TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(id, inner, android.util.TypedValue.COMPLEX_UNIT_DIP)
            }
            val corners = themes.map { t -> corners(inner, density, ClawdStage.palette(t).card) }
            if (dual && Build.VERSION.SDK_INT >= 31) {
                fun icon(b: Bitmap?) = b?.let { Icon.createWithBitmap(it) }
                setIcon(R.id.hearts, "setImageIcon", icon(hearts[0]), icon(hearts[1]))
                setIcon(R.id.session_meter, "setImageIcon", icon(sessionBar[0]), icon(sessionBar[1]))
                setIcon(R.id.weekly_meter, "setImageIcon", icon(weeklyBar[0]), icon(weeklyBar[1]))
                for ((k, id) in CORNERS.withIndex()) setIcon(id, "setImageIcon", icon(corners[0][k]), icon(corners[1][k]))
                for (id in text) setColorInt(id, "setTextColor", GlassArt.LIGHT.label, GlassArt.DARK.label)
                for (id in meta) setColorInt(id, "setTextColor", GlassArt.LIGHT.secondary, GlassArt.DARK.secondary)
                setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_background)
            } else {
                val t = themes.single()
                setImageViewBitmap(R.id.hearts, hearts[0])
                setImageViewBitmap(R.id.session_meter, sessionBar[0])
                setImageViewBitmap(R.id.weekly_meter, weeklyBar[0])
                for ((k, id) in CORNERS.withIndex()) setImageViewBitmap(id, corners[0][k])
                val p = ClawdStage.palette(t)
                for (id in text) setTextColor(id, p.label)
                for (id in meta) setTextColor(id, p.secondary)
                setInt(R.id.widget_root, "setBackgroundResource",
                    if (t == Theme.DARK) R.drawable.widget_background_dark else R.drawable.widget_background_light)
            }
            // On the square widget "Updated …" sits on a dark chip over the picture.
            if (square) setTextColor(R.id.widget_updated, 0xFFFFFFFF.toInt())
            if (interactive) {
                setOnClickPendingIntent(R.id.usage, PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java).putExtra("overview", true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                setOnClickPendingIntent(R.id.stage, PendingIntent.getBroadcast(context, 1,
                    Intent(context, UsageWidget::class.java).setAction(PET), PendingIntent.FLAG_IMMUTABLE))
            }
        }

        private val CORNERS = intArrayOf(R.id.corner_tl, R.id.corner_tr, R.id.corner_bl, R.id.corner_br)

        /** The tile's corner radius in dp: the widget's corner radius less the layout's padding. */
        private fun tileRadius(context: Context, layout: Int): Float {
            val pad = when (layout) { R.layout.widget_square -> 10f; R.layout.widget_large -> 14f; else -> 12f }
            // Before Android 12 the layouts fix the corner pieces' size for the 22 dp background radius.
            if (Build.VERSION.SDK_INT < 31) return 22f - pad
            val outer = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) /
                context.resources.displayMetrics.density
            return (outer - pad).coerceAtLeast(6f)
        }

        /** Four corner pieces in the card colour, each cut by a quarter circle of radius [rDp]. */
        private fun corners(rDp: Float, density: Float, card: Int): List<Bitmap> {
            val px = (rDp * density).toInt().coerceAtLeast(1)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = card }
            return listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f).map { (cx, cy) ->
                Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
                    val p = px.toFloat()
                    val outside = android.graphics.Path().apply { addRect(0f, 0f, p, p, android.graphics.Path.Direction.CW) }
                    // The circle's centre sits at the corner piece's inner corner.
                    val circle = android.graphics.Path().apply { addCircle((1 - cx) * p, (1 - cy) * p, p, android.graphics.Path.Direction.CW) }
                    outside.op(circle, android.graphics.Path.Op.DIFFERENCE)
                    Canvas(it).drawPath(outside, paint)
                }
            }
        }

        /** Picture tile width × height and hearts width, in dp, for a layout at a widget size. */
        private fun sizes(layout: Int, w: Int, h: Int): Triple<Int, Int, Int> = when (layout) {
            R.layout.widget_square -> Triple(w - 20, h - 20 - 52, 40)
            R.layout.widget_large -> Triple(w - 28, h - 28 - 104, 58)
            else -> (h - 24).coerceIn(72, 150).let { Triple(it, it, 46) }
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

        private fun hearts(wDp: Int, density: Float, hearts: Float, theme: Theme): Bitmap {
            val w = (wDp * density).toInt(); val h = (wDp * density * 0.3f).toInt().coerceAtLeast(1)
            return render(w, h) { rec -> GlassArt.hearts(rec, w.toFloat(), h.toFloat(), ClawdStage.palette(theme), hearts) }
        }

        private fun bar(wDp: Int, hDp: Int, density: Float, fraction: Float?, stale: Boolean, theme: Theme, weekly: Boolean): Bitmap {
            val w = (wDp * density).toInt().coerceAtLeast(2); val h = (hDp * density).toInt().coerceAtLeast(4)
            val p = ClawdStage.palette(theme)
            return render(w, h) { rec -> GlassArt.bar(rec, w.toFloat(), h.toFloat(), p, if (weekly) p.weekly else p.session, fraction, stale) }
        }
    }
}
