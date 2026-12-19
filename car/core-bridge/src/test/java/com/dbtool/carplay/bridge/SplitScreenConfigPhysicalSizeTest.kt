package com.dbtool.carplay.bridge

import com.dbtool.carplay.api.display.CarDisplay
import com.dbtool.carplay.api.settings.CarPhysicalSizeBasis
import com.dbtool.carplay.api.settings.CarSessionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SplitScreenConfigPhysicalSizeTest {
    private val display = CarDisplay(
        id = 0,
        widthPixels = 1920,
        heightPixels = 1080,
        densityDpi = 160,
    )

    @Test
    fun scalesSplitViewAreaPhysicalSizesByWidestWidthSetting() {
        val settings = CarSessionSettings.default().copy(
            splitScreenEnabled = true,
            widthPhysicalMm = 300,
            physicalSizeBasis = CarPhysicalSizeBasis.WIDEST_WIDTH,
        )
        val config = CarPlayConfigBuilder.airPlayConfig(
            settings = settings,
            display = display,
            widthPixels = 1920,
            heightPixels = 1080,
        )

        assertEquals(300, config.main.widthPhysicalMm)
        assertEquals(169, config.main.heightPhysicalMm)
        val cluster = config.cluster
        assertNotNull(cluster)
        assertEquals(300, cluster!!.widthPhysicalMm)
        assertEquals(169, cluster.heightPhysicalMm)

        // default mode=0 (1/2) -> portrait group: 150x169, 100x169, 200x169, 300x169
        assertEquals(listOf(150 to 169, 100 to 169, 200 to 169, 300 to 169),
            config.main.viewAreas.map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })
        assertEquals(listOf(null, null, null, null), config.main.viewAreas.map { it.statusBarEdge })
        assertEquals(listOf(150 to 169, 100 to 169, 200 to 169, 300 to 169),
            cluster.viewAreas.take(4).map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })
        assertEquals(19, cluster.viewAreas.size)
    }

    @Test
    fun scalesSplitViewAreaPhysicalSizesByLongestHeightSetting() {
        val settings = CarSessionSettings.default().copy(
            splitScreenEnabled = true,
            widthPhysicalMm = 250,
            physicalSizeBasis = CarPhysicalSizeBasis.LONGEST_HEIGHT,
        )
        val config = CarPlayConfigBuilder.airPlayConfig(
            settings = settings,
            display = display,
            widthPixels = 1920,
            heightPixels = 1080,
        )

        assertEquals(444, config.main.widthPhysicalMm)
        assertEquals(250, config.main.heightPhysicalMm)
        val cluster = config.cluster!!
        assertEquals(444, cluster.widthPhysicalMm)
        assertEquals(250, cluster.heightPhysicalMm)

        // default mode=0 (1/2) -> portrait group: 222x250, 148x250, 296x250, 444x250
        assertEquals(listOf(222 to 250, 148 to 250, 296 to 250, 444 to 250),
            config.main.viewAreas.map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })
        assertEquals(listOf(222 to 250, 148 to 250, 296 to 250, 444 to 250),
            cluster.viewAreas.take(4).map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })
        assertEquals(19, cluster.viewAreas.size)
    }

    @Test
    fun capsOnlyAltHalfAndOneThirdPhysicalReferenceTo300Mm() {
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

        // main (110) remains un-capped at 450mm reference
        assertEquals(450, config.main.widthPhysicalMm)
        assertEquals(253, config.main.heightPhysicalMm)
        assertEquals(listOf(225 to 253, 150 to 253, 300 to 253, 450 to 253),
            config.main.viewAreas.map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })

        // cluster (111) caps only 1/2 (index 0) and 1/3 (index 1) to 300mm reference
        val cluster = config.cluster!!
        assertEquals(450, cluster.widthPhysicalMm)
        assertEquals(253, cluster.heightPhysicalMm)
        assertEquals(listOf(150 to 169, 100 to 169, 300 to 253, 450 to 253),
            cluster.viewAreas.take(4).map { it.widthPhysicalMm!! to it.heightPhysicalMm!! })
        // preset index 4 (480px) stays on 450mm reference: 450 * 480 / 1920 = 113
        assertEquals(113 to 253, cluster.viewAreas[4].widthPhysicalMm!! to cluster.viewAreas[4].heightPhysicalMm!!)
    }
}
