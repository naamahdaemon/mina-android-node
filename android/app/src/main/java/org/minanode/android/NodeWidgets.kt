package org.minanode.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

class CompactNodeWidget : NodeWidgetProvider()
class DetailedNodeWidget : NodeWidgetProvider()
class WideNodeWidget : NodeWidgetProvider()
class MiniPanoramaNodeWidget : NodeWidgetProvider()

open class NodeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = NodeWidgets.refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = NodeWidgets.refresh(context)
    override fun onDisabled(context: Context) = NodeWidgets.refresh(context)
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == NodeWidgets.TICK || intent.action == Intent.ACTION_LOCALE_CHANGED ||
            intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) NodeWidgets.refresh(context)
    }
}

/** Public status only. No keys, passwords, log text or producer identity in the snapshot. */
object NodeWidgets {
    const val TICK = "org.minanode.android.WIDGET_TICK"
    private const val STORE = "node-widget"
    private val providers = listOf(CompactNodeWidget::class.java, DetailedNodeWidget::class.java, WideNodeWidget::class.java,
        MiniPanoramaNodeWidget::class.java) + ProductionWidgets.providers

    fun snapshot(context: Context): JSONObject = runCatching { JSONObject(context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        .getString("snapshot", "{}") ?: "{}") }.getOrElse { JSONObject() }

