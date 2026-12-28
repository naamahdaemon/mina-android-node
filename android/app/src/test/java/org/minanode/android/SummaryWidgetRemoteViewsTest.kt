package org.minanode.android

import android.app.Application
import android.content.res.Configuration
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33, 36], application = Application::class)
class SummaryWidgetRemoteViewsTest {
    @Test fun matchingSummaryFitsBothLanguagesAndUsesDistinctPositiveColors() {
        val now = 1_800_000_000_000L
        val data = JSONObject().put("network", "mainnet").put("wall", now).put("blocks", JSONArray().also { a ->
            listOf("Canonical", "MatchingInChain", "Discarded").forEachIndexed { index, status ->
                a.put(JSONObject().put("slot", index + 1).put("height", 1001 + index).put("status", status)
                    .put("time", now - (3 - index) * 180_000L))
            }
        })
        for (language in listOf("en", "fr")) for (dark in listOf(false, true)) {
            for (width in listOf(280, 360)) for (scale in listOf(1f, 1.3f)) {
                val localized = WidgetLanguage.context(RuntimeEnvironment.getApplication(), language)
                val context = localized.createConfigurationContext(Configuration(localized.resources.configuration).apply { fontScale = scale })
                context.getSharedPreferences("appearance", 0).edit().putBoolean("dark", dark).commit()
                val remote = ProductionWidgets.render(context, ProductionSummaryNodeWidget::class.java, data, true, RunPhase.RUNNING, now)
                val view = remote.apply(context, FrameLayout(context))
                remote.reapply(context, view)
                val density = context.resources.displayMetrics.density
                view.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((420 * density).toInt(), View.MeasureSpec.EXACTLY))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                fun text(id: Int) = view.findViewById<TextView>(id)
                assertEquals("66 %", text(R.id.pw_percentage).text.toString())
                assertEquals("1", text(R.id.pw_count_matching).text.toString())
                assertEquals(context.getString(R.string.pw_matching), text(R.id.widget_label_pw_matching).text.toString())
                assertTrue(text(R.id.pw_since).text.contains("#1002"))
                val palette = WidgetPalette(dark)
                assertEquals(palette.matching, text(R.id.pw_count_matching).currentTextColor)
                assertEquals(palette.success, text(R.id.pw_count_canonical).currentTextColor)
                assertNotEquals(palette.success, palette.matching)
                for (id in listOf(R.id.widget_label_pw_local_canonical, R.id.widget_label_pw_matching,
                    R.id.widget_label_block_orphaned, R.id.widget_label_block_discarded, R.id.widget_label_block_missed)) {
                    val label = text(id)
                    assertTrue("Empty label layout", label.lineCount > 0)
                    assertTrue("Label exceeds two lines", label.lineCount <= 2)
                    assertEquals("Clipped label: ${label.text}", label.text.length, label.layout.getLineEnd(label.lineCount - 1))
                }
                val plot = WidgetPlots.summary(WidgetProductionSummary(0, 0, 0, 0, 20), palette)
                assertEquals(palette.matching, plot.getPixel(plot.width / 2, plot.height / 2))
            }
        }
    }
}
