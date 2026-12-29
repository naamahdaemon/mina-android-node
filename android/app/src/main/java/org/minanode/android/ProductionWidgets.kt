package org.minanode.android

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class AttemptsNodeWidget : NodeWidgetProvider()
class TimingsNodeWidget : NodeWidgetProvider()
class TransactionsNodeWidget : NodeWidgetProvider()
class LatestBlockNodeWidget : NodeWidgetProvider()
class HealthNodeWidget : NodeWidgetProvider()
class ProductionSummaryNodeWidget : NodeWidgetProvider()

object ProductionWidgets {
    val providers = listOf(AttemptsNodeWidget::class.java, TimingsNodeWidget::class.java, TransactionsNodeWidget::class.java, LatestBlockNodeWidget::class.java,
        HealthNodeWidget::class.java, ProductionSummaryNodeWidget::class.java)
    private val rows = listOf(R.id.pw_block_0, R.id.pw_block_1, R.id.pw_block_2, R.id.pw_block_3, R.id.pw_block_4)
    private val states = listOf(R.id.pw_state_0, R.id.pw_state_1, R.id.pw_state_2, R.id.pw_state_3, R.id.pw_state_4)
    private val timingLabels = listOf(R.id.pw_timing_height_0, R.id.pw_timing_height_1, R.id.pw_timing_height_2, R.id.pw_timing_height_3, R.id.pw_timing_height_4)
    private val timingTotals = listOf(R.id.pw_timing_total_0, R.id.pw_timing_total_1, R.id.pw_timing_total_2, R.id.pw_timing_total_3, R.id.pw_timing_total_4)
    private val timingCells = listOf(R.id.pw_timing_cell_0, R.id.pw_timing_cell_1, R.id.pw_timing_cell_2, R.id.pw_timing_cell_3, R.id.pw_timing_cell_4)
    fun monitor(context: Context): Intent = Intent(context, MainActivity::class.java).setAction("org.minanode.android.OPEN_MONITOR")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    private fun open(context: Context) = PendingIntent.getActivity(context, 701, monitor(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun number(context: Context, value: Double?, digits: Int = 2): String = value?.takeIf { it.isFinite() && it >= 0 }
        ?.let { String.format(context.resources.configuration.locales[0] ?: Locale.ENGLISH, "%.${digits}f", it) } ?: "—"
    private fun timestamp(context: Context, time: Long?) = time?.let {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, context.resources.configuration.locales[0]).format(Date(it))
    } ?: "—"
    private fun attempt(context: Context, b: ProducedBlock) = context.getString(R.string.pw_attempt,
        b.height?.let { "#$it" } ?: "—", b.slot.toString(), timestamp(context, b.slotTimeMs ?: b.producedMs))

    fun render(context: Context, provider: Class<*>, data: JSONObject, fresh: Boolean, run: RunPhase, now: Long): RemoteViews {
        val layout = when (provider) {
            AttemptsNodeWidget::class.java -> R.layout.widget_production_attempts
            TimingsNodeWidget::class.java -> R.layout.widget_production_timings
            TransactionsNodeWidget::class.java -> R.layout.widget_production_transactions
            LatestBlockNodeWidget::class.java -> R.layout.widget_production_last
            HealthNodeWidget::class.java -> R.layout.widget_production_health
            else -> R.layout.widget_production_summary
        }
        val view = RemoteViews(context.packageName, layout)
        WidgetLanguage.applyStrings(context, view, layout)
        WidgetAppearance.apply(context, view, layout)
        val palette = WidgetAppearance.palette(context)
        view.setOnClickPendingIntent(R.id.widget_root, open(context))
        view.setOnClickPendingIntent(R.id.pw_action, open(context))
        view.setTextViewText(R.id.pw_network, data.optString("network", "—").uppercase())
        view.setTextViewText(R.id.pw_updated, context.getString(R.string.widget_updated_short, timestamp(context,
            data.optLong("wall", -1).takeIf { it > 0 })))
        val blocks = ProductionWidgetSnapshot.blocks(data)
        var message = when {
            !fresh -> context.getString(R.string.pw_history)
            data.optBoolean("producerError") && provider != HealthNodeWidget::class.java -> context.getString(R.string.pw_cached)
            else -> ""
        }
        when (provider) {
            AttemptsNodeWidget::class.java -> {
                val recent = ProductionWidgetPolicy.recent(blocks)
                rows.indices.forEach { index ->
                    val b = recent.getOrNull(index)
                    view.setTextViewText(rows[index], b?.let { attempt(context, it) } ?: "—")
                    view.setTextViewText(states[index], b?.let { productionStatus(context, it.status) } ?: "—")
                    view.setTextColor(states[index], b?.let { palette.status(it.status) } ?: palette.secondary)
                }
                if (recent.isEmpty()) message = context.getString(R.string.pw_empty)
            }
            TimingsNodeWidget::class.java -> {
                val columns = WidgetTimingChart.columns(blocks)
                val maximum = WidgetTimingChart.maximum(columns)
                val recent = columns.mapNotNull { it.block }
                view.setTextViewText(R.id.pw_legend, listOf(R.string.preparation_seconds, R.string.proof_seconds, R.string.delay_seconds)
                    .joinToString(" · ") { context.getString(it) })
                listOf(R.id.pw_timing_axis_max, R.id.pw_timing_axis_mid, R.id.pw_timing_axis_zero).forEachIndexed { index, id ->
                    view.setTextViewText(id, if (recent.isEmpty()) "—" else number(context, maximum * (2 - index) / 2, 1))
                }
                columns.forEachIndexed { index, column ->
                    val block = column.block
                    view.setViewVisibility(timingCells[index], if (block == null) View.INVISIBLE else View.VISIBLE)
                    view.setTextViewText(timingLabels[index], block?.height?.toString() ?: block?.let { "s${it.slot}" } ?: "")
                    view.setTextColor(timingLabels[index], block?.let { palette.status(it.status) } ?: palette.secondary)
                    val value = (if (column.partial) "≥ " else "") + number(context, column.total)
                    view.setTextViewText(timingTotals[index], if (column.total == null) "—" else context.getString(R.string.pw_timing_value, value))
                }
                view.setImageViewBitmap(R.id.pw_plot, WidgetPlots.timings(context, columns))
                view.setContentDescription(R.id.pw_plot, context.getString(R.string.pw_chart_description,
                    recent.joinToString("; ") { "${it.height ?: "s${it.slot}"}: ${number(context, ProductionWidgetPolicy.total(it))}" }))
                if (recent.isEmpty()) message = context.getString(R.string.pw_empty)
            }
            TransactionsNodeWidget::class.java -> {
                val columns = WidgetTransactionChart.columns(blocks)
                val maximum = WidgetTransactionChart.maximum(columns)
                val hasCounts = columns.any { it.total != null }
                val integers = java.text.NumberFormat.getIntegerInstance(context.resources.configuration.locales[0])
                view.setTextViewText(R.id.pw_legend, context.getString(R.string.pw_transactions_legend))
                listOf(R.id.pw_timing_axis_max, R.id.pw_timing_axis_mid, R.id.pw_timing_axis_zero).forEachIndexed { index, id ->
                    view.setTextViewText(id, if (hasCounts) integers.format(maximum * (2 - index) / 2) else "—")
                }
                columns.forEachIndexed { index, column ->
                    val block = column.block
                    view.setViewVisibility(timingCells[index], if (block == null) View.INVISIBLE else View.VISIBLE)
                    view.setTextViewText(timingLabels[index], block?.height?.toString() ?: block?.let { "s${it.slot}" } ?: "")
                    view.setTextColor(timingLabels[index], block?.let { palette.status(it.status) } ?: palette.secondary)
                    view.setTextViewText(timingTotals[index], column.total?.let { integers.format(it) } ?: "—")
                }
                view.setImageViewBitmap(R.id.pw_plot, WidgetPlots.transactions(context, columns))
                view.setContentDescription(R.id.pw_plot, context.getString(R.string.pw_transactions_chart_description,
                    columns.filter { it.block != null }.joinToString("; ") {
                        "${it.block?.height ?: "s${it.block?.slot}"}: ${it.total?.let { count -> integers.format(count) } ?: "—"}"
                    }))
                if (columns.all { it.block == null }) message = context.getString(R.string.pw_empty)
            }
            LatestBlockNodeWidget::class.java -> {
                val b = ProductionWidgetPolicy.recent(blocks, 1).firstOrNull()
                view.setTextViewText(R.id.pw_block, b?.let { attempt(context, it) } ?: context.getString(R.string.pw_empty))
                view.setTextViewText(R.id.pw_state, b?.let { productionStatus(context, it.status) } ?: "—")
                view.setTextColor(R.id.pw_state, b?.let { palette.status(it.status) } ?: palette.secondary)
                view.setTextViewText(R.id.pw_transactions, context.getString(R.string.pw_metrics, b?.tx?.toString() ?: "—",
                    b?.zkapps?.toString() ?: "—", b?.snarks?.toString() ?: "—"))
                val timings = b?.let { ProductionWidgetPolicy.timings(it) } ?: listOf(null, null, null)
                listOf(R.id.pw_prep, R.id.pw_proof, R.id.pw_delay).forEachIndexed { index, id -> view.setTextViewText(id, number(context, timings[index], 3)) }
                val target = b?.let { ProductionWidgetPolicy.target(it) } ?: WidgetExplorerTarget.MONITOR
                view.setTextViewText(R.id.pw_explorer, when (target) {
                    WidgetExplorerTarget.LOCAL -> context.getString(R.string.pw_local)
                    WidgetExplorerTarget.CANONICAL -> context.getString(R.string.pw_canonical, b?.height.toString())
                    else -> context.getString(R.string.pw_monitor)
                })
                view.setTextViewText(R.id.pw_explorer_hint, if (target == WidgetExplorerTarget.CANONICAL) context.getString(R.string.pw_canonical_hint) else "")
                if (b != null && target != WidgetExplorerTarget.MONITOR) {
                    val intent = Intent(context, WidgetExplorerActivity::class.java)
                        .setData(Uri.parse("minanode-widget://explorer/${data.optString("network")}/${b.slot}"))
                        .putExtra("network", data.optString("network")).putExtra("slot", b.slot)
                    val pending = PendingIntent.getActivity(context, 702, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    view.setOnClickPendingIntent(R.id.widget_root, pending)
                    view.setOnClickPendingIntent(R.id.pw_explorer, pending)
                } else view.setOnClickPendingIntent(R.id.pw_explorer, open(context))
            }
            HealthNodeWidget::class.java -> {
                val live = fresh && run == RunPhase.RUNNING && data.optBoolean("api")
                val samples = data.optJSONArray("resources")
                val latest = samples?.optJSONObject(samples.length() - 1)?.takeIf { now - it.optLong("time") in 0..90_000 }
                fun metric(key: String) = latest?.takeUnless { it.isNull(key) }?.optDouble(key)?.takeIf { live && it.isFinite() && it >= 0 }
                val ram = metric("ram")?.div(1024)
                val cpu = metric("cpu")
                val temp = if (live && !data.isNull("temperature")) data.optDouble("temperature").takeIf { it.isFinite() && it >= 0 } else null
                view.setTextViewText(R.id.pw_ram, ram?.let { "${number(context, it, 1)} GiB" } ?: "—")
                view.setTextViewText(R.id.pw_cpu, cpu?.let { "${number(context, it, 1)} %" } ?: "—")
                view.setTextViewText(R.id.pw_temperature, temp?.let { "${number(context, it, 1)} °C" } ?: "—")
                for ((key,id,label) in listOf(Triple("ram", R.id.pw_ram_plot, R.string.pw_ram), Triple("cpu", R.id.pw_cpu_plot, R.string.pw_cpu),
                    Triple("value", R.id.pw_temperature_plot, R.string.pw_temperature))) {
                    val array = if (key == "value") data.optJSONArray("temperatures") else samples
                    view.setImageViewBitmap(id, WidgetPlots.spark(array, key, now,
                        if (key == "ram") palette.accent else if (key == "cpu") palette.success else palette.warning))
                    view.setContentDescription(id, context.getString(R.string.pw_trend_description, context.getString(label)))
                }
                val age = if (live) data.optLong("tipTime", -1).takeIf { it > 0 }?.let { ((now - it) / 1000).coerceAtLeast(0) }
                    ?: data.optLong("tipAge", -1).takeIf { it >= 0 } else null
                view.setTextViewText(R.id.pw_health_meta, context.getString(R.string.pw_health_meta,
                    if (live) data.optInt("peers").toString() else "—", age?.let { DisplayTime.compactDuration(it) } ?: "—",
                    if (live && !data.isNull("freeGiB")) number(context, data.optDouble("freeGiB"), 1) else "—"))
                if (!live) message = context.getString(if (run == RunPhase.SUSPENDED && fresh) R.string.power_suspended else R.string.widget_open)
            }
            else -> {
                val summary = ProductionWidgetPolicy.summary(blocks)
                view.setTextViewText(R.id.pw_history_count, context.getString(R.string.pw_history_count, summary.total))
                view.setTextViewText(R.id.pw_percentage, summary.inChainPercent?.let { "$it %" } ?: "—")
                listOf(R.id.pw_count_canonical to summary.canonical, R.id.pw_count_matching to summary.matching, R.id.pw_count_orphaned to summary.orphaned,
                    R.id.pw_count_discarded to summary.discarded, R.id.pw_count_missed to summary.missed).forEach { (id,n) -> view.setTextViewText(id, n.toString()) }
                view.setImageViewBitmap(R.id.pw_plot, WidgetPlots.summary(summary, palette))
                view.setContentDescription(R.id.pw_plot, context.getString(R.string.pw_chain_accessibility, summary.inChain, summary.total, summary.canonical, summary.matching))
                val canonical = ProductionWidgetPolicy.recent(blocks, 500).firstOrNull { it.status in setOf("Canonical", "MatchingInChain") }
                val time = canonical?.slotTimeMs ?: canonical?.producedMs
                view.setTextViewText(R.id.pw_since, if (canonical != null && time != null && now >= time)
                    context.getString(R.string.pw_since, DisplayTime.compactDuration((now - time) / 1000), canonical.height?.toString() ?: "—") else "—")
                if (summary.total == 0) message = context.getString(R.string.pw_empty)
            }
        }
        view.setTextViewText(R.id.pw_message, message)
        view.setViewVisibility(R.id.pw_message, if (message.isEmpty()) View.GONE else View.VISIBLE)
        return view
    }
}
