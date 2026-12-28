package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class ProductionWidgetPolicyTest {
    private fun block(slot: Long, status: String = "Canonical", hash: String = "", height: Long? = 10,
        prep: Double? = null, proof: Double? = null, delay: Double? = null) =
        ProducedBlock(hash, height, slot, status, 0, 0, prep, proof, delay, null, null, null)

    @Test fun recentAttemptsAreSortedDeduplicatedAndExcludeFutureSchedules() {
        val blocks = listOf(block(2), block(4, "Scheduled"), block(3), block(2), block(1), block(0))
        assertEquals(listOf(3L, 2L, 1L, 0L), ProductionWidgetPolicy.recent(blocks).map { it.slot })
    }
    @Test fun recentWidgetAndChartShowTheSameFiveAttemptsInOppositeDisplayOrder() {
        val blocks = listOf(block(7, "Scheduled"), block(4), block(6), block(2), block(5), block(1), block(3), block(6))
        val recent = ProductionWidgetPolicy.recent(blocks)
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), recent.map { it.slot })
        assertEquals(recent.map { it.slot }.asReversed(), WidgetTimingChart.columns(blocks).map { it.block?.slot })
        assertEquals(5, ProductionWidgetPolicy.RECENT_ATTEMPTS)
    }
    @Test fun summaryUsesTwentyCompletedAttemptsAndKeepsOrphansSeparate() {
        val blocks = (1L..25L).map { block(it, if (it > 20) "Produced" else when (it % 4) {
            0L -> "Canonical"; 1L -> "Orphaned"; 2L -> "Discarded"; else -> "Missed"
        }) }
        assertEquals(WidgetProductionSummary(5, 5, 5, 5), ProductionWidgetPolicy.summary(blocks))
        assertEquals(25, ProductionWidgetPolicy.summary(blocks).canonicalPercent)
        assertEquals(20, ProductionWidgetPolicy.summary((1L..30L).map { block(it) }).total)
        assertNull(ProductionWidgetPolicy.summary(emptyList()).canonicalPercent)
    }
    @Test fun matchingBlocksAreIncludedInLatestTwentyButNeverCountAsLocalProduction() {
        val blocks = (1L..25L).map { block(it, if (it <= 5) "Canonical" else "MatchingInChain") } +
            listOf(block(26, "ProofCreatePending"), block(27, "Scheduled"))
        val summary = ProductionWidgetPolicy.summary(blocks)
        assertEquals(20, summary.total)
        assertEquals(20, summary.matching)
        assertEquals(0, summary.canonical)
        assertEquals(100, summary.inChainPercent)
        assertEquals(0, summary.canonicalPercent)
        val mixed = ProductionWidgetPolicy.summary(listOf(block(1), block(2, "MatchingInChain"),
            block(3, "Discarded"), block(4, "Orphaned"), block(5, "Missed"), block(2, "MatchingInChain")))
        assertEquals(WidgetProductionSummary(1, 1, 1, 1, 1), mixed)
        assertEquals(40, mixed.inChainPercent)
        assertNull(ProductionWidgetPolicy.summary(emptyList()).inChainPercent)
    }
    @Test fun partialTimingsAreNotInventedOrRoundedIntoZero() {
        val b = block(1, prep = 130.0)
        assertEquals(listOf(0.13, null, null), ProductionWidgetPolicy.timings(b))
        assertEquals(0.13, requireNotNull(ProductionWidgetPolicy.total(b)), 0.00001)
        assertNull(ProductionWidgetPolicy.total(block(2, prep = Double.NaN, proof = -1.0)))
        assertEquals(0.0, requireNotNull(ProductionWidgetPolicy.total(block(3, proof = 0.0))), 0.0)
    }
    @Test fun explorerTargetsNeverUseDiscardedHashesOrUnknownHeights() {
        val hash = "3N" + "a".repeat(50)
        assertEquals(WidgetExplorerTarget.LOCAL, ProductionWidgetPolicy.target(block(1, hash = hash)))
        assertEquals(WidgetExplorerTarget.CANONICAL, ProductionWidgetPolicy.target(block(1, "Discarded", hash)))
        assertEquals(WidgetExplorerTarget.CANONICAL, ProductionWidgetPolicy.target(block(1, "Missed")))
        assertEquals(WidgetExplorerTarget.MONITOR, ProductionWidgetPolicy.target(block(1, height = null)))
        assertEquals(WidgetExplorerTarget.MONITOR, ProductionWidgetPolicy.target(block(1, height = 0)))
    }
}
