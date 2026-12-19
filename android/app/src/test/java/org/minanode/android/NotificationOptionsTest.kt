package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class NotificationOptionsTest {
    @Test fun defaultsPreserveResultsAndUpcomingAlertsWithoutEnablingNewReminders() {
        val options = NotificationOptions()
        assertEquals(5, options.noResultMinutes)
        assertTrue(options.allows(NodeNotification.UPCOMING))
        assertFalse(options.allows(NodeNotification.REMINDERS))
        ProductionOutcome.entries.forEach { assertTrue(options.allows(it)) }
    }
    @Test fun eachOutcomeCanBeDisabledIndependently() {
        for (outcome in ProductionOutcome.entries) {
            val options = NotificationOptions().with(NodeNotification.valueOf(outcome.name), false)
            assertFalse(options.allows(outcome))
            ProductionOutcome.entries.filter { it != outcome }.forEach { assertTrue(options.allows(it)) }
            assertTrue(options.allows(NodeNotification.UPCOMING))
        }
    }
    @Test fun reminderChoiceIsRetainedButRequiresTheUpcomingParent() {
        val reminders = NotificationOptions().with(NodeNotification.REMINDERS, true)
        assertTrue(reminders.allows(NodeNotification.REMINDERS))
        val muted = reminders.with(NodeNotification.UPCOMING, false)
        assertFalse(muted.allows(NodeNotification.REMINDERS))
        assertTrue(NodeNotification.REMINDERS in muted.enabled)
        assertTrue(muted.with(NodeNotification.UPCOMING, true).allows(NodeNotification.REMINDERS))
    }
    @Test fun delayBoundsAllowImmediateEndOfSlotAndOneDayButRejectInvalidValues() {
        assertEquals(0, NotificationOptions(noResultMinutes = 0).noResultMinutes)
        assertEquals(1440, NotificationOptions(noResultMinutes = 1440).noResultMinutes)
        assertTrue(runCatching { NotificationOptions(noResultMinutes = -1) }.isFailure)
        assertTrue(runCatching { NotificationOptions(noResultMinutes = 1441) }.isFailure)
    }
}
