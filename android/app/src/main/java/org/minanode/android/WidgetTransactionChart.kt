package org.minanode.android

import kotlin.math.ceil

data class WidgetTransactionColumn(val block: ProducedBlock?, val transfers: Int?, val zkapps: Int?) {
    val total: Int? get() = if (transfers == null || zkapps == null) null else transfers + zkapps
    val values: List<Double?> get() = listOf(transfers?.toDouble(), zkapps?.toDouble())
}

/** Same five attempts and chronological order as the timings widget; unknown is not zero. */
object WidgetTransactionChart {
    fun columns(blocks: List<ProducedBlock>): List<WidgetTransactionColumn> =
        WidgetTimingChart.columns(blocks).map { timing ->
            val b = timing.block
            val known = b?.takeIf { it.height != null && it.status != "Missed" && it.tx >= 0 && it.zkapps in 0..it.tx }
            WidgetTransactionColumn(b, known?.let { it.tx - it.zkapps }, known?.zkapps)
        }
    // Even integer bounds keep all three native Y-axis labels integral, including an empty block.
    fun maximum(columns: List<WidgetTransactionColumn>): Long =
        maxOf(2L, ceil((columns.maxOfOrNull { it.total ?: 0 } ?: 0) * 1.15 / 2).toLong() * 2)
}
