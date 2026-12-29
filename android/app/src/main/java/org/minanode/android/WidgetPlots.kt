package org.minanode.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONArray

/** Small bounded bitmaps stay below RemoteViews IPC limits even with multiple widgets installed. */
object WidgetPlots {
    private fun paint(color: Int, size: Float = 16f) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = size }
    fun timings(context: Context, columns: List<WidgetTimingColumn>): Bitmap =
        stacked(context, columns.map { it.values }, WidgetTimingChart.maximum(columns))
    fun transactions(context: Context, columns: List<WidgetTransactionColumn>): Bitmap =
        stacked(context, columns.map { it.values }, WidgetTransactionChart.maximum(columns).toDouble())
    private fun stacked(context: Context, columns: List<List<Double?>>, maximum: Double): Bitmap {
        val palette = WidgetAppearance.palette(context)
        val colors = listOf(palette.warning, palette.success, palette.accent)
        val bitmap = Bitmap.createBitmap(640, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val max = maximum
        // Only geometry goes into the stretched bitmap. Axis text is rendered natively.
        for (i in 0..2) {
            val y = 176f - i * 86f
            canvas.drawLine(0f, y, 640f, y, paint(palette.divider))
        }
        columns.forEachIndexed { index, column ->
            val x = (index + 0.5f) * (640f / WidgetTimingChart.COLUMN_COUNT)
            var y = 176f
            column.forEachIndexed { j, v -> if (v != null) {
                val h = (v / max * 172).toFloat()
                canvas.drawRect(x - 25, y - h, x + 25, y, paint(colors[j])); y -= h
            } }
        }
        return bitmap
    }
    fun spark(array: JSONArray?, key: String, now: Long, color: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(180, 60, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val points = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it) }
            .filter { it.optLong("time") in (now - 300_000)..now }
        fun value(index: Int) = points[index].takeUnless { it.isNull(key) }?.optDouble(key)?.takeIf { it.isFinite() && it >= 0 }
        val values = points.indices.mapNotNull { value(it) }
        val lo = values.minOrNull() ?: return bitmap
        val hi = values.maxOrNull() ?: lo
        val pen = paint(color).apply { strokeWidth = 2.5f }
        var previous: Pair<Float, Float>? = null
        var lastTime = 0L
        points.indices.forEach { i ->
            val time = points[i].optLong("time")
            val v = value(i)
            if (v == null) previous = null else {
                val x = (2 + (time - (now - 300_000)) / 300_000.0 * 176).toFloat()
                val y = if (hi == lo) 30f else (54 - (v - lo) / (hi - lo) * 48).toFloat()
                previous?.takeIf { time - lastTime <= 45_000 }?.let { canvas.drawLine(it.first, it.second, x, y, pen) }
                canvas.drawCircle(x, y, 1.5f, pen)
                previous = x to y
            }
            lastTime = time
        }
        return bitmap
    }
    fun summary(summary: WidgetProductionSummary, palette: WidgetPalette): Bitmap {
        val bitmap = Bitmap.createBitmap(640, 20, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var x = 0f
        if (summary.total == 0) canvas.drawColor(palette.divider)
        listOf(summary.canonical to palette.success, summary.matching to palette.matching, summary.orphaned to palette.accent,
            summary.discarded to palette.error, summary.missed to palette.warning).forEach { (n,c) ->
            val width = if (summary.total > 0) 640f * n / summary.total else 0f
            canvas.drawRect(x, 0f, x + width, 20f, paint(c)); x += width
        }
        return bitmap
    }
}
