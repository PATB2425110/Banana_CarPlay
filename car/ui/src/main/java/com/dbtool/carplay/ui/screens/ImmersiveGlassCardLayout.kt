package com.dbtool.carplay.ui.screens

import com.dbtool.carplay.api.navigation.CarNavigationSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Physical pixel geometry, independent of display density and font scaling. */
internal object ImmersiveGlassCardLayout {
    const val WIDTH = 550
    const val HEIGHT = 300
    const val LEFT = 60
    const val GAP = 35
    const val TOP = 75
    const val INSTRUCTION_OFFSET_Y = -15f
    const val ARROW_OFFSET_X = -15f
    const val ARROW_SIZE = 110
    const val ARROW_LEFT = 65f + ARROW_OFFSET_X
    const val INSTRUCTION_LEFT = 184f
    const val DISTANCE_BASELINE = 105f + INSTRUCTION_OFFSET_Y
    const val DISTANCE_TEXT_SIZE = 55f
    const val ROAD_BASELINE = 151f + INSTRUCTION_OFFSET_Y
    const val ROAD_TEXT_SIZE = 29f
    const val ROAD_MAX_WIDTH = 320f
    const val ROUTE_PROGRESS_LEFT = 32f
    const val ROUTE_PROGRESS_RIGHT = 518f
    const val ROUTE_PROGRESS_CENTER_Y = 225f
    const val ROUTE_PROGRESS_HEIGHT = 4f
    const val ROUTE_REMAINING_TEXT_SIZE = 24f
    const val COVER_LEFT = 32f
    const val COVER_TOP = 30f
    const val COVER_SIZE = 102f
    const val COVER_PROGRESS_GAP = 24f
    const val PROGRESS_TOP = COVER_TOP + COVER_SIZE + COVER_PROGRESS_GAP
    const val PROGRESS_BOTTOM = PROGRESS_TOP + 6f
    const val MEDIA_ICON_TOP = PROGRESS_BOTTOM + 30f
    const val MEDIA_ICON_BOTTOM = MEDIA_ICON_TOP + 30f
    const val MUSIC_HEIGHT = 252
    const val MUSIC_TEXT_LEFT = 158f
    const val TOTAL_HEIGHT = HEIGHT + GAP + MUSIC_HEIGHT
    // 64px × 1.15, rounded to whole physical pixels; preserve the original hit-area centre.
    const val MEDIA_HIT_SIZE = 74
    const val MEDIA_HIT_CENTER_Y = 209
    fun mediaHitLeft(centerX: Int): Int = centerX - MEDIA_HIT_SIZE / 2
    fun mediaHitTop(): Int = MEDIA_HIT_CENTER_Y - MEDIA_HIT_SIZE / 2
    fun top(): Int = TOP
    fun musicTop(): Int = TOP + HEIGHT + GAP
    fun canFitNavigation(width: Int, height: Int) = width >= LEFT + WIDTH && height >= TOP + HEIGHT
    fun canFit(width: Int, height: Int) = width >= LEFT + WIDTH && height >= TOP + TOTAL_HEIGHT

    fun routeProgressEnd(fraction: Float): Float =
        ROUTE_PROGRESS_LEFT + (ROUTE_PROGRESS_RIGHT - ROUTE_PROGRESS_LEFT) * fraction

    fun routeMarkerBounds(end: Float, digitHeight: Float, aspectRatio: Float): GlassRouteMarkerBounds {
        val halfWidth = digitHeight * aspectRatio / 2f
        val halfHeight = digitHeight / 2f
        return GlassRouteMarkerBounds(
            left = end - halfWidth,
            top = ROUTE_PROGRESS_CENTER_Y - halfHeight,
            right = end + halfWidth,
            bottom = ROUTE_PROGRESS_CENTER_Y + halfHeight,
        )
    }

    /** Both values are visible ink bounds, not the vector viewport or font baseline. */
    fun arrowTop(roadInkBottom: Float, iconInkBottom: Int): Float = roadInkBottom - iconInkBottom

