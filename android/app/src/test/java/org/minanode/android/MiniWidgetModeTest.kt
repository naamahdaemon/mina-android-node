package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class MiniWidgetModeTest {
    @Test fun ordinaryTwoByOneTilesExposeDetailsAndLastBlockWithoutNeedingTwoRows() {
        assertEquals(MiniWidgetMode.MINI, MiniWidgetMode.forSize(180, 64))
        assertEquals(MiniWidgetMode.HISTORY, MiniWidgetMode.forSize(180, 90))
        assertEquals(MiniWidgetMode.MINI, MiniWidgetMode.forSize(240, 64))
        assertEquals(MiniWidgetMode.HISTORY, MiniWidgetMode.forSize(240, 90))
        assertEquals(MiniWidgetMode.TINY, MiniWidgetMode.forSize(110, 40))
        assertEquals(MiniWidgetMode.DETAIL, MiniWidgetMode.forSize(180, 120))
        assertEquals(MiniWidgetMode.FULL, MiniWidgetMode.forSize(240, 240))
    }
    @Test fun resumeIsNeverShownInCompactModesOrForOldOrStoppedSnapshots() {
        for (mode in MiniWidgetMode.entries) {
            assertEquals(mode == MiniWidgetMode.FULL, mode.resumeVisible(true, RunPhase.SUSPENDED))
            assertFalse(mode.resumeVisible(false, RunPhase.SUSPENDED))
            for (run in RunPhase.entries.filter { it != RunPhase.SUSPENDED }) assertFalse(mode.resumeVisible(true, run))
        }
    }
}
