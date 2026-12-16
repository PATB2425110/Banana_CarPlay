package com.dbtool.carplay.app

import com.dbtool.carplay.api.navigation.CarNavigationSnapshot

/** Records the first usable distance of each route, independent of the card's visibility. */
internal class ImmersiveRouteProgress {
    private var routeId: Long? = null
    private var initialMeters: Int? = null

    var fraction: Float? = null
        private set

    fun update(snapshot: CarNavigationSnapshot?) {
        val active = snapshot?.takeIf { it.routeActive }
        val nextRouteId = active?.routeGeneration ?: active?.sessionId
        if (active == null || nextRouteId != routeId) {
            routeId = nextRouteId
            initialMeters = null
        }

        // The decoder saturates out-of-range distances at Int.MAX_VALUE.
        val remaining = active?.routeMeters?.takeIf { it in 0 until Int.MAX_VALUE }
        if (initialMeters == null) initialMeters = remaining?.takeIf { it > 0 }
        val initial = initialMeters
        fraction = if (initial != null && remaining != null) {
            ((initial - remaining).toFloat() / initial).coerceIn(0f, 1f)
        } else {
            null
        }
    }
}