    fun distanceTextSize(measuredWidth: Float, availableWidth: Float): Float =
        if (measuredWidth > availableWidth && measuredWidth > 0f) {
            DISTANCE_TEXT_SIZE * (availableWidth / measuredWidth).coerceIn(0f, 1f)
        } else DISTANCE_TEXT_SIZE

    /** Center the visible music glyph, including its font side bearing, inside the album frame. */
    fun coverPlaceholderLeft(inkLeft: Int, inkRight: Int): Float =
        COVER_LEFT + COVER_SIZE / 2f - (inkLeft + inkRight) / 2f
}

internal data class GlassRouteMarkerBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal object GlassSpeedCardLayout {
    const val DIAMETER = 135
    const val LEFT = ImmersiveGlassCardLayout.LEFT + ImmersiveGlassCardLayout.WIDTH + ImmersiveGlassCardLayout.GAP
    const val TOP = ImmersiveGlassCardLayout.TOP
    const val CENTER = DIAMETER / 2f
    const val NUMBER_TEXT_SIZE = 60f
    const val UNIT_WIDTH = 53f
    const val UNIT_HEIGHT = 22f
    private const val UNIT_GAP = 4f
    private const val CONTENT_TOP = (DIAMETER - NUMBER_TEXT_SIZE - UNIT_GAP - UNIT_HEIGHT) / 2f
    // 车速+km/h 整体中心对齐上半圆圆中心(CENTER=67.5)
    const val NUMBER_CENTER_Y = CENTER - (UNIT_HEIGHT + UNIT_GAP) / 2f
    const val UNIT_LEFT = CENTER - UNIT_WIDTH / 2f
    const val UNIT_TOP = NUMBER_CENTER_Y + NUMBER_TEXT_SIZE / 2f + UNIT_GAP
    const val GEAR_DIAMETER = 135
    /** The speed/gear capsule shares the navigation card's exact bottom edge. */
    const val COMBINED_HEIGHT = ImmersiveGlassCardLayout.HEIGHT
    // 档位文字中心对齐导航卡路线进度条（ROUTE_PROGRESS_CENTER_Y=225），
    // 使档位读不到时的「—」横线与进度条处于同一水平线。
    const val GEAR_CENTER_Y = ImmersiveGlassCardLayout.ROUTE_PROGRESS_CENTER_Y
    const val GEAR_NUMBER_TEXT_SIZE = NUMBER_TEXT_SIZE

    fun canFit(width: Int): Boolean = width >= LEFT + DIAMETER

    fun numberLeft(inkLeft: Int, inkRight: Int): Float = CENTER - (inkLeft + inkRight) / 2f
}

/** 1/3 split layout (640px wide): 135x135 circular gear/fuel card at x=20 + 430x135 compact progress card at x=190 (20px margins). */
internal object GlassOneThirdCardLayout {
    const val CIRCLE_LEFT = 20
    const val CIRCLE_TOP = ImmersiveGlassCardLayout.TOP - 72 // 3px inside the 880px (y=72..952) 111 container
    const val CIRCLE_DIAMETER = GlassSpeedCardLayout.DIAMETER
    const val NAV_LEFT = CIRCLE_LEFT + CIRCLE_DIAMETER + ImmersiveGlassCardLayout.GAP
    const val NAV_TOP = CIRCLE_TOP
    const val NAV_WIDTH = 430
    const val NAV_HEIGHT = CIRCLE_DIAMETER
    const val CORNER_RADIUS = 38f
    const val PADDING_H = 24f
    const val PROGRESS_LEFT = PADDING_H
    const val PROGRESS_RIGHT = NAV_WIDTH - PADDING_H
    const val PROGRESS_CENTER_Y = NAV_HEIGHT / 2f
    const val TOP_ROW_CENTER_Y = 28f
    const val FOOTER_BASELINE_Y = 112f

