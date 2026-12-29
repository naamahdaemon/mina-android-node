package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class WidgetTransactionChartTest {
    private fun block(slot: Long, tx: Int = 0, zkapps: Int = 0, status: String = "Canonical", height: Long? = 100 + slot) =
        ProducedBlock("", height, slot, status, tx, zkapps, null, null, null, null, null, null)
    @Test fun fiveColumnsMatchTimingsOrderAndDeduplicateSlots() {
        val blocks = (1L..7L).map { block(it, 10, 2) } + block(7, 10, 2) + block(8, status = "Scheduled")
        val columns = WidgetTransactionChart.columns(blocks)
        assertEquals(WidgetTimingChart.columns(blocks).map { it.block?.slot }, columns.map { it.block?.slot })
        assertEquals(listOf(3L, 4L, 5L, 6L, 7L), columns.map { it.block?.slot })
        assertTrue(columns.all { it.transfers == 8 && it.zkapps == 2 && it.total == 10 })
    }
    @Test fun zeroTransactionsAreDifferentFromMissingBlocksAndEmptyColumns() {
        val columns = WidgetTransactionChart.columns(listOf(block(1), block(2, status = "Missed", height = null)))
        assertEquals(0, columns[0].total)
        assertNull(columns[1].total)
        assertTrue(columns.drop(2).all { it.block == null && it.total == null })
        assertEquals(2L, WidgetTransactionChart.maximum(columns))
    }
    @Test fun invalidCountsAreUnknownRatherThanNegativeOrDoubleCounted() {
        for (b in listOf(block(1, -1), block(1, 2, 3), block(1, 2, -1)))
            assertNull(WidgetTransactionChart.columns(listOf(b)).first().total)
        val c = WidgetTransactionChart.columns(listOf(block(1, Int.MAX_VALUE, Int.MAX_VALUE)))
        assertEquals(Int.MAX_VALUE, c.first().total)
        assertTrue(WidgetTransactionChart.maximum(c) > Int.MAX_VALUE.toLong())
    }
    @Test fun axesHaveIntegerMidpointAndEnoughHeadroom() {
        val columns = WidgetTransactionChart.columns(listOf(block(1, 10, 2)))
        assertEquals(12L, WidgetTransactionChart.maximum(columns))
        assertEquals(0L, WidgetTransactionChart.maximum(columns) % 2)
    }
}
