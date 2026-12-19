package com.dbtool.carplay.api.display

import org.junit.Assert.*
import org.junit.Test

class SplitScreenLayoutTest {
    @Test fun defaultAndSwappedModesMatchSpec() {
        val m0 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false)
        assertEquals(960, m0.mainWidthPx)
        assertEquals(960, m0.altWidthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_HALF, m0.mainViewAreaIndex)
        assertEquals(SplitScreenLayout.VIEW_AREA_HALF, m0.altViewAreaIndex)

        val m1 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = false)
        assertEquals(640, m1.mainWidthPx)
        assertEquals(1280, m1.altWidthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_ONE_THIRD, m1.mainViewAreaIndex)
        assertEquals(SplitScreenLayout.VIEW_AREA_TWO_THIRDS, m1.altViewAreaIndex)

        val m2 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false)
        assertEquals(1280, m2.mainWidthPx)
        assertEquals(640, m2.altWidthPx)

        val m3 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_RIGHT, swapped = false)
        assertFalse(m3.mainVisible)
        assertTrue(m3.altVisible)
        assertEquals(1920, m3.altWidthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_FULL, m3.altViewAreaIndex)

        val m4 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false)
        assertTrue(m4.mainVisible)
        assertFalse(m4.altVisible)
        assertEquals(1920, m4.mainWidthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_FULL, m4.mainViewAreaIndex)

        val swapped1 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = true)
        assertEquals(SplitScreenLayout.Stream.ALT_111, swapped1.leftStream)
        assertEquals(SplitScreenLayout.Stream.MAIN_110, swapped1.rightStream)
        assertEquals(640, swapped1.altWidthPx)
        assertEquals(1280, swapped1.mainWidthPx)
    }

    @Test fun snapModePicksNearestDividerPosition() {
        assertEquals(SplitScreenLayout.MODE_FULL_RIGHT, SplitScreenLayout.snapMode(0.05f))
        assertEquals(SplitScreenLayout.MODE_ONE_THIRD, SplitScreenLayout.snapMode(0.32f))
        assertEquals(SplitScreenLayout.MODE_HALF, SplitScreenLayout.snapMode(0.51f))
        assertEquals(SplitScreenLayout.MODE_TWO_THIRDS, SplitScreenLayout.snapMode(0.68f))
        assertEquals(SplitScreenLayout.MODE_FULL_LEFT, SplitScreenLayout.snapMode(0.95f))
    }

    @Test fun mainPresetsKeepOnlyOneThirdPortraitAndScalePhysicalDimensions() {
        val main = SplitScreenLayout.MAIN_PRESETS
        assertEquals(4, main.size)

        // 1/2: unused in landscape group; uses 1280x1080 so no portrait entry poisons left dock
        assertEquals(1280, main[0].widthPx)
        assertEquals(1080, main[0].activeHeightPx)
        assertEquals(0, main[0].topInsetPx)
        assertEquals(SplitScreenLayout.SAFE_TOP, main[0].safeTop)
        assertEquals(SplitScreenLayout.SAFE_BOTTOM, main[0].safeBottom)
        assertEquals(203, main[0].widthPhysicalMm)
        assertEquals(171, main[0].heightPhysicalMm)

        // 1/3 landscape slot in MAIN_PRESETS is 1280x1080; portrait group uses 640x1080 and 960x1080.
        assertEquals(1280, main[1].widthPx)
        assertEquals(1080, main[1].activeHeightPx)
        assertEquals(203, main[1].widthPhysicalMm)
        assertEquals(171, main[1].heightPhysicalMm)

        val portrait = SplitScreenLayout.MAIN_PORTRAIT_PRESETS
        assertEquals(960, portrait[0].widthPx)
        assertEquals(640, portrait[1].widthPx)
        assertFalse(SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false).isMainLandscapeDockGroup)
        assertFalse(SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = false).isMainLandscapeDockGroup)
        assertTrue(SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false).isMainLandscapeDockGroup)
        assertTrue(SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false).isMainLandscapeDockGroup)
        assertFalse(SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false, smoothDock = true).isMainLandscapeDockGroup)
        assertFalse(SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false, smoothDock = true).isMainLandscapeDockGroup)
        assertEquals(1280, SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false, smoothDock = true).mainStreamWidthPx)
        assertEquals(960, SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false, smoothDock = true).mainStreamWidthPx)
        assertEquals(640, SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = false, smoothDock = true).mainStreamWidthPx)

        // 2/3: 1280x1080 (1:1 landscape -> left dock, zero black bars, safeArea 72/128)
        assertEquals(1280, main[2].widthPx)
        assertEquals(1080, main[2].activeHeightPx)
        assertEquals(0, main[2].topInsetPx)
        assertEquals(SplitScreenLayout.SAFE_TOP, main[2].safeTop)
        assertEquals(SplitScreenLayout.SAFE_BOTTOM, main[2].safeBottom)
        assertEquals(203, main[2].widthPhysicalMm)
        assertEquals(171, main[2].heightPhysicalMm)

        // Full: 1920x1080 (landscape -> side dock), proportional physical mm 305x171
        assertEquals(1920, main[3].widthPx)
        assertEquals(1080, main[3].activeHeightPx)
        assertTrue(main[3].widthPx > main[3].activeHeightPx)
        assertEquals(305, main[3].widthPhysicalMm)
        assertEquals(171, main[3].heightPhysicalMm)
    }

    @Test fun altGlassCardModeMatchesSplitProportions() {
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NAV_AND_SPEED,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NAV_AND_SPEED,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = true).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NAV_AND_SPEED,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.COMPACT_ONE_THIRD,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = true).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.COMPACT_ONE_THIRD,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NAV_AND_SPEED,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = true).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.ALL_THREE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_RIGHT, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NONE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_RIGHT, swapped = true).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NONE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.ALL_THREE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = true).altGlassCardMode,
        )
    }

    @Test fun ceilingAltPresetTracksWidthWithoutStretching() {
        assertNull(SplitScreenLayout.ceilingAltPresetForWidth(0))
        assertEquals(480, SplitScreenLayout.ceilingAltPresetForWidth(300)?.widthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_ONE_THIRD, SplitScreenLayout.ceilingAltPresetForWidth(640)?.index)
        assertEquals(720, SplitScreenLayout.ceilingAltPresetForWidth(700)?.widthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_HALF, SplitScreenLayout.ceilingAltPresetForWidth(960)?.index)
        assertEquals(1040, SplitScreenLayout.ceilingAltPresetForWidth(1040)?.widthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_TWO_THIRDS, SplitScreenLayout.ceilingAltPresetForWidth(1280)?.index)
        assertEquals(SplitScreenLayout.VIEW_AREA_FULL, SplitScreenLayout.ceilingAltPresetForWidth(1920)?.index)
    }
}
