package org.minanode.android

import android.content.Context
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews

enum class MiniWidgetMode(val width: Float, val height: Float, val details: Boolean = false, val power: Boolean = false) {
    MINI(110f, 40f), WIDE(200f, 40f), DETAIL(110f, 110f, details = true), FULL(200f, 220f, details = true, power = true);

    fun resumeVisible(fresh: Boolean, run: RunPhase) = power && fresh && run == RunPhase.SUSPENDED
}

/** All sizes share the existing, freshness-checked node snapshot and immutable user actions. */
object MiniPanoramaWidget {
    fun responsive(context: Context, source: RemoteViews, usable: Boolean, fresh: Boolean, run: RunPhase,
        hasSlot: Boolean, height: String, peers: String): RemoteViews = RemoteViews(MiniWidgetMode.entries.associate { mode ->
        val view = RemoteViews(source)
        fun visible(id: Int, show: Boolean) = view.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
        visible(R.id.mini_details, mode.details)
        visible(R.id.mini_power, mode.power)
        visible(R.id.widget_updated, mode.details)
        visible(R.id.widget_resume, mode.resumeVisible(fresh, run))
        visible(R.id.mini_inline_metrics, mode == MiniWidgetMode.WIDE)
        visible(R.id.mini_timer_empty, !hasSlot)
        view.setTextViewText(R.id.mini_timer_empty, context.getString(if (usable) R.string.no_next_slot else R.string.widget_open_short))
        val metrics = context.getString(R.string.widget_mini_metrics, height, peers)
        view.setTextViewText(R.id.widget_metrics, metrics)
        view.setTextViewText(R.id.mini_inline_metrics, metrics)
        val description = context.getString(R.string.widget_metrics, height, peers)
        view.setContentDescription(R.id.widget_metrics, description)
        view.setContentDescription(R.id.mini_inline_metrics, description)
        SizeF(mode.width, mode.height) to view
    })
}
