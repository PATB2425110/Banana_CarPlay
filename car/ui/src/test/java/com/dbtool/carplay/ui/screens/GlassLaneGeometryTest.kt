package com.dbtool.carplay.ui.screens

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class GlassLaneGeometryTest {
    @Test fun leftAndStraightInkHaveEqualHeightAndBaselineDespiteDifferentVectorPadding() {
        val straight = GlassLaneInk(25, 4, 85, 108, 55f)
        val left = GlassLaneInk(15, 3, 90, 108, 80f)
        for (ink in listOf(straight, left, GlassLaneInk(5, 8, 95, 100, 80f))) {
            assertEquals(GlassLaneLayout.TOP, ink.topAt(1f) + ink.top * ink.scaleToLaneHeight, 0.0001f)
            assertEquals(GlassLaneLayout.BOTTOM, ink.topAt(1f) + ink.bottom * ink.scaleToLaneHeight, 0.0001f)
            assertEquals(48f, (ink.bottom - ink.top) * ink.scaleToLaneHeight, 0.0001f)
            assertEquals(300f, ink.leftAt(300f, 1f) + ink.stemCenterX * ink.scaleToLaneHeight, 0.0001f)
        }
        assertEquals(13f, ImmersiveGlassCardLayout.ROUTE_PROGRESS_CENTER_Y - GlassLaneLayout.BOTTOM, 0f)
    }

    @Test fun routeProgressFillsFromTheLeftAlongTheFormerDivider() {
        assertEquals(4f, ImmersiveGlassCardLayout.ROUTE_PROGRESS_HEIGHT, 0f)
        assertEquals(32f, ImmersiveGlassCardLayout.routeProgressEnd(0f), 0f)
        assertEquals(396.5f, ImmersiveGlassCardLayout.routeProgressEnd(0.75f), 0f)
        assertEquals(518f, ImmersiveGlassCardLayout.routeProgressEnd(1f), 0f)
    }

    @Test fun topViewCarScalesWithTheDistanceDigitsAndMatchesTheProgressEndpoint() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "shared/src/main").isDirectory }
        val resource = File(root, "car/ui/src/main/res/drawable-nodpi/immersive_route_car_top.png")
        val bitmap = requireNotNull(javax.imageio.ImageIO.read(resource))
        assertTrue(bitmap.colorModel.hasAlpha())
        assertEquals(116 * bitmap.height, 55 * bitmap.width)
        assertEquals(0, bitmap.getRGB(0, 0) ushr 24)
        val aspectRatio = bitmap.width.toFloat() / bitmap.height
        for (digitHeight in listOf(18f, ImmersiveGlassCardLayout.ROUTE_REMAINING_TEXT_SIZE)) {
            for (fraction in listOf(0f, 0.75f, 1f)) {
                val end = ImmersiveGlassCardLayout.routeProgressEnd(fraction)
                val bounds = ImmersiveGlassCardLayout.routeMarkerBounds(end, digitHeight, aspectRatio)
                assertEquals(end, (bounds.left + bounds.right) / 2f, 0.0001f)
                assertEquals(ImmersiveGlassCardLayout.ROUTE_PROGRESS_CENTER_Y, (bounds.top + bounds.bottom) / 2f, 0f)
                assertEquals(digitHeight, bounds.bottom - bounds.top, 0f)
                assertEquals(digitHeight * aspectRatio, bounds.right - bounds.left, 0.0001f)
                assertTrue(bounds.top > GlassLaneLayout.BOTTOM)
                assertTrue(bounds.left >= 0f && bounds.right <= ImmersiveGlassCardLayout.WIDTH)
            }
        }
    }

    @Test fun allLanesUseOneScaleSoMultiBranchAndLeftDoNotGetShorterIndependently() {
        for (count in 1..16) {
            val maximumHalfWidth = 34f
            val scale = GlassLaneLayout.rowScale(count, maximumHalfWidth)
            assertTrue(scale > 0f && scale <= 1f)
            for (index in 0 until count) {
                val center = GlassLaneLayout.centerX(index, count)
                val half = maximumHalfWidth * scale
                val cellLeft = GlassLaneLayout.LEFT + index * GlassLaneLayout.slotWidth(count)
                assertTrue(center - half >= cellLeft + 0.99f)
                assertTrue(center + half <= cellLeft + GlassLaneLayout.slotWidth(count) - 0.99f)
            }
            assertTrue(GlassLaneLayout.BOTTOM - GlassLaneLayout.HEIGHT * scale >= GlassLaneLayout.TOP)
        }
    }

    @Test fun rendererUsesSharedLargeIconsAndNoCubicRoundLaneRendererOrMainTurnSubstitution() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "shared/src/main").isDirectory }
        val code = File(root, "car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCards.kt").readText()
        val row = code.substringAfter("private fun drawLanes(").substringBefore("private fun glass(")
        assertTrue(row.contains("lane.bearings"))
        assertTrue(row.contains("osnLaneIcon(bearing)"))
        assertTrue(row.contains("icons.drawLane("))
        assertTrue(row.contains("if (bearing == lane.highlight)"))
        assertTrue(row.contains("GlassLaneLayout.rowScale("))
        assertFalse(row.contains("cubicTo"))
        assertFalse(row.contains("maneuverType"))
        val resources = File(root, "car/ui/src/main/java/com/dbtool/carplay/ui/screens/OsnNavigationIcons.kt").readText()
        assertFalse(resources.contains("R.drawable.osn_lane_"))
        assertTrue(code.contains("vectorIcon(glyph.resource)"))
        // 自绘细线后备已整体移除：车道行一律复用实心 OSN 大箭头矢量。
        assertFalse(code.contains("drawExactLane"))
        assertFalse(code.contains("exactBearing"))
        assertFalse(code.contains("glassLaneBranch"))
    }

    @Test fun multiBranchUTurnUsesDedicatedShorterBranchDrawableWhileSingleUTurnStaysFullHeight() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "shared/src/main").isDirectory }
        val branchXml = File(root, "car/ui/src/main/res/drawable/osn_navi_turn_back_branch.xml")
        assertTrue(branchXml.isFile)
        val xmlText = branchXml.readText()
        assertTrue(xmlText.contains("android:viewportWidth=\"64\""))
        assertTrue(xmlText.contains("android:viewportHeight=\"64\""))
        val code = File(root, "car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCards.kt").readText()
        assertTrue(code.contains("R.drawable.osn_navi_turn_back_branch"))
        assertTrue(code.contains("if (!multiBranch || highlighted || glyph.resource == R.drawable.osn_navi_turn_front)"))
        assertTrue(code.contains("if (glyph.resource != R.drawable.osn_navi_turn_back)"))
        assertTrue(code.contains("return vectorIcon(glyph.resource) to 0.64f"))
    }
}
