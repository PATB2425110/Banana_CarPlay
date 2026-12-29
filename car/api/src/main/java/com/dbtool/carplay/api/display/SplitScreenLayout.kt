package com.dbtool.carplay.api.display

/**
 * Pure geometry and viewArea preset mapping for Split-Screen mode (1920x1080, 160 DPI, 12.3").
 *
 * Presets (for both stream 110 and stream 111 on a 1920x1080 canvas):
 * - viewArea index 0: 960x1080  (half)
 * - viewArea index 1: 640x1080  (1/3)
 * - viewArea index 2: 1280x1080 (2/3)
 * - viewArea index 3: 1920x1080 (fullscreen)
 *
 * Safe area uses top=72, height=880 (bottom=128) across the active width.
 *
 * Drag modes (left-to-right divider positions):
 * - [MODE_FULL_RIGHT] (3): divider at far left  (0f)   -> right stream fullscreen
 * - [MODE_ONE_THIRD]  (1): divider at 1/3       (1/3f) -> left 1/3 (640), right 2/3 (1280)
 * - [MODE_HALF]       (0): divider at center    (0.5f) -> left 1/2 (960), right 1/2 (960) [default]
 * - [MODE_TWO_THIRDS] (2): divider at 2/3       (2/3f) -> left 2/3 (1280), right 1/3 (640)
 * - [MODE_FULL_LEFT]  (4): divider at far right (1f)   -> left stream fullscreen
 */
object SplitScreenLayout {
    const val SCREEN_WIDTH = 1920
    const val SCREEN_HEIGHT = 1080
    const val SCREEN_DPI = 160
    /** 12.3" 16:9 horizontal width in mm: round(1920 * 25.4 / 160) = 305mm. */
    const val PHYSICAL_WIDTH_MM = 305
    /** 12.3" 16:9 height in mm: round(1080 * 25.4 / 160) = 171mm. */
    const val PHYSICAL_HEIGHT_MM = 171
    const val SAFE_TOP = 72
    const val SAFE_HEIGHT = 880
    const val SAFE_BOTTOM = SCREEN_HEIGHT - SAFE_TOP - SAFE_HEIGHT // 128

    const val MODE_HALF = 0
    const val MODE_ONE_THIRD = 1
    const val MODE_TWO_THIRDS = 2
    const val MODE_FULL_RIGHT = 3
    const val MODE_FULL_LEFT = 4

    const val VIEW_AREA_HALF = 0
    const val VIEW_AREA_ONE_THIRD = 1
    const val VIEW_AREA_TWO_THIRDS = 2
    const val VIEW_AREA_FULL = 3
    const val VIEW_AREA_HALF_RIGHT = 4
    const val VIEW_AREA_ONE_THIRD_RIGHT = 5
    const val VIEW_AREA_TWO_THIRDS_RIGHT = 6
    /** Extra width extended on the seam side facing stream 110 so 111 wraps behind 110's 36px corners. */
    const val ALT_WRAP_OVERLAP_PX = 50
    const val VIEW_AREA_ALT_HALF_RIGHT = 19
    const val VIEW_AREA_ALT_ONE_THIRD_RIGHT = 20
    const val VIEW_AREA_ALT_TWO_THIRDS_RIGHT = 21

    const val ALT_SPLIT_TOP_OFFSET = SAFE_TOP // 72
    const val ALT_SPLIT_BOTTOM_OFFSET = SAFE_BOTTOM // 128
    const val ALT_SPLIT_HEIGHT = SCREEN_HEIGHT - ALT_SPLIT_TOP_OFFSET - ALT_SPLIT_BOTTOM_OFFSET // 880
    const val ALT_ONE_THIRD_LOCAL_SAFE_TOP = 135
    const val ALT_ONE_THIRD_LOCAL_SAFE_HEIGHT = 745
    const val ALT_ONE_THIRD_SAFE_TOP = ALT_SPLIT_TOP_OFFSET + ALT_ONE_THIRD_LOCAL_SAFE_TOP // 207

    enum class Stream { MAIN_110, ALT_111 }

    enum class AltGlassCardMode { NONE, COMPACT_ONE_THIRD, NAV_AND_SPEED, ALL_THREE }

    data class MainSafeVertical(val top: Int, val height: Int, val bottom: Int)

