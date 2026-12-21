package org.minanode.android

import android.app.Application
import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Execute widget actions in the host, rather than only testing layout-selection policy. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 36], application = Application::class)
class MiniWidgetRemoteViewsTest {
    @Test fun hostCanApplyAndReapplyEveryLayoutInBothLanguages() {
        for (language in listOf("en", "fr")) {
            val context = WidgetLanguage.context(RuntimeEnvironment.getApplication(), language)
            for ((width, height) in listOf(110 to 40, 180 to 64, 180 to 76, 110 to 110, 240 to 240)) {
                for (countdown in listOf(false, true)) {
                    val source = RemoteViews(context.packageName, R.layout.widget_node_mini)
                    WidgetLanguage.applyStrings(context, source, R.layout.widget_node_mini)
                    WidgetAppearance.apply(context, source, R.layout.widget_node_mini)
                    source.setTextViewText(R.id.widget_power, context.getString(R.string.widget_production))
                    source.setViewVisibility(R.id.widget_power_timer, if (countdown) View.VISIBLE else View.GONE)
                    source.setTextViewText(R.id.widget_power_time, "02:35")
                    source.setViewVisibility(R.id.widget_slot_timer, View.VISIBLE)
                    source.setTextViewText(R.id.widget_slot_timer, "1:00:49")
                    val options = Bundle().apply {
                        putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,
                            arrayListOf(SizeF(width.toFloat(), height.toFloat())))
                    }
                    val remote = MiniPanoramaWidget.responsive(context, source, true, true,
                        RunPhase.SUSPENDED, 103990L, 1_800_000_000_000L, "583690", "20", null, false,
                        countdown, options)
                    val host = FrameLayout(context)
                    val rendered = remote.apply(context, host)
                    remote.reapply(context, rendered)
                    val density = context.resources.displayMetrics.density
                    rendered.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
                    rendered.layout(0, 0, rendered.measuredWidth, rendered.measuredHeight)
                    assertEquals(if (width >= 200 && height >= 220) View.VISIBLE else View.GONE,
                        rendered.findViewById<View>(R.id.widget_resume).visibility)
                    if (width == 180 && height == 76) {
                        val info = rendered.findViewById<View>(R.id.mini_info_column)
                        val energy = rendered.findViewById<View>(R.id.mini_energy_column)
                        assertEquals(View.VISIBLE, energy.visibility)
                        assertTrue("Energy overlaps information", energy.left >= info.right)
                        assertTrue("Energy extends beyond the compact content", energy.bottom <= rendered.height)
                    }
                }
            }
        }
    }

    @Test fun legacyOrientationBoundsAlsoApplyInTheHost() {
        val context = RuntimeEnvironment.getApplication<Application>()
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 76)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 240)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 240)
        }
        val remote = MiniPanoramaWidget.responsive(context,
            RemoteViews(context.packageName, R.layout.widget_node_mini), false, false, RunPhase.STOPPED,
            null, null, "—", "—", null, true, false, options)
        remote.apply(context, FrameLayout(context))
    }
}
