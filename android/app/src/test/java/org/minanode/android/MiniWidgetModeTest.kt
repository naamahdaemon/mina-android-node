package org.minanode.android

import org.junit.Assert.*
import org.junit.Test

class MiniWidgetModeTest {
    @Test fun wideSingleRowTilesUseTheRightColumnForEnergy() {
        assertTrue(MiniWidgetMode.forSize(180, 76).sideBySide(180f))
        assertTrue(MiniWidgetMode.forSize(240, 90).sideBySide(240f))
        assertFalse(MiniWidgetMode.forSize(179, 76).sideBySide(179f))
        assertFalse(MiniWidgetMode.forSize(240, 64).sideBySide(240f))
    }
    @Test fun insetsUseOnlySpareHeightWithoutClippingMinimumSizeTiles() {
        for (mode in MiniWidgetMode.entries) {
            assertEquals(2, mode.verticalPadding(mode.height))
            assertEquals(2, mode.verticalPadding(mode.height - 10))
            assertEquals(8, mode.verticalPadding(mode.height + 12))
            assertEquals(12, mode.verticalPadding(mode.height + 100))
            for (extra in 0..40) {
                assertTrue((mode.verticalPadding(mode.height + extra) - 2) * 2 <= extra)
            }
        }
    }
    @Test fun ordinaryTwoByOneTilesExposeDetailsAndLastBlockWithoutNeedingTwoRows() {
        assertEquals(MiniWidgetMode.MINI, MiniWidgetMode.forSize(180, 64))
        assertEquals(MiniWidgetMode.HISTORY, MiniWidgetMode.forSize(180, 90))
        assertEquals(MiniWidgetMode.MINI, MiniWidgetMode.forSize(240, 64))
        assertEquals(MiniWidgetMode.HISTORY, MiniWidgetMode.forSize(240, 90))
        assertEquals(MiniWidgetMode.TINY, MiniWidgetMode.forSize(110, 40))
        assertEquals(MiniWidgetMode.DETAIL, MiniWidgetMode.forSize(180, 120))
        assertEquals(MiniWidgetMode.FULL, MiniWidgetMode.forSize(240, 240))
    }
    @Test fun compactDetailTilesShowEnergyWithoutRequiringTheFullResumeLayout() {
        val compact = MiniWidgetMode.forSize(180, 110)
        assertTrue(compact.power)
        assertTrue(compact.history)
        assertFalse(compact.resumeVisible(true, RunPhase.SUSPENDED))
        assertFalse(MiniWidgetMode.HISTORY.power)
    }
    @Test fun resumeIsNeverShownInCompactModesOrForOldOrStoppedSnapshots() {
        for (mode in MiniWidgetMode.entries) {
            assertEquals(mode == MiniWidgetMode.FULL, mode.resumeVisible(true, RunPhase.SUSPENDED))
            assertFalse(mode.resumeVisible(false, RunPhase.SUSPENDED))
            for (run in RunPhase.entries.filter { it != RunPhase.SUSPENDED }) assertFalse(mode.resumeVisible(true, run))
        }
    }
}
