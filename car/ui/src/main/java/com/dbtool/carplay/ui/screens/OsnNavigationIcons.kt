package com.dbtool.carplay.ui.screens

import com.dbtool.carplay.api.navigation.CarNavigationSnapshot
import com.dbtool.carplay.ui.R
import com.dbtool.carplay.ui.cluster.ClusterManeuverKind
import com.dbtool.carplay.ui.cluster.clusterManeuverKindOf
import kotlin.math.abs

/** Semantic selection only. APK array indices are NOT iAP2 manoeuvre/bearing values. */
internal fun osnManeuverIcon(kind: ClusterManeuverKind?): Int? = when (kind) {
    ClusterManeuverKind.STRAIGHT -> R.drawable.osn_navi_turn_front
    ClusterManeuverKind.LEFT -> R.drawable.osn_navi_turn_left
    ClusterManeuverKind.RIGHT -> R.drawable.osn_navi_turn_right
    ClusterManeuverKind.UTURN -> R.drawable.osn_navi_turn_back
    ClusterManeuverKind.ROUNDABOUT -> R.drawable.osn_navi_turn_ring
    ClusterManeuverKind.KEEP_LEFT -> R.drawable.osn_navi_keep_left
    ClusterManeuverKind.KEEP_RIGHT -> R.drawable.osn_navi_keep_right
    ClusterManeuverKind.ARRIVAL -> R.drawable.osn_navi_dest
    else -> null
}

/**
 * 沉浸式大箭头的转向码旁路（与踏板 `LynkHudNormalizer` / `GeelyHudTurnMapping` 语义对齐）。
 *
 * - 13/14（靠左/靠右岔路）使用带虚化另一侧分支的 `osn_navi_keep_left` / `osn_navi_keep_right`；
 * - 47/48 使用急左/急右矢量，49/50 使用单支左前/右前矢量；
 * - 未知转向码按 `maneuverDescription` 关键词兜底，避免仪表正常显示而沉浸卡大箭头空白。
 */
internal fun osnGlassManeuverIcon(snapshot: CarNavigationSnapshot?): Int? {
    if (snapshot?.routeActive != true || snapshot.guidanceState in 3..5) return null
    val resource = when (snapshot.maneuverType) {
        47 -> R.drawable.osn_navi_turn_sharp_left
        48 -> R.drawable.osn_navi_turn_sharp_right
        49 -> R.drawable.osn_navi_left_front
        50 -> R.drawable.osn_navi_right_front
        else -> osnManeuverIcon(clusterManeuverKindOf(snapshot.maneuverType))
    }
    resource?.let { return it }
    return descriptionFallbackIcon(snapshot.maneuverDescription)
}

private fun descriptionFallbackIcon(raw: String?): Int? {
    val text = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    fun hasAny(vararg words: String): Boolean = words.any { text.contains(it) }
    return when {
        hasAny("环岛", "環島", "roundabout", "rotary") -> R.drawable.osn_navi_turn_ring
        hasAny("掉头", "调头", "回转", "迴轉", "u-turn", "uturn") -> R.drawable.osn_navi_turn_back
        hasAny("左后", "左後", "sharp left") -> R.drawable.osn_navi_turn_sharp_left
        hasAny("右后", "右後", "sharp right") -> R.drawable.osn_navi_turn_sharp_right
        hasAny("靠左", "keep left") -> R.drawable.osn_navi_keep_left
        hasAny("靠右", "keep right") -> R.drawable.osn_navi_keep_right
        hasAny("左前", "slight left") -> R.drawable.osn_navi_left_front
        hasAny("右前", "slight right") -> R.drawable.osn_navi_right_front
        hasAny("左转", "向左", "left") -> R.drawable.osn_navi_turn_left
        hasAny("右转", "向右", "right") -> R.drawable.osn_navi_turn_right
        text.matches(continueStraightInstruction) || hasAny("直行", "向前", "沿道路", "straight") ->
            R.drawable.osn_navi_turn_front
        else -> null
    }
}

/** 上游同款：整段匹配"直行/继续行驶"，允许"约 N 公里/米"与句号后缀，忽略大小写。 */
private val continueStraightInstruction = Regex(
    """(?:直行|继续直行|保持直行|继续前行|继续行驶|沿当前道路继续行驶|continue straight|go straight|keep straight)""" +
        """(?:\s*约?\s*[0-9零一二三四五六七八九十百千万]+(?:[.．][0-9]+)?\s*(?:公里|千米|米|km|m))?[。.]?""",
    RegexOption.IGNORE_CASE,
)

internal data class OsnLaneIcon(
    val resource: Int,
    val mirror: Boolean = false,
)

/**
 * 车道行图标：按就近分档复用大箭头矢量。
 *
 * 分档：|a|≥155 掉头（右侧镜像）；≤15 直行（避免 0°+20° 微左/微右岔路被归成同一图标重叠盖死）；
 * 16–67 ±45° 左前/右前；68–120 ±90° 左/右转；121–154 急左/急右转。
 */
internal fun osnLaneIcon(bearing: Int): OsnLaneIcon? {
    val angle = glassLaneBearing(bearing) ?: return null
    val magnitude = abs(angle)
    val resource = when {
        magnitude >= 155 -> R.drawable.osn_navi_turn_back
        magnitude <= 15 -> R.drawable.osn_navi_turn_front
        magnitude <= 67 ->
            if (angle < 0) R.drawable.osn_navi_left_front else R.drawable.osn_navi_right_front
        magnitude <= 120 ->
            if (angle < 0) R.drawable.osn_navi_turn_left else R.drawable.osn_navi_turn_right
        else ->
            if (angle < 0) R.drawable.osn_navi_turn_sharp_left else R.drawable.osn_navi_turn_sharp_right
    }
    return OsnLaneIcon(resource, mirror = magnitude >= 155 && angle > 0)
}
