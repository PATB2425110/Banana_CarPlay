package com.dbtool.carplay.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.dbtool.carplay.ui.CarUiActions
import com.dbtool.carplay.ui.CarUiModel
import com.dbtool.carplay.ui.R
import com.dbtool.carplay.ui.theme.CarTheme

/** App-local overlay. No video readback, extra Surface, network, phone commands or timers. */
@Composable
internal fun ImmersiveGlassCards(
    model: CarUiModel,
    actions: CarUiActions,
    modifier: Modifier = Modifier.fillMaxSize(),
    showMusicCard: Boolean = true,
    compactOneThird: Boolean = false,
    backdropBitmap: Bitmap? = null,
    backdropVersion: Int = 0,
    backdropLeftPx: Int = 0,
    backdropWidthPx: Int = 0,
    backdropHeightPx: Int = 0,
    backdropScaleX: Float = 1f,
    backdropDxPx: Float = 0f,
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val context = LocalContext.current
    val icons = remember(context) { OsnIconPainter(context) }
    remember(context) { CardTypeface.install(context) }
    val routeMarker = remember(context) {
        BitmapFactory.decodeResource(context.resources, R.drawable.immersive_route_car_top)
    }
    val routeMarkerHeight = remember {
        val digits = "0123456789"
        val ink = Rect()
        cardTextPaint(ImmersiveGlassCardLayout.ROUTE_REMAINING_TEXT_SIZE)
            .getTextBounds(digits, 0, digits.length, ink)
        ink.height().toFloat()
    }
    val navigation = glassNavigationText(model.navigation)
    val arrivalFuel = glassArrivalFuel(model.fuelRangeKm, model.navigation?.routeMeters)
    val music = model.immersiveNowPlaying
    val artwork = music?.artworkBytes
    // Decode at most a small cover, only when image content changes, not on progress updates.
    val bitmap = remember(artwork?.contentHashCode(), artwork?.size) {
        runCatching {
            artwork?.let { bytes ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@let null
                var sample = 1
                while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 320) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()
    }
    val uiDarkTheme = CarTheme.isDark
    val backdropDark = remember(backdropVersion, model.vehicleLowBeamOn, uiDarkTheme) {
        uiDarkTheme || isBackdropDark(backdropBitmap) || model.vehicleLowBeamOn == true
    }
    Box(modifier.onSizeChanged { viewport = it }) {
        if (compactOneThird) {
            if (GlassOneThirdCardLayout.canFit(viewport.width, viewport.height)) {
                val circleX = GlassOneThirdCardLayout.CIRCLE_LEFT
                val circleY = GlassOneThirdCardLayout.CIRCLE_TOP
                val circleD = GlassOneThirdCardLayout.CIRCLE_DIAMETER
                val navX = GlassOneThirdCardLayout.NAV_LEFT
                val navY = GlassOneThirdCardLayout.NAV_TOP
                val navW = GlassOneThirdCardLayout.NAV_WIDTH
                val navH = GlassOneThirdCardLayout.NAV_HEIGHT
                if (isIosGlass(model.settings.immersiveGlassColor)) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawIntoCanvas { canvas ->
                            val c = canvas.nativeCanvas
                            drawHollowCardShadow(
                                c,
                                circleX.toFloat(),
                                circleY.toFloat(),
                                circleD.toFloat(),
                                circleD.toFloat(),
                                circleD / 2f,
                                backdropDark,
                            )
                            drawHollowCardShadow(
                                c,
                                navX.toFloat(),
                                navY.toFloat(),
                                navW.toFloat(),
                                navH.toFloat(),
                                GlassOneThirdCardLayout.CORNER_RADIUS,
                                backdropDark,
                            )
                        }
                    }
                }
                ImmersiveSpeedGearCard(
                    model.vehicleSpeedKph,
                    model.vehicleGear,
                    model.fuelPercent,
                    model.settings.immersiveGlassColor,
                    model.settings.immersiveGlassTransparency,
                    offsetX = circleX,
                    offsetY = circleY,
                    vehicleTiltDegrees = model.vehicleTiltDegrees,
                    backdropBitmap = backdropBitmap,
                    backdropLeftPx = backdropLeftPx,
                    backdropWidthPx = backdropWidthPx,
                    backdropHeightPx = backdropHeightPx,
                    backdropScaleX = backdropScaleX,
                    backdropDxPx = backdropDxPx,
                    forceDark = backdropDark,
                    simulationDebug = model.settings.capsuleSimulationDebug,
                    compactCircle = true,
                )
                val navWdp = with(density) { navW.toDp() }
                val navHdp = with(density) { navH.toDp() }
                Canvas(
                    Modifier
                        .offset { IntOffset(navX, navY) }
                        .size(navWdp, navHdp)
                        .semantics {
                            contentDescription = "路线进度，手机电量与油量"
                            model.immersiveRouteProgress?.let { progressBarRangeInfo = ProgressBarRangeInfo(it, 0f..1f) }
                        },
                ) {
                    drawIntoCanvas { canvas ->
                        val c = canvas.nativeCanvas
                        val iosMode = isIosGlass(model.settings.immersiveGlassColor)
                        val iosLight = iosMode && !backdropDark
                        val iosNight = iosMode && backdropDark
                        iosLightDraw = iosLight
                        iosNightDraw = iosNight
                        glass(
                            c,
                            model.settings.immersiveGlassColor,
                            model.settings.immersiveGlassTransparency,
                            height = navH.toFloat(),
                            width = navW.toFloat(),
                            cornerRadius = GlassOneThirdCardLayout.CORNER_RADIUS,
                            isDark = backdropDark,
                            cardLeftPx = navX,
                            cardTopPx = navY,
                            backdropBitmap = backdropBitmap,
                            backdropLeftPx = backdropLeftPx,
                            backdropWidthPx = backdropWidthPx,
                            backdropHeightPx = backdropHeightPx,
                            backdropScaleX = backdropScaleX,
                            backdropDxPx = backdropDxPx,
                        )
                        drawOneThirdCompactNavCard(
                            c = c,
                            model = model,
                            navigation = navigation,
                            arrivalFuel = arrivalFuel,
                            routeMarker = routeMarker,
                            routeMarkerHeight = routeMarkerHeight,
                            iosMode = iosMode,
                            iosLight = iosLight,
                            iosNight = iosNight,
                        )
                    }
                }
            }
            return@Box
        }
        if (ImmersiveGlassCardLayout.canFitNavigation(viewport.width, viewport.height)) {
            val left = ImmersiveGlassCardLayout.LEFT
            val top = ImmersiveGlassCardLayout.top()
            val width = with(density) { 550.toDp() }
            val height = with(density) { 300.toDp() }
            val compactCircle = !showMusicCard
            val speedX = GlassSpeedCardLayout.LEFT
            val speedY = GlassSpeedCardLayout.TOP
            val canFitSpeed = GlassSpeedCardLayout.canFit(viewport.width)
            val canFitMusic = showMusicCard && ImmersiveGlassCardLayout.canFit(viewport.width, viewport.height)
            if (isIosGlass(model.settings.immersiveGlassColor)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas { canvas ->
                        val c = canvas.nativeCanvas
                        drawHollowCardShadow(c, left.toFloat(), top.toFloat(), 550f, 300f, 38f, backdropDark)
                        if (canFitSpeed) {
                            val d = GlassSpeedCardLayout.DIAMETER.toFloat()
                            val h = if (compactCircle) d else GlassSpeedCardLayout.COMBINED_HEIGHT.toFloat()
                            drawHollowCardShadow(c, speedX.toFloat(), speedY.toFloat(), d, h, d / 2f, backdropDark)
                        }
                        if (canFitMusic) {
                            drawHollowCardShadow(
                                c,
                                left.toFloat(),
                                ImmersiveGlassCardLayout.musicTop().toFloat(),
                                550f,
                                ImmersiveGlassCardLayout.MUSIC_HEIGHT.toFloat(),
                                38f,
                                backdropDark,
                            )
                        }
                    }
                }
            }
            Canvas(
                Modifier
                    .offset { IntOffset(left, top) }
                    .size(width, height)
                    .semantics {
                    contentDescription = "导航信息，手机信号与电池电量"
                    model.immersiveRouteProgress?.let { progressBarRangeInfo = ProgressBarRangeInfo(it, 0f..1f) }
                }) {
                drawIntoCanvas { canvas ->
                    val c = canvas.nativeCanvas
                    val iosMode = isIosGlass(model.settings.immersiveGlassColor)
                    val iosLight = iosMode && !backdropDark
                    val iosNight = iosMode && backdropDark
                    iosLightDraw = iosLight
                    iosNightDraw = iosNight
                    glass(c, model.settings.immersiveGlassColor, model.settings.immersiveGlassTransparency,
                        isDark = backdropDark, cardLeftPx = left, cardTopPx = top,
                        backdropBitmap = backdropBitmap, backdropLeftPx = backdropLeftPx,
                        backdropWidthPx = backdropWidthPx, backdropHeightPx = backdropHeightPx,
                        backdropScaleX = backdropScaleX, backdropDxPx = backdropDxPx)
                    val active = model.navigation?.routeActive == true
                    if (!active) {
                        drawNavigationWaiting(c)
                    } else {
                        val batteryTextWidth = phoneStatusPaint(Paint.Align.LEFT, if (iosLight) IOS_DARK_INK else Color.WHITE)
                            .measureText(glassPhoneBatteryText(model.phonePowerLevel))
                        val infoMaxWidth = GlassPhoneStatusLayout.distanceMaxWidth(batteryTextWidth)
                        val infoLeft = ImmersiveGlassCardLayout.INSTRUCTION_LEFT
                        val infoRight = infoLeft + infoMaxWidth
                        val upperTop = 20f
                        val upperBottom = GlassLaneLayout.TOP - 8f
                        // 大转向箭头在左侧对称红框 [0..infoLeft] × [20..156] 内水平+垂直居中，左缘到箭头中心与箭头中心到路线首字等距
                        osnGlassManeuverIcon(model.navigation)?.let {
                            icons.drawCenteredInRect(
                                c,
                                it,
                                zoneLeft = 0f,
                                zoneTop = upperTop,
                                zoneRight = infoLeft,
                                zoneBottom = upperBottom,
                                tintColor = if (iosLight) IOS_DARK_INK else Color.WHITE,
                            )
                        }
                        // 右侧距离(350m) + 路名在右侧区域 [infoLeft..infoRight] × [20..156] 内水平+垂直居中
                        drawCenteredGuidanceBlock(
                            c = c,
                            distance = navigation.distance,
                            road = navigation.road,
                            zoneLeft = infoLeft,
                            zoneTop = upperTop,
                            zoneRight = infoRight,
                            zoneBottom = upperBottom,
                            iosLight = iosLight,
                            iosNight = iosNight,
                        )
                        drawLanes(c, glassLanes(model.navigation), icons, iosLight = iosLight, iosNight = iosNight)
                        val zeroFuelFraction = glassZeroFuelProgressFraction(
                            model.immersiveRouteProgress,
                            model.fuelRangeKm,
                            model.navigation?.routeMeters,
                        )
                        drawRouteProgress(
                            c,
                            model.immersiveRouteProgress,
                            routeMarker,
                            routeMarkerHeight,
                            zeroFuelFraction,
                            lowBeamOn = model.vehicleLowBeamOn == true,
                            highBeamOn = model.vehicleHighBeamOn == true,
                            iosLight = iosLight,
                            iosNight = iosNight,
                        )
                        drawRouteFooter(c, navigation, arrivalFuel, iosLight = iosLight, iosNight = iosNight)
                    }
                    drawPhoneStatus(c, model)
                }
            }
            if (canFitSpeed) {
                ImmersiveSpeedGearCard(
                    model.vehicleSpeedKph,
                    model.vehicleGear,
                    model.fuelPercent,
                    model.settings.immersiveGlassColor,
                    model.settings.immersiveGlassTransparency,
                    offsetX = speedX,
                    offsetY = speedY,
                    vehicleTiltDegrees = model.vehicleTiltDegrees,
                    backdropBitmap = backdropBitmap,
                    backdropLeftPx = backdropLeftPx,
                    backdropWidthPx = backdropWidthPx,
                    backdropHeightPx = backdropHeightPx,
                    backdropScaleX = backdropScaleX,
                    backdropDxPx = backdropDxPx,
                    forceDark = backdropDark,
                    simulationDebug = model.settings.capsuleSimulationDebug,
                    compactCircle = compactCircle,
                )
            }
            // The phone inset belongs to navigation even when the music card cannot fit.
            // Never scale or overlap the two card containers.
            if (!canFitMusic) return@Box
            val musicTop = ImmersiveGlassCardLayout.musicTop()
            val musicTitleText = music?.title?.takeIf { it.isNotBlank() } ?: "暂无音乐"
            val musicSubText = listOfNotNull(
                music?.artist?.takeIf(String::isNotBlank),
                music?.album?.takeIf(String::isNotBlank),
            ).joinToString(" / ")
            val needsMarquee = remember(musicTitleText, musicSubText) {
                cardTextPaint(29f).measureText(musicTitleText) > 360f ||
                    cardTextPaint(21f).measureText(musicSubText) > 360f
            }
            var musicMarqueeMs by remember(musicTitleText, musicSubText) { mutableStateOf(0L) }
            LaunchedEffect(needsMarquee, musicTitleText, musicSubText) {
                if (!needsMarquee) return@LaunchedEffect
                val startedAt = SystemClock.uptimeMillis()
                while (true) {
                    musicMarqueeMs = SystemClock.uptimeMillis() - startedAt
                    kotlinx.coroutines.delay(33L)
                }
            }
            Box(
                Modifier
                    .offset { IntOffset(left, musicTop) }
                    .size(width, with(density) { ImmersiveGlassCardLayout.MUSIC_HEIGHT.toDp() })
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas { canvas ->
                        val c = canvas.nativeCanvas
                        val iosMode = isIosGlass(model.settings.immersiveGlassColor)
                        val iosLight = iosMode && !backdropDark
                        val iosNight = iosMode && backdropDark
                        iosLightDraw = iosLight
                        iosNightDraw = iosNight
                        glass(c, model.settings.immersiveGlassColor, model.settings.immersiveGlassTransparency,
                            ImmersiveGlassCardLayout.MUSIC_HEIGHT.toFloat(), isDark = backdropDark,
                            cardLeftPx = left, cardTopPx = musicTop,
                            backdropBitmap = backdropBitmap, backdropLeftPx = backdropLeftPx,
                            backdropWidthPx = backdropWidthPx, backdropHeightPx = backdropHeightPx,
                            backdropScaleX = backdropScaleX, backdropDxPx = backdropDxPx)
                        val cover = RectF(
                            ImmersiveGlassCardLayout.COVER_LEFT, ImmersiveGlassCardLayout.COVER_TOP,
                            ImmersiveGlassCardLayout.COVER_LEFT + ImmersiveGlassCardLayout.COVER_SIZE,
                            ImmersiveGlassCardLayout.COVER_TOP + ImmersiveGlassCardLayout.COVER_SIZE,
                        )
                        val coverRadius = if (iosMode) 16f else 12f
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (iosLight) 0x16000000 else 0x30ffffff }
                        c.drawRoundRect(cover, coverRadius, coverRadius, p)
                        if (bitmap != null) {
                            val save = c.save()
                            c.clipPath(Path().apply { addRoundRect(cover, coverRadius, coverRadius, Path.Direction.CW) })
                            c.drawBitmap(bitmap, null, cover, p.apply { alpha = 255 })
                            c.restoreToCount(save)
                        } else drawMusicPlaceholder(c)
                        marqueeText(
                            c,
                            musicTitleText,
                            ImmersiveGlassCardLayout.MUSIC_TEXT_LEFT,
                            76f,
                            29f,
                            360f,
                            elapsedMs = musicMarqueeMs,
                            iosLight = iosLight,
                        )
                        marqueeText(
                            c,
                            musicSubText,
                            ImmersiveGlassCardLayout.MUSIC_TEXT_LEFT,
                            112f,
                            21f,
                            360f,
                            elapsedMs = musicMarqueeMs,
                            alpha = if (iosNight) 185 else 190,
                            iosLight = iosLight,
                        )
                        p.color = if (iosLight) 0x24000000 else 0x30ffffff
                        c.drawRoundRect(RectF(32f, ImmersiveGlassCardLayout.PROGRESS_TOP,
                            518f, ImmersiveGlassCardLayout.PROGRESS_BOTTOM), 3f, 3f, p)
                        val progress = if (music != null && music.durationMillis > 0)
                            (music.positionMillis.toDouble() / music.durationMillis).coerceIn(0.0, 1.0).toFloat() else 0f
                        val progressX = 32f + 486f * progress
                        p.color = if (iosLight) IOS_DARK_INK else Color.WHITE
                        c.drawRoundRect(RectF(32f, ImmersiveGlassCardLayout.PROGRESS_TOP,
                            progressX, ImmersiveGlassCardLayout.PROGRESS_BOTTOM), 3f, 3f, p)
                        if (iosMode) {
                            val cy = (ImmersiveGlassCardLayout.PROGRESS_TOP + ImmersiveGlassCardLayout.PROGRESS_BOTTOM) / 2f
                            val thumbShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = if (iosLight) 0x28000000 else 0x40ffffff
                            }
                            c.drawCircle(progressX.coerceIn(39f, 511f), cy, 9.5f, thumbShadow)
                            c.drawCircle(progressX.coerceIn(39f, 511f), cy, 6.2f, p)
                        }
                        p.color = if (iosLight) IOS_DARK_INK else Color.WHITE
                        val triangleY = ImmersiveGlassCardLayout.MEDIA_ICON_TOP + 13f
                        if (iosMode) {
                            p.pathEffect = CornerPathEffect(5.2f)
                            triangle(c, 123f, triangleY, false, p, halfW = 11.5f, halfH = 14f)
                            triangle(c, 143f, triangleY, false, p, halfW = 11.5f, halfH = 14f)
                            triangle(c, 405f, triangleY, true, p, halfW = 11.5f, halfH = 14f)
                            triangle(c, 425f, triangleY, true, p, halfW = 11.5f, halfH = 14f)
                            if (music?.isPlaying == true) {
                                p.pathEffect = null
                                c.drawRoundRect(RectF(262f, ImmersiveGlassCardLayout.MEDIA_ICON_TOP - 1f,
                                    271f, ImmersiveGlassCardLayout.MEDIA_ICON_BOTTOM + 1f), 4.5f, 4.5f, p)
                                c.drawRoundRect(RectF(279f, ImmersiveGlassCardLayout.MEDIA_ICON_TOP - 1f,
                                    288f, ImmersiveGlassCardLayout.MEDIA_ICON_BOTTOM + 1f), 4.5f, 4.5f, p)
                            } else {
                                triangle(c, 275f, triangleY, true, p, halfW = 13f, halfH = 15f)
                                p.pathEffect = null
                            }
                        } else {
                            p.pathEffect = null
                            triangle(c, 127f, triangleY, false, p); triangle(c, 143f, triangleY, false, p)
                            triangle(c, 407f, triangleY, true, p); triangle(c, 423f, triangleY, true, p)
                            if (music?.isPlaying == true) {
                                c.drawRoundRect(RectF(264f, ImmersiveGlassCardLayout.MEDIA_ICON_TOP,
                                    272f, ImmersiveGlassCardLayout.MEDIA_ICON_BOTTOM), 2f, 2f, p)
                                c.drawRoundRect(RectF(280f, ImmersiveGlassCardLayout.MEDIA_ICON_TOP,
                                    288f, ImmersiveGlassCardLayout.MEDIA_ICON_BOTTOM), 2f, 2f, p)
                            } else triangle(c, 275f, triangleY, true, p)
                        }
                    }
                }
                // Only explicit media buttons handle input; card backgrounds never send phone touches.
                listOf(
                    Triple(136, "上一首", actions::onImmersiveMediaPrevious),
                    Triple(275, if (music?.isPlaying == true) "暂停" else "播放", actions::onDockMediaToggle),
                    Triple(414, "下一首", actions::onDockMediaNext),
                ).forEach { (x, label, click) ->
                    Box(Modifier.offset { IntOffset(ImmersiveGlassCardLayout.mediaHitLeft(x),
                        ImmersiveGlassCardLayout.mediaHitTop()) }
                        .size(with(density) { ImmersiveGlassCardLayout.MEDIA_HIT_SIZE.toDp() },
                            with(density) { ImmersiveGlassCardLayout.MEDIA_HIT_SIZE.toDp() })
                        .semantics { contentDescription = label }
                        .clickable(enabled = music?.hasContent == true, onClick = click))
                }
            }
        }
    }
}