    fun observe(context: Context, scope: CoroutineScope): Job = scope.launch {
        while (true) {
            if (hasWidgets(context)) {
                val state = NodeState.flow.value
                val slots = state.monitor.upcomingSlots + listOfNotNull(state.monitor.nextSlot?.let { slot ->
                    state.monitor.nextSlotTimeMs?.let { ProductionSlot(slot, it) }
                })
                val data = JSONObject().put("wall", System.currentTimeMillis()).put("elapsed", SystemClock.elapsedRealtime())
                    .put("boot", android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1))
                    .put("api", state.apiAvailable)
                    .put("run", state.run.name).put("network", state.network).put("phase", state.status.phase)
                    .put("height", state.status.height).put("peers", state.status.peers)
                    .put("wake", state.powerWakeAtMs).put("wakeReason", state.powerWakeReason.name)
                    .put("reason", state.suspensionForecast.reason.name).put("sleep", state.suspensionForecast.atMs)
                    .put("slots", JSONArray().also { array -> slots.distinct().take(128).forEach {
                        array.put(JSONObject().put("slot", it.slot).put("time", it.timeMs))
                    } })
                ProductionWidgetSnapshot.enrich(data, state, snapshot(context), System.currentTimeMillis())
                context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString("snapshot", data.toString()).apply()
                refresh(context)
            }
            delay(15_000)
        }
    }

    private fun hasWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return providers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    fun serviceStopped(context: Context) {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val data = runCatching { JSONObject(prefs.getString("snapshot", "{}") ?: "{}") }.getOrElse { JSONObject() }
        val run = NodeState.flow.value.run
        if (!NodeWidgetPolicy.active(run)) data.put("run", run.name)
        data.put("elapsed", -1)
        prefs.edit().putString("snapshot", data.toString()).apply()
        refresh(context)
    }

    fun refresh(context: Context, languageOverride: String? = null) = refreshLocalized(WidgetLanguage.context(context, languageOverride))

    private fun refreshLocalized(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val now = System.currentTimeMillis()
        val data = runCatching { JSONObject(context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .getString("snapshot", "{}") ?: "{}") }.getOrElse { JSONObject() }
        val run = runCatching { RunPhase.valueOf(data.optString("run")) }.getOrDefault(RunPhase.STOPPED)
        val active = NodeWidgetPolicy.active(run)
        val fresh = NodeWidgetPolicy.fresh(data.optLong("wall"), data.optLong("elapsed", -1), now, SystemClock.elapsedRealtime()) &&
            data.optInt("boot", -2) == android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
        val usable = fresh && (run == RunPhase.SUSPENDED || (run == RunPhase.RUNNING && data.optBoolean("api")))
        val palette = WidgetAppearance.palette(context)
        var refreshAt = now + 60_000
        providers.forEach { provider ->
            manager.getAppWidgetIds(ComponentName(context, provider)).forEach widget@ { id ->
                if (provider in ProductionWidgets.providers) {
                    manager.updateAppWidget(id, ProductionWidgets.render(context, provider, data, fresh, run, now))
                    return@widget
                }
                val detail = provider != CompactNodeWidget::class.java
                val wide = provider == WideNodeWidget::class.java
                val mini = provider == MiniPanoramaNodeWidget::class.java
                val layout = when (provider) {
                    MiniPanoramaNodeWidget::class.java -> R.layout.widget_node_mini
                    WideNodeWidget::class.java -> R.layout.widget_node_wide
                    DetailedNodeWidget::class.java -> R.layout.widget_node_detailed
                    else -> R.layout.widget_node_compact
                }
                val view = RemoteViews(context.packageName, layout)
                WidgetLanguage.applyStrings(context, view, layout)
                WidgetAppearance.apply(context, view, layout)
                val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                view.setOnClickPendingIntent(R.id.widget_root, open)
                val network = data.optString("network", "—").uppercase()
                view.setTextViewText(R.id.widget_network, if (wide || mini) network else "MINA NODE · $network")
                val status = when {
                    !data.has("run") -> context.getString(R.string.widget_wait)
                    active && !fresh -> context.getString(R.string.widget_stale)
                    run == RunPhase.RUNNING && !data.optBoolean("api") -> context.getString(R.string.widget_api_pending)
                    run == RunPhase.RUNNING -> phaseText(context, data.optString("phase"))
                    run == RunPhase.SUSPENDED -> context.getString(R.string.power_suspended)
                    run == RunPhase.STARTING -> context.getString(R.string.starting)
                    run == RunPhase.STOPPING -> context.getString(R.string.stopping)
                    run == RunPhase.ERROR -> context.getString(R.string.attention_required)
                    else -> context.getString(R.string.stopped)
                }
                view.setTextViewText(R.id.widget_status, "● $status")
                view.setTextColor(R.id.widget_status, when {
                    active && !fresh -> palette.warning
                    run == RunPhase.SUSPENDED -> palette.accent
                    usable && run == RunPhase.RUNNING && data.optString("phase").startsWith("Synced") -> palette.success
                    run == RunPhase.ERROR -> palette.error
                    else -> palette.text
                })
                if (wide) view.setInt(R.id.widget_status, "setBackgroundResource",
                    WidgetAppearance.badge(context, usable && run == RunPhase.RUNNING && data.optString("phase").startsWith("Synced")))
                if (detail) {
                    view.setViewVisibility(R.id.widget_resume, if (fresh && run == RunPhase.SUSPENDED) View.VISIBLE else View.GONE)
                    view.setContentDescription(R.id.widget_resume, context.getString(R.string.widget_resume_description))
                    val resume = Intent(context, WidgetResumeActivity::class.java)
                        .setData(android.net.Uri.parse("minanode-widget://resume/${data.optString("network")}"))
                        .putExtra(WidgetResumeActivity.NETWORK, data.optString("network"))
                    view.setOnClickPendingIntent(R.id.widget_resume, PendingIntent.getActivity(context, 703, resume,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                val array = data.optJSONArray("slots") ?: JSONArray()
                val next = if (usable) (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                    .filter { it.optLong("time") > now && it.optLong("slot", -1) >= 0 }.minByOrNull { it.optLong("time") } else null
                view.setTextViewText(R.id.widget_slot, if (next != null) {
                    if (wide) "#${next.optLong("slot")}" else context.getString(R.string.widget_slot, next.optLong("slot"))
                }
                    else context.getString(if (usable) R.string.no_next_slot else R.string.widget_open))
                timer(view, R.id.widget_slot_timer, next?.optLong("time"), now)
                view.setTextColor(R.id.widget_slot_timer, palette.timer(NodeWidgetPolicy.timerUrgency(next?.optLong("time"), now)))
                NodeWidgetPolicy.timerRefreshAt(next?.optLong("time"), now)?.let { refreshAt = minOf(refreshAt, it) }
                val reason = runCatching { SuspensionReason.valueOf(data.optString("reason")) }.getOrDefault(SuspensionReason.OFF)
                val deadline = if (usable) NodeWidgetPolicy.deadline(run, data.optLong("wake", -1).takeIf { it > 0 },
                    SuspensionForecast(reason, data.optLong("sleep", -1).takeIf { it > 0 }), now) else null
                val powerText = when {
                    !usable -> context.getString(R.string.widget_open)
                    run == RunPhase.SUSPENDED -> context.getString(R.string.widget_wake,
                        context.getString(if (data.optString("wakeReason") == "BLOCK") R.string.power_reason_block else R.string.power_reason_sync))
                    run != RunPhase.RUNNING -> context.getString(R.string.widget_wait)
                    else -> context.getString(when (reason) {
                        SuspensionReason.OFF -> R.string.widget_auto_off
                        SuspensionReason.COUNTDOWN -> R.string.widget_sleep
                        SuspensionReason.SYNC -> R.string.widget_sync
                        SuspensionReason.SCHEDULE -> R.string.widget_schedule
                        SuspensionReason.ALARM -> R.string.widget_alarm
                        SuspensionReason.SLOT -> R.string.widget_production
                        SuspensionReason.PRODUCTION -> R.string.widget_production
                        else -> R.string.widget_check
                    })
                }
                view.setTextViewText(R.id.widget_power, powerText)
                timer(view, R.id.widget_power_timer, deadline, now)
                if (detail) {
                    view.setTextViewText(R.id.widget_slot_time, next?.let { context.getString(R.string.widget_at, clock(context, it.optLong("time"))) } ?: "—")
                    val height = if (usable && data.has("height")) data.optLong("height").toString() else "—"
                    val peers = if (usable) data.optInt("peers").toString() else "—"
                    if (wide) {
                        view.setTextViewText(R.id.widget_height, height)
                        view.setTextViewText(R.id.widget_peers, peers)
                    } else view.setTextViewText(R.id.widget_metrics, context.getString(R.string.widget_metrics, height, peers))
                    view.setTextViewText(R.id.widget_power_time, deadline?.let { context.getString(R.string.widget_at, clock(context, it)) }
                        ?: context.getString(if (usable) R.string.widget_estimate else R.string.widget_open))
                }
                view.setTextViewText(R.id.widget_updated, if (active && !fresh) context.getString(R.string.widget_stale_help)
                    else data.optLong("wall").takeIf { it > 0 }?.let {
                        context.getString(if (wide || mini) R.string.widget_updated_short else R.string.widget_updated, clock(context, it)) }
                        ?: context.getString(R.string.widget_open))
                manager.updateAppWidget(id, if (mini) MiniPanoramaWidget.responsive(context, view, usable, fresh, run, next?.optLong("slot"), next?.optLong("time"),
                    if (usable && data.has("height")) data.optLong("height").toString() else "—",
                    if (usable) data.optInt("peers").toString() else "—",
                    ProductionWidgetPolicy.recent(ProductionWidgetSnapshot.blocks(data), 1).firstOrNull(),
                    !fresh || data.optBoolean("producerError"), deadline != null && deadline > now, manager.getAppWidgetOptions(id)) else view)
            }
        }
        val alarm = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(context, 607, Intent(context, CompactNodeWidget::class.java).setAction(TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Inexact, non-wakeup alarm: never wakes a sleeping tablet or starts the node.
        if (hasWidgets(context) && fresh && active) alarm?.set(AlarmManager.RTC, refreshAt, pending) else alarm?.cancel(pending)
    }

    private fun clock(context: Context, time: Long) = DateFormat.getTimeInstance(DateFormat.SHORT,
        context.resources.configuration.locales[0]).format(Date(time))
    private fun timer(view: RemoteViews, id: Int, deadline: Long?, now: Long) {
        view.setViewVisibility(id, if (deadline != null && deadline > now) View.VISIBLE else View.GONE)
        view.setChronometer(id, SystemClock.elapsedRealtime() + ((deadline ?: now) - now).coerceAtLeast(0), null, deadline != null && deadline > now)
        view.setChronometerCountDown(id, true)
    }
}
