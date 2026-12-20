package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class MiniWidgetModeTest {
    @Test fun resumeIsNeverShownInCompactModesOrForOldOrStoppedSnapshots() {
        for (mode in MiniWidgetMode.entries) {
            assertEquals(mode == MiniWidgetMode.FULL, mode.resumeVisible(true, RunPhase.SUSPENDED))
            assertFalse(mode.resumeVisible(false, RunPhase.SUSPENDED))
            for (run in RunPhase.entries.filter { it != RunPhase.SUSPENDED }) assertFalse(mode.resumeVisible(true, run))
        }
    }
}