private const val MAX_FUEL_SLOSH_DEGREES = 11f

/**
 * High-pass baseline tracker for fuel capsule liquid slosh so static dashboard mounting
 * or steady road inclines adapt back to 0 degrees instead of pinning the liquid at an angle.
 */
internal class FuelDynamicTiltFilter(
    private val maxDegrees: Float = MAX_FUEL_SLOSH_DEGREES,
    private val adaptRate: Float = 0.08f,
    private val deadband: Float = 0.6f,
) {
    private var baseline = Float.NaN

    fun reset() {
        baseline = Float.NaN
    }

    fun update(rawDegrees: Float): Float {
        if (!rawDegrees.isFinite()) return 0f
        if (baseline.isNaN()) {
            baseline = rawDegrees
            return 0f
        }
        val delta = rawDegrees - baseline
        baseline += adaptRate * delta
        return if (kotlin.math.abs(delta) < deadband) 0f else delta.coerceIn(-maxDegrees, maxDegrees)
    }
}

@Composable
private fun rememberFuelTiltDegrees(
    active: Boolean,
    speedKmh: Int?,
    vehicleTiltDegrees: Float?,
): Float {
    val context = LocalContext.current
    var sensorTilt by remember { mutableFloatStateOf(0f) }
    var vehicleSloshTilt by remember { mutableFloatStateOf(0f) }
    var speedSloshTilt by remember { mutableFloatStateOf(0f) }
    var prevSpeed by remember(active) { mutableStateOf<Int?>(null) }
    var prevSpeedTimeMs by remember(active) { mutableStateOf(0L) }
    val vehicleFilter = remember(active) { FuelDynamicTiltFilter(maxDegrees = 10f, adaptRate = 0.25f) }

    DisposableEffect(context, active) {
        if (!active) {
            sensorTilt = 0f
            return@DisposableEffect onDispose {}
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        Log.i("ImmersiveFuelTilt", "sensor=${sensor?.name ?: "none"} type=${sensor?.type ?: -1}")
        if (manager == null || sensor == null) {
            sensorTilt = 0f
            return@DisposableEffect onDispose {}
        }
        var filtered = 0f
        var avgAz = Float.NaN
        val lateralFilter = FuelDynamicTiltFilter(maxDegrees = 9f, adaptRate = 0.08f)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val values = event.values
                if (values.size < 2) return
                val baseTilt = lateralFilter.update(fuelLiquidTiltDegrees(values[0], values[1]))
                val longitudinalTilt = if (sensor.type == Sensor.TYPE_ACCELEROMETER && values.size >= 3) {
                    val az = values[2]
                    if (avgAz.isNaN()) avgAz = az else avgAz += 0.06f * (az - avgAz)
                    val dz = az - avgAz
                    if (kotlin.math.abs(dz) < 0.35f) 0f else (-dz * 2.2f).coerceIn(-8f, 8f)
                } else {
                    0f
                }
                val raw = (baseTilt + longitudinalTilt).coerceIn(-MAX_FUEL_SLOSH_DEGREES, MAX_FUEL_SLOSH_DEGREES)
                filtered += 0.26f * (raw - filtered)
                sensorTilt = if (kotlin.math.abs(filtered) < 0.5f) 0f else filtered
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }

    LaunchedEffect(active, vehicleTiltDegrees) {
        if (!active || vehicleTiltDegrees == null) {
            vehicleSloshTilt = 0f
            return@LaunchedEffect
        }
        val impulse = vehicleFilter.update(vehicleTiltDegrees)
        vehicleSloshTilt = impulse
        if (impulse != 0f) {
            delay(520L)
            vehicleSloshTilt = 0f
        }
    }

    LaunchedEffect(active, speedKmh) {
        if (!active || speedKmh == null) {
            speedSloshTilt = 0f
            if (!active) {
                prevSpeed = null
                prevSpeedTimeMs = 0L
            }
            return@LaunchedEffect
        }
        val now = SystemClock.elapsedRealtime()
        val last = prevSpeed
        val lastTime = prevSpeedTimeMs
        prevSpeed = speedKmh
        prevSpeedTimeMs = now
        if (last != null && lastTime > 0L && speedKmh != last) {
            speedSloshTilt = fuelSpeedSloshDegrees(speedKmh - last, now - lastTime)
            delay(420L)
            speedSloshTilt = 0f
        }
    }

    val animatedTilt by animateFloatAsState(
        targetValue = (vehicleSloshTilt + sensorTilt + speedSloshTilt)
            .coerceIn(-MAX_FUEL_SLOSH_DEGREES, MAX_FUEL_SLOSH_DEGREES),
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 110f),
        label = "fuelTilt",
    )
    return animatedTilt
}

internal fun fuelSpeedSloshDegrees(deltaSpeedKmh: Int, elapsedMillis: Long): Float {
    if (deltaSpeedKmh == 0 || elapsedMillis <= 0L) return 0f
    val dtSec = elapsedMillis.coerceIn(80L, 1_500L) / 1_000f
    val accelKmhPerSec = deltaSpeedKmh / dtSec
    return (accelKmhPerSec * 0.65f).coerceIn(-9f, 9f)
}

internal fun fuelLiquidTiltDegrees(ax: Float, ay: Float): Float {
    if (kotlin.math.abs(ay) < 2.5f) return 0f
    val deg = Math.toDegrees(kotlin.math.atan2(-ax.toDouble(), ay.toDouble())).toFloat()
    return if (kotlin.math.abs(deg) < 1.5f) 0f else deg.coerceIn(-MAX_FUEL_SLOSH_DEGREES, MAX_FUEL_SLOSH_DEGREES)
}