    fun canFit(width: Int, height: Int): Boolean =
        width >= NAV_LEFT + NAV_WIDTH && height >= NAV_TOP + NAV_HEIGHT
}

/** Signal / battery icon / percentage: three right-aligned rows above the road and lane content. */
internal object GlassPhoneStatusLayout {
    const val RIGHT = 518f
    const val SIGNAL_TOP = 40f
    const val BATTERY_SCALE = 0.8f
    const val BATTERY_CENTER_Y = 80f
    const val PERCENT_INK_BOTTOM = 120f
    const val CENTER_Y = 0f
    const val SIGNAL_STEP = 22f
    const val SIGNAL_BAR_WIDTH = 14f
    const val SIGNAL_WIDTH = SIGNAL_STEP * 4f + SIGNAL_BAR_WIDTH
    const val SIGNAL_HEIGHT = 42f
    const val SIGNAL_BOTTOM = SIGNAL_HEIGHT
    const val BATTERY_WIDTH = 56f
    const val BATTERY_HEIGHT = 30f
    const val BATTERY_TERMINAL_EXTENT = 6f
    const val VALUE_TEXT_SIZE = 32f
    // Match the whole battery icon including its terminal; keep the signal's original aspect.
    const val ICON_WIDTH = (BATTERY_WIDTH + BATTERY_TERMINAL_EXTENT) * BATTERY_SCALE
    const val SIGNAL_SCALE = ICON_WIDTH / SIGNAL_WIDTH
    const val SIGNAL_LEFT = RIGHT - ICON_WIDTH

    const val DISTANCE_GAP = 16f

    fun batteryLeft(): Float = RIGHT - ICON_WIDTH

    fun percentageTextLeft(inkRight: Int): Float = RIGHT - inkRight

    fun distanceMaxWidth(valueTextWidth: Float): Float =
        minOf(SIGNAL_LEFT, RIGHT - valueTextWidth * BATTERY_SCALE) -
            DISTANCE_GAP - ImmersiveGlassCardLayout.INSTRUCTION_LEFT
}

/** Convert the phone's mA value exactly to A, without locale commas or rounding. */
internal fun glassPhoneCurrentText(currentMa: Int?): String =
    currentMa?.takeIf { it in 0..65535 }?.let {
        java.math.BigDecimal.valueOf(it.toLong(), 3).stripTrailingZeros().toPlainString() + "A"
    } ?: "—A"

internal fun glassPhoneSignalBars(strength: Int?): List<Boolean> =
    List(5) { index -> strength != null && strength in 0..5 && index < strength }

internal data class GlassLane(val bearings: List<Int>, val highlight: Int?, val unknown: Boolean)

internal fun glassPhoneBatteryText(level: Int?): String =
    level?.takeIf { it in 0..100 }?.let { "$it%" } ?: "—%"

internal fun glassPhoneBatteryFill(level: Int?): Float? =
    level?.takeIf { it in 0..100 }?.let { it / 100f }

/** Low battery takes priority even while charging; exactly 20 is not below 20. */
internal fun glassPhonePowerColor(level: Int?, chargingState: Int?): Int = when {
    level != null && level in 0..19 -> 0xffff5252.toInt()
    chargingState == 1 -> 0xff4cdb78.toInt()
    else -> 0xffffffff.toInt()
}

/** Presentation only; accepts the same bounded bearing domain as the existing cluster lane view. */
internal fun glassLaneBearing(angle: Int): Int? {
    if (angle !in -360..360) return null
    val wrapped = if (angle < 0) angle + 360 else angle
    return if (wrapped >= 180) wrapped - 360 else wrapped
}

internal fun glassLanes(snapshot: CarNavigationSnapshot?): List<GlassLane> =
    snapshot?.takeIf { it.routeActive && it.guidanceState !in 3..5 }?.lanes.orEmpty().sortedBy { it.index }.take(7).map { lane ->
        val angles = lane.angles.take(8)
        GlassLane(
            bearings = angles.mapNotNull(::glassLaneBearing).distinct(),
            highlight = lane.highlightAngle?.let(::glassLaneBearing),
            unknown = angles.isEmpty() || angles.any { glassLaneBearing(it) == null },
        )
    }