    /**
     * Connection-time vertical safeArea for stream 110 driven by the two「主屏样式」toggles:
     * - statusBar ON, dock OFF  -> top=72,  height=1008, bottom=0
     * - statusBar OFF, dock ON  -> top=0,   height=952,  bottom=128
     * - statusBar ON, dock ON   -> top=72,  height=880,  bottom=128
     * - statusBar OFF, dock OFF -> top=0,   height=1080, bottom=0
     */
    fun mainSafeVertical(showStatusBar: Boolean, reserveDock: Boolean): MainSafeVertical {
        val top = if (showStatusBar) SAFE_TOP else 0
        val bottom = if (reserveDock) SAFE_BOTTOM else 0
        return MainSafeVertical(
            top = top,
            height = SCREEN_HEIGHT - top - bottom,
            bottom = bottom,
        )
    }

    data class Preset(
        val index: Int,
        val widthPx: Int,
        val heightPx: Int = SCREEN_HEIGHT,
        val topInsetPx: Int = 0,
        val bottomInsetPx: Int = 0,
        val safeTop: Int = SAFE_TOP,
        val safeBottom: Int = SAFE_BOTTOM,
        val safeLeft: Int = 0,
        val safeRight: Int = -1, // -1 means SCREEN_WIDTH - widthPx
        val widthPhysicalMm: Int = Math.round(PHYSICAL_WIDTH_MM * widthPx.toDouble() / SCREEN_WIDTH).toInt(),
        val heightPhysicalMm: Int = Math.round(PHYSICAL_HEIGHT_MM * (heightPx - topInsetPx - bottomInsetPx).toDouble() / SCREEN_HEIGHT).toInt(),
        val statusBarEdge: Int? = null,
    ) {
        val activeHeightPx: Int get() = heightPx - topInsetPx - bottomInsetPx
        val effectiveSafeRight: Int get() = if (safeRight >= 0) safeRight else (SCREEN_WIDTH - widthPx)
        val safeWidthPx: Int get() = SCREEN_WIDTH - safeLeft - effectiveSafeRight
    }