internal fun speedBorderTrackPoint(
    size: Float,
    inset: Float,
    progress: Float,
    compactCircle: Boolean = false,
): Pair<Float, Float> {
    val t = progress.coerceIn(0f, 1f)
    val radius = (size / 2f - inset).coerceAtLeast(1f)
    if (compactCircle) {
        val angleRad = Math.PI + t * Math.PI
        val cx = size / 2f + (radius * kotlin.math.cos(angleRad)).toFloat()
        val cy = size / 2f + (radius * kotlin.math.sin(angleRad)).toFloat()
        return cx to cy
    }
    val straightLen = radius
    val arcLen = (Math.PI * radius).toFloat()
    val totalLen = straightLen * 2f + arcLen
    val d = t * totalLen
    return when {
        d <= straightLen -> inset to (size / 2f + straightLen - d)
        d <= straightLen + arcLen -> {
            val angleRad = Math.PI + ((d - straightLen) / arcLen) * Math.PI
            val cx = size / 2f + (radius * kotlin.math.cos(angleRad)).toFloat()
            val cy = size / 2f + (radius * kotlin.math.sin(angleRad)).toFloat()
            cx to cy
        }
        else -> {
            val down = d - (straightLen + arcLen)
            (size - inset) to (size / 2f + down)
        }
    }
}

