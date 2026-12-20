package org.minanode.android

data class WidgetTimingColumn(val block: ProducedBlock?, val values: List<Double?>) {
    val total: Double? get() = values.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    val partial: Boolean get() = total != null && values.any { it == null }
}

/** Fixed column geometry is shared by the bars and native Android axis labels. */
object WidgetTimingChart {
    const val COLUMN_COUNT = ProductionWidgetPolicy.RECENT_ATTEMPTS
    fun columns(blocks: List<ProducedBlock>): List<WidgetTimingColumn> {
        val recent = ProductionWidgetPolicy.recent(blocks, COLUMN_COUNT).asReversed()
        return List(COLUMN_COUNT) { index ->
            val block = recent.getOrNull(index)
            WidgetTimingColumn(block, block?.let(ProductionWidgetPolicy::timings) ?: listOf(null, null, null))
        }
    }
    fun maximum(columns: List<WidgetTimingColumn>) =
        maxOf(1.0, (columns.maxOfOrNull { it.total ?: 0.0 } ?: 0.0) * 1.15)
}
