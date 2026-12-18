package org.minanode.android

/** Widgets never infer a running node from a saved snapshot after its heartbeat expires. */
object NodeWidgetPolicy {
    const val FRESH_MS = 90_000L
    fun fresh(savedWall: Long, savedElapsed: Long, wall: Long, elapsed: Long): Boolean =
        savedWall > 0 && savedElapsed >= 0 && elapsed >= savedElapsed &&
            elapsed - savedElapsed <= FRESH_MS && wall >= savedWall && wall - savedWall <= FRESH_MS

    fun active(run: RunPhase) = run in setOf(RunPhase.STARTING, RunPhase.RUNNING, RunPhase.SUSPENDED, RunPhase.STOPPING)
    fun deadline(run: RunPhase, wake: Long?, forecast: SuspensionForecast, now: Long): Long? =
        (if (run == RunPhase.SUSPENDED) wake else if (run == RunPhase.RUNNING &&
            forecast.reason == SuspensionReason.COUNTDOWN) forecast.atMs else null)?.takeIf { it > now }
}
