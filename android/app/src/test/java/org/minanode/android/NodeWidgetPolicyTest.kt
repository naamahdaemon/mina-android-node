package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class NodeWidgetPolicyTest {
    @Test fun expiredHeartbeatRebootAndClockChangesAreNotLive() {
        assertTrue(NodeWidgetPolicy.fresh(100_000, 20_000, 130_000, 50_000))
        assertFalse(NodeWidgetPolicy.fresh(100_000, 20_000, 200_001, 120_001))
        assertFalse(NodeWidgetPolicy.fresh(100_000, 20_000, 130_000, 5_000))
        assertFalse(NodeWidgetPolicy.fresh(100_000, 20_000, 99_999, 50_000))
        assertFalse(NodeWidgetPolicy.fresh(0, -1, 130_000, 50_000))
    }
    @Test fun wakeAndSleepTimersUseOnlyKnownFutureDeadlines() {
        val forecast = SuspensionForecast(SuspensionReason.COUNTDOWN, 200_000)
        assertEquals(300_000L, NodeWidgetPolicy.deadline(RunPhase.SUSPENDED, 300_000, forecast, 100_000))
        assertEquals(200_000L, NodeWidgetPolicy.deadline(RunPhase.RUNNING, 300_000, forecast, 100_000))
        assertNull(NodeWidgetPolicy.deadline(RunPhase.STOPPED, 300_000, forecast, 100_000))
        assertNull(NodeWidgetPolicy.deadline(RunPhase.RUNNING, null, forecast, 200_000))
        assertNull(NodeWidgetPolicy.deadline(RunPhase.RUNNING, null, SuspensionForecast(SuspensionReason.PRODUCTION), 100_000))
    }
}
