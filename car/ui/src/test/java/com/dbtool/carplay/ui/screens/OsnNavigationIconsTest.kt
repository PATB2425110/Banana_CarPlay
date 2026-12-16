package com.dbtool.carplay.ui.screens

import com.dbtool.carplay.api.navigation.CarNavigationSnapshot
import com.dbtool.carplay.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test

class OsnNavigationIconsTest {
    @Test
    fun keepLeftAndKeepRightUseForkIconsWithDimmedBranch() {
        val keepLeft = CarNavigationSnapshot(routeActive = true, maneuverType = 13)
        val keepRight = CarNavigationSnapshot(routeActive = true, maneuverType = 14)
        val slightLeft = CarNavigationSnapshot(routeActive = true, maneuverType = 49)
        val slightRight = CarNavigationSnapshot(routeActive = true, maneuverType = 50)

        assertEquals(R.drawable.osn_navi_keep_left, osnGlassManeuverIcon(keepLeft))
        assertEquals(R.drawable.osn_navi_keep_right, osnGlassManeuverIcon(keepRight))
        assertEquals(R.drawable.osn_navi_left_front, osnGlassManeuverIcon(slightLeft))
        assertEquals(R.drawable.osn_navi_right_front, osnGlassManeuverIcon(slightRight))
    }

    @Test
    fun laneAnglesSeparateStraightFromTwentyDegreeForkAndMapSharpTurns() {
        assertEquals(R.drawable.osn_navi_turn_front, osnLaneIcon(0)?.resource)
        assertEquals(R.drawable.osn_navi_turn_front, osnLaneIcon(15)?.resource)
        assertEquals(R.drawable.osn_navi_right_front, osnLaneIcon(20)?.resource)
        assertEquals(R.drawable.osn_navi_left_front, osnLaneIcon(-20)?.resource)
        assertEquals(R.drawable.osn_navi_turn_right, osnLaneIcon(90)?.resource)
        assertEquals(R.drawable.osn_navi_turn_sharp_right, osnLaneIcon(135)?.resource)
        assertEquals(R.drawable.osn_navi_turn_sharp_left, osnLaneIcon(-135)?.resource)
        assertEquals(OsnLaneIcon(R.drawable.osn_navi_turn_back, mirror = false), osnLaneIcon(-180))
        assertEquals(OsnLaneIcon(R.drawable.osn_navi_turn_back, mirror = true), osnLaneIcon(170))
    }

    @Test
    fun unknownManeuverTypeFallsBackToDescriptionKeywords() {
        assertEquals(
            R.drawable.osn_navi_keep_right,
            osnGlassManeuverIcon(CarNavigationSnapshot(routeActive = true, maneuverType = 0, maneuverDescription = "靠右行驶进入匝道")),
        )
        assertEquals(
            R.drawable.osn_navi_turn_sharp_left,
            osnGlassManeuverIcon(CarNavigationSnapshot(routeActive = true, maneuverType = 99, maneuverDescription = "向左后方转弯")),
        )
    }
}
