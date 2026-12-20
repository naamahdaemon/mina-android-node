package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class WidgetTimingChartTest {
    private fun block(slot: Long, status: String = "Canonical", prep: Double? = null, proof: Double? = null,
        delay: Double? = null) = ProducedBlock("", slot + 100, slot, status, 0, 0, prep, proof, delay, null, null, null)

    @Test fun fiveNativeColumnsAndBarsShareChronologicalOrder() {
        val columns = WidgetTimingChart.columns(listOf(block(6), block(5), block(2), block(1), block(4), block(3), block(5)))
        assertEquals(5, columns.size)
        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), columns.map { it.block?.slot })
    }

    @Test fun fewerAttemptsLeaveEmptyColumnsWithoutMovingTheirBarCenters() {
        val columns = WidgetTimingChart.columns(listOf(block(5, "Scheduled"), block(2), block(1)))
        assertEquals(listOf(1L, 2L, null, null, null), columns.map { it.block?.slot })
        assertTrue(columns.drop(2).all { it.total == null && !it.partial })
        assertTrue(WidgetTimingChart.columns(emptyList()).all { it.block == null })
    }

    @Test fun partialUnknownAndZeroTimingsRemainDistinct() {
        val columns = WidgetTimingChart.columns(listOf(block(1, prep = 100.0), block(2), block(3, prep = 0.0, proof = 0.0, delay = 0.0)))
        assertEquals(0.1, requireNotNull(columns[0].total), 0.00001)
        assertTrue(columns[0].partial)
        assertNull(columns[1].total)
        assertFalse(columns[1].partial)
        assertEquals(0.0, requireNotNull(columns[2].total), 0.0)
        assertFalse(columns[2].partial)
    }

    @Test fun nativeYAxisAndBarsUseTheSameScaleWithHeadroom() {
        assertEquals(1.0, WidgetTimingChart.maximum(WidgetTimingChart.columns(emptyList())), 0.0)
        val columns = WidgetTimingChart.columns(listOf(block(1, prep = 2000.0, proof = 10.0, delay = 8.0)))
        assertEquals(23.0, WidgetTimingChart.maximum(columns), 0.00001)
    }

    @Test fun invalidMeasurementsCannotCreateFakeTotalsOrScale() {
        val column = WidgetTimingChart.columns(listOf(block(1, prep = Double.NaN, proof = -1.0, delay = Double.POSITIVE_INFINITY))).first()
        assertNull(column.total)
        assertFalse(column.partial)
    }
}
