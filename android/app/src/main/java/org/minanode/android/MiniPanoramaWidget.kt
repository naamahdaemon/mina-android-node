package org.minanode.android

import android.content.Context
import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.text.DateFormat
import java.util.Date

enum class MiniWidgetMode(val width: Float, val height: Float, val details: Boolean = false,
    val history: Boolean = false, val power: Boolean = false) {
    TINY(110f, 40f), MINI(110f, 64f, details = true), HISTORY(110f, 76f, details = true, history = true),
    DETAIL(110f, 110f, details = true, history = true, power = true), FULL(200f, 220f, details = true, history = true, power = true);

    fun resumeVisible(fresh: Boolean, run: RunPhase) = this == FULL && fresh && run == RunPhase.SUSPENDED
    val updated: Boolean get() = this == DETAIL || this == FULL

    // Spend only spare height on insets, preserving the compact layouts' content budget.
    fun verticalPadding(availableHeight: Float): Int =
        (2f + ((availableHeight - height).coerceAtLeast(0f) / 2f)).coerceAtMost(12f).toInt()

    companion object {
        fun forSize(width: Int, height: Int): MiniWidgetMode = entries.filter { it.width <= width + 1 && it.height <= height + 1 }
            .maxByOrNull { it.width * it.height } ?: TINY
    }
}

/** All sizes share the existing, freshness-checked node snapshot and immutable user actions. */
object MiniPanoramaWidget {
    fun responsive(context: Context, source: RemoteViews, usable: Boolean, fresh: Boolean, run: RunPhase,
        slot: Long?, slotTime: Long?, height: String, peers: String, lastBlock: ProducedBlock?, cachedHistory: Boolean,
        options: Bundle): RemoteViews {
        fun render(mode: MiniWidgetMode, availableHeight: Float = mode.height): RemoteViews {
        val view = RemoteViews(source)
        val density = context.resources.displayMetrics.density
        val horizontalPadding = (12f * density + 0.5f).toInt()
        val verticalPadding = (mode.verticalPadding(availableHeight) * density + 0.5f).toInt()
        view.setViewPadding(R.id.widget_root, horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
        fun visible(id: Int, show: Boolean) = view.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
        visible(R.id.mini_details, mode.details)
        visible(R.id.mini_power, mode.power)
        visible(R.id.widget_updated, mode.updated)
        visible(R.id.widget_resume, mode.resumeVisible(fresh, run))
        visible(R.id.mini_next_time, mode.details && slotTime != null)
        visible(R.id.widget_slot_time, false)
        visible(R.id.mini_last_block, mode.history)
        visible(R.id.mini_timer_empty, slot == null)
        view.setTextViewText(R.id.mini_timer_empty, context.getString(if (usable) R.string.no_next_slot else R.string.widget_open_short))
        view.setTextViewText(R.id.widget_slot, slot?.let { context.getString(R.string.widget_mini_slot, it) }
            ?: context.getString(if (usable) R.string.no_next_slot else R.string.widget_open_short))
        val time = slotTime?.let { DateFormat.getTimeInstance(DateFormat.SHORT, context.resources.configuration.locales[0]).format(Date(it)) }
        view.setTextViewText(R.id.mini_next_time, time?.let { context.getString(R.string.widget_mini_time, it) } ?: "—")
        view.setContentDescription(R.id.mini_next_time, time?.let { context.getString(R.string.widget_at, it) } ?: "—")
        val metrics = context.getString(R.string.widget_mini_metrics, height, peers)
        view.setTextViewText(R.id.widget_metrics, metrics)
        val description = context.getString(R.string.widget_metrics, height, peers)
        view.setContentDescription(R.id.widget_metrics, description)
        val blockHeight = lastBlock?.height?.let { "#$it" } ?: lastBlock?.let { "s${it.slot}" } ?: "—"
        val blockStatus = lastBlock?.let { productionStatus(context, it.status) } ?: "—"
        view.setTextViewText(R.id.mini_last_block, if (lastBlock == null) "—" else context.getString(R.string.widget_mini_last, blockHeight, blockStatus))
        val palette = WidgetAppearance.palette(context)
        view.setTextColor(R.id.mini_last_block, if (lastBlock == null || cachedHistory) palette.secondary else palette.status(lastBlock.status))
        val historyDescription = context.getString(R.string.widget_mini_last_description, blockHeight, blockStatus)
        view.setContentDescription(R.id.mini_last_block, if (cachedHistory) "$historyDescription · ${context.getString(R.string.pw_history)}" else historyDescription)
        return view
        }
        @Suppress("DEPRECATION")
        val reportedSizes = (options.get(AppWidgetManager.OPTION_APPWIDGET_SIZES) as? Collection<*>)
            ?.filterIsInstance<SizeF>()?.filter { it.width > 0 && it.height > 0 }
        if (!reportedSizes.isNullOrEmpty())
            return RemoteViews(reportedSizes.associate { size ->
                size to render(MiniWidgetMode.forSize(size.width.toInt(), size.height.toInt()), size.height)
            })
        // Some launchers only report the older portrait/landscape bounds.
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        val portraitHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
        val portrait = MiniWidgetMode.forSize(minWidth, portraitHeight)
        val landscape = MiniWidgetMode.forSize(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth), minHeight)
        return RemoteViews(render(landscape, minHeight.toFloat()), render(portrait, portraitHeight.toFloat()))
    }
}
