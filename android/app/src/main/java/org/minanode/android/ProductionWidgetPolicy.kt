package org.minanode.android

data class WidgetProductionSummary(val canonical: Int, val orphaned: Int, val discarded: Int, val missed: Int, val matching: Int = 0) {
    val total get() = canonical + matching + orphaned + discarded + missed
    val inChain get() = canonical + matching
    val inChainPercent: Int? get() = if (total == 0) null else (inChain * 100.0 / total).toInt()
    val canonicalPercent: Int? get() = if (total == 0) null else (canonical * 100.0 / total).toInt()
}
enum class WidgetExplorerTarget { LOCAL, CANONICAL, MONITOR }

object ProductionWidgetPolicy {
    const val RECENT_ATTEMPTS = 5
    fun recent(blocks: List<ProducedBlock>, limit: Int = RECENT_ATTEMPTS) = blocks.filter { it.status != "Scheduled" }
        .sortedByDescending { it.slot }.distinctBy { it.slot }.take(limit)
    fun summary(blocks: List<ProducedBlock>): WidgetProductionSummary {
        val completed = recent(blocks, 500).filter { it.status in setOf("Canonical", "MatchingInChain", "Orphaned", "Discarded", "Missed") }.take(20)
        return WidgetProductionSummary(completed.count { it.status == "Canonical" }, completed.count { it.status == "Orphaned" },
            completed.count { it.status == "Discarded" }, completed.count { it.status == "Missed" },
            completed.count { it.status == "MatchingInChain" })
    }
    fun timings(block: ProducedBlock): List<Double?> = listOf(block.prepMs?.div(1000), block.proofSeconds, block.delaySeconds)
        .map { it?.takeIf { value -> value.isFinite() && value >= 0 } }
    fun total(block: ProducedBlock): Double? = timings(block).filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    fun target(block: ProducedBlock): WidgetExplorerTarget = when {
        block.status !in setOf("Discarded", "Missed") && block.hash.matches(Regex("3N[1-9A-HJ-NP-Za-km-z]{20,}")) -> WidgetExplorerTarget.LOCAL
        block.height != null && block.height in 1..4_294_967_295L -> WidgetExplorerTarget.CANONICAL
        else -> WidgetExplorerTarget.MONITOR
    }
}
