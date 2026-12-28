package org.minanode.android

enum class ProductionOutcome { CANONICAL, ORPHANED, MISSED, DISCARDED, LOST_TIE, NO_RESULT }
data class OutcomeWatch(val slot: ProductionSlot, val sent: Set<ProductionOutcome> = emptySet(), val progressMs: Long? = null,
    val lastOutcome: ProductionOutcome? = null)
data class OutcomeState(val initialized: Boolean = false, val watches: List<OutcomeWatch> = emptyList())
data class OutcomeEvent(val slot: ProductionSlot, val outcome: ProductionOutcome, val block: ProducedBlock?)
data class OutcomeReduction(val state: OutcomeState, val events: List<OutcomeEvent>)

/** Observations, not a finality guarantee. Never infers a failed attempt from a stale API/clock alone. */
object ProductionOutcomePolicy {
    const val SLOT_MS = 180_000L
    const val RESULT_GRACE_MS = 300_000L
    const val PROGRESS_GRACE_MS = 900_000L
    const val CATCHUP_MS = 3_600_000L
    const val MAX_WATCHES = 768
    private const val RETAIN_MS = 7 * 86_400_000L
    private fun normalized(value: String) = value.filter { it.isLetter() }.lowercase()
    fun outcome(block: ProducedBlock): ProductionOutcome? = when (normalized(block.status)) {
        "canonical" -> ProductionOutcome.CANONICAL
        "orphaned", "noncanonical" -> ProductionOutcome.ORPHANED
        "missed" -> ProductionOutcome.MISSED
        "losttie" -> ProductionOutcome.LOST_TIE
        "discarded" -> if (normalized(block.discardReason.orEmpty()) == "losttie") ProductionOutcome.LOST_TIE else ProductionOutcome.DISCARDED
        else -> null // Produced/Committed/proof pending do not establish canonicality or failure.
    }
    fun reduce(previous: OutcomeState, announced: List<ProductionSlot>, blocks: List<ProducedBlock>, now: Long,
        synced: Boolean, tipTimeMs: Long?, resultGraceMs: Long = RESULT_GRACE_MS): OutcomeReduction {
        require(resultGraceMs in 0..86_400_000L)
        fun valid(slot: ProductionSlot) = slot.slot >= 0 && slot.timeMs > 0
        val watches = previous.watches.filter { valid(it.slot) && it.slot.timeMs >= now - RETAIN_MS }
            .associateBy { it.slot.slot }.toMutableMap()
        val events = mutableListOf<OutcomeEvent>()
        announced.filter { valid(it) && it.timeMs > now }.distinctBy { it.slot }.sortedBy { it.timeMs }.take(128).forEach { slot ->
            val old = watches[slot.slot]
            if (old == null || old.slot.timeMs != slot.timeMs) watches[slot.slot] = OutcomeWatch(slot)
        }
        val latest = blocks.filter { it.status != "Scheduled" }.distinctBy { it.slot }.associateBy { it.slot }
        latest.values.sortedByDescending { it.slot }.take(512).forEach { block ->
            val old = watches[block.slot]
            val time = block.slotTimeMs ?: old?.slot?.timeMs ?: block.producedMs
            if (time == null || time <= 0 || block.slot < 0) return@forEach
            if (old == null && previous.initialized && time < now - CATCHUP_MS) return@forEach
            var watch = if (old != null && old.slot.timeMs == time) old else OutcomeWatch(ProductionSlot(block.slot, time))
            val result = outcome(block)
            if (block.status == "MatchingInChain") {
                // Resolve this opportunity silently: neither a local production nor a KO.
                // A later actual local/chain outcome is still evaluated independently.
                watch = watch.copy(sent = watch.sent + ProductionOutcome.NO_RESULT)
            } else if (result != null) {
                if (result !in watch.sent || (watch.lastOutcome != null && watch.lastOutcome != result)) {
                    // Seed historical results on first use; remember them without a notification storm.
                    if (previous.initialized && (now - time in 0..CATCHUP_MS || watch.sent.isNotEmpty()))
                        events += OutcomeEvent(watch.slot, result, block)
                    watch = watch.copy(sent = watch.sent + result)
                }
                watch = watch.copy(lastOutcome = result)
            } else {
                val progress = ProducerPowerPolicy.latestEvent(block)
                if (progress != null && progress > (watch.progressMs ?: 0)) watch = watch.copy(progressMs = progress)
            }
            watches[block.slot] = watch
        }
        watches.values.toList().forEach { watch ->
            if (watch.sent.isNotEmpty() || !previous.initialized || !synced || tipTimeMs == null) return@forEach
            val end = watch.slot.timeMs + SLOT_MS
            val due = maxOf(end + resultGraceMs, watch.progressMs?.plus(PROGRESS_GRACE_MS) ?: Long.MIN_VALUE)
            if (now >= due && tipTimeMs >= end) {
                if (now - watch.slot.timeMs in 0..(CATCHUP_MS + resultGraceMs))
                    events += OutcomeEvent(watch.slot, ProductionOutcome.NO_RESULT, latest[watch.slot.slot])
                watches[watch.slot.slot] = watch.copy(sent = watch.sent + ProductionOutcome.NO_RESULT)
            }
        }
        val past = watches.values.filter { it.slot.timeMs <= now }
        val pending = past.filter { it.sent.isEmpty() && now <= maxOf(it.slot.timeMs + SLOT_MS + resultGraceMs + CATCHUP_MS,
            it.progressMs?.plus(PROGRESS_GRACE_MS + CATCHUP_MS) ?: 0) }.sortedByDescending { it.slot.timeMs }.take(512)
        val retained = (pending + past.filter { it.sent.isNotEmpty() }.sortedByDescending { it.slot.timeMs }.take(128) +
            watches.values.filter { it.slot.timeMs > now }.sortedBy { it.slot.timeMs }.take(128)).sortedBy { it.slot.timeMs }
        val keys = retained.map { it.slot }.toSet()
        return OutcomeReduction(OutcomeState(true, retained), events.filter { it.slot in keys })
    }
}
