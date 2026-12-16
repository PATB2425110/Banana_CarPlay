package com.dbtool.carplay.ui.screens

internal data class LanePoint(val x: Float, val y: Float)

/** Lane arrows share a baseline and a common maximum height. */
internal object GlassLaneLayout {
    const val LEFT = 188f
    const val WIDTH = 326f
    const val TOP = 164f
    const val BOTTOM = 212f
    const val HEIGHT = BOTTOM - TOP
    const val SLOT_GAP = 2f

    fun slotWidth(laneCount: Int): Float = WIDTH / laneCount.coerceAtLeast(1)
    fun centerX(index: Int, laneCount: Int): Float = LEFT + (index + 0.5f) * slotWidth(laneCount)

    /** One scale for the ENTIRE row: a left/straight/right group must not get shorter alone. */
    fun rowScale(laneCount: Int, maximumHalfWidth: Float): Float =
        if (maximumHalfWidth <= 0f) 1f else
            ((slotWidth(laneCount) - SLOT_GAP) / (2f * maximumHalfWidth)).coerceIn(0f, 1f)
}

/** Pixel bounds measured from a cached copy of the very same OSN large-direction vector. */
internal data class GlassLaneInk(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val stemCenterX: Float,
) {
    val scaleToLaneHeight: Float get() = GlassLaneLayout.HEIGHT / (bottom - top).coerceAtLeast(1)
    val halfWidth: Float get() =
        maxOf(stemCenterX - left, right - stemCenterX) * scaleToLaneHeight

    fun leftAt(centerX: Float, rowScale: Float): Float = centerX - stemCenterX * scaleToLaneHeight * rowScale
    fun topAt(rowScale: Float): Float = GlassLaneLayout.BOTTOM - bottom * scaleToLaneHeight * rowScale
}

internal object GlassCompactLaneTurn {
    const val BEND_Y = -GlassLaneLayout.HEIGHT / 2f
    // Head coordinates are from osn_navi_turn_left. Keep its proportions and shorten the stem.
    private const val TURN_SCALE = GlassLaneLayout.HEIGHT / (62.4f - 1.9716f)

    private fun point(x: Float, y: Float) =
        LanePoint((x - 47.999f) * TURN_SCALE, BEND_Y + (y - 19.2f) * TURN_SCALE)

    val outline = listOf(
        point(25.9706f, 1.9716f),
        point(8.7422f, 19.2f),
        point(25.9706f, 36.4284f),
        point(31.6275f, 30.7716f),
        point(24.0559f, 23.2f),
        point(43.999f, 23.2f),
        LanePoint(-4f * TURN_SCALE, 0f),
        LanePoint(4f * TURN_SCALE, 0f),
        point(51.999f, 15.2f),
        point(24.0559f, 15.2f),
        point(31.6275f, 7.6284f),
    )
    val halfWidth = -outline.minOf { it.x }
}