private fun drawSpeedTopSweepGlow(
    c: Canvas,
    size: Float,
    speedKph: Float,
    iosMode: Boolean = false,
    iosLight: Boolean = false,
    cardH: Float = size * 2f,
    compactCircle: Boolean = false,
) {
    val progress = (speedKph / 160f).coerceIn(0f, 1f)
    if (progress <= 0.005f) return

    if (!iosMode) {
        // 非 iOS 风格：保持原版位置（inset = 2f）与三层粗细，改为连续 Path 消除高速时分段圆头互叠产生的“光珠”
        val inset = 2f
        val (hx, hy) = speedBorderTrackPoint(size, inset, progress, compactCircle = compactCircle)
        val trackPath = Path()
        val samples = 64
        for (i in 0..samples) {
            val t = progress * (i.toFloat() / samples)
            val (px, py) = speedBorderTrackPoint(size, inset, t, compactCircle = compactCircle)
            if (i == 0) trackPath.moveTo(px, py) else trackPath.lineTo(px, py)
        }
        val tailRadius = (progress * size * 1.4f).coerceIn(12f, size * 0.95f)
        val layers = arrayOf(
            8.5f to 55,
            4.6f to 125,
            2.0f to 250,
        )
        for ((strokeWidth, maxAlpha) in layers) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth
                shader = RadialGradient(
                    hx,
                    hy,
                    tailRadius,
                    intArrayOf(
                        Color.argb(maxAlpha, 255, 255, 255),
                        Color.argb((maxAlpha * 0.45f).toInt(), 255, 255, 255),
                        Color.argb((maxAlpha * 0.16f).toInt(), 255, 255, 255),
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            c.drawPath(trackPath, p)
        }
        val haloRadius = 11.5f
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        dotPaint.shader = RadialGradient(
            hx,
            hy,
            haloRadius,
            intArrayOf(
                Color.WHITE,
                Color.argb(175, 255, 255, 255),
                Color.argb(65, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
            ),
            floatArrayOf(0f, 0.28f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(hx, hy, haloRadius, dotPaint)
        dotPaint.shader = null
        dotPaint.color = Color.WHITE
        c.drawCircle(hx, hy, 2.2f, dotPaint)
        return
    }

    // iOS 风格：在外框与液态油量内胆之间留出的 10px 间隙中线（inset = 5f）运动，并严格裁剪在卡片内部
    val save = c.save()
    c.clipPath(Path().apply {
        addRoundRect(
            RectF(2.2f, 2.2f, size - 2.2f, cardH - 2.2f),
            size / 2f - 2.2f,
            size / 2f - 2.2f,
            Path.Direction.CW,
        )
    })
    val inset = 5f
    val traceR = if (iosLight) 0 else 255
    val traceG = if (iosLight) 122 else 255
    val traceB = 255

    val (hx, hy) = speedBorderTrackPoint(size, inset, progress, compactCircle = compactCircle)
    val trackPath = Path()
    val samples = 64
    for (i in 0..samples) {
        val t = progress * (i.toFloat() / samples)
        val (px, py) = speedBorderTrackPoint(size, inset, t, compactCircle = compactCircle)
        if (i == 0) trackPath.moveTo(px, py) else trackPath.lineTo(px, py)
    }

    // 尾巴长度与线宽按低速自适应收敛；外层粗模糊随距离向实时位置收拢，起点周边模糊减少，核心线条保持清晰可见
    val speedScale = (progress / 0.25f).coerceIn(0.32f, 1f)
    val tailRadius = (progress * size * 1.35f).coerceIn(10f, size * 0.88f)
    val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 16.0f * speedScale
        shader = RadialGradient(
            hx,
            hy,
            tailRadius * 0.45f,
            intArrayOf(
                Color.argb(if (iosLight) 95 else 115, traceR, traceG, traceB),
                Color.argb(if (iosLight) 22 else 28, traceR, traceG, traceB),
                Color.argb(0, traceR, traceG, traceB),
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    c.drawPath(trackPath, outerGlowPaint)

    val midGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 8.5f * (0.4f + 0.6f * speedScale)
        shader = RadialGradient(
            hx,
            hy,
            tailRadius * 0.65f,
            intArrayOf(
                Color.argb(if (iosLight) 175 else 195, traceR, traceG, traceB),
                Color.argb(if (iosLight) 55 else 65, traceR, traceG, traceB),
                Color.argb(if (iosLight) 10 else 14, traceR, traceG, traceB),
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    c.drawPath(trackPath, midGlowPaint)

    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.8f * (0.5f + 0.5f * speedScale)
        shader = RadialGradient(
            hx,
            hy,
            tailRadius,
            intArrayOf(
                Color.argb(if (iosLight) 245 else 255, traceR, traceG, traceB),
                Color.argb(if (iosLight) 165 else 180, traceR, traceG, traceB),
                Color.argb(if (iosLight) 105 else 120, traceR, traceG, traceB),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    c.drawPath(trackPath, corePaint)
    c.restoreToCount(save)

    // 实时车速位置：恢复原版饱满明亮的散射光晕（不裁剪，允许光芒超出玻璃球边界）
    val haloRadius = 13.5f
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    dotPaint.shader = RadialGradient(
        hx,
        hy,
        haloRadius,
        if (iosLight) {
            intArrayOf(
                Color.rgb(0, 122, 255),
                Color.argb(190, 0, 122, 255),
                Color.argb(85, 0, 122, 255),
                Color.argb(0, 0, 122, 255),
            )
        } else {
            intArrayOf(
                Color.WHITE,
                Color.argb(190, 255, 255, 255),
                Color.argb(85, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
            )
        },
        floatArrayOf(0f, 0.28f, 0.62f, 1f),
        Shader.TileMode.CLAMP,
    )
    c.drawCircle(hx, hy, haloRadius, dotPaint)
    dotPaint.shader = null
    dotPaint.color = if (iosLight) Color.rgb(0, 122, 255) else Color.WHITE
    c.drawCircle(hx, hy, 2.6f, dotPaint)
}

@Composable
private fun ImmersiveSpeedGearCard(
    speed: Int?,
    gear: String?,
    fuelPercent: Int?,
    rgb: Int,
    transparency: Int,
    offsetX: Int = GlassSpeedCardLayout.LEFT,
    offsetY: Int = GlassSpeedCardLayout.TOP,
    vehicleTiltDegrees: Float? = null,
    backdropBitmap: Bitmap? = null,
    backdropLeftPx: Int = 0,
    backdropWidthPx: Int = 0,
    backdropHeightPx: Int = 0,
    backdropScaleX: Float = 1f,
    backdropDxPx: Float = 0f,
    forceDark: Boolean = false,
    simulationDebug: Boolean = false,
    compactCircle: Boolean = false,
) {
    val isDarkTheme = CarTheme.isDark || forceDark
    val iosMode = isIosGlass(rgb)
    val iosLight = iosMode && !isDarkTheme
    val iosNight = iosMode && isDarkTheme
    val hasBaseLiquid = simulationDebug || (fuelPercent != null && fuelPercent in 1..100)
    var simTimeMs by remember(simulationDebug, iosMode, hasBaseLiquid) { mutableStateOf(0L) }
    LaunchedEffect(simulationDebug, iosMode, hasBaseLiquid) {
        if (!simulationDebug && !(iosMode && hasBaseLiquid)) return@LaunchedEffect
        val startedAt = SystemClock.uptimeMillis()
        while (true) {
            simTimeMs = SystemClock.uptimeMillis() - startedAt
            kotlinx.coroutines.delay(if (simulationDebug) 50L else 45L)
        }
    }
    val effectiveSpeed = if (!simulationDebug) {
        speed
    } else {
        val phaseMs = simTimeMs % 12_000L
        when {
            phaseMs < 1_500L -> 0
            phaseMs < 6_500L -> {
                val t = (phaseMs - 1_500L) / 5_000f
                (120f * (0.5f - 0.5f * kotlin.math.cos(Math.PI * t).toFloat())).toInt()
            }
            phaseMs < 10_500L -> {
                val t = (phaseMs - 6_500L) / 4_000f
                (120f * (0.5f + 0.5f * kotlin.math.cos(Math.PI * t).toFloat())).toInt()
            }
            else -> {
                val t = (phaseMs - 10_500L) / 1_500f
                (12f * kotlin.math.sin(Math.PI * t).toFloat()).toInt().coerceAtLeast(0)
            }
        }
    }
    val effectiveGear = if (!simulationDebug) {
        gear
    } else {
        val phaseMs = simTimeMs % 12_000L
        when {
            phaseMs < 1_000L -> "P"
            phaseMs < 1_500L -> "N"
            phaseMs < 4_500L -> "D"
            phaseMs < 7_500L -> "S"
            phaseMs < 10_500L -> "D"
            else -> "R"
        }
    }
    val effectiveFuelPercent = if (!simulationDebug) {
        fuelPercent
    } else {
        (55.0 + 37.0 * kotlin.math.sin(simTimeMs / 2400.0)).toInt().coerceIn(15, 95)
    }
    val effectiveTiltDegrees = if (!simulationDebug) {
        vehicleTiltDegrees
    } else {
        (kotlin.math.sin(simTimeMs / 460.0) * 7.5 + kotlin.math.cos(simTimeMs / 790.0) * 3.5).toFloat()
    }
    val value = effectiveSpeed?.toString() ?: "—"
    val hasLiquid = effectiveFuelPercent != null && effectiveFuelPercent in 1..100
    val fuelTiltDeg = rememberFuelTiltDegrees(
        active = hasLiquid,
        speedKmh = effectiveSpeed,
        vehicleTiltDegrees = effectiveTiltDegrees,
    )
    val animatedSpeed by animateFloatAsState(
        targetValue = (effectiveSpeed ?: 0).coerceIn(0, 160).toFloat(),
        animationSpec = tween(durationMillis = 280),
        label = "speedSweep",
    )
    val cardHeightPx = if (compactCircle) GlassSpeedCardLayout.DIAMETER else GlassSpeedCardLayout.COMBINED_HEIGHT
    val cardWidth = with(LocalDensity.current) { GlassSpeedCardLayout.DIAMETER.toDp() }
    val cardHeight = with(LocalDensity.current) { cardHeightPx.toDp() }
    val paint = remember(iosLight) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (iosLight) IOS_DARK_INK else Color.WHITE
            textSize = GlassSpeedCardLayout.NUMBER_TEXT_SIZE
            typeface = cardTypeface()
        }
    }
    val numberInk = remember(value, paint) {
        Rect().also { paint.getTextBounds(value, 0, value.length, it) }
    }
    val unitGlyphs = remember(paint) {
        val unit = "km/h"
        val path = Path()
        paint.getTextPath(unit, 0, unit.length, 0f, 0f, path)
        val ink = RectF()
        path.computeBounds(ink, true)
        val left = GlassSpeedCardLayout.UNIT_LEFT
        val top = GlassSpeedCardLayout.UNIT_TOP
        val target = RectF(left, top, left + GlassSpeedCardLayout.UNIT_WIDTH, top + GlassSpeedCardLayout.UNIT_HEIGHT)
        path.transform(Matrix().apply { setRectToRect(ink, target, Matrix.ScaleToFit.FILL) })
        path
    }
    val capsulePath = remember(iosMode, compactCircle) {
        val size = GlassSpeedCardLayout.DIAMETER.toFloat()
        val cardH = cardHeightPx.toFloat()
        val inset = if (iosMode) 10f else 1f
        val radius = size / 2f - inset
        Path().apply {
            addRoundRect(RectF(inset, inset, size - inset, cardH - inset), radius, radius, Path.Direction.CW)
        }
    }
    Canvas(
        Modifier
            .offset { IntOffset(offsetX, offsetY) }
            .size(cardWidth, cardHeight)
            .semantics { contentDescription = if (compactCircle) {
                effectiveGear?.let { "档位 $it" } ?: "档位不可用"
            } else {
                listOfNotNull(
                    effectiveSpeed?.let { "车速 $it 公里每小时" }, effectiveGear?.let { "档位 $it" },
                ).joinToString("，").ifBlank { "车速和档位不可用" }
            } }) {
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            val size = GlassSpeedCardLayout.DIAMETER.toFloat()
            val cardH = cardHeightPx.toFloat()
            val cornerRadius = size / 2f
            // 1. 先画实时模糊地图底图 + 毛玻璃底板
            if (iosMode) {
                drawBlurredBackdrop(
                    c = c,
                    cardLeftPx = offsetX,
                    cardTopPx = offsetY,
                    width = size,
                    height = cardH,
                    cornerRadius = cornerRadius,
                    backdropBitmap = backdropBitmap,
                    backdropLeftPx = backdropLeftPx,
                    backdropWidthPx = backdropWidthPx,
                    backdropHeightPx = backdropHeightPx,
                    backdropScaleX = backdropScaleX,
                    backdropDxPx = backdropDxPx,
                    transparency = transparency,
                )
            }
            glassFill(c, rgb, transparency, height = cardH, width = size, cornerRadius = cornerRadius, isDark = isDarkTheme)
            // 2. 在胶囊内胆圆角裁剪内叠画半透明液态油量（iOS 模式下内缩 10px 隔开外框，与渲染图一致）
            val fuelInset = if (iosMode) 10f else 0f
            val fuelBottom = cardH - fuelInset
            val fuelSpanH = (cardH - fuelInset * 2f).coerceAtLeast(1f)
            val fuelFraction = effectiveFuelPercent?.takeIf { it in 0..100 }?.let { it / 100f }
            if (fuelFraction != null && fuelFraction > 0f) {
                val fillHeight = fuelSpanH * fuelFraction
                val liquidTop = fuelBottom - fillHeight
                c.save()
                c.clipPath(capsulePath)
                if (fuelTiltDeg != 0f) {
                    c.rotate(fuelTiltDeg, size / 2f, liquidTop)
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, liquidTop, 0f, fuelBottom,
                        Color.argb(104, 255, 192, 114),
                        Color.argb(148, 255, 134, 62),
                        Shader.TileMode.CLAMP,
                    )
                }
                if (iosMode && fuelFraction < 1f) {
                    // 左右双月均随车辆惯性倾角与连续液面相位反相荡漾（静止时柔和微澜，加减速/转弯及调试时大幅交错起伏）
                    val tiltFactor = (fuelTiltDeg / MAX_FUEL_SLOSH_DEGREES).coerceIn(-1f, 1f)
                    val motionBoost = if (simulationDebug) 1f else (0.35f + 0.65f * kotlin.math.abs(tiltFactor))
                    val wavePhase = (kotlin.math.sin(simTimeMs / 680.0).toFloat() * motionBoost + tiltFactor * 0.6f).coerceIn(-1.2f, 1.2f)
                    val leftWall = fuelInset
                    val rightWall = size - fuelInset
                    val innerW = (rightWall - leftWall).coerceAtLeast(1f)
                    val xMid = leftWall + innerW * (0.52f + wavePhase * 0.08f)
                    val backArchL = (12.5f - wavePhase * 4.5f).coerceAtLeast(3.5f)
                    val backArchR = (10.5f + wavePhase * 4.5f).coerceAtLeast(3.5f)
                    val frontDipL = (9.5f + wavePhase * 4.0f).coerceAtLeast(2.0f)
                    val frontRiseR = (2.5f - wavePhase * 3.5f).coerceIn(-5.5f, 6.5f)

                    // 1. 后层背浪：对齐内胆左右壁 (leftWall..rightWall)，左高右低双拱形成参考图同款 3D 扭转水面顶面
                    val backWavePath = Path().apply {
                        moveTo(-size, liquidTop - 1.5f)
                        lineTo(leftWall, liquidTop - 1.5f)
                        cubicTo(
                            leftWall + innerW * 0.14f, liquidTop - backArchL,
                            leftWall + innerW * 0.38f, liquidTop - backArchL * 0.92f,
                            xMid, liquidTop - 1.0f,
                        )
                        cubicTo(
                            leftWall + innerW * 0.70f, liquidTop - backArchR,
                            leftWall + innerW * 0.88f, liquidTop - backArchR * 0.88f,
                            rightWall, liquidTop - 1.8f,
                        )
                        lineTo(size * 2f, liquidTop - 1.8f)
                        lineTo(size * 2f, cardH + size)
                        lineTo(-size, cardH + size)
                        close()
                    }
                    val backPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            leftWall, liquidTop - backArchL, rightWall, liquidTop,
                            intArrayOf(
                                Color.argb(215, 152, 114, 84),
                                Color.argb(210, 174, 134, 100),
                                Color.argb(215, 206, 168, 132),
                            ),
                            floatArrayOf(0f, 0.55f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    c.drawPath(backWavePath, backPaint)

                    // 2. 前层主液面：左半深碗弧、右半平缓微拱（在下方留出右侧小新月形顶面），与参考图完全一致
                    val frontWavePath = Path().apply {
                        moveTo(-size, liquidTop - 1.0f)
                        lineTo(leftWall, liquidTop - 1.0f)
                        cubicTo(
                            leftWall + innerW * 0.14f, liquidTop + frontDipL,
                            leftWall + innerW * 0.40f, liquidTop + frontDipL * 0.90f,
                            xMid, liquidTop - 1.0f,
                        )
                        cubicTo(
                            leftWall + innerW * 0.70f, liquidTop - frontRiseR,
                            leftWall + innerW * 0.88f, liquidTop - frontRiseR * 0.85f,
                            rightWall, liquidTop - 1.5f,
                        )
                        lineTo(size * 2f, liquidTop - 1.5f)
                        lineTo(size * 2f, cardH + size)
                        lineTo(-size, cardH + size)
                        close()
                    }
                    val glowCx = size * 0.52f
                    val glowCy = fuelBottom - fillHeight * 0.38f
                    val glowRadius = maxOf(innerW * 0.72f, fillHeight * 0.85f).coerceAtLeast(1f)
                    val frontBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            glowCx, glowCy, glowRadius,
                            intArrayOf(
                                Color.argb(232, 240, 186, 140),
                                Color.argb(232, 232, 162, 106),
                                Color.argb(232, 212, 134, 78),
                            ),
                            floatArrayOf(0f, 0.56f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    c.drawPath(frontWavePath, frontBodyPaint)

                    // 3. 底部渐浓暖橙 + 内胆底壁玻璃亮边反光（还原参考图最底部细润高光与饱满暖橙）
                    val bottomWarmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, liquidTop, 0f, fuelBottom,
                            intArrayOf(
                                Color.argb(0, 255, 224, 190),
                                Color.argb(38, 235, 134, 62),
                                Color.argb(58, 255, 216, 174),
                            ),
                            floatArrayOf(0f, 0.76f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    c.drawPath(frontWavePath, bottomWarmPaint)

                    // 4. 液面交界顶缘浅米白柔光弧线
                    val rimPath = Path().apply {
                        moveTo(-size, liquidTop - 1.0f)
                        lineTo(leftWall, liquidTop - 1.0f)
                        cubicTo(
                            leftWall + innerW * 0.14f, liquidTop + frontDipL,
                            leftWall + innerW * 0.40f, liquidTop + frontDipL * 0.90f,
                            xMid, liquidTop - 1.0f,
                        )
                        cubicTo(
                            leftWall + innerW * 0.70f, liquidTop - frontRiseR,
                            leftWall + innerW * 0.88f, liquidTop - frontRiseR * 0.85f,
                            rightWall, liquidTop - 1.5f,
                        )
                        lineTo(size * 2f, liquidTop - 1.5f)
                    }
                    val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.6f
                        color = Color.argb(195, 252, 234, 210)
                    }
                    c.drawPath(rimPath, rimPaint)
                } else {
                    c.drawRect(-size, liquidTop, size * 2f, cardH + size, fillPaint)
                    if (fuelFraction < 1f) {
                        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.argb(68, 255, 224, 168)
                        }
                        val cosTilt = kotlin.math.cos(Math.toRadians(fuelTiltDeg.toDouble())).toFloat().coerceAtLeast(0.5f)
                        val halfSpan = (size / 2f) / cosTilt
                        val cx = size / 2f
                        c.drawOval(RectF(cx - halfSpan, liquidTop - 6f, cx + halfSpan, liquidTop + 6f), highlightPaint)
                    }
                }
                c.restore()
            }
            // 3. 再画胶囊描边与上半圆扫光白光，最后绘制车速与档位文字
            glassBorder(c, height = cardH, width = size, cornerRadius = cornerRadius, iosLight = iosLight, iosNight = iosNight, compactHighlight = true)
            drawSpeedTopSweepGlow(c, size, animatedSpeed, iosMode = iosMode, iosLight = iosLight, cardH = cardH, compactCircle = compactCircle)
            if (!compactCircle) {
                val numberX = GlassSpeedCardLayout.numberLeft(numberInk.left, numberInk.right)
                val baseline = GlassSpeedCardLayout.NUMBER_CENTER_Y - (numberInk.top + numberInk.bottom) / 2f
                c.drawText(value, numberX, baseline, paint)
                c.drawPath(unitGlyphs, paint)
            }
            val label = effectiveGear ?: "—"
            val gearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (iosLight) IOS_DARK_INK else Color.WHITE
                textSize = GlassSpeedCardLayout.GEAR_NUMBER_TEXT_SIZE
                typeface = cardTypeface()
                textAlign = Paint.Align.CENTER
            }
            val ink = Rect()
            gearPaint.getTextBounds(label, 0, label.length, ink)
            val gearCenterY = if (compactCircle) size / 2f else GlassSpeedCardLayout.GEAR_CENTER_Y
            val gearBaseline = gearCenterY - (ink.top + ink.bottom) / 2f
            c.drawText(label, size / 2f, gearBaseline, gearPaint)
        }
    }
}

private fun drawRouteProgress(
    canvas: Canvas,
    fraction: Float?,
    marker: Bitmap?,
    markerHeight: Float,
    zeroFuelFraction: Float? = null,
    lowBeamOn: Boolean = false,
    highBeamOn: Boolean = false,
    iosLight: Boolean = false,
    iosNight: Boolean = false,
    left: Float = ImmersiveGlassCardLayout.ROUTE_PROGRESS_LEFT,
    right: Float = ImmersiveGlassCardLayout.ROUTE_PROGRESS_RIGHT,
    centerY: Float = ImmersiveGlassCardLayout.ROUTE_PROGRESS_CENTER_Y,
) {
    val radius = ImmersiveGlassCardLayout.ROUTE_PROGRESS_HEIGHT / 2f
    val traveledColor = if (iosLight) 0x22000000 else 0x30ffffff
    val remainingColor = when {
        iosLight -> IOS_BLUE
        iosNight -> IOS_NIGHT_BLUE
        else -> 0xff165dff.toInt()
    }
    val shortageRed = 0xffff5252.toInt()
    val traveled = (fraction ?: 0f).coerceIn(0f, 1f)
    val zeroFuel = zeroFuelFraction?.coerceIn(traveled, 1f)?.takeIf { it < 1f }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        when {
            fraction == null && zeroFuel == null -> color = traveledColor
            fraction != null && fraction >= 1f -> color = traveledColor
            zeroFuel != null -> shader = LinearGradient(
                left, centerY, right, centerY,
                intArrayOf(traveledColor, traveledColor, remainingColor, remainingColor, shortageRed, shortageRed),
                floatArrayOf(0f, traveled, traveled, zeroFuel, zeroFuel, 1f),
                Shader.TileMode.CLAMP,
            )
            fraction != null && fraction <= 0f -> color = remainingColor
            else -> shader = LinearGradient(
                left, centerY, right, centerY,
                intArrayOf(traveledColor, traveledColor, remainingColor, remainingColor),
                floatArrayOf(0f, traveled, traveled, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }
    canvas.drawRoundRect(left, centerY - radius, right, centerY + radius, radius, radius, paint)
    // 0 公里（油量耗尽）位置仅用红点标注，不加文字，避免侵占上方车道显示区域。
    if (zeroFuel != null) {
        val zeroX = left + (right - left) * zeroFuel
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        dotPaint.color = 0xd0182028.toInt()
        canvas.drawCircle(zeroX, centerY, 7.5f, dotPaint)
        dotPaint.color = shortageRed
        canvas.drawCircle(zeroX, centerY, 5.5f, dotPaint)
    }
    if (fraction != null && marker != null) {
        val end = left + (right - left) * fraction
        val aspectRatio = marker.width.toFloat() / marker.height
        val halfHeight = markerHeight / 2f
        val halfWidth = markerHeight * aspectRatio / 2f
        val bounds = GlassRouteMarkerBounds(
            left = end - halfWidth,
            top = centerY - halfHeight,
            right = end + halfWidth,
            bottom = centerY + halfHeight,
        )
        val carWidth = bounds.right - bounds.left
        val noseX = bounds.right - 2.5f
        val beamAlphaScale = if (lowBeamOn && highBeamOn) 0.78f else 1f
        if (lowBeamOn) {
            drawHeadlightLowBeam(canvas, noseX - 1f, centerY, carWidth * 1.16f, beamAlphaScale)
        }
        if (highBeamOn) {
            val highLen = (carWidth * 4.125f).coerceAtMost((right - noseX + 2f).coerceAtLeast(20f))
            drawHeadlightHighBeam(canvas, noseX - 1f, centerY, highLen, beamAlphaScale)
        }
        // 车模底部四周柔和悬浮阴影，拉开与进度条的前后立体层次
        val shadowCx = (bounds.left + bounds.right) / 2f + 1.0f
        val shadowCy = (bounds.top + bounds.bottom) / 2f + 2.2f
        val shadowRx = (carWidth * 0.68f).coerceAtLeast(10f)
        val shadowRy = ((bounds.bottom - bounds.top) * 0.62f).coerceAtLeast(6f)
        val shadowSave = canvas.save()
        canvas.translate(shadowCx, shadowCy)
        canvas.scale(1f, shadowRy / shadowRx)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                0f, 0f, shadowRx,
                intArrayOf(Color.argb(145, 0, 0, 0), Color.argb(72, 0, 0, 0), Color.argb(0, 0, 0, 0)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(0f, 0f, shadowRx, shadowPaint)
        canvas.restoreToCount(shadowSave)

        paint.shader = null
        paint.alpha = 255
        paint.isFilterBitmap = true
        val carRect = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
        canvas.drawBitmap(marker, null, carRect, paint)

        // 车顶微弱环境高光，增强立体漆面光泽感
        val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                carRect.left, carRect.top, carRect.left, carRect.centerY(),
                Color.argb(56, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(
            RectF(carRect.left + carWidth * 0.14f, carRect.top + 1.2f, carRect.right - carWidth * 0.14f, carRect.centerY()),
            4f, 4f, glossPaint,
        )
    }
}

private fun drawHeadlightLowBeam(canvas: Canvas, startX: Float, centerY: Float, length: Float, alphaScale: Float = 1f) {
    val startHalf = 4.5f
    val endHalf = 14.0f
    val maxAlpha = 110f * alphaScale
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val layers = arrayOf(4.0f to (maxAlpha * 0.25f).toInt(), 2.0f to (maxAlpha * 0.45f).toInt(), 0f to (maxAlpha * 0.70f).toInt())
    for ((expand, alpha) in layers) {
        val path = Path().apply {
            moveTo(startX, centerY - (startHalf + expand * 0.35f))
            lineTo(startX + length, centerY - (endHalf + expand))
            lineTo(startX + length, centerY + (endHalf + expand))
            lineTo(startX, centerY + (startHalf + expand * 0.35f))
            close()
        }
        paint.shader = LinearGradient(
            startX, centerY, startX + length, centerY,
            intArrayOf(
                Color.argb(alpha, 232, 244, 255),
                Color.argb((alpha * 0.65f).toInt(), 232, 244, 255),
                Color.argb(0, 232, 244, 255),
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
    }
}

private fun drawHeadlightHighBeam(canvas: Canvas, startX: Float, centerY: Float, length: Float, alphaScale: Float = 1f) {
    val halfHeight = 5.0f
    val maxAlpha = 105f * alphaScale
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val layers = arrayOf(4.5f to (maxAlpha * 0.22f).toInt(), 2.0f to (maxAlpha * 0.42f).toInt(), 0f to (maxAlpha * 0.68f).toInt())
    for ((expand, alpha) in layers) {
        val hh = halfHeight + expand
        paint.shader = LinearGradient(
            startX, centerY, startX + length, centerY,
            intArrayOf(
                Color.argb(alpha, 234, 245, 255),
                Color.argb((alpha * 0.62f).toInt(), 234, 245, 255),
                Color.argb(0, 234, 245, 255),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(startX, centerY - hh, startX + length, centerY + hh, paint)
    }
}

/** Read-only phone telemetry: no local battery/radio fallback and no click surface. */
private fun drawPhoneStatus(c: Canvas, model: CarUiModel, isDarkTheme: Boolean = iosNightDraw) {
    val iosMode = isIosGlass(model.settings.immersiveGlassColor)
    val iosLight = iosMode && !isDarkTheme
    val iosNight = iosMode && isDarkTheme
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val signalSave = c.save()
    c.translate(GlassPhoneStatusLayout.SIGNAL_LEFT, GlassPhoneStatusLayout.SIGNAL_TOP)
    c.scale(GlassPhoneStatusLayout.SIGNAL_SCALE, GlassPhoneStatusLayout.SIGNAL_SCALE)
    val signalRadius = if (iosMode) GlassPhoneStatusLayout.SIGNAL_BAR_WIDTH / 2f else 3f
    glassPhoneSignalBars(model.phoneSignalStrength).forEachIndexed { index, active ->
        paint.color = when {
            active && iosLight -> IOS_DARK_INK
            active -> Color.WHITE
            iosLight -> 0xffc7c7cc.toInt()
            iosNight -> 0x55ebebf5.toInt()
            else -> 0xff666666.toInt()
        }
        val x = index * GlassPhoneStatusLayout.SIGNAL_STEP
        val height = 10f + index * 8f
        val bottom = GlassPhoneStatusLayout.SIGNAL_BOTTOM
        c.drawRoundRect(RectF(x, bottom - height,
            x + GlassPhoneStatusLayout.SIGNAL_BAR_WIDTH, bottom), signalRadius, signalRadius, paint)
    }
    c.restoreToCount(signalSave)
    val batteryText = glassPhoneBatteryText(model.phonePowerLevel)
    val batteryColor = when {
        glassPhoneBatteryFill(model.phonePowerLevel) == null -> if (iosLight) 0xff8e8e93.toInt() else 0xff888888.toInt()
        iosLight && model.phoneChargingState != 1 && (model.phonePowerLevel ?: 100) >= 20 -> IOS_DARK_INK
        else -> glassPhonePowerColor(model.phonePowerLevel, model.phoneChargingState)
    }
    val batterySave = c.save()
    c.translate(GlassPhoneStatusLayout.batteryLeft(), GlassPhoneStatusLayout.BATTERY_CENTER_Y)
    c.scale(GlassPhoneStatusLayout.BATTERY_SCALE, GlassPhoneStatusLayout.BATTERY_SCALE)
    drawPhoneBattery(c, model.phonePowerLevel, model.phoneChargingState, 0f, iosMode = iosMode, iosLight = iosLight)
    c.restoreToCount(batterySave)
    // Draw the percentage in its own row. Align the visible glyph's right/bottom, not its advance.
    val percentage = phoneStatusPaint(Paint.Align.LEFT, batteryColor).apply {
        textSize *= GlassPhoneStatusLayout.BATTERY_SCALE
    }
    val ink = Rect()
    percentage.getTextBounds(batteryText, 0, batteryText.length, ink)
    c.drawText(batteryText, GlassPhoneStatusLayout.percentageTextLeft(ink.right),
        GlassPhoneStatusLayout.PERCENT_INK_BOTTOM - ink.bottom, percentage)
}

private fun drawPhoneBattery(
    c: Canvas,
    level: Int?,
    chargingState: Int?,
    left: Float,
    iosMode: Boolean = false,
    iosLight: Boolean = false,
) {
    val fill = glassPhoneBatteryFill(level)
    val color = when {
        fill == null -> if (iosLight) 0xff8e8e93.toInt() else 0xff888888.toInt()
        iosLight && chargingState != 1 && (level ?: 100) >= 20 -> IOS_DARK_INK
        else -> glassPhonePowerColor(level, chargingState)
    }
    val right = left + GlassPhoneStatusLayout.BATTERY_WIDTH
    val top = GlassPhoneStatusLayout.CENTER_Y - GlassPhoneStatusLayout.BATTERY_HEIGHT / 2f
    val bottom = top + GlassPhoneStatusLayout.BATTERY_HEIGHT
    val outerRadius = if (iosMode) 9f else 5f
    val innerRadius = if (iosMode) 4.5f else 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    c.drawRoundRect(RectF(left, top, right, bottom), outerRadius, outerRadius, paint)
    paint.style = Paint.Style.FILL
    c.drawRoundRect(RectF(right + 1.5f, top + 9f, right + 6f, bottom - 9f), 2.5f, 2.5f, paint)
    if (fill != null && fill > 0f) {
        c.drawRoundRect(RectF(left + 4f, top + 4f,
            left + 4f + (GlassPhoneStatusLayout.BATTERY_WIDTH - 8f) * fill, bottom - 4f), innerRadius, innerRadius, paint)
    }
    if (chargingState == 1) {
        // Charging is an icon, not another text label. Dark outline keeps it
        // readable on a partially filled battery and translucent backgrounds.
        val x = (left + right) / 2f
        val y = GlassPhoneStatusLayout.CENTER_Y
        val s = 1.3f
        val bolt = Path().apply {
            moveTo(x + 3f * s, y - 10f * s); lineTo(x - 6f * s, y + 1f * s)
            lineTo(x, y + 1f * s); lineTo(x - 3f * s, y + 10f * s)
            lineTo(x + 6f * s, y - 1f * s); lineTo(x, y - 1f * s); close()
        }
        paint.color = 0xff20252b.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(bolt, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawPath(bolt, paint)
    }
}

private var iosLightDraw: Boolean = false
private var iosNightDraw: Boolean = false

/** Empty state has no stale guidance, status labels, separators or placeholder values. */
private fun drawNavigationWaiting(c: Canvas) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (iosLightDraw) IOS_DARK_INK else Color.WHITE
        textSize = 29f
        typeface = cardTypeface()
        textAlign = Paint.Align.CENTER
    }
    val metrics = p.fontMetrics
    val baseline = 150f - (metrics.ascent + metrics.descent) / 2f
    c.drawText("等待导航信息", 275f, baseline, p)
}

private fun drawMusicPlaceholder(c: Canvas) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (iosLightDraw) IOS_DARK_INK else Color.WHITE
        textSize = 46f
        typeface = cardTypeface()
    }
    val ink = Rect()
    paint.getTextBounds("♪", 0, 1, ink)
    c.drawText("♪", ImmersiveGlassCardLayout.coverPlaceholderLeft(ink.left, ink.right), 101f, paint)
}

private fun phoneStatusPaint(align: Paint.Align, textColor: Int) =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textSize = GlassPhoneStatusLayout.VALUE_TEXT_SIZE
        typeface = cardTypeface()
        textAlign = align
    }

private object CardTypeface {
    @Volatile private var cached: Typeface? = null

    fun install(context: Context): Typeface = cached ?: synchronized(this) {
        cached ?: context.resources.getFont(R.font.lynkco_display_medium).also { cached = it }
    }

    fun current(): Typeface = cached ?: Typeface.DEFAULT
}

private fun cardTypeface(): Typeface = CardTypeface.current()

private fun fuelStatusColors(
    isNegative: Boolean,
    isLow: Boolean,
    iosLight: Boolean,
): Triple<Int, Int, Int> = when {
    isNegative -> if (iosLight) Triple(0xffdc2626.toInt(), 0x1adc2626.toInt(), 0x55dc2626.toInt())
        else Triple(0xffff5252.toInt(), 0x38ff5252.toInt(), 0x88ff5252.toInt())
    isLow -> if (iosLight) Triple(0xffd97706.toInt(), 0x1ad97706.toInt(), 0x55d97706.toInt())
        else Triple(0xffffb74d.toInt(), 0x33ffa726.toInt(), 0x88ffa726.toInt())
    else -> if (iosLight) Triple(0xff1b8a3e.toInt(), 0x181b8a3e.toInt(), 0x4d1b8a3e.toInt())
        else Triple(0xffb9f6ca.toInt(), 0x264cdb78.toInt(), 0x664cdb78.toInt())
}

private fun drawOneThirdCompactNavCard(
    c: Canvas,
    model: CarUiModel,
    navigation: GlassNavigationText,
    arrivalFuel: GlassArrivalFuel?,
    routeMarker: Bitmap?,
    routeMarkerHeight: Float,
    iosMode: Boolean,
    iosLight: Boolean,
    iosNight: Boolean,
) {
    val pLeft = GlassOneThirdCardLayout.PROGRESS_LEFT
    val pRight = GlassOneThirdCardLayout.PROGRESS_RIGHT
    val topCenterY = GlassOneThirdCardLayout.TOP_ROW_CENTER_Y

    // 左上角：手机电池图标 + 百分比
    val batteryScale = 0.68f
    val batterySave = c.save()
    c.translate(pLeft, topCenterY)
    c.scale(batteryScale, batteryScale)
    drawPhoneBattery(c, model.phonePowerLevel, model.phoneChargingState, 0f, iosMode = iosMode, iosLight = iosLight)
    c.restoreToCount(batterySave)

    val batteryText = glassPhoneBatteryText(model.phonePowerLevel)
    val batteryColor = when {
        glassPhoneBatteryFill(model.phonePowerLevel) == null -> if (iosLight) 0xff8e8e93.toInt() else 0xff888888.toInt()
        iosLight && model.phoneChargingState != 1 && (model.phonePowerLevel ?: 100) >= 20 -> IOS_DARK_INK
        else -> glassPhonePowerColor(model.phonePowerLevel, model.phoneChargingState)
    }
    val pctPaint = cardTextPaint(22f, iosLight = iosLight).apply { color = batteryColor }
    val pctInk = Rect()
    pctPaint.getTextBounds(batteryText, 0, batteryText.length, pctInk)
    val batteryWidth = (GlassPhoneStatusLayout.BATTERY_WIDTH + GlassPhoneStatusLayout.BATTERY_TERMINAL_EXTENT) * batteryScale
    c.drawText(
        batteryText,
        pLeft + batteryWidth + 7f,
        topCenterY - (pctInk.top + pctInk.bottom) / 2f,
        pctPaint,
    )

    // 右上角：油量胶囊（油量图标 + 百分比，随油量变色）
    val fuelPercent = model.fuelPercent?.takeIf { it in 0..100 }
    val fuelBadgeText = fuelPercent?.let { "$it%" } ?: "—%"
    val (fuelAccent, fuelBg, fuelBorder) = if (fuelPercent == null) {
        if (iosLight) Triple(0xff6b7280.toInt(), 0x186b7280.toInt(), 0x446b7280.toInt())
        else Triple(0xffcbd5e1.toInt(), 0x22cbd5e1.toInt(), 0x55cbd5e1.toInt())
    } else {
        fuelStatusColors(isNegative = fuelPercent <= 10, isLow = fuelPercent <= 25, iosLight = iosLight)
    }
    val fuelTextPaint = cardTextPaint(22f, iosLight = iosLight).apply { color = fuelAccent }
    val fuelTextWidth = fuelTextPaint.measureText(fuelBadgeText)
    val fuelIconSize = 24f
    val fuelIconGap = 6f
    val fuelPadH = 12f
    val fuelBadgeWidth = fuelPadH + fuelIconSize + fuelIconGap + fuelTextWidth + fuelPadH
    val fuelBadgeHeight = 30f
    val fuelBadgeLeft = pRight - fuelBadgeWidth
    val fuelBadgeRect = RectF(fuelBadgeLeft, topCenterY - fuelBadgeHeight / 2f, pRight, topCenterY + fuelBadgeHeight / 2f)
    val fuelBadgeRadius = fuelBadgeHeight / 2f
    val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fuelBg
        style = Paint.Style.FILL
    }
    c.drawRoundRect(fuelBadgeRect, fuelBadgeRadius, fuelBadgeRadius, boxPaint)
    boxPaint.color = fuelBorder
    boxPaint.style = Paint.Style.STROKE
    boxPaint.strokeWidth = 1.1f
    c.drawRoundRect(fuelBadgeRect, fuelBadgeRadius, fuelBadgeRadius, boxPaint)
    drawFuelPumpIcon(c, fuelBadgeLeft + fuelPadH, fuelBadgeRect.centerY() - fuelIconSize / 2f, fuelIconSize, fuelAccent)
    val fuelInk = Rect()
    fuelTextPaint.getTextBounds(fuelBadgeText, 0, fuelBadgeText.length, fuelInk)
    c.drawText(
        fuelBadgeText,
        fuelBadgeLeft + fuelPadH + fuelIconSize + fuelIconGap,
        topCenterY - (fuelInk.top + fuelInk.bottom) / 2f,
        fuelTextPaint,
    )

    // 垂直中心线：进度条 + 车模 + 灯光 + 油量用完标记点
    val active = model.navigation?.routeActive == true
    val zeroFuelFraction = if (active) {
        glassZeroFuelProgressFraction(
            model.immersiveRouteProgress,
            model.fuelRangeKm,
            model.navigation?.routeMeters,
        )
    } else null
    drawRouteProgress(
        c,
        if (active) model.immersiveRouteProgress else null,
        routeMarker,
        routeMarkerHeight,
        zeroFuelFraction,
        lowBeamOn = model.vehicleLowBeamOn == true,
        highBeamOn = model.vehicleHighBeamOn == true,
        iosLight = iosLight,
        iosNight = iosNight,
        left = pLeft,
        right = pRight,
        centerY = GlassOneThirdCardLayout.PROGRESS_CENTER_Y,
    )

    if (!active) return

    // 底部：原版格式「12:30到达 · 8.3km · 24分」+ 右侧纯文本「到达时：128km」（加粗）
    val baselineY = GlassOneThirdCardLayout.FOOTER_BASELINE_Y
    val footerSize = 20f
    val footerBoldTypeface = Typeface.create(cardTypeface(), Typeface.BOLD)
    var leftMaxRight = pRight
    if (arrivalFuel != null) {
        val (accentColor, _, _) = fuelStatusColors(arrivalFuel.isNegative, arrivalFuel.isLow, iosLight)
        val arrivalFuelText = "到达时：${arrivalFuel.badgeText()}"
        val rightPaint = cardTextPaint(footerSize, iosLight = iosLight).apply {
            color = accentColor
            textAlign = Paint.Align.RIGHT
            typeface = footerBoldTypeface
        }
        c.drawText(arrivalFuelText, pRight, baselineY, rightPaint)
        leftMaxRight = pRight - rightPaint.measureText(arrivalFuelText) - 10f
    }

    val arrivalLabel = navigation.arrival.let { if (it.endsWith("到") && !it.endsWith("到达")) "${it}达" else it }
    val compactRemaining = navigation.remaining
        .replace("公里", "km")
        .replace("小时", "时")
        .replace("分钟", "分")
    val detailSuffix = " · $compactRemaining"
    val maxWidth = (leftMaxRight - pLeft).coerceAtLeast(0f)
    val arrivalPaint = cardTextPaint(footerSize, 255, iosLight).apply { typeface = footerBoldTypeface }
    val detailPaint = cardTextPaint(footerSize, if (iosNight) 185 else 195, iosLight).apply { typeface = footerBoldTypeface }
    val arrivalWidth = arrivalPaint.measureText(arrivalLabel)
    val detailWidth = detailPaint.measureText(detailSuffix)
    if (arrivalWidth + detailWidth <= maxWidth) {
        c.drawText(arrivalLabel, pLeft, baselineY, arrivalPaint)
        c.drawText(detailSuffix, pLeft + arrivalWidth, baselineY, detailPaint)
    } else {
        val full = arrivalLabel + detailSuffix
        val shrinkPaint = cardTextPaint(footerSize, iosLight = iosLight).apply { typeface = footerBoldTypeface }
        val measured = shrinkPaint.measureText(full)
        if (measured > maxWidth && maxWidth > 0f) {
            shrinkPaint.textSize = (shrinkPaint.textSize * maxWidth / measured).coerceAtLeast(13f)
        }
        c.drawText(full, pLeft, baselineY, shrinkPaint)
    }
}

private fun drawRouteFooter(
    c: Canvas,
    navigation: GlassNavigationText,
    arrivalFuel: GlassArrivalFuel?,
    iosLight: Boolean = false,
    iosNight: Boolean = false,
) {
    val textSize = ImmersiveGlassCardLayout.ROUTE_REMAINING_TEXT_SIZE
    val baselineY = 270f
    val fuelRight = 518f
    var leftMaxRight = fuelRight

    if (arrivalFuel != null) {
        val badgeText = arrivalFuel.badgeText()
        val (accentColor, bgColor, borderColor) = fuelStatusColors(arrivalFuel.isNegative, arrivalFuel.isLow, iosLight)

        val badgeTextPaint = cardTextPaint(textSize, iosLight = iosLight).apply { color = accentColor }
        val textWidth = badgeTextPaint.measureText(badgeText)
        val iconSize = 18f
        val iconGap = 6f
        val padH = 12f
        val badgeWidth = padH + iconSize + iconGap + textWidth + padH
        val badgeLeft = fuelRight - badgeWidth
        val badgeRect = RectF(badgeLeft, 245f, fuelRight, 279f)
        val badgeRadius = badgeRect.height() / 2f

        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        c.drawRoundRect(badgeRect, badgeRadius, badgeRadius, boxPaint)
        boxPaint.color = borderColor
        boxPaint.style = Paint.Style.STROKE
        boxPaint.strokeWidth = 1.2f
        c.drawRoundRect(badgeRect, badgeRadius, badgeRadius, boxPaint)

        drawFuelPumpIcon(c, badgeLeft + padH, badgeRect.centerY() - iconSize / 2f, iconSize, accentColor)
        c.drawText(badgeText, badgeLeft + padH + iconSize + iconGap, baselineY, badgeTextPaint)
        leftMaxRight = badgeLeft - 14f
    }

    // 左侧到达信息：保持原 24f 字号，到达时间置前高亮，精简单位腾出留白。
    val arrivalLabel = navigation.arrival.let { if (it.endsWith("到") && !it.endsWith("到达")) "${it}达" else it }
    val compactRemaining = navigation.remaining
        .replace("公里", "km")
        .replace("小时", "时")
        .replace("分钟", "分")
    val detailSuffix = " · $compactRemaining"
    val maxWidth = (leftMaxRight - 32f).coerceAtLeast(0f)

    val arrivalPaint = cardTextPaint(textSize, 255, iosLight)
    val detailPaint = cardTextPaint(textSize, if (iosNight) 185 else 195, iosLight)
    val arrivalWidth = arrivalPaint.measureText(arrivalLabel)
    val detailWidth = detailPaint.measureText(detailSuffix)

    if (arrivalWidth + detailWidth <= maxWidth) {
        c.drawText(arrivalLabel, 32f, baselineY, arrivalPaint)
        c.drawText(detailSuffix, 32f + arrivalWidth, baselineY, detailPaint)
    } else {
        val full = arrivalLabel + detailSuffix
        val paint = cardTextPaint(textSize, iosLight = iosLight)
        val measured = paint.measureText(full)
        if (measured > maxWidth && maxWidth > 0f) {
            paint.textSize = (paint.textSize * maxWidth / measured).coerceAtLeast(16f)
        }
        c.drawText(full, 32f, baselineY, paint)
    }
}

/** 极简矢量油枪图标，尺寸与 24f 字体对齐。 */
private fun drawFuelPumpIcon(c: Canvas, left: Float, top: Float, size: Float, tint: Int) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
    val s = size / 24f
    val save = c.save()
    c.translate(left, top)
    c.drawRoundRect(RectF(4f * s, 3f * s, 14f * s, 21f * s), 2f * s, 2f * s, p)
    val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xbb141920.toInt() }
    c.drawRoundRect(RectF(6f * s, 5.5f * s, 12f * s, 10.5f * s), 1f * s, 1f * s, winPaint)
    c.drawRoundRect(RectF(2.5f * s, 19.5f * s, 15.5f * s, 21.5f * s), 1f * s, 1f * s, p)
    val hose = Path().apply {
        moveTo(14f * s, 11f * s)
        lineTo(16.5f * s, 11f * s)
        lineTo(16.5f * s, 17f * s)
        quadTo(16.5f * s, 19.5f * s, 18.8f * s, 19.5f * s)
        quadTo(21f * s, 19.5f * s, 21f * s, 17f * s)
        lineTo(21f * s, 8.5f * s)
        lineTo(18f * s, 5.5f * s)
    }
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f * s
    p.strokeCap = Paint.Cap.ROUND
    p.strokeJoin = Paint.Join.ROUND
    c.drawPath(hose, p)
    c.restoreToCount(save)
}

/** Fixed row below the road: vertically & horizontally centered inside GlassLaneLayout. */
private fun drawLanes(
    c: Canvas,
    lanes: List<GlassLane>,
    icons: OsnIconPainter,
    iosLight: Boolean = false,
    iosNight: Boolean = false,
) {
    if (lanes.isEmpty()) {
        return
    }
    val laneGlyphs = lanes.map { lane ->
        val items = lane.bearings.sortedBy { it == lane.highlight }
            .mapNotNull { bearing -> osnLaneIcon(bearing)?.let { bearing to it } }
        val multiBranch = items.map { it.second }.distinct().size > 1
        Triple(lane, items, multiBranch)
    }
    val maximumHalfWidth = laneGlyphs.flatMap { (lane, items, multiBranch) ->
        items.map { (bearing, glyph) -> icons.laneHalfWidth(glyph, multiBranch, bearing == lane.highlight) }
    }.maxOrNull() ?: 0f
    val scale = GlassLaneLayout.rowScale(lanes.size, maximumHalfWidth)
    val laneCenterY = (GlassLaneLayout.TOP + GlassLaneLayout.BOTTOM) / 2f
    val centeredBottomY = laneCenterY + (GlassLaneLayout.HEIGHT * scale) / 2f
    val activeTint = if (iosLight) IOS_BLUE else Color.WHITE
    val mutedTint = when {
        iosLight -> IOS_MUTED_LANE_INK
        iosNight -> IOS_NIGHT_MUTED_LANE_INK
        else -> 0xff888888.toInt()
    }
    laneGlyphs.forEachIndexed { index, (lane, items, multiBranch) ->
        // Draw nonrecommended branches first. Every branch shares the same upright shaft anchor;
        // the phone's highlighted branch draws last without shifting/changing any other bearing.
        items.forEach { (bearing, glyph) ->
            icons.drawLane(c, glyph, GlassLaneLayout.centerX(index, lanes.size), scale,
                if (bearing == lane.highlight) activeTint else mutedTint, multiBranch, bearing == lane.highlight, bottomY = centeredBottomY)
        }
        // Keep empty/unknown lane slots, but never manufacture an arrow/recommendation for them.
    }
}

private const val IOS_DARK_INK = 0xff1c1c1e.toInt()
private const val IOS_MUTED_LANE_INK = 0xff8e8e93.toInt()
private const val IOS_NIGHT_MUTED_LANE_INK = 0x75ebebf5.toInt()
private const val IOS_BLUE = 0xff007aff.toInt()
private const val IOS_NIGHT_BLUE = 0xff0a84ff.toInt()

private fun isIosGlass(rgb: Int): Boolean = rgb == 0xffffff

private fun glass(
    c: Canvas,
    rgb: Int,
    transparency: Int,
    height: Float = 300f,
    width: Float = 550f,
    cornerRadius: Float = 38f,
    isDark: Boolean = false,
    cardLeftPx: Int = 0,
    cardTopPx: Int = 0,
    backdropBitmap: Bitmap? = null,
    backdropLeftPx: Int = 0,
    backdropWidthPx: Int = 0,
    backdropHeightPx: Int = 0,
    backdropScaleX: Float = 1f,
    backdropDxPx: Float = 0f,
) {
    val iosMode = isIosGlass(rgb)
    if (iosMode) {
        drawBlurredBackdrop(
            c = c,
            cardLeftPx = cardLeftPx,
            cardTopPx = cardTopPx,
            width = width,
            height = height,
            cornerRadius = cornerRadius,
            backdropBitmap = backdropBitmap,
            backdropLeftPx = backdropLeftPx,
            backdropWidthPx = backdropWidthPx,
            backdropHeightPx = backdropHeightPx,
            backdropScaleX = backdropScaleX,
            backdropDxPx = backdropDxPx,
            transparency = transparency,
        )
    }
    glassFill(c, rgb, transparency, height, width, cornerRadius, isDark)
    glassBorder(c, height, width, cornerRadius, iosLight = iosMode && !isDark, iosNight = iosMode && isDark)
}

private fun isBackdropDark(backdropBitmap: Bitmap?): Boolean {
    if (backdropBitmap == null || backdropBitmap.width <= 0 || backdropBitmap.height <= 0) return false
    val w = backdropBitmap.width
    val h = backdropBitmap.height
    var lumaSum = 0L
    var count = 0
    val stepX = (w / 4).coerceAtLeast(1)
    val stepY = (h / 4).coerceAtLeast(1)
    var y = stepY / 2
    while (y < h) {
        var x = stepX / 2
        while (x < w) {
            val px = backdropBitmap.getPixel(x, y)
            val r = (px shr 16) and 0xff
            val g = (px shr 8) and 0xff
            val b = px and 0xff
            lumaSum += (r * 30 + g * 59 + b * 11) / 100
            count++
            x += stepX
        }
        y += stepY
    }
    if (count == 0) return false
    return (lumaSum / count) < 115
}

private fun drawBlurredBackdrop(
    c: Canvas,
    cardLeftPx: Int,
    cardTopPx: Int,
    width: Float,
    height: Float,
    cornerRadius: Float,
    backdropBitmap: Bitmap?,
    backdropLeftPx: Int,
    backdropWidthPx: Int,
    backdropHeightPx: Int,
    backdropScaleX: Float = 1f,
    backdropDxPx: Float = 0f,
    transparency: Int = 15,
) {
    if (backdropBitmap == null || backdropWidthPx <= 0 || backdropHeightPx <= 0) return
    val alpha = (((100 - transparency.coerceIn(0, 100)) / 100f) * 255f).toInt().coerceIn(0, 255)
    if (alpha <= 0) return
    val renderedW = (backdropWidthPx.toFloat() * backdropScaleX.coerceAtLeast(0.1f))
    val localLeft = (cardLeftPx - backdropLeftPx).toFloat()
    val localRight = localLeft + width
    val srcLeftF = ((localLeft - backdropDxPx) / renderedW) * backdropBitmap.width
    val srcTopF = (cardTopPx.toFloat() / backdropHeightPx.toFloat()) * backdropBitmap.height
    val srcRightF = ((localRight - backdropDxPx) / renderedW) * backdropBitmap.width
    val srcBottomF = ((cardTopPx + height) / backdropHeightPx.toFloat()) * backdropBitmap.height
    val srcLeft = srcLeftF.toInt().coerceIn(0, backdropBitmap.width - 1)
    val srcTop = srcTopF.toInt().coerceIn(0, backdropBitmap.height - 1)
    val srcRight = srcRightF.toInt().coerceIn(srcLeft + 1, backdropBitmap.width)
    val srcBottom = srcBottomF.toInt().coerceIn(srcTop + 1, backdropBitmap.height)
    val save = c.save()
    c.clipPath(Path().apply {
        addRoundRect(RectF(1f, 1f, width - 1f, height - 1f), cornerRadius - 1f, cornerRadius - 1f, Path.Direction.CW)
    })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        this.alpha = alpha
    }
    c.drawBitmap(backdropBitmap, Rect(srcLeft, srcTop, srcRight, srcBottom), RectF(1f, 1f, width - 1f, height - 1f), paint)
    c.restoreToCount(save)
}

private fun glassFill(
    c: Canvas,
    rgb: Int,
    transparency: Int,
    height: Float = 300f,
    width: Float = 550f,
    cornerRadius: Float = 38f,
    isDark: Boolean = false,
) {
    val iosMode = isIosGlass(rgb)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val colors = glassBackgroundColors(rgb, transparency, isDark = isDark).let { arr ->
        if (!iosMode) arr else arr.map { color ->
            // True Liquid Glass: keep translucent (~32%) so high-res blurred map buildings & roads shine through clearly.
            val a = ((color ushr 24) * 0.32f).toInt().coerceIn(0, 255)
            (color and 0xffffff) or (a shl 24)
        }.toIntArray()
    }
    p.shader = LinearGradient(0f, 0f, width * 0.8f, width * (300f / 550f),
        colors, null, Shader.TileMode.CLAMP)
    c.drawRoundRect(1f, 1f, width - 1f, height - 1f, cornerRadius - 1f, cornerRadius - 1f, p)
}

private val cardShadowCache = HashMap<String, Bitmap>(8)

private fun getOrCreateSoftShadowBitmap(
    width: Float,
    height: Float,
    cornerRadius: Float,
    pad: Float,
    isDark: Boolean,
): Bitmap {
    val key = "${width.toInt()}x${height.toInt()}_r${cornerRadius.toInt()}_d$isDark"
    cardShadowCache[key]?.let { if (!it.isRecycled) return it }
    val scale = 0.25f
    val bw = (((width + pad * 2f) * scale).toInt()).coerceAtLeast(16)
    val bh = (((height + pad * 2f) * scale).toInt()).coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val bc = Canvas(bmp)
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(if (isDark) 130 else 95, 0, 0, 0)
    }
    bc.drawRoundRect(
        pad * scale,
        pad * scale,
        (pad + width) * scale,
        (pad + height) * scale,
        cornerRadius * scale,
        cornerRadius * scale,
        fillPaint,
    )
    // 3-pass 盒式高斯近似模糊：在 1/4 尺寸图上半径 3（等效原图 ~12px 连续平滑羽化），彻底消除色阶
    val radius = 3
    val n = bw * bh
    val src = IntArray(n)
    val tmp = IntArray(n)
    bmp.getPixels(src, 0, bw, 0, 0, bw, bh)
    val div = radius * 2 + 1
    repeat(3) {
        // Horizontal pass (alpha-only black shadow -> preserve 0x000000 RGB, blur A)
        for (y in 0 until bh) {
            val row = y * bw
            var sumA = 0
            for (k in -radius..radius) {
                val x = k.coerceIn(0, bw - 1)
                sumA += (src[row + x] ushr 24)
            }
            for (x in 0 until bw) {
                tmp[row + x] = ((sumA / div).coerceIn(0, 255) shl 24)
                val addX = (x + radius + 1).coerceAtMost(bw - 1)
                val subX = (x - radius).coerceAtLeast(0)
                sumA += (src[row + addX] ushr 24) - (src[row + subX] ushr 24)
            }
        }
        // Vertical pass
        for (x in 0 until bw) {
            var sumA = 0
            for (k in -radius..radius) {
                val y = k.coerceIn(0, bh - 1)
                sumA += (tmp[y * bw + x] ushr 24)
            }
            for (y in 0 until bh) {
                src[y * bw + x] = ((sumA / div).coerceIn(0, 255) shl 24)
                val addY = (y + radius + 1).coerceAtMost(bh - 1)
                val subY = (y - radius).coerceAtLeast(0)
                sumA += (tmp[addY * bw + x] ushr 24) - (tmp[subY * bw + x] ushr 24)
            }
        }
    }
    bmp.setPixels(src, 0, bw, 0, 0, bw, bh)
    cardShadowCache[key] = bmp
    return bmp
}

private fun drawHollowCardShadow(
    c: Canvas,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    cornerRadius: Float,
    isDark: Boolean,
) {
    val pad = 28f
    val cardPath = Path().apply {
        addRoundRect(RectF(left + 1f, top + 1f, left + width - 1f, top + height - 1f), cornerRadius, cornerRadius, Path.Direction.CW)
    }
    val save = c.save()
    c.clipOutPath(cardPath)
    val shadowBmp = getOrCreateSoftShadowBitmap(width, height, cornerRadius, pad, isDark)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    c.drawBitmap(
        shadowBmp,
        null,
        RectF(left - pad, top - pad, left + width + pad, top + height + pad),
        paint,
    )
    c.restoreToCount(save)
}

private fun glassBorder(
    c: Canvas,
    height: Float = 300f,
    width: Float = 550f,
    cornerRadius: Float = 38f,
    iosLight: Boolean = false,
    iosNight: Boolean = false,
    compactHighlight: Boolean = false,
) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    if (iosLight) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.8f
        p.shader = if (compactHighlight) {
            // 胶囊卡片：高光集中于顶部与底部窄区间，左右大面积保持柔和阴影
            SweepGradient(
                width / 2f,
                height / 2f,
                intArrayOf(
                    0x48000000,
                    0x48000000,
                    0xe8ffffff.toInt(),
                    0x48000000,
                    0x48000000,
                    0x48000000,
                    0xffffffff.toInt(),
                    0x48000000,
                    0x48000000,
                ),
                floatArrayOf(0f, 0.17f, 0.25f, 0.33f, 0.50f, 0.67f, 0.75f, 0.83f, 1f),
            )
        } else {
            // 导航与音乐卡片：恢复原有上下白色高光、左右柔和暗影过渡
            SweepGradient(
                width / 2f,
                height / 2f,
                intArrayOf(
                    0x28000000, // 右侧 0°：柔和暗影
                    0xe8ffffff.toInt(), // 底部 90°：白色高光
                    0x28000000, // 左侧 180°：柔和暗影
                    0xffffffff.toInt(), // 顶部 270°：亮白高光
                    0x28000000, // 闭合 360°：柔和暗影
                ),
                floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
            )
        }
        c.drawRoundRect(1.5f, 1.5f, width - 1.5f, height - 1.5f, cornerRadius - 1.5f, cornerRadius - 1.5f, p)
        return
    }
    if (iosNight) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.8f
        p.shader = if (compactHighlight) {
            // 夜间胶囊卡片：高光集中于顶部与底部窄区间，左右大面积保持柔和阴影
            SweepGradient(
                width / 2f,
                height / 2f,
                intArrayOf(
                    0x52000000,
                    0x52000000,
                    0xa8ffffff.toInt(),
                    0x52000000,
                    0x52000000,
                    0x52000000,
                    0xd8ffffff.toInt(),
                    0x52000000,
                    0x52000000,
                ),
                floatArrayOf(0f, 0.17f, 0.25f, 0.33f, 0.50f, 0.67f, 0.75f, 0.83f, 1f),
            )
        } else {
            // 夜间导航与音乐卡片：恢复原有上下白色高光、左右柔和暗影过渡
            SweepGradient(
                width / 2f,
                height / 2f,
                intArrayOf(
                    0x36000000, // 右侧 0°：柔和暗影
                    0xa8ffffff.toInt(), // 底部 90°：白色高光
                    0x36000000, // 左侧 180°：柔和暗影
                    0xd8ffffff.toInt(), // 顶部 270°：亮白高光
                    0x36000000, // 闭合 360°：柔和暗影
                ),
                floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
            )
        }
        c.drawRoundRect(1.5f, 1.5f, width - 1.5f, height - 1.5f, cornerRadius - 1.5f, cornerRadius - 1.5f, p)
        return
    }
    p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = 0x60ffffff
    c.drawRoundRect(2f, 2f, width - 2f, height - 2f, cornerRadius - 2f, cornerRadius - 2f, p)
    p.color = 0x18303a44; p.strokeWidth = 3f
    c.drawRoundRect(5f, 5f, width - 5f, height - 5f, cornerRadius - 5f, cornerRadius - 5f, p)
}

private fun cardTextPaint(size: Float, alpha: Int = 255, iosLight: Boolean = false): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (iosLight) IOS_DARK_INK else Color.WHITE
        this.alpha = alpha
        textSize = size
        typeface = cardTypeface()
    }

private fun text(
    c: Canvas,
    value: String,
    x: Float,
    y: Float,
    size: Float,
    max: Float,
    alpha: Int = 255,
    iosLight: Boolean = false,
): Float {
    val p = cardTextPaint(size, alpha, iosLight)
    var result = value
    if (p.measureText(result) > max) {
        val end = p.breakText(result, true, (max - p.measureText("…")).coerceAtLeast(0f), null)
        result = result.take(end) + "…"
    }
    val ink = Rect()
    p.getTextBounds(result, 0, result.length, ink)
    c.drawText(result, x, y, p)
    return y + ink.bottom
}

/** 文本超出最大宽度时，在显示窗口内左右平滑往返移动展示完整内容。 */
private fun marqueeText(
    c: Canvas,
    value: String,
    x: Float,
    y: Float,
    size: Float,
    max: Float,
    elapsedMs: Long,
    alpha: Int = 255,
    iosLight: Boolean = false,
) {
    if (value.isEmpty()) return
    val p = cardTextPaint(size, alpha, iosLight)
    val fullWidth = p.measureText(value)
    if (fullWidth <= max) {
        c.drawText(value, x, y, p)
        return
    }
    val overflow = fullWidth - max
    val pauseMs = 1_400L
    val scrollMs = ((overflow / 42f) * 1_000f).toLong().coerceAtLeast(1_000L)
    val cycleMs = (pauseMs + scrollMs) * 2L
    val phaseMs = elapsedMs % cycleMs
    val offset = when {
        phaseMs < pauseMs -> 0f
        phaseMs < pauseMs + scrollMs -> overflow * ((phaseMs - pauseMs).toFloat() / scrollMs)
        phaseMs < pauseMs * 2L + scrollMs -> overflow
        else -> overflow * (1f - ((phaseMs - pauseMs * 2L - scrollMs).toFloat() / scrollMs))
    }
    val save = c.save()
    c.clipRect(x, y - size * 1.35f, x + max, y + size * 0.45f)
    c.drawText(value, x - offset, y, p)
    c.restoreToCount(save)
}

/** 距离(如350m) + 路名在可用区域内水平和垂直居中，保持原字号比例。 */
private fun drawCenteredGuidanceBlock(
    c: Canvas,
    distance: String,
    road: String,
    zoneLeft: Float,
    zoneTop: Float,
    zoneRight: Float,
    zoneBottom: Float,
    iosLight: Boolean = false,
    iosNight: Boolean = false,
) {
    val availableWidth = (zoneRight - zoneLeft).coerceAtLeast(1f)
    val zoneCenterY = (zoneTop + zoneBottom) / 2f

    val distPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (iosLight) IOS_DARK_INK else Color.WHITE
        textSize = ImmersiveGlassCardLayout.DISTANCE_TEXT_SIZE
        typeface = cardTypeface()
    }
    distPaint.textSize = ImmersiveGlassCardLayout.distanceTextSize(distPaint.measureText(distance), availableWidth)
    val distInk = Rect()
    distPaint.getTextBounds(distance, 0, distance.length, distInk)
    val distHeight = distInk.height().toFloat().coerceAtLeast(1f)

    val roadMax = minOf(availableWidth, ImmersiveGlassCardLayout.ROAD_MAX_WIDTH)
    val roadPaint = cardTextPaint(
        size = ImmersiveGlassCardLayout.ROAD_TEXT_SIZE,
        alpha = if (iosNight) 220 else 255,
        iosLight = iosLight,
    )
    var roadText = road
    if (roadPaint.measureText(roadText) > roadMax) {
        val end = roadPaint.breakText(roadText, true, (roadMax - roadPaint.measureText("…")).coerceAtLeast(0f), null)
        roadText = roadText.take(end) + "…"
    }
    val roadInk = Rect()
    roadPaint.getTextBounds(roadText, 0, roadText.length, roadInk)
    val roadHeight = if (roadText.isEmpty()) 0f else roadInk.height().toFloat().coerceAtLeast(1f)

    val gap = if (roadText.isEmpty()) 0f else 14f
    val totalTextH = distHeight + gap + roadHeight
    val blockTop = zoneCenterY - totalTextH / 2f

    val distBaseline = blockTop - distInk.top
    c.drawText(distance, zoneLeft - distInk.left, distBaseline, distPaint)

    if (roadText.isNotEmpty()) {
        val roadBaseline = blockTop + distHeight + gap - roadInk.top
        c.drawText(roadText, zoneLeft - roadInk.left, roadBaseline, roadPaint)
    }
}

private fun centered(c: Canvas, value: String, y: Float, size: Float, max: Float, alpha: Int = 255, iosLight: Boolean = false) {
    val p = Paint().apply { textSize = size; typeface = cardTypeface() }
    val width = p.measureText(value).coerceAtMost(max)
    text(c, value, (550f - width) / 2, y, size, max, alpha, iosLight)
}

private fun triangle(
    c: Canvas,
    x: Float,
    y: Float,
    right: Boolean,
    p: Paint,
    halfW: Float = 10f,
    halfH: Float = 13f,
) {
    val sign = if (right) 1 else -1
    c.drawPath(Path().apply {
        moveTo(x + sign * halfW, y); lineTo(x - sign * halfW, y - halfH)
        lineTo(x - sign * halfW, y + halfH); close()
    }, p)
}

private class OsnIconPainter(private val context: Context) {
    private data class Icon(
        val bitmap: Bitmap,
        val ink: GlassLaneInk,
        val visualCenterX: Float,
        val visualCenterY: Float,
    ) {
        val inkBottom: Int get() = ink.bottom
    }
    private val icons = HashMap<Int, Icon>()
    private val lanePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val laneColors = mapOf(
        Color.WHITE to PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN),
        0xff888888.toInt() to PorterDuffColorFilter(0xff888888.toInt(), PorterDuff.Mode.SRC_IN),
        IOS_DARK_INK to PorterDuffColorFilter(IOS_DARK_INK, PorterDuff.Mode.SRC_IN),
        IOS_MUTED_LANE_INK to PorterDuffColorFilter(IOS_MUTED_LANE_INK, PorterDuff.Mode.SRC_IN),
        IOS_NIGHT_MUTED_LANE_INK to PorterDuffColorFilter(IOS_NIGHT_MUTED_LANE_INK, PorterDuff.Mode.SRC_IN),
        IOS_BLUE to PorterDuffColorFilter(IOS_BLUE, PorterDuff.Mode.SRC_IN),
        IOS_NIGHT_BLUE to PorterDuffColorFilter(IOS_NIGHT_BLUE, PorterDuff.Mode.SRC_IN),
    )

    fun measureInkSize(resource: Int): Pair<Int, Int> {
        val icon = vectorIcon(resource)
        return (icon.ink.right - icon.ink.left).coerceAtLeast(1) to (icon.ink.bottom - icon.ink.top).coerceAtLeast(1)
    }

    fun drawCenteredInRect(
        c: Canvas,
        resource: Int,
        zoneLeft: Float,
        zoneTop: Float,
        zoneRight: Float,
        zoneBottom: Float,
        tintColor: Int,
    ) {
        val icon = vectorIcon(resource)
        val zoneCenterX = (zoneLeft + zoneRight) / 2f
        val zoneCenterY = (zoneTop + zoneBottom) / 2f
        val minDrawLeft = zoneLeft - icon.ink.left
        val maxDrawLeft = zoneRight - icon.ink.right
        val drawLeft = if (minDrawLeft <= maxDrawLeft) {
            (zoneCenterX - icon.visualCenterX).coerceIn(minDrawLeft, maxDrawLeft)
        } else {
            zoneCenterX - icon.visualCenterX
        }
        val minDrawTop = zoneTop - icon.ink.top
        val maxDrawTop = zoneBottom - icon.ink.bottom
        val drawTop = if (minDrawTop <= maxDrawTop) {
            (zoneCenterY - icon.visualCenterY).coerceIn(minDrawTop, maxDrawTop)
        } else {
            zoneCenterY - icon.visualCenterY
        }
        val paint = lanePaint.apply {
            colorFilter = laneColors[tintColor] ?: PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
        }
        c.drawBitmap(icon.bitmap, drawLeft, drawTop, paint)
    }

    /** 实心高亮分支与直行主杆保持整行高度；仅多方向同车道中的虚位转向分支压低至杆子中心分叉。 */
    private fun laneGlyphIcon(glyph: OsnLaneIcon, multiBranch: Boolean, highlighted: Boolean): Pair<Icon, Float> {
        if (!multiBranch || highlighted || glyph.resource == R.drawable.osn_navi_turn_front) {
            return vectorIcon(glyph.resource) to 1f
        }
        if (glyph.resource != R.drawable.osn_navi_turn_back) {
            return vectorIcon(glyph.resource) to 0.64f
        }
        val full = vectorIcon(R.drawable.osn_navi_turn_back)
        val branch = vectorIcon(R.drawable.osn_navi_turn_back_branch)
        val fullHeight = (full.ink.bottom - full.ink.top).coerceAtLeast(1).toFloat()
        val branchHeight = (branch.ink.bottom - branch.ink.top).coerceAtLeast(1).toFloat()
        return branch to (branchHeight / fullHeight)
    }

    fun laneHalfWidth(glyph: OsnLaneIcon, multiBranch: Boolean = false, highlighted: Boolean = false): Float {
        val (icon, ratio) = laneGlyphIcon(glyph, multiBranch, highlighted)
        return icon.ink.halfWidth * ratio
    }

    fun drawLane(
        c: Canvas,
        glyph: OsnLaneIcon,
        centerX: Float,
        rowScale: Float,
        tint: Int,
        multiBranch: Boolean = false,
        highlighted: Boolean = false,
        bottomY: Float = GlassLaneLayout.BOTTOM,
    ) {
        val (icon, ratio) = laneGlyphIcon(glyph, multiBranch, highlighted)
        val scale = icon.ink.scaleToLaneHeight * rowScale * ratio
        val save = c.save()
        c.translate(centerX, bottomY)
        c.scale(if (glyph.mirror) -scale else scale, scale)
        lanePaint.colorFilter = laneColors[tint] ?: PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        c.drawBitmap(icon.bitmap, -icon.ink.stemCenterX, -icon.ink.bottom.toFloat(), lanePaint)
        c.restoreToCount(save)
    }

    private fun vectorIcon(resource: Int): Icon = icons.getOrPut(resource) {
        rasterIcon { canvas, size ->
            val drawable = requireNotNull(context.getDrawable(resource)).mutate()
            drawable.setTint(Color.WHITE)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        }
    }

    private fun rasterIcon(draw: (Canvas, Int) -> Unit): Icon {
        val size = ImmersiveGlassCardLayout.ARROW_SIZE
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap), size)
        // One alpha scan per cached vector/angle, never a screenshot or video-frame readback.
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        var left = size
        var top = size
        var right = 0
        var bottom = 0
        var heavyLeft = size
        var heavyTop = size
        var heavyRight = 0
        var heavyBottom = 0
        for (y in 0 until size) for (x in 0 until size) {
            val a = pixels[y * size + x] ushr 24
            if (a == 0) continue
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x + 1)
            bottom = maxOf(bottom, y + 1)
            if (a >= 120) {
                heavyLeft = minOf(heavyLeft, x)
                heavyTop = minOf(heavyTop, y)
                heavyRight = maxOf(heavyRight, x + 1)
                heavyBottom = maxOf(heavyBottom, y + 1)
            }
        }
        if (bottom == 0) return Icon(bitmap, GlassLaneInk(0, 0, size, size, size / 2f), size / 2f, size / 2f)
        val shaftRow = (bottom - 2).coerceAtLeast(top)
        val shaft = (0 until size).filter { x -> (pixels[shaftRow * size + x] ushr 24) != 0 }
        val stemCenter = if (shaft.isEmpty()) (left + right) / 2f else (shaft.first() + shaft.last() + 1) / 2f
        val vcx = if (heavyBottom > 0) (heavyLeft + heavyRight) / 2f else (left + right) / 2f
        val vcy = if (heavyBottom > 0) (heavyTop + heavyBottom) / 2f else (top + bottom) / 2f
        return Icon(bitmap, GlassLaneInk(left, top, right, bottom, stemCenter), vcx, vcy)
    }
}
