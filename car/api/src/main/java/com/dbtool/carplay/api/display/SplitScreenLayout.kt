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

    enum class Stream { MAIN_110, ALT_111 }

    enum class AltGlassCardMode { NONE, COMPACT_ONE_THIRD, NAV_AND_SPEED, ALL_THREE }

    data class Preset(
        val index: Int,
        val widthPx: Int,
        val heightPx: Int = SCREEN_HEIGHT,
        val topInsetPx: Int = 0,
        val bottomInsetPx: Int = 0,
        val safeTop: Int = SAFE_TOP,
        val safeBottom: Int = SAFE_BOTTOM,
        val widthPhysicalMm: Int = Math.round(PHYSICAL_WIDTH_MM * widthPx.toDouble() / SCREEN_WIDTH).toInt(),
        val heightPhysicalMm: Int = Math.round(PHYSICAL_HEIGHT_MM * (heightPx - topInsetPx - bottomInsetPx).toDouble() / SCREEN_HEIGHT).toInt(),
        val statusBarEdge: Int? = null,
    ) {
        val activeHeightPx: Int get() = heightPx - topInsetPx - bottomInsetPx
    }

    /** Presets for stream 111: core split ratios (0..3) plus fine 80px drag steps (4..18) for smooth real-time safeArea updates. */
    val ALT_PRESETS: List<Preset> = listOf(
        Preset(VIEW_AREA_HALF, 960),
        Preset(VIEW_AREA_ONE_THIRD, 640, safeTop = 207, safeBottom = SAFE_BOTTOM),
        Preset(VIEW_AREA_TWO_THIRDS, 1280),
        Preset(VIEW_AREA_FULL, 1920),
        Preset(4, 480),
        Preset(5, 560),
        Preset(6, 720),
        Preset(7, 800),
        Preset(8, 880),
        Preset(9, 1040),
        Preset(10, 1120),
        Preset(11, 1200),
        Preset(12, 1360),
        Preset(13, 1440),
        Preset(14, 1520),
        Preset(15, 1600),
        Preset(16, 1680),
        Preset(17, 1760),
        Preset(18, 1840),
    )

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
        val mainStreamWidthPx: Int = mainWidthPx,
        val isMainLandscapeDockGroup: Boolean = true,
    ) {
        val altGlassCardMode: AltGlassCardMode
            get() = when {
                !altVisible -> AltGlassCardMode.NONE
                altViewAreaIndex == VIEW_AREA_ONE_THIRD -> AltGlassCardMode.COMPACT_ONE_THIRD
                !mainVisible -> AltGlassCardMode.ALL_THREE
                else -> AltGlassCardMode.NAV_AND_SPEED
            }
    }

    fun resolve(mode: Int, swapped: Boolean, smoothDock: Boolean = false): Resolved {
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

        val mainViewArea = if (!swapped) leftPreset else rightPreset
        val altViewArea = if (!swapped) rightPreset else leftPreset
        val mainWidth = if (!swapped) leftWidth else rightWidth
        val landscapeDockGroup = !smoothDock && isLandscapeDockMainIndex(mainViewArea)
        val mainPreset = mainViewArea?.let { mainPresetsFor(landscapeDockGroup).getOrNull(it) }
        val mainStreamWidth = mainPreset?.widthPx ?: mainWidth
        val mainHeight = mainPreset?.activeHeightPx ?: SCREEN_HEIGHT
        val altWidth = if (!swapped) rightWidth else leftWidth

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
            mainHeightPx = mainHeight,
            altWidthPx = altWidth,
            mainVisible = mainWidth > 0,
            altVisible = altWidth > 0,
            dividerFraction = leftWidth.toFloat() / SCREEN_WIDTH.toFloat(),
            mainStreamWidthPx = mainStreamWidth,
            isMainLandscapeDockGroup = landscapeDockGroup,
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