internal data class GlassNavigationText(
    val distance: String, val road: String, val remaining: String, val arrival: String,
)

internal data class GlassArrivalFuel(val rangeKm: Int) {
    val isNegative: Boolean get() = rangeKm < 0
    val isLow: Boolean get() = rangeKm < 80
    fun text(): String = "${rangeKm} km"
    fun badgeText(): String = "${rangeKm}km"
}

internal fun glassArrivalFuel(currentRangeKm: Int?, routeMeters: Int?): GlassArrivalFuel? {
    val current = currentRangeKm?.takeIf { it > 0 } ?: return null
    val route = routeMeters?.takeIf { it >= 0 } ?: return null
    val remainingKm = current - route / 1000.0
    return GlassArrivalFuel(remainingKm.roundToInt())
}

/**
 * 计算当前续航在整条导航进度条上的「0 公里（油量耗尽）」位置（0f..1f）。
 * 仅当当前续航不足以跑完剩余里程时返回非空值；油量充足或数据缺失返回 null。
 */
internal fun glassZeroFuelProgressFraction(
    progressFraction: Float?,
    currentRangeKm: Int?,
    remainingRouteMeters: Int?,
): Float? {
    val currentKm = currentRangeKm?.takeIf { it > 0 } ?: return null
    val remainingM = remainingRouteMeters?.takeIf { it > 0 } ?: return null
    val rangeM = currentKm * 1_000.0
    if (rangeM >= remainingM) return null
    val traveled = (progressFraction ?: 0f).coerceIn(0f, 1f)
    if (traveled >= 1f) return null
    val zeroFraction = traveled + (1f - traveled) * (rangeM / remainingM).toFloat()
    return zeroFraction.coerceIn(traveled, 1f)
}

internal fun glassNavigationText(snapshot: CarNavigationSnapshot?): GlassNavigationText {
    val s = snapshot?.takeIf { it.routeActive && it.hasContent }
    fun distance(m: Int?): String = when {
        m == null || m < 0 -> "—"
        m < 1000 -> "${m}米"
        else -> String.format(Locale.ROOT, "%.1f公里", m / 1000.0)
    }
    fun suppliedDistance(value: String?, units: Int?, fallback: Int?): String {
        val suffix = when (units) { 0 -> "公里"; 1 -> "英里"; 2 -> "米"; 3 -> "码"; 4 -> "英尺"; else -> null }
        return if (!value.isNullOrBlank() && suffix != null) value.trim() + suffix else distance(fallback)
    }
    val road = listOf(s?.nextRoad, s?.currentRoad, s?.maneuverDescription)
        .firstOrNull { !it.isNullOrBlank() }?.trim() ?: "等待导航信息"
    val duration = s?.routeSeconds?.takeIf { it >= 0 }?.let {
        val minutes = (it.toLong() + 59) / 60
        if (minutes >= 60) "${minutes / 60}小时${minutes % 60}分钟" else "${minutes}分钟"
    } ?: "—"
    val arrival = s?.arrivalEpochSeconds?.takeIf { it > 0 && it <= Long.MAX_VALUE / 1000 }?.let {
        SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(it * 1000)) + "到"
    } ?: "— 到"
    val instruction = when (s?.guidanceState) {
        3 -> "正在加载路线"
        4 -> "正在定位"
        5 -> "正在重新规划路线"
        else -> road
    }
    return GlassNavigationText(
        suppliedDistance(s?.maneuverDistanceDisplay, s?.maneuverDistanceUnits, s?.segmentMeters),
        instruction,
        "${suppliedDistance(s?.routeDistanceDisplay, s?.routeDistanceUnits, s?.routeMeters)} · $duration",
        arrival,
    )
}
