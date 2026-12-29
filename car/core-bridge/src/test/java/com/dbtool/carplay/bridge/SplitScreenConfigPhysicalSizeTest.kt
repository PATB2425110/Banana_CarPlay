package com.dbtool.carplay.bridge

import com.dbtool.carplay.api.display.CarDisplay
import com.dbtool.carplay.api.settings.CarPhysicalSizeBasis
import com.dbtool.carplay.api.settings.CarSessionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitScreenConfigPhysicalSizeTest {
    private val display = CarDisplay(
        id = 0,
        widthPixels = 1920,
        heightPixels = 1080,
        densityDpi = 160,
    )

    @Test
    fun mainAlwaysDeclaresFull1080pWithOutsideDrawAndVerticalStyleSafeAreas() {
        val settings = CarSessionSettings.default().copy(
            splitScreenEnabled = true,
            splitMainShowStatusBar = true,
            splitMainReserveDock = false,
            widthPhysicalMm = 300,
            physicalSizeBasis = CarPhysicalSizeBasis.WIDEST_WIDTH,
        )
        val config = CarPlayConfigBuilder.airPlayConfig(
            settings = settings,
            display = display,
            widthPixels = 1920,
            heightPixels = 1080,
        )

        assertEquals(7, config.main.viewAreas.size)
        config.main.viewAreas.forEach { area ->
            assertEquals(0, area.viewArea.left)
            assertEquals(0, area.viewArea.right)
            assertEquals(0, area.viewArea.top)
            assertEquals(0, area.viewArea.bottom)
            assertEquals(72, area.safeArea.top)
            assertEquals(0, area.safeArea.bottom)
            assertTrue(area.drawUIOutsideSafeArea)
            assertEquals(300, area.widthPhysicalMm)
            assertEquals(169, area.heightPhysicalMm)
        }
        // Swapped 1/3 (index 5) sits on the right side (left=1280, right=0)
        assertEquals(1280, config.main.viewAreas[5].safeArea.left)
        assertEquals(0, config.main.viewAreas[5].safeArea.right)
    }

    @Test
    fun altUses880pSplitViewAreasWith300MmCompactCap() {
        val settings = CarSessionSettings.default().copy(
            splitScreenEnabled = true,
            widthPhysicalMm = 450,
            physicalSizeBasis = CarPhysicalSizeBasis.WIDEST_WIDTH,
        )
        val config = CarPlayConfigBuilder.airPlayConfig(
            settings = settings,
            display = display,
            widthPixels = 1920,
            heightPixels = 1080,
        )
        val cluster = config.cluster
        assertNotNull(cluster)
        assertEquals(19, cluster!!.viewAreas.size)
        assertEquals(72, cluster.viewAreas[0].viewArea.top)
        assertEquals(128, cluster.viewAreas[0].viewArea.bottom)
        assertEquals(72, cluster.viewAreas[1].viewArea.top)
        assertEquals(128, cluster.viewAreas[1].viewArea.bottom)
        assertEquals(207, cluster.viewAreas[1].safeArea.top)
        assertEquals(128, cluster.viewAreas[1].safeArea.bottom)
        assertEquals(0, cluster.viewAreas[3].viewArea.top)
        assertEquals(0, cluster.viewAreas[3].viewArea.bottom)
        // Compact 1/2 & 1/3 capped to 300mm reference on 880px active height: round(300 * 880 / 1920) = 138
        assertEquals(150 to 138, cluster.viewAreas[0].widthPhysicalMm!! to cluster.viewAreas[0].heightPhysicalMm!!)
        assertEquals(100 to 138, cluster.viewAreas[1].widthPhysicalMm!! to cluster.viewAreas[1].heightPhysicalMm!!)
    }
}
