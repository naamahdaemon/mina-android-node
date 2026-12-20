package org.minanode.android

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class WidgetAppearancePolicyTest {
    @Test fun countdownChangesAtThreeMinutesAndNinetySeconds() {
        val now = 1_000_000L
        assertEquals(SlotUrgency.NORMAL, NodeWidgetPolicy.timerUrgency(now + 180_001, now))
        assertEquals(SlotUrgency.SOON, NodeWidgetPolicy.timerUrgency(now + 180_000, now))
        assertEquals(SlotUrgency.SOON, NodeWidgetPolicy.timerUrgency(now + 90_001, now))
        assertEquals(SlotUrgency.IMMINENT, NodeWidgetPolicy.timerUrgency(now + 90_000, now))
        assertEquals(SlotUrgency.IMMINENT, NodeWidgetPolicy.timerUrgency(now + 1, now))
        assertEquals(SlotUrgency.NORMAL, NodeWidgetPolicy.timerUrgency(now, now))
        assertEquals(SlotUrgency.NORMAL, NodeWidgetPolicy.timerUrgency(null, now))
    }

    @Test fun refreshTargetsTheNextUnpassedBoundaryWithoutPollingEverySecond() {
        val deadline = 1_000_000L
        assertEquals(820_000L, NodeWidgetPolicy.timerRefreshAt(deadline, 800_000))
        assertEquals(910_000L, NodeWidgetPolicy.timerRefreshAt(deadline, 820_000))
        assertEquals(deadline, NodeWidgetPolicy.timerRefreshAt(deadline, 910_000))
        assertNull(NodeWidgetPolicy.timerRefreshAt(deadline, deadline))
        assertNull(NodeWidgetPolicy.timerRefreshAt(null, 800_000))
    }

    @Test fun onlyTheSameLiveSuspendedNetworkCanBeResumed() {
        assertTrue(WidgetResumePolicy.allowed(RunPhase.SUSPENDED, "mainnet", "mainnet"))
        assertTrue(WidgetResumePolicy.allowed(RunPhase.SUSPENDED, "devnet", "devnet"))
        for (run in RunPhase.entries.filter { it != RunPhase.SUSPENDED })
            assertFalse(WidgetResumePolicy.allowed(run, "mainnet", "mainnet"))
        assertFalse(WidgetResumePolicy.allowed(RunPhase.SUSPENDED, "mainnet", "devnet"))
        assertFalse(WidgetResumePolicy.allowed(RunPhase.SUSPENDED, "mainnet", null))
        assertFalse(WidgetResumePolicy.allowed(RunPhase.SUSPENDED, "unknown", "unknown"))
    }

    @Test fun lightAndDarkTextAndTimerColorsHaveReadableContrastOnTheirSurfaces() {
        fun luminance(color: Int): Double = listOf(16, 8, 0).map { shift ->
            val c = ((color shr shift) and 255) / 255.0
            if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }.let { it[0] * 0.2126 + it[1] * 0.7152 + it[2] * 0.0722 }
        for (dark in listOf(false, true)) {
            val p = WidgetPalette(dark)
            for (color in listOf(p.text, p.secondary, p.accent, p.success, p.warning, p.error, p.orange, p.red)) {
                val a = luminance(color); val b = luminance(p.surface)
                assertTrue("dark=$dark color=$color", (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5)
            }
            assertEquals(p.orange, p.timer(SlotUrgency.SOON))
            assertEquals(p.red, p.timer(SlotUrgency.IMMINENT))
            assertEquals(p.success, p.status("Canonical"))
            assertEquals(p.error, p.status("Discarded"))
        }
    }
}
