package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class ProductionOutcomePolicyTest {
    private val now = 1_790_000_000_000L
    private val slot = ProductionSlot(7, now - 1_000)
    private fun block(status: String, reason: String? = null, time: Long = slot.timeMs, proof: Long? = null) =
        ProducedBlock("", 10, 7, status, 0, 0, null, null, null, null, proof, null, discardReason = reason, slotTimeMs = time)
    private fun run(state: OutcomeState, blocks: List<ProducedBlock>, clock: Long = now, synced: Boolean = true,
        tip: Long? = slot.timeMs + ProductionOutcomePolicy.SLOT_MS) =
        ProductionOutcomePolicy.reduce(state, emptyList(), blocks, clock, synced, tip)
    private fun watching() = OutcomeState(true, listOf(OutcomeWatch(slot)))

    @Test fun startupSeedsHistoryWithoutReplayingOldResults() {
        val first = run(OutcomeState(), listOf(block("Canonical")))
        assertTrue(first.events.isEmpty())
        assertTrue(run(first.state, listOf(block("Canonical"))).events.isEmpty())
        assertEquals(setOf(ProductionOutcome.CANONICAL), first.state.watches.single().sent)
    }
    @Test fun canonicalResultIsEmittedOnceAndSurvivesPersistence() {
        val first = run(watching(), listOf(block("Canonical")))
        assertEquals(listOf(ProductionOutcome.CANONICAL), first.events.map { it.outcome })
        val restored = OutcomeStateCodec.decode(OutcomeStateCodec.encode(first.state))
        assertEquals(first.state, restored)
        assertTrue(run(restored, listOf(block("Canonical"))).events.isEmpty())
    }
    @Test fun matchingChainResultsReplaceWarningsAndAreDeduplicatedAcrossRestarts() {
        val warning = run(watching(), listOf(block("Discarded"))).state
        val matching = run(warning, listOf(block("MatchingInChain")))
        assertEquals(ProductionOutcome.MATCHING_IN_CHAIN, matching.events.single().outcome)
        assertTrue(matching.events.single().outcome.inChain)
        val restored = OutcomeStateCodec.decode(OutcomeStateCodec.encode(matching.state))
        assertTrue(run(restored, listOf(block("MatchingInChain"))).events.isEmpty())
        assertTrue(run(restored, emptyList(), now + 600_000L).events.isEmpty())
        assertTrue(run(OutcomeState(), listOf(block("MatchingInChain"))).events.isEmpty())
        // Upgrade from 0.25.0 app's silent resolution marker still admits the new positive outcome.
        val silent = OutcomeState(true, listOf(OutcomeWatch(slot, setOf(ProductionOutcome.NO_RESULT))))
        assertEquals(ProductionOutcome.MATCHING_IN_CHAIN, run(silent, listOf(block("MatchingInChain"))).events.single().outcome)
        assertEquals(ProductionOutcome.DISCARDED, run(matching.state, listOf(block("Discarded"))).events.single().outcome)
    }
    @Test fun classifiedFailuresAndExplicitLostTiesAreRecognized() {
        for ((status, expected) in listOf("Orphaned" to ProductionOutcome.ORPHANED, "NonCanonical" to ProductionOutcome.ORPHANED,
            "Missed" to ProductionOutcome.MISSED, "Discarded" to ProductionOutcome.DISCARDED, "LostTie" to ProductionOutcome.LOST_TIE)) {
            assertEquals(expected, run(watching(), listOf(block(status))).events.single().outcome)
        }
        assertEquals(ProductionOutcome.LOST_TIE, ProductionOutcomePolicy.outcome(block("Discarded", "Lost tie")))
        assertEquals(ProductionOutcome.DISCARDED, ProductionOutcomePolicy.outcome(block("Discarded", "BestTipSuperior")))
    }
    @Test fun committedAndProducedAreNotClassifiedAsNonCanonical() {
        for (status in listOf("Produced", "Committed", "ProofCreatePending", "BlockApplySuccess")) {
            assertNull(ProductionOutcomePolicy.outcome(block(status)))
            assertTrue(run(watching(), listOf(block(status))).events.isEmpty())
        }
    }
    @Test fun canonicalToOrphanedTransitionGeneratesASeparateWarning() {
        val canonical = run(watching(), listOf(block("Canonical"))).state
        val orphaned = run(canonical, listOf(block("Orphaned")))
        assertEquals(ProductionOutcome.ORPHANED, orphaned.events.single().outcome)
        assertTrue(run(orphaned.state, listOf(block("Orphaned"))).events.isEmpty())
        val restored = OutcomeStateCodec.decode(OutcomeStateCodec.encode(orphaned.state))
        val recovered = run(restored, listOf(block("Canonical")))
        assertEquals(ProductionOutcome.CANONICAL, recovered.events.single().outcome)
        assertTrue(run(recovered.state, listOf(block("Canonical"))).events.isEmpty())
    }
    @Test fun unresolvedSlotsRequireGraceSyncAndAnAdvancedChain() {
        val due = slot.timeMs + ProductionOutcomePolicy.SLOT_MS + ProductionOutcomePolicy.RESULT_GRACE_MS
        assertTrue(run(watching(), emptyList(), due - 1).events.isEmpty())
        assertTrue(run(watching(), emptyList(), due, synced = false).events.isEmpty())
        assertTrue(run(watching(), emptyList(), due, tip = null).events.isEmpty())
        assertTrue(run(watching(), emptyList(), due, tip = slot.timeMs).events.isEmpty())
        val warning = run(watching(), emptyList(), due)
        assertEquals(ProductionOutcome.NO_RESULT, warning.events.single().outcome)
        assertTrue(run(warning.state, emptyList(), due + 1000).events.isEmpty())
        assertEquals(ProductionOutcome.CANONICAL, run(warning.state, listOf(block("Canonical")), due + 1000).events.single().outcome)
    }
    @Test fun ongoingProofGetsAdditionalTimeFromItsLastEvent() {
        val progress = slot.timeMs + 120_000
        val b = block("ProofCreatePending", proof = progress)
        val due = progress + ProductionOutcomePolicy.PROGRESS_GRACE_MS
        val active = run(watching(), listOf(b), due - 1)
        assertTrue(active.events.isEmpty())
        val restored = OutcomeStateCodec.decode(OutcomeStateCodec.encode(active.state))
        assertEquals(ProductionOutcome.NO_RESULT, run(restored, emptyList(), due).events.single().outcome)
    }
    @Test fun opportunitiesRemainTrackedAfterLeavingTheFutureSchedule() {
        val future = ProductionSlot(8, now + 60_000)
        val state = ProductionOutcomePolicy.reduce(OutcomeState(true), listOf(future), emptyList(), now, true, now).state
        val due = future.timeMs + ProductionOutcomePolicy.SLOT_MS + ProductionOutcomePolicy.RESULT_GRACE_MS
        assertEquals(future, ProductionOutcomePolicy.reduce(state, emptyList(), emptyList(), due, true, future.timeMs + ProductionOutcomePolicy.SLOT_MS).events.single().slot)
    }
    @Test fun oldUnseenResultsAreNotReplayedAndStateStaysBounded() {
        val old = block("Missed", time = now - ProductionOutcomePolicy.CATCHUP_MS - 1)
        assertTrue(run(OutcomeState(true), listOf(old)).events.isEmpty())
        val lots = (1000L..1500L).map { ProductionSlot(it, now + (it - 999) * 1000) }
        val reduced = ProductionOutcomePolicy.reduce(watching(), lots, emptyList(), now, true, now)
        assertTrue(reduced.state.watches.size <= 256)
        assertEquals(128, reduced.state.watches.count { it.slot.timeMs > now })
        assertTrue(reduced.state.watches.any { it.slot == slot })
    }
    @Test fun malformedOrUnknownStateStartsWithASafeBaseline() {
        assertEquals(OutcomeState(), OutcomeStateCodec.decode("invalid"))
        assertEquals(OutcomeState(), OutcomeStateCodec.decode("""{"version":99}"""))
        assertEquals(OutcomeState(), OutcomeStateCodec.decode(null))
    }
    @Test fun configurableDelaySupportsZeroAndTwentyFourHoursWithoutSilentlyExpiringTheWatch() {
        for (grace in listOf(0L, 86_400_000L)) {
            val due = slot.timeMs + ProductionOutcomePolicy.SLOT_MS + grace
            assertTrue(ProductionOutcomePolicy.reduce(watching(), emptyList(), emptyList(), due - 1,
                true, due, grace).events.isEmpty())
            assertEquals(ProductionOutcome.NO_RESULT, ProductionOutcomePolicy.reduce(watching(), emptyList(), emptyList(), due,
                true, due, grace).events.single().outcome)
        }
    }
    @Test fun shorteningTheConfiguredDelayDoesNotBypassOngoingWorkProtection() {
        val progress = slot.timeMs + 120_000
        val b = block("ProofCreatePending", proof = progress)
        val due = progress + ProductionOutcomePolicy.PROGRESS_GRACE_MS
        val pending = ProductionOutcomePolicy.reduce(watching(), emptyList(), listOf(b), due - 1, true, due, 0)
        assertTrue(pending.events.isEmpty())
        assertEquals(ProductionOutcome.NO_RESULT, ProductionOutcomePolicy.reduce(pending.state, emptyList(), listOf(b), due,
            true, due, 0).events.single().outcome)
    }
    @Test fun invalidConfiguredDelaysAreRejected() {
        for (delay in listOf(-1L, 86_400_001L)) assertTrue(runCatching {
            ProductionOutcomePolicy.reduce(watching(), emptyList(), emptyList(), now, true, now, delay)
        }.isFailure)
    }
    @Test fun longDelaysRetainUnresolvedSlotsEvenWhenThereAreMoreThan128() {
        val pending = (1L..400L).map { OutcomeWatch(ProductionSlot(it, now - it * 180_000)) }
        val reduced = ProductionOutcomePolicy.reduce(OutcomeState(true, pending), emptyList(), emptyList(), now,
            true, now, 86_400_000)
        assertTrue(reduced.events.isEmpty())
        assertEquals(400, reduced.state.watches.size)
        assertEquals(reduced.state, OutcomeStateCodec.decode(OutcomeStateCodec.encode(reduced.state)))
        assertTrue(reduced.state.watches.size <= ProductionOutcomePolicy.MAX_WATCHES)
    }
}
