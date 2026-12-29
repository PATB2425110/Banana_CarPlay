package com.dbtool.carplay.api.display

import org.junit.Assert.*
import org.junit.Test

class SplitScreenLayoutTest {
    @Test fun defaultAndSwappedModesUseFused1080pMainAnd880pAlt() {
        val m0 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false)
        assertEquals(960, m0.mainWidthPx)
        assertEquals(960, m0.altWidthPx)
        assertEquals(1920, m0.mainStreamWidthPx)
        assertEquals(1080, m0.mainHeightPx)
        assertEquals(880, m0.altHeightPx)
        assertEquals(72, m0.altTopOffsetPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_HALF, m0.mainViewAreaIndex)
        assertEquals(SplitScreenLayout.VIEW_AREA_HALF, m0.altViewAreaIndex)

        val m1 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = false)
        assertEquals(640, m1.mainWidthPx)
        assertEquals(1280, m1.altWidthPx)
        assertEquals(1920, m1.mainStreamWidthPx)
        assertEquals(880, m1.altHeightPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_ONE_THIRD, m1.mainViewAreaIndex)
        assertEquals(SplitScreenLayout.VIEW_AREA_TWO_THIRDS, m1.altViewAreaIndex)

        val m2 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_TWO_THIRDS, swapped = false)
        assertEquals(1280, m2.mainWidthPx)
        assertEquals(640, m2.altWidthPx)
        assertEquals(1920, m2.mainStreamWidthPx)
        assertEquals(880, m2.altHeightPx)

        val m3 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_RIGHT, swapped = false)
        assertFalse(m3.mainVisible)
        assertTrue(m3.altVisible)
        assertEquals(1920, m3.altWidthPx)
        assertEquals(1080, m3.altHeightPx)
        assertEquals(0, m3.altTopOffsetPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_FULL, m3.altViewAreaIndex)

        val m4 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false)
        assertTrue(m4.mainVisible)
        assertFalse(m4.altVisible)
        assertEquals(1920, m4.mainWidthPx)
        assertEquals(1920, m4.mainStreamWidthPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_FULL, m4.mainViewAreaIndex)

        val swapped1 = SplitScreenLayout.resolve(SplitScreenLayout.MODE_ONE_THIRD, swapped = true)
        assertEquals(SplitScreenLayout.Stream.ALT_111, swapped1.leftStream)
        assertEquals(SplitScreenLayout.Stream.MAIN_110, swapped1.rightStream)
        assertEquals(640, swapped1.altWidthPx)
        assertEquals(1280, swapped1.mainWidthPx)
        assertEquals(1920, swapped1.mainStreamWidthPx)
        assertEquals(880, swapped1.altHeightPx)
        assertEquals(SplitScreenLayout.VIEW_AREA_TWO_THIRDS_RIGHT, swapped1.mainViewAreaIndex)
    }

    @Test fun mainSafeVerticalMatchesAllFourToggleCombinations() {
        assertEquals(SplitScreenLayout.MainSafeVertical(top = 72, height = 1008, bottom = 0),
            SplitScreenLayout.mainSafeVertical(showStatusBar = true, reserveDock = false))
        assertEquals(SplitScreenLayout.MainSafeVertical(top = 0, height = 952, bottom = 128),
            SplitScreenLayout.mainSafeVertical(showStatusBar = false, reserveDock = true))
        assertEquals(SplitScreenLayout.MainSafeVertical(top = 72, height = 880, bottom = 128),
            SplitScreenLayout.mainSafeVertical(showStatusBar = true, reserveDock = true))
        assertEquals(SplitScreenLayout.MainSafeVertical(top = 0, height = 1080, bottom = 0),
            SplitScreenLayout.mainSafeVertical(showStatusBar = false, reserveDock = false))
    }

    @Test fun mainFusedPresetsAlwaysDeclareFull1080pWithExactLeftRightSafeAreas() {
        val fused = SplitScreenLayout.MAIN_FUSED_PRESETS
        assertEquals(7, fused.size)
        fused.forEach { preset ->
            assertEquals(1920, preset.widthPx)
            assertEquals(1080, preset.activeHeightPx)
            assertEquals(0, preset.topInsetPx)
            assertEquals(0, preset.bottomInsetPx)
        }
        assertEquals(0 to 960, fused[SplitScreenLayout.VIEW_AREA_HALF].let { it.safeLeft to it.safeWidthPx })
        assertEquals(0 to 640, fused[SplitScreenLayout.VIEW_AREA_ONE_THIRD].let { it.safeLeft to it.safeWidthPx })
        assertEquals(0 to 1280, fused[SplitScreenLayout.VIEW_AREA_TWO_THIRDS].let { it.safeLeft to it.safeWidthPx })
        assertEquals(0 to 1920, fused[SplitScreenLayout.VIEW_AREA_FULL].let { it.safeLeft to it.safeWidthPx })
        assertEquals(960 to 960, fused[SplitScreenLayout.VIEW_AREA_HALF_RIGHT].let { it.safeLeft to it.safeWidthPx })
        assertEquals(1280 to 640, fused[SplitScreenLayout.VIEW_AREA_ONE_THIRD_RIGHT].let { it.safeLeft to it.safeWidthPx })
        assertEquals(640 to 1280, fused[SplitScreenLayout.VIEW_AREA_TWO_THIRDS_RIGHT].let { it.safeLeft to it.safeWidthPx })
    }

    @Test fun altSplitPresetsUse880HeightAndLowerOneThirdSafeArea() {
        val half = SplitScreenLayout.ALT_PRESETS[SplitScreenLayout.VIEW_AREA_HALF]
        assertEquals(960, half.widthPx)
        assertEquals(880, half.activeHeightPx)
        assertEquals(72, half.topInsetPx)
        assertEquals(128, half.bottomInsetPx)

        val oneThird = SplitScreenLayout.ALT_PRESETS[SplitScreenLayout.VIEW_AREA_ONE_THIRD]
        assertEquals(640, oneThird.widthPx)
        assertEquals(880, oneThird.activeHeightPx)
        assertEquals(72, oneThird.topInsetPx)
        assertEquals(128, oneThird.bottomInsetPx)
        assertEquals(207, oneThird.safeTop)
        assertEquals(128, oneThird.safeBottom)
        assertEquals(135, oneThird.safeTop - oneThird.topInsetPx)
        assertEquals(745, 1080 - oneThird.safeTop - oneThird.safeBottom)

        val full = SplitScreenLayout.ALT_PRESETS[SplitScreenLayout.VIEW_AREA_FULL]
        assertEquals(1920, full.widthPx)
        assertEquals(1080, full.activeHeightPx)
        assertEquals(0, full.topInsetPx)
        assertEquals(0, full.bottomInsetPx)
    }

    @Test fun snapModePicksNearestDividerPosition() {
        assertEquals(SplitScreenLayout.MODE_FULL_RIGHT, SplitScreenLayout.snapMode(0.05f))
        assertEquals(SplitScreenLayout.MODE_ONE_THIRD, SplitScreenLayout.snapMode(0.32f))
        assertEquals(SplitScreenLayout.MODE_HALF, SplitScreenLayout.snapMode(0.51f))
        assertEquals(SplitScreenLayout.MODE_TWO_THIRDS, SplitScreenLayout.snapMode(0.68f))
        assertEquals(SplitScreenLayout.MODE_FULL_LEFT, SplitScreenLayout.snapMode(0.95f))
    }

    @Test fun altGlassCardModeMatchesSplitProportions() {
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NAV_AND_SPEED,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_HALF, swapped = false).altGlassCardMode,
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
            SplitScreenLayout.AltGlassCardMode.ALL_THREE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_RIGHT, swapped = false).altGlassCardMode,
        )
        assertEquals(
            SplitScreenLayout.AltGlassCardMode.NONE,
            SplitScreenLayout.resolve(SplitScreenLayout.MODE_FULL_LEFT, swapped = false).altGlassCardMode,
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