    /**
     * Presets for stream 111 driven by the two「主屏样式」toggles:
     * - Whenever stream 110 is visible (0..2 and drag steps 4..18), 111 subtracts the selected
     *   top (72 or 0) and bottom (128 or 0) insets to match stream 110's style.
     * - 1/3 safeArea adjusts downward relative to the top inset (local safeTop=135).
     * - Fullscreen 111 (index 3, when 110 is hidden) uses the full 1920x1080 unclipped canvas.
     */
    fun altPresetsFor(
        showStatusBar: Boolean,
        reserveDock: Boolean,
        wrapOverlap: Boolean = true,
    ): List<Preset> {
        val safeV = mainSafeVertical(showStatusBar = showStatusBar, reserveDock = reserveDock)
        val top = safeV.top
        val bottom = safeV.bottom
        val o = ALT_WRAP_OVERLAP_PX
        return listOf(
            // Left-side 111 (swapped=true): extra +50px on RIGHT seam facing 110; safeArea stays [0..W].
            Preset(VIEW_AREA_HALF, 960 + o, topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom, safeLeft = 0, safeRight = SCREEN_WIDTH - 960),
            Preset(
                VIEW_AREA_ONE_THIRD,
                640 + o,
                topInsetPx = top,
                bottomInsetPx = bottom,
                safeTop = top + ALT_ONE_THIRD_LOCAL_SAFE_TOP,
                safeBottom = bottom,
                safeLeft = 0,
                safeRight = SCREEN_WIDTH - 640,
            ),
            Preset(VIEW_AREA_TWO_THIRDS, 1280 + o, topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom, safeLeft = 0, safeRight = SCREEN_WIDTH - 1280),
            Preset(VIEW_AREA_FULL, 1920),
            Preset(4, (480 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(5, (560 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(6, (720 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(7, (800 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(8, (880 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(9, (1040 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(10, (1120 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(11, (1200 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(12, (1360 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(13, (1440 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(14, (1520 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(15, (1600 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(16, (1680 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(17, (1760 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            Preset(18, (1840 + o).coerceAtMost(SCREEN_WIDTH), topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom),
            // Right-side 111 (swapped=false): extra +50px on LEFT seam facing 110; safeArea stays [50..50+W].
            Preset(VIEW_AREA_ALT_HALF_RIGHT, 960 + o, topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom, safeLeft = o, safeRight = SCREEN_WIDTH - (960 + o)),
            Preset(
                VIEW_AREA_ALT_ONE_THIRD_RIGHT,
                640 + o,
                topInsetPx = top,
                bottomInsetPx = bottom,
                safeTop = top + ALT_ONE_THIRD_LOCAL_SAFE_TOP,
                safeBottom = bottom,
                safeLeft = o,
                safeRight = SCREEN_WIDTH - (640 + o),
            ),
            Preset(VIEW_AREA_ALT_TWO_THIRDS_RIGHT, 1280 + o, topInsetPx = top, bottomInsetPx = bottom, safeTop = top, safeBottom = bottom, safeLeft = o, safeRight = SCREEN_WIDTH - (1280 + o)),
        )
    }

    val ALT_PRESETS: List<Preset> = altPresetsFor(showStatusBar = true, reserveDock = true)

    /** Picks the smallest ALT preset >= [widthPx] (or Full/1920) so real-time drag updates 111 safeArea without stretching. */
    fun ceilingAltPresetForWidth(widthPx: Int): Preset? {
        if (widthPx <= 0) return null
        return ALT_PRESETS
            .filter { it.widthPx >= widthPx }
            .minByOrNull { it.widthPx }
            ?: ALT_PRESETS.firstOrNull { it.index == VIEW_AREA_FULL }
    }

    /**
     * Landscape Left-Dock presets for stream 110 (used when 110 is in 2/3 or Full):
     * 2/3=1280x1080 and Full=1920x1080 render 1:1 (no portrait entry in viewAreas) so CarPlay
     * places the dock on the left and 2/3 <-> Full switch with zero reconnect.
     */
    val MAIN_PRESETS: List<Preset> = listOf(
        Preset(VIEW_AREA_HALF, 1280),
        Preset(VIEW_AREA_ONE_THIRD, 1280),
        Preset(VIEW_AREA_TWO_THIRDS, 1280),
        Preset(VIEW_AREA_FULL, 1920),
    )

    /**
     * Portrait Bottom-Dock presets for stream 110 (used when 110 is in 1/2 or 1/3):
     * 1/2=960x1080 and 1/3=640x1080 render 1:1 with bottom dock and switch 1/2 <-> 1/3 with zero reconnect.
     */
    val MAIN_PORTRAIT_PRESETS: List<Preset> = listOf(
        Preset(VIEW_AREA_HALF, 960),
        Preset(VIEW_AREA_ONE_THIRD, 640),
        Preset(VIEW_AREA_TWO_THIRDS, 1280),
        Preset(VIEW_AREA_FULL, 1920),
    )

    fun isLandscapeDockMainIndex(index: Int?): Boolean =
        index == null || index == VIEW_AREA_TWO_THIRDS || index == VIEW_AREA_FULL

    fun mainPresetsFor(landscapeDockGroup: Boolean): List<Preset> =
        if (landscapeDockGroup) MAIN_PRESETS else MAIN_PORTRAIT_PRESETS

    /**
     * Fused full-screen presets for stream 110:
     * When split-screen is enabled, 110 ALWAYS declares 1920x1080 so Apple's wallpaper fills the entire
     * display (including behind 111's 4 clipped rounded corners). Only safeArea left/right changes with
     * the split ratio and swap direction, so every ratio and swap switches with zero reconnect.
     */
    val MAIN_FUSED_PRESETS: List<Preset> = listOf(
        Preset(VIEW_AREA_HALF, SCREEN_WIDTH, safeLeft = 0, safeRight = 960),
        Preset(VIEW_AREA_ONE_THIRD, SCREEN_WIDTH, safeLeft = 0, safeRight = 1280),
        Preset(VIEW_AREA_TWO_THIRDS, SCREEN_WIDTH, safeLeft = 0, safeRight = 640),
        Preset(VIEW_AREA_FULL, SCREEN_WIDTH, safeLeft = 0, safeRight = 0),
        Preset(VIEW_AREA_HALF_RIGHT, SCREEN_WIDTH, safeLeft = 960, safeRight = 0),
        Preset(VIEW_AREA_ONE_THIRD_RIGHT, SCREEN_WIDTH, safeLeft = 1280, safeRight = 0),
        Preset(VIEW_AREA_TWO_THIRDS_RIGHT, SCREEN_WIDTH, safeLeft = 640, safeRight = 0),
    )

    val PRESETS: List<Preset> = ALT_PRESETS

    data class Resolved(
        val mode: Int,
        val swapped: Boolean,
        val leftStream: Stream,
        val rightStream: Stream,
        val leftWidthPx: Int,
        val rightWidthPx: Int,
        val mainViewAreaIndex: Int?,
        val altViewAreaIndex: Int?,
        val mainWidthPx: Int,
        val mainHeightPx: Int,
        val altWidthPx: Int,
        val mainVisible: Boolean,
        val altVisible: Boolean,
        val dividerFraction: Float,
        val mainStreamWidthPx: Int = SCREEN_WIDTH,
        val isMainLandscapeDockGroup: Boolean = true,
        val altHeightPx: Int = SCREEN_HEIGHT,
        val altTopOffsetPx: Int = 0,
    ) {
        val altGlassCardMode: AltGlassCardMode
            get() = when {
                !altVisible -> AltGlassCardMode.NONE
                altViewAreaIndex == VIEW_AREA_ONE_THIRD || altViewAreaIndex == VIEW_AREA_ALT_ONE_THIRD_RIGHT -> AltGlassCardMode.COMPACT_ONE_THIRD
                !mainVisible -> AltGlassCardMode.ALL_THREE
                else -> AltGlassCardMode.NAV_AND_SPEED
            }
    }

    fun resolve(
        mode: Int,
        swapped: Boolean,
        smoothDock: Boolean = false,
        showStatusBar: Boolean = true,
        reserveDock: Boolean = true,
    ): Resolved {
        val clampedMode = mode.coerceIn(MODE_HALF, MODE_FULL_LEFT)
        val leftStream = if (swapped) Stream.ALT_111 else Stream.MAIN_110
        val rightStream = if (swapped) Stream.MAIN_110 else Stream.ALT_111

        val (leftWidth, rightWidth, leftPreset, rightPreset) = when (clampedMode) {
            MODE_ONE_THIRD -> Quad(640, 1280, VIEW_AREA_ONE_THIRD, VIEW_AREA_TWO_THIRDS)
            MODE_TWO_THIRDS -> Quad(1280, 640, VIEW_AREA_TWO_THIRDS, VIEW_AREA_ONE_THIRD)
            MODE_FULL_RIGHT -> Quad(0, 1920, null, VIEW_AREA_FULL)
            MODE_FULL_LEFT -> Quad(1920, 0, VIEW_AREA_FULL, null)
            else -> Quad(960, 960, VIEW_AREA_HALF, VIEW_AREA_HALF)
        }

        val rawMainViewArea = if (!swapped) leftPreset else rightPreset
        val rawAltViewArea = if (!swapped) rightPreset else leftPreset
        val mainWidth = if (!swapped) leftWidth else rightWidth
        val altWidth = if (!swapped) rightWidth else leftWidth
        val mainVisible = mainWidth > 0
        val altVisible = altWidth > 0
        val altViewArea = if (swapped || rawAltViewArea == null || rawAltViewArea == VIEW_AREA_FULL) {
            rawAltViewArea
        } else {
            when (rawAltViewArea) {
                VIEW_AREA_HALF -> VIEW_AREA_ALT_HALF_RIGHT
                VIEW_AREA_ONE_THIRD -> VIEW_AREA_ALT_ONE_THIRD_RIGHT
                VIEW_AREA_TWO_THIRDS -> VIEW_AREA_ALT_TWO_THIRDS_RIGHT
                else -> rawAltViewArea
            }
        }
        val mainViewArea = if (!swapped || rawMainViewArea == null || rawMainViewArea == VIEW_AREA_FULL) {
            rawMainViewArea
        } else {
            when (rawMainViewArea) {
                VIEW_AREA_HALF -> VIEW_AREA_HALF_RIGHT
                VIEW_AREA_ONE_THIRD -> VIEW_AREA_ONE_THIRD_RIGHT
                VIEW_AREA_TWO_THIRDS -> VIEW_AREA_TWO_THIRDS_RIGHT
                else -> rawMainViewArea
            }
        }
        val safeV = mainSafeVertical(showStatusBar = showStatusBar, reserveDock = reserveDock)
        val altTopOffset = if (mainVisible && altVisible) safeV.top else 0
        val altHeight = if (mainVisible && altVisible) safeV.height else SCREEN_HEIGHT

        return Resolved(
            mode = clampedMode,
            swapped = swapped,
            leftStream = leftStream,
            rightStream = rightStream,
            leftWidthPx = leftWidth,
            rightWidthPx = rightWidth,
            mainViewAreaIndex = mainViewArea,
            altViewAreaIndex = altViewArea,
            mainWidthPx = mainWidth,
            mainHeightPx = SCREEN_HEIGHT,
            altWidthPx = altWidth,
            mainVisible = mainVisible,
            altVisible = altVisible,
            dividerFraction = leftWidth.toFloat() / SCREEN_WIDTH.toFloat(),
            mainStreamWidthPx = if (mainVisible) SCREEN_WIDTH else 0,
            isMainLandscapeDockGroup = true,
            altHeightPx = altHeight,
            altTopOffsetPx = altTopOffset,
        )
    }

    /** Snaps an arbitrary divider fraction [0f..1f] to the nearest of the 5 modes. */
    fun snapMode(fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val candidates = listOf(
            MODE_FULL_RIGHT to 0f,
            MODE_ONE_THIRD to (1f / 3f),
            MODE_HALF to 0.5f,
            MODE_TWO_THIRDS to (2f / 3f),
            MODE_FULL_LEFT to 1f,
        )
        return candidates.minBy { kotlin.math.abs(it.second - f) }.first
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
