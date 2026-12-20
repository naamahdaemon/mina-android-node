package org.minanode.android

enum class SlotUrgency { NORMAL, SOON, IMMINENT }

/** Widgets never infer a running node from a saved snapshot after its heartbeat expires. */
object NodeWidgetPolicy {
    const val FRESH_MS = 90_000L
    fun timerUrgency(deadline: Long?, now: Long): SlotUrgency {
        val remaining = deadline?.minus(now)?.takeIf { it > 0 } ?: return SlotUrgency.NORMAL
        return when {
            remaining <= 90_000 -> SlotUrgency.IMMINENT
            remaining <= 180_000 -> SlotUrgency.SOON
            else -> SlotUrgency.NORMAL
        }
    }
    fun timerRefreshAt(deadline: Long?, now: Long): Long? = deadline?.let { end ->
        listOf(end - 180_000, end - 90_000, end).filter { it > now }.minOrNull()
    }
    fun fresh(savedWall: Long, savedElapsed: Long, wall: Long, elapsed: Long): Boolean =
        savedWall > 0 && savedElapsed >= 0 && elapsed >= savedElapsed &&
            elapsed - savedElapsed <= FRESH_MS && wall >= savedWall && wall - savedWall <= FRESH_MS

    fun active(run: RunPhase) = run in setOf(RunPhase.STARTING, RunPhase.RUNNING, RunPhase.SUSPENDED, RunPhase.STOPPING)
    fun deadline(run: RunPhase, wake: Long?, forecast: SuspensionForecast, now: Long): Long? =
        (if (run == RunPhase.SUSPENDED) wake else if (run == RunPhase.RUNNING &&
            forecast.reason == SuspensionReason.COUNTDOWN) forecast.atMs else null)?.takeIf { it > now }
}
