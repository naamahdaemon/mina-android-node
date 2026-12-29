package org.minanode.android

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransactionsWidgetRemoteViewsTest {
    @Test fun hostRendersCountsLabelsColorsAndMissingSlotsInBothLanguagesAndThemes() {
        for (language in listOf("en", "fr")) for (dark in listOf(false, true)) for (transparent in listOf(false, true)) {
            val context = WidgetLanguage.context(RuntimeEnvironment.getApplication(), language)
            context.getSharedPreferences("appearance", 0).edit().putBoolean("dark", dark)
                .putBoolean("widget-transparent", transparent).commit()
            val data = JSONObject().put("network", "mainnet").put("wall", 1_800_000_000_000L).put("blocks", JSONArray()
                .put(JSONObject().put("slot", 1).put("height", 1001).put("status", "Canonical").put("tx", 10).put("zkapps", 2))
                .put(JSONObject().put("slot", 2).put("height", 1002).put("status", "MatchingInChain").put("tx", 0).put("zkapps", 0))
                .put(JSONObject().put("slot", 3).put("status", "Missed").put("tx", 0).put("zkapps", 0)))
            for (fresh in listOf(false, true)) {
                val remote = ProductionWidgets.render(context, TransactionsNodeWidget::class.java, data, fresh, RunPhase.RUNNING, 1_800_000_000_000L)
                val view = remote.apply(context, FrameLayout(context))
                remote.reapply(context, view)
                val density = context.resources.displayMetrics.density
                view.measure(View.MeasureSpec.makeMeasureSpec((280 * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((360 * density).toInt(), View.MeasureSpec.EXACTLY))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                fun text(id: Int) = view.findViewById<TextView>(id)
                assertEquals(context.getString(R.string.pw_transactions_title), text(R.id.pw_title).text.toString())
                assertEquals("12", text(R.id.pw_timing_axis_max).text.toString())
                assertEquals("6", text(R.id.pw_timing_axis_mid).text.toString())
                assertEquals("10", text(R.id.pw_timing_total_0).text.toString())
                assertEquals("0", text(R.id.pw_timing_total_1).text.toString())
                assertEquals("—", text(R.id.pw_timing_total_2).text.toString())
                assertEquals("s3", text(R.id.pw_timing_height_2).text.toString())
                assertEquals(View.INVISIBLE, view.findViewById<View>(R.id.pw_timing_cell_3).visibility)
                assertEquals(WidgetPalette(dark).matching, text(R.id.pw_timing_height_1).currentTextColor)
                if (!fresh) assertEquals(context.getString(R.string.pw_history), text(R.id.pw_message).text.toString())
            }
            val palette = WidgetPalette(dark)
            val plot = WidgetPlots.transactions(context, WidgetTransactionChart.columns(ProductionWidgetSnapshot.blocks(data)))
            assertEquals(palette.warning, plot.getPixel(64, 150))
            assertEquals(palette.success, plot.getPixel(64, 45))
            val empty = ProductionWidgets.render(context, TransactionsNodeWidget::class.java, JSONObject(), true, RunPhase.STOPPED, 1_800_000_000_000L)
                .apply(context, FrameLayout(context))
            assertEquals(context.getString(R.string.pw_empty), empty.findViewById<TextView>(R.id.pw_message).text.toString())
        }
    }
}
