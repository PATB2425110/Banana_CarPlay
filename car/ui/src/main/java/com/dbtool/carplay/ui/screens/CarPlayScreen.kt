package com.dbtool.carplay.ui.screens

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import com.dbtool.carplay.api.display.ImmersiveNavigationPolicy
import com.dbtool.carplay.api.display.SplitScreenLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.dbtool.carplay.ui.CarStatusIndicator
import com.dbtool.carplay.ui.CarTouchMapper
import com.dbtool.carplay.ui.ThreeFingerProjectionGesture
import com.dbtool.carplay.ui.CarUiAction
import com.dbtool.carplay.ui.CarUiActions
import com.dbtool.carplay.ui.CarUiModel
import com.dbtool.carplay.ui.components.CarButton
import com.dbtool.carplay.ui.components.CarButtonSize
import com.dbtool.carplay.ui.components.CarButtonVariant
import com.dbtool.carplay.ui.components.CarIconBadge
import com.dbtool.carplay.ui.components.indicatorColor
import com.dbtool.carplay.ui.components.indicatorContainerColor
import com.dbtool.carplay.ui.theme.CarIcons
import com.dbtool.carplay.ui.theme.CarTheme

/**
 * CarPlay 画面页。
 *
 * 设计原则：**这一页的主角是 iPhone 的画面，不是我们的 UI。**
 * 连接后不保留顶栏。默认只有视频层；用户开启的双玻璃卡片仅叠加在沉浸111上。
 *
 * ⚠️ **这里曾经挂过一个右上角「返回主页」按钮，已移除**（2026-10-06 车主决定）。
 * 它曾在 2026-10-06 被当成"必需项"加进来（理由是"本车机不把 BACK 派发给
 * 我们窗口，画面页会出不去"），但车主实车体验后认为**它在画面上很碍事**，故删。
 * 退出路径回到系统返回键；若实车再次出现"退不出去"，**别急着把按钮加回来**，
 * 先查面板键的 dispatch 链（细节见下方 `CarPlayScreen` 里 `session.showVideo` 分支的注释）。
 *
 * ⚠️ **这里曾经在左上角挂一个状态胶囊，上面写的是 `session.deviceName`。**
 * 已删除，两个理由：
 * 1. **那串字是 iPhone 的蓝牙名**（实测显示成"华为Mete 90"），
 *    在用户的 iPhone 上是可以随便改的昵称，摆在画面左上角既不是我们的
 *    品牌、也不是有用的信息，只是把别人的设备名贴在了我们的界面上；
 * 2. **连接状态应该只有一个出处**。状态本来就由主页的蓝牙提示承担
 *    （见 `HomeScreen` 的蓝牙连接提示），这里再飘一个"已连接"胶囊，
 *    等于同一件事有两个说法，断开时两边还可能不同步。
 *
 * 未连接时反过来：给一个明确的空状态，而不是让用户面对一块黑屏。
 */
@Composable
fun CarPlayScreen(
    model: CarUiModel,
    actions: CarUiActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showDebugOverlay: Boolean = false,
    isActiveDestination: Boolean = true,
) {
    val session = model.session
    val fpsCounter = remember { FpsCounter() }
    var fps by remember { androidx.compose.runtime.mutableStateOf(0f) }
    var lastSplitModeBeforeFullscreen by remember { androidx.compose.runtime.mutableIntStateOf(SplitScreenLayout.MODE_HALF) }
    LaunchedEffect(model.settings.splitScreenMode) {
        val m = model.settings.splitScreenMode
        if (m != SplitScreenLayout.MODE_FULL_RIGHT && m != SplitScreenLayout.MODE_FULL_LEFT) {
            lastSplitModeBeforeFullscreen = m
        }
    }
    LaunchedEffect(model.settings.fpsOverlayEnabled, session.showVideo) {
        while (model.settings.fpsOverlayEnabled && session.showVideo) {
            delay(1000L)
            fps = fpsCounter.takePerSecond()
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CarTheme.colors.videoBackground),
    ) {
        if (session.showVideo) {
            // ⚠️ **画面页不再有屏幕上的悬浮退出口**（2026-10-06 车主决定移除）。
            //
            // 历史：这里曾挂一个右上角「返回主页」蓝色胶囊（[CarPlayVideoExitButton]），
            // 起因是当时认定"本车机不把 BACK 作为 `KeyEvent` 派发给我们，画面页会出不去"。
            // 车主实测后反馈：**该按钮在画面上很碍事**（画面页的主角是 iPhone 的画面，
            // 一个常驻品牌蓝实底按钮压在视频右上角，观感像贴纸），故移除。
            //
            // 移除后画面页只剩 [CarPlayVideoSurface] 一个子节点。退出路径回到系统键：
            // - `CarPlayApp` 的 `BackHandler(enabled = stack.size > 1)` 正常路径下是启用的
            //   （栈 = [Home, CarPlay]），"按返回键弹回主页"本身成立；
            // - 车机面板返回键（`CarInputSource.PANEL`）被 `CarKeyHidMap` 刻意不放行，
            //   会走 `super.dispatchKeyEvent` 交给系统。
            // **若实车再次出现"退不出去"，不要直接把这个按钮加回来**——先确认车机面板键的
            // dispatch 链，再决定是补屏幕入口还是改用面板键放行（见 `REF-debug.md`）。
            CarPlayVideoSurface(actions = actions, fpsCounter = fpsCounter, projectionEnabled = model.settings.projectionEnabled,
                immersive = model.immersiveNavigationActive, splitScreen = model.splitScreenActive,
                lastSplitModeBeforeFullscreen = lastSplitModeBeforeFullscreen, model = model,
                isActiveDestination = isActiveDestination)
        } else {
            CarPlayEmptyState(model = model, actions = actions, onBack = onBack)
        }
        if (session.showVideo && model.settings.fpsOverlayEnabled) {
            FpsOverlay(fps, Modifier.align(Alignment.TopStart))
        }

        if (showDebugOverlay && model.logs.isNotEmpty()) {
            DebugLogOverlay(
                logs = model.logs,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(CarTheme.dimens.spaceM),
            )
        }
    }
}

/**
 * 视频输出层。
 *
 * 用 `TextureView` 而不是 `SurfaceView`：车机上视频区域会随分辨率/旋转/分屏
 * 动态改变尺寸，`SurfaceView` 的独立图层在尺寸变化时更容易出现闪黑边；
 * 上游也用 `TextureView`，保持一致避免引入新的适配问题。
 *
 * CarPlay HID 触摸描述符最多支持两个触点。超过两指时清空已上报触点并忽略
 * 当前整段超过 HID 能力的触摸序列，避免把三点触摸截成两点后误发给 iPhone；这只是输入能力保护，
 * 三指左右滑只在本地控制仪表投屏，整段触摸不会转发给 iPhone。
 */
@Composable
private fun CarPlayVideoSurface(actions: CarUiActions, fpsCounter: FpsCounter, projectionEnabled: Boolean, immersive: Boolean,
    splitScreen: Boolean, lastSplitModeBeforeFullscreen: Int, model: CarUiModel, isActiveDestination: Boolean = true) {
    if (splitScreen) {
        SplitScreenVideoSurface(
            actions = actions,
            fpsCounter = fpsCounter,
            lastSplitModeBeforeFullscreen = lastSplitModeBeforeFullscreen,
            model = model,
            isActiveDestination = isActiveDestination,
        )
        return
    }
    val currentProjectionEnabled by rememberUpdatedState(projectionEnabled)
    val currentActions by rememberUpdatedState(actions)
    var waitingForTarget by remember(immersive) { androidx.compose.runtime.mutableStateOf(immersive) }
    var navigationVisible by remember(immersive) { androidx.compose.runtime.mutableStateOf(false) }
    var returnToMain by remember(immersive) { androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null) }
    // The inner handler takes precedence over the app navigation stack only on 111.
    BackHandler(enabled = isActiveDestination && immersive && navigationVisible) { returnToMain?.invoke() }
    LaunchedEffect(waitingForTarget) {
        if (waitingForTarget) {
            delay(5_000)
            currentActions.reportProjectionGesture("target=main_video result=first_frame_wait_timeout retained=current")
        }
    }
    var altTextureView by remember(immersive) { androidx.compose.runtime.mutableStateOf<TextureView?>(null) }
    var backdropTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val needBackdropBlur = isActiveDestination && immersive && navigationVisible &&
        model.settings.immersiveGlassCardsEnabled && model.settings.immersiveGlassColor == 0xffffff
    val backdropBitmap = remember { Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888) }
    val blurredBackdrop = remember { Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888) }
    LaunchedEffect(needBackdropBlur, altTextureView) {
        if (!needBackdropBlur) return@LaunchedEffect
        while (true) {
            val tv = altTextureView
            if (tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0) {
                runCatching {
                    tv.getBitmap(backdropBitmap)
                    withContext(Dispatchers.Default) {
                        fastGaussianBlur(backdropBitmap, blurredBackdrop, radius = 12, passes = 3)
                    }
                    backdropTick++
                }
            }
            delay(120L)
        }
    }
    val currentHevc by rememberUpdatedState(model.settings.hevc)
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val fullW = constraints.maxWidth.coerceAtLeast(1)
    val fullH = constraints.maxHeight.coerceAtLeast(1)
    // Rebuild surfaces when the connection-level mode changes; no cross-owner ALT surface reuse.
    androidx.compose.runtime.key(immersive) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            val policy = ImmersiveNavigationPolicy().apply {
                configure(immersive)
                if (immersive) requestNavigation(currentActions.immersiveNavigationWindowSelected)
            }
            val container = FrameLayout(context)
            val alt = TextureView(context).apply {
                isOpaque = false
            }
            altTextureView = alt
            lateinit var main: TextureView
            var front = ImmersiveNavigationPolicy.Screen.MAIN_110
            fun updateVisible() {
                waitingForTarget = policy.waiting()
                val target = policy.current()
                navigationVisible = target == ImmersiveNavigationPolicy.Screen.NAVIGATION_111
                if (target == front) return
                // Keep the pending TextureView attached and drawable underneath.
                // alpha=0/GONE can suppress its update callback on some devices,
                // preventing a first-frame-gated switch forever.
                if (target == ImmersiveNavigationPolicy.Screen.NAVIGATION_111) alt.bringToFront()
                else main.bringToFront()
                front = target
                if (immersive) currentActions.rememberImmersiveNavigationWindow(
                    target == ImmersiveNavigationPolicy.Screen.NAVIGATION_111)
            }
            returnToMain = {
                currentActions.onTouch(emptyList())
                policy.requestNavigation(false)
                updateVisible()
                currentActions.reportProjectionGesture("target=main_110 source=system_back waiting=${policy.waiting()}")
            }
            main = TextureView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        actions.onVideoSurfaceAvailable(android.view.Surface(surfaceTexture))
                        if (width > 0 && height > 0) {
                            actions.onVideoCanvasSizeChanged(width, height)
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        if (width > 0 && height > 0) {
                            actions.onVideoCanvasSizeChanged(width, height)
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        actions.onVideoSurfaceDestroyed()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                        fpsCounter.frame(); policy.onFirstFrame(110); updateVisible()
                    }
                }
                val projectionGesture = ThreeFingerProjectionGesture(80f * resources.displayMetrics.density)
                var lastGestureDiagnosticAt = Long.MIN_VALUE
                var lastGestureResultAt = Long.MIN_VALUE
                fun gestureDiagnostic(message: String, time: Long) {
                    val result = message.startsWith("phase=result")
                    val previous = if (result) lastGestureResultAt else lastGestureDiagnosticAt
                    if (previous == Long.MIN_VALUE || time - previous >= 500L) {
                        if (result) lastGestureResultAt = time else lastGestureDiagnosticAt = time
                        currentActions.reportProjectionGesture(message)
                    }
                }
                setOnTouchListener { view, event ->
                    val action = event.actionMasked
                    val gestureAction = when (action) {
                        MotionEvent.ACTION_DOWN -> ThreeFingerProjectionGesture.Action.DOWN
                        MotionEvent.ACTION_POINTER_DOWN -> ThreeFingerProjectionGesture.Action.POINTER_DOWN
                        MotionEvent.ACTION_POINTER_UP -> ThreeFingerProjectionGesture.Action.POINTER_UP
                        MotionEvent.ACTION_UP -> ThreeFingerProjectionGesture.Action.UP
                        MotionEvent.ACTION_CANCEL -> ThreeFingerProjectionGesture.Action.CANCEL
                        else -> ThreeFingerProjectionGesture.Action.MOVE
                    }
                    val gesture = projectionGesture.onEvent(gestureAction,
                        (0 until event.pointerCount).map { i -> ThreeFingerProjectionGesture.Point(event.getPointerId(i), event.getX(i), event.getY(i)) },
                        event.eventTime)
                    if (gesture.releasePhone) {
                        currentActions.onTouch(emptyList())
                        gestureDiagnostic("phase=three_pointer_start pointers=${event.pointerCount} enabled=$currentProjectionEnabled thresholdDp=80 timeoutMs=1500", event.eventTime)
                    }
                    if (gesture.consume) {
                        if (gesture.showProjection != null || gesture.reason != null) {
                            gestureDiagnostic("phase=result result=${gesture.reason} enabled=$currentProjectionEnabled dispatched=${currentProjectionEnabled && gesture.showProjection != null}", event.eventTime)
                        }
                        if (immersive) gesture.showProjection?.let {
                            currentActions.onTouch(emptyList())
                            policy.requestNavigation(it); updateVisible()
                            currentActions.reportProjectionGesture("target=main_${if (it) 111 else 110} waiting=${policy.waiting()}")
                        } else if (currentProjectionEnabled) gesture.showProjection?.let { currentActions.setClusterVisible(it) }
                        return@setOnTouchListener true
                    }
                    // 新一轮 DOWN 时清掉任何旧触点，避免 iPhone 侧残留按压状态。
                    if (action == MotionEvent.ACTION_DOWN) {
                        currentActions.onTouch(emptyList())
                    }
                    // ALT is display-only. Never send touches on its map to MAIN.
                    if (policy.current() == ImmersiveNavigationPolicy.Screen.MAIN_110) {
                        currentActions.onTouch(CarTouchMapper.contacts(event, view.width, view.height))
                    }
                    true
                }
            }
            container.addView(main, FrameLayout.LayoutParams(-1, -1))
            if (immersive) {
                var altSurface: android.view.Surface? = null
                alt.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        altSurface = android.view.Surface(texture)
                        currentActions.onImmersiveSurfaceAvailable(altSurface)
                    }
                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        currentActions.onImmersiveSurfaceAvailable(null)
                        altSurface?.release(); altSurface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                        policy.onFirstFrame(111); updateVisible()
                    }
                }
                alt.setOnTouchListener { _, event -> main.dispatchTouchEvent(event) }
                container.addView(alt, 0, FrameLayout.LayoutParams(-1, -1))
            }
            container
        },
        update = { container ->
            val targetVis = if (isActiveDestination) View.VISIBLE else View.INVISIBLE
            if (container.visibility != targetVis) container.visibility = targetVis
        },
    )
    }
    if (isActiveDestination && immersive && navigationVisible && model.settings.immersiveGlassCardsEnabled) {
        val activeBackdrop = if (needBackdropBlur && backdropTick > 0) blurredBackdrop else null
        ImmersiveGlassCards(
            model = model,
            actions = actions,
            backdropBitmap = activeBackdrop,
            backdropVersion = backdropTick,
            backdropLeftPx = 0,
            backdropWidthPx = fullW,
            backdropHeightPx = fullH,
        )
    }
    if (waitingForTarget) Text(
        text = "等待目标视频首帧，保留当前画面",
        color = androidx.compose.ui.graphics.Color.White,
        modifier = Modifier.align(Alignment.BottomCenter).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f)).padding(12.dp),
    )
    }
}

@Composable
private fun SplitScreenVideoSurface(
    actions: CarUiActions,
    fpsCounter: FpsCounter,
    lastSplitModeBeforeFullscreen: Int,
    model: CarUiModel,
    isActiveDestination: Boolean = true,
) {
    val currentActions by rememberUpdatedState(actions)
    val resolved = SplitScreenLayout.resolve(
        model.settings.splitScreenMode,
        model.settings.splitScreenSwapped,
        model.settings.splitScreenSmoothDock,
    )
    val currentResolved by rememberUpdatedState(resolved)
    val currentLastSplitMode by rememberUpdatedState(lastSplitModeBeforeFullscreen)
    val currentIsActiveDestination by rememberUpdatedState(isActiveDestination)
    val density = LocalDensity.current
    val isFullscreen = resolved.mode == SplitScreenLayout.MODE_FULL_RIGHT ||
        resolved.mode == SplitScreenLayout.MODE_FULL_LEFT
    BackHandler(enabled = isActiveDestination && isFullscreen) {
        currentActions.applySplitScreenState(currentLastSplitMode, currentResolved.swapped)
    }

    var parentCoords by remember { androidx.compose.runtime.mutableStateOf<LayoutCoordinates?>(null) }
    var splitAltTextureView by remember { androidx.compose.runtime.mutableStateOf<TextureView?>(null) }
    var splitBackdropTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var splitAltScaleX by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var splitAltDxPx by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val splitBackdropRaw = remember { Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888) }
    val splitBackdropBlurred = remember { Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { parentCoords = it },
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val totalHeightInt = constraints.maxHeight.coerceAtLeast(1)
        var dragging by remember { androidx.compose.runtime.mutableStateOf(false) }
        var dragFraction by remember { androidx.compose.runtime.mutableStateOf(resolved.dividerFraction) }
        var mainFrameSeq by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        var renderedMainStreamWidthPx by remember { androidx.compose.runtime.mutableIntStateOf(resolved.mainStreamWidthPx) }
        var switchBannerText by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        var hasRenderedInitialSplit by remember { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(resolved.mode, resolved.swapped) {
            if (!hasRenderedInitialSplit) {
                hasRenderedInitialSplit = true
            } else {
                switchBannerText = when (resolved.mode) {
                    SplitScreenLayout.MODE_ONE_THIRD -> if (resolved.swapped) "沉浸 (1/3) | 主控 (2/3)" else "主控 (1/3) | 沉浸 (2/3)"
                    SplitScreenLayout.MODE_TWO_THIRDS -> if (resolved.swapped) "沉浸 (2/3) | 主控 (1/3)" else "主控 (2/3) | 沉浸 (1/3)"
                    SplitScreenLayout.MODE_FULL_RIGHT -> if (resolved.swapped) "全屏 主控" else "全屏 沉浸"
                    SplitScreenLayout.MODE_FULL_LEFT -> if (resolved.swapped) "全屏 沉浸" else "全屏 主控"
                    else -> if (resolved.swapped) "沉浸 (1/2) | 主控 (1/2)" else "主控 (1/2) | 沉浸 (1/2)"
                }
                delay(1_500L)
                switchBannerText = null
            }
        }
        LaunchedEffect(resolved.mainStreamWidthPx, resolved.mainVisible) {
            val target = resolved.mainStreamWidthPx
            if (!resolved.mainVisible || target <= 0 || renderedMainStreamWidthPx <= 0 || target <= renderedMainStreamWidthPx) {
                renderedMainStreamWidthPx = target
            } else {
                // Enlarging 110: keep stretched previous-resolution frame until new resolution frames arrive.
                val startSeq = mainFrameSeq
                delay(150L)
                var waitedMs = 150L
                while (mainFrameSeq - startSeq < 2L && waitedMs < 450L) {
                    delay(30L)
                    waitedMs += 30L
                }
                renderedMainStreamWidthPx = target
            }
        }
        LaunchedEffect(resolved.dividerFraction, dragging) {
            if (!dragging) dragFraction = resolved.dividerFraction
        }
        val activeFraction = if (dragging) dragFraction else resolved.dividerFraction
        val currentActiveFraction by rememberUpdatedState(activeFraction)
        val currentDragging by rememberUpdatedState(dragging)
        val currentSplitRenegotiating by rememberUpdatedState(model.session.splitRenegotiating)
        val currentEffectiveMainStreamWidthPx by rememberUpdatedState(renderedMainStreamWidthPx)
        val liveAltStreamWidthPx = if (dragging) {
            model.session.liveAltViewAreaWidthPx ?: resolved.altWidthPx
        } else {
            resolved.altWidthPx
        }
        val currentLiveAltStreamWidthPx by rememberUpdatedState(liveAltStreamWidthPx)

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val container = FrameLayout(context)
                val main = TextureView(context).apply {
                    isOpaque = false
                }
                val mainSwitchScrim = View(context).apply {
                    setBackgroundColor(0x88000000.toInt())
                    visibility = View.GONE
                }
                val alt = TextureView(context).apply {
                    isOpaque = false
                }
                splitAltTextureView = alt
                var altSurface: android.view.Surface? = null

                fun updateSwitchScrim(mainX: Int, mainW: Int, parentHeight: Int, visible: Boolean, isRenegotiatingNow: Boolean) {
                    if (!isRenegotiatingNow || !visible || mainW <= 0) {
                        mainSwitchScrim.visibility = View.GONE
                        return
                    }
                    val slp = (mainSwitchScrim.layoutParams as? FrameLayout.LayoutParams)
                        ?: FrameLayout.LayoutParams(mainW.coerceAtLeast(1), parentHeight)
                    slp.width = mainW.coerceAtLeast(1)
                    slp.height = parentHeight
                    slp.leftMargin = mainX
                    slp.topMargin = 0
                    mainSwitchScrim.layoutParams = slp
                    mainSwitchScrim.visibility = View.VISIBLE
                }

                fun applySplitLayout(
                    parentWidth: Int,
                    parentHeight: Int,
                    r: SplitScreenLayout.Resolved,
                    fraction: Float,
                    isDraggingNow: Boolean,
                    isRenegotiatingNow: Boolean,
                    altStreamW: Int,
                    mainStreamW: Int,
                ) {
                    if (parentWidth <= 0 || parentHeight <= 0) return
                    val leftW = if (isDraggingNow) {
                        (parentWidth * fraction).roundToInt().coerceIn(0, parentWidth)
                    } else {
                        (parentWidth * r.leftWidthPx / SplitScreenLayout.SCREEN_WIDTH.toFloat()).roundToInt()
                    }
                    val rightW = parentWidth - leftW
                    val (mainX, mainW) = if (!r.swapped) 0 to leftW else leftW to rightW
                    val (altX, altW) = if (!r.swapped) leftW to rightW else 0 to leftW

                    fun updateChild(
                        view: TextureView,
                        x: Int,
                        w: Int,
                        streamWidthPx: Int,
                        streamHeightPx: Int,
                        anchorEdge: Int, // 0 = stretch (110), -1 = anchor left / move right (111 left), +1 = anchor right / move left (111 right)
                    ) {
                        val lp = (view.layoutParams as? FrameLayout.LayoutParams)
                            ?: FrameLayout.LayoutParams(w.coerceAtLeast(1), FrameLayout.LayoutParams.MATCH_PARENT)
                        val targetW = w.coerceAtLeast(1)
                        val targetH = FrameLayout.LayoutParams.MATCH_PARENT
                        if (lp.width != targetW || lp.height != targetH || lp.leftMargin != x || lp.topMargin != 0) {
                            lp.width = targetW
                            lp.height = targetH
                            lp.leftMargin = x
                            lp.topMargin = 0
                            view.layoutParams = lp
                            if (view.isInLayout) {
                                view.post { view.requestLayout() }
                            }
                        }
                        view.clipBounds = null
                        view.visibility = if (w > 0 && streamWidthPx > 0) View.VISIBLE else View.INVISIBLE
                        val scaleRefW = targetW.toFloat()
                        val baseScaleX = if (streamWidthPx in 1 until SplitScreenLayout.SCREEN_WIDTH) {
                            SplitScreenLayout.SCREEN_WIDTH.toFloat() / streamWidthPx.toFloat()
                        } else {
                            1f
                        }
                        val scaleY = if (streamHeightPx in 1 until SplitScreenLayout.SCREEN_HEIGHT) {
                            SplitScreenLayout.SCREEN_HEIGHT.toFloat() / streamHeightPx.toFloat()
                        } else {
                            1f
                        }
                        val (scaleX, dx) = baseScaleX to 0f
                        if (scaleX != 1f || scaleY != 1f || dx != 0f) {
                            val matrix = Matrix()
                            matrix.setScale(scaleX, scaleY, 0f, 0f)
                            if (dx != 0f) matrix.postTranslate(dx, 0f)
                            view.setTransform(matrix)
                        } else {
                            view.setTransform(null)
                        }
                        if (anchorEdge != 0) {
                            splitAltScaleX = scaleX
                            splitAltDxPx = dx
                        }
                    }

                    // 110 (主控): keep stretch during drag and while waiting for larger resolution frame.
                    val effectiveMainStreamW = if (mainStreamW > 0) mainStreamW else r.mainStreamWidthPx
                    updateChild(main, mainX, mainW, effectiveMainStreamW, r.mainHeightPx, anchorEdge = 0)
                    // 111 (沉浸): 拖动期间使用本地实时拉伸，松手后再一次性提交目标分屏模式。
                    val effectiveAltStreamW = if (isDraggingNow && altW > 0 && altStreamW <= 0) 640 else altStreamW
                    updateChild(alt, altX, altW, effectiveAltStreamW, SplitScreenLayout.SCREEN_HEIGHT, anchorEdge = 1)
                    updateSwitchScrim(
                        mainX = mainX,
                        mainW = mainW,
                        parentHeight = parentHeight,
                        visible = mainW > 0 && r.mainStreamWidthPx > 0,
                        isRenegotiatingNow = isRenegotiatingNow && !isDraggingNow,
                    )
                }

                main.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                        currentActions.onVideoSurfaceAvailable(android.view.Surface(surfaceTexture))
                        currentActions.onVideoCanvasSizeChanged(SplitScreenLayout.SCREEN_WIDTH, SplitScreenLayout.SCREEN_HEIGHT)
                        applySplitLayout(
                            container.width, container.height, currentResolved, currentActiveFraction,
                            currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                        )
                    }

                    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                        applySplitLayout(
                            container.width, container.height, currentResolved, currentActiveFraction,
                            currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                        )
                    }

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        currentActions.onVideoSurfaceDestroyed()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                        fpsCounter.frame()
                        mainFrameSeq++
                        if (mainFrameSeq == 1L) {
                            applySplitLayout(
                                container.width, container.height, currentResolved, currentActiveFraction,
                                currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                            )
                        }
                    }
                }

                main.setOnTouchListener { view, event ->
                    val r = currentResolved
                    val streamW = r.mainStreamWidthPx
                    val streamH = r.mainHeightPx
                    if (streamW <= 0 || streamH <= 0 || view.width <= 0 || view.height <= 0) return@setOnTouchListener true
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        currentActions.onTouch(emptyList())
                    }
                    val virtualFullWidth = (view.width * (SplitScreenLayout.SCREEN_WIDTH.toFloat() / streamW.toFloat()))
                        .roundToInt().coerceAtLeast(1)
                    val virtualFullHeight = (view.height * (SplitScreenLayout.SCREEN_HEIGHT.toFloat() / streamH.toFloat()))
                        .roundToInt().coerceAtLeast(1)
                    currentActions.onTouch(CarTouchMapper.contacts(event, virtualFullWidth, virtualFullHeight))
                    true
                }

                var altFirstFrameRendered = false
                alt.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        altSurface = android.view.Surface(texture)
                        currentActions.onImmersiveSurfaceAvailable(altSurface)
                        applySplitLayout(
                            container.width, container.height, currentResolved, currentActiveFraction,
                            currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                        )
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        applySplitLayout(
                            container.width, container.height, currentResolved, currentActiveFraction,
                            currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                        )
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        currentActions.onImmersiveSurfaceAvailable(null)
                        altSurface?.release()
                        altSurface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                        if (!altFirstFrameRendered) {
                            altFirstFrameRendered = true
                            applySplitLayout(
                                container.width, container.height, currentResolved, currentActiveFraction,
                                currentDragging, currentSplitRenegotiating, currentLiveAltStreamWidthPx, currentEffectiveMainStreamWidthPx,
                            )
                        }
                    }
                }

                val relayoutHandler = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    applySplitLayout(
                        container.width,
                        container.height,
                        currentResolved,
                        currentActiveFraction,
                        currentDragging,
                        currentSplitRenegotiating,
                        currentLiveAltStreamWidthPx,
                        currentEffectiveMainStreamWidthPx,
                    )
                }
                main.addOnLayoutChangeListener(relayoutHandler)
                alt.addOnLayoutChangeListener(relayoutHandler)
                container.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (!currentIsActiveDestination) return@addOnLayoutChangeListener
                    applySplitLayout(
                        v.width,
                        v.height,
                        currentResolved,
                        currentActiveFraction,
                        currentDragging,
                        currentSplitRenegotiating,
                        currentLiveAltStreamWidthPx,
                        currentEffectiveMainStreamWidthPx,
                    )
                }
                container.tag = { r: SplitScreenLayout.Resolved, fraction: Float, isDraggingNow: Boolean, isRenegotiatingNow: Boolean, altStreamW: Int, mainStreamW: Int ->
                    applySplitLayout(container.width, container.height, r, fraction, isDraggingNow, isRenegotiatingNow, altStreamW, mainStreamW)
                }
                val initTotalW = totalWidthPx.roundToInt().coerceAtLeast(1)
                val initTotalH = FrameLayout.LayoutParams.MATCH_PARENT
                val initLeftW = (initTotalW * resolved.leftWidthPx / SplitScreenLayout.SCREEN_WIDTH.toFloat())
                    .roundToInt().coerceIn(0, initTotalW)
                val initRightW = initTotalW - initLeftW
                val (initMainX, initMainW) = if (!resolved.swapped) 0 to initLeftW else initLeftW to initRightW
                val (initAltX, initAltW) = if (!resolved.swapped) initLeftW to initRightW else 0 to initLeftW
                container.addView(
                    main,
                    FrameLayout.LayoutParams(initMainW.coerceAtLeast(1), initTotalH).apply { leftMargin = initMainX },
                )
                container.addView(
                    mainSwitchScrim,
                    FrameLayout.LayoutParams(initMainW.coerceAtLeast(1), initTotalH).apply { leftMargin = initMainX },
                )
                container.addView(
                    alt,
                    FrameLayout.LayoutParams(initAltW.coerceAtLeast(1), initTotalH).apply { leftMargin = initAltX },
                )
                container
            },
            update = { container ->
                val targetVis = if (isActiveDestination) View.VISIBLE else View.INVISIBLE
                if (container.visibility != targetVis) container.visibility = targetVis
                if (!isActiveDestination) return@AndroidView
                @Suppress("UNCHECKED_CAST")
                (container.tag as? (SplitScreenLayout.Resolved, Float, Boolean, Boolean, Int, Int) -> Unit)
                    ?.invoke(resolved, activeFraction, dragging, model.session.splitRenegotiating, liveAltStreamWidthPx, renderedMainStreamWidthPx)
            },
        )

        val totalWidthInt = totalWidthPx.roundToInt().coerceAtLeast(1)
        val leftW = if (dragging) {
            (totalWidthInt * activeFraction).roundToInt().coerceIn(0, totalWidthInt)
        } else {
            (totalWidthInt * resolved.leftWidthPx / SplitScreenLayout.SCREEN_WIDTH.toFloat()).roundToInt()
        }
        val rightW = totalWidthInt - leftW
        val (altX, altW) = if (!resolved.swapped) leftW to rightW else 0 to leftW
        val cardMode = resolved.altGlassCardMode
        val showCards = if (dragging) {
            altW >= 600
        } else {
            cardMode != SplitScreenLayout.AltGlassCardMode.NONE && altW > 0
        }
        val needSplitBackdropBlur = isActiveDestination && showCards && altW > 0 &&
            model.settings.immersiveGlassColor == 0xffffff
        LaunchedEffect(needSplitBackdropBlur, splitAltTextureView) {
            if (!needSplitBackdropBlur) return@LaunchedEffect
            while (true) {
                val tv = splitAltTextureView
                if (tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0) {
                    runCatching {
                        tv.getBitmap(splitBackdropRaw)
                        withContext(Dispatchers.Default) {
                            fastGaussianBlur(splitBackdropRaw, splitBackdropBlurred, radius = 12, passes = 3)
                        }
                        splitBackdropTick++
                    }
                }
                delay(120L)
            }
        }
        if (isActiveDestination && showCards && altW > 0) {
            val activeSplitBackdrop = if (needSplitBackdropBlur && splitBackdropTick > 0) splitBackdropBlurred else null
            ImmersiveGlassCards(
                model = model,
                actions = actions,
                modifier = Modifier
                    .offset { IntOffset(altX, 0) }
                    .width(with(density) { altW.toDp() })
                    .fillMaxHeight(),
                showMusicCard = if (dragging) {
                    altW > totalWidthInt * 0.72f
                } else {
                    cardMode == SplitScreenLayout.AltGlassCardMode.ALL_THREE
                },
                compactOneThird = if (dragging) {
                    altW < totalWidthInt * 0.45f
                } else {
                    cardMode == SplitScreenLayout.AltGlassCardMode.COMPACT_ONE_THIRD
                },
                backdropBitmap = activeSplitBackdrop,
                backdropVersion = splitBackdropTick,
                backdropLeftPx = 0,
                backdropWidthPx = altW,
                backdropHeightPx = totalHeightInt,
                backdropScaleX = splitAltScaleX,
                backdropDxPx = splitAltDxPx,
            )
        }

        // Draggable divider + double-tap handle to swap left/right streams; dims to 80% transparent after 5s idle.
        var handleWakeTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var handleIdleDimmed by remember { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(handleWakeTick, dragging, resolved.mode, resolved.swapped) {
            if (dragging) {
                handleIdleDimmed = false
            } else {
                handleIdleDimmed = false
                delay(5_000L)
                handleIdleDimmed = true
            }
        }
        val dividerHandleAlpha by animateFloatAsState(
            targetValue = when {
                dragging -> 1f
                isFullscreen -> 0f
                handleIdleDimmed -> 0.20f
                else -> 1f
            },
            animationSpec = tween(durationMillis = 350),
            label = "split_divider_idle_alpha",
        )
        val handleTouchWidthPx = with(density) { 36.dp.toPx() }
        val dividerCenterPx = (activeFraction * totalWidthPx).roundToInt()
        val handleX = (dividerCenterPx - handleTouchWidthPx / 2f)
            .coerceIn(0f, (totalWidthPx - handleTouchWidthPx).coerceAtLeast(0f))
            .roundToInt()

        if (activeFraction in 0.02f..0.98f) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(dividerCenterPx - 1, 0) }
                    .width(2.dp)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = dividerHandleAlpha }
                    .background(Color.White.copy(alpha = 0.55f)),
            )
        }

        var handleCoords by remember { androidx.compose.runtime.mutableStateOf<LayoutCoordinates?>(null) }
        Box(
            modifier = Modifier
                .offset { IntOffset(handleX, 0) }
                .width(36.dp)
                .fillMaxHeight()
                .onGloballyPositioned { handleCoords = it }
                .graphicsLayer { alpha = dividerHandleAlpha }
                .pointerInput(totalWidthPx, resolved.mode, resolved.swapped) {
                    detectTapGestures(
                        onTap = {
                            handleWakeTick++
                        },
                        onDoubleTap = {
                            handleWakeTick++
                            currentActions.applySplitScreenState(currentResolved.mode, !currentResolved.swapped)
                        },
                    )
                }
                .pointerInput(totalWidthPx, resolved.swapped) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pCoords = parentCoords
                        val hCoords = handleCoords
                        val downParentX = if (pCoords != null && hCoords != null && pCoords.isAttached && hCoords.isAttached) {
                            pCoords.localPositionOf(hCoords, down.position).x
                        } else {
                            handleX.toFloat() + down.position.x
                        }
                        var startedDrag = false
                        var latestFraction = currentResolved.dividerFraction
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (startedDrag) {
                                        handleWakeTick++
                                        val snapped = SplitScreenLayout.snapMode(latestFraction)
                                        dragging = false
                                        currentActions.applySplitScreenState(snapped, currentResolved.swapped)
                                    }
                                    break
                                }
                                val curParentX = if (pCoords != null && hCoords != null && pCoords.isAttached && hCoords.isAttached) {
                                    pCoords.localPositionOf(hCoords, change.position).x
                                } else {
                                    handleX.toFloat() + change.position.x
                                }
                                if (!startedDrag && abs(curParentX - downParentX) >= 1.5f) {
                                    startedDrag = true
                                    handleWakeTick++
                                    dragging = true
                                    latestFraction = currentResolved.dividerFraction
                                }
                                if (startedDrag) {
                                    change.consume()
                                    val nextFraction = (curParentX / totalWidthPx).coerceIn(0f, 1f)
                                    latestFraction = nextFraction
                                    dragFraction = nextFraction
                                }
                            }
                        } catch (t: Throwable) {
                            if (startedDrag) {
                                handleWakeTick++
                                dragging = false
                                dragFraction = currentResolved.dividerFraction
                            }
                            throw t
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.9f)),
                )
            }
        }

        if (!dragging && switchBannerText != null && !model.session.splitRenegotiating) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp + with(density) { 80.toDp() })
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(text = switchBannerText.orEmpty(), color = Color.White)
            }
        } else if (model.session.splitRenegotiating && resolved.mainVisible) {
            val (mainX, mainW) = if (!resolved.swapped) 0 to leftW else leftW to rightW
            if (mainW > 0) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(mainX, 0) }
                        .width(with(density) { mainW.toDp() })
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(text = "正在切换 Dock 模式…", color = Color.White)
                    }
                }
            }
        }
    }
}

private class FpsCounter {
    private var frames = 0L
    private var last = 0L
    @Synchronized fun frame() { frames++ }
    @Synchronized fun takePerSecond(): Float {
        val value = frames - last
        last = frames
        return value.toFloat()
    }
}

/**
 * 未连接时的空状态。
 *
 * 这一页的底色是 `videoBackground`（近黑），所以图标圆底与文字都直接用
 * 语义色本身，而不是浅底档——浅色块压在近黑底上会像贴纸。
 */
@Composable
private fun CarPlayEmptyState(
    model: CarUiModel,
    actions: CarUiActions,
    onBack: () -> Unit,
) {
    val dimens = CarTheme.dimens
    val session = model.session
    val icon = when (session.indicator) {
        CarStatusIndicator.ERROR -> CarIcons.Error
        CarStatusIndicator.WORKING -> CarIcons.Refresh
        else -> CarIcons.Link
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(dimens.spaceXxl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dimens.spaceM),
        ) {
            CarIconBadge(
                icon = icon,
                tint = indicatorColor(session.indicator),
                container = indicatorContainerColor(session.indicator),
                size = dimens.iconXl * 1.6f,
            )
            Spacer(Modifier.height(dimens.spaceS))
            Text(
                text = session.title,
                style = CarTheme.type.displayMedium,
                color = CarTheme.colors.onVideoSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = session.subtitle,
                style = CarTheme.type.bodyLarge,
                color = CarTheme.colors.onVideoSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.6f),
            )
            Spacer(Modifier.height(dimens.spaceM))
            Row(horizontalArrangement = Arrangement.spacedBy(dimens.spaceM)) {
                // 判据取状态机：`RECONNECT` 只在 FAILED 时入集，重连排期/重建中
                // 不可点——否则用户点一下就会绕过退避、重置自动重连的次数。
                CarButton(
                    text = "重新连接",
                    onClick = actions::reconnect,
                    enabled = CarUiAction.RECONNECT in session.availableActions,
                    size = CarButtonSize.Large,
                    icon = CarIcons.Refresh,
                )
                CarButton(
                    text = "返回主页",
                    onClick = onBack,
                    variant = CarButtonVariant.Secondary,
                    size = CarButtonSize.Large,
                )
            }
        }
    }
}

/** 调试日志浮层。半透明表面 + 等宽字体，可滚动。 */
@Composable
private fun DebugLogOverlay(
    logs: List<String>,
    modifier: Modifier = Modifier,
) {
    val dimens = CarTheme.dimens
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.lastIndex)
    }
    Box(
        modifier = modifier
            .fillMaxWidth(0.5f)
            .background(
                color = CarTheme.colors.overlaySurface,
                shape = CarTheme.shapes.medium,
            )
            .padding(dimens.spaceM),
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(logs) { _, line ->
                Text(
                    text = line,
                    style = CarTheme.type.mono,
                    color = CarTheme.colors.textSecondary,
                    modifier = Modifier.padding(vertical = dimens.spaceXs / 2),
                )
            }
        }
    }
}

private val hevcRangeCorrectionPaint: Paint by lazy {
    // Limited Range (16..235) -> Full Range 拉伸校正，消除 HEVC 黑位抬升泛白
    val scale = 1.14f
    val offset = -16f
    Paint().apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    scale, 0f, 0f, 0f, offset,
                    0f, scale, 0f, 0f, offset,
                    0f, 0f, scale, 0f, offset,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
}

private fun applyHevcColorRangeCorrection(view: TextureView, hevcEnabled: Boolean) {
    val targetPaint = if (hevcEnabled) hevcRangeCorrectionPaint else null
    if (view.tag === targetPaint) return
    view.tag = targetPaint
    view.setLayerType(View.LAYER_TYPE_HARDWARE, targetPaint)
}

private fun fastGaussianBlur(src: Bitmap, dst: Bitmap, radius: Int, passes: Int = 3) {
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0) return
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val r = radius.coerceIn(1, 16)
    val div = r * 2 + 1
    repeat(passes.coerceIn(1, 4)) {
        // Horizontal sliding-window pass
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -r..r) {
                val sx = k.coerceIn(0, w - 1)
                val c = pixels[rowOffset + sx]
                rSum += (c shr 16) and 0xff
                gSum += (c shr 8) and 0xff
                bSum += c and 0xff
            }
            for (x in 0 until w) {
                temp[rowOffset + x] = (0xff shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val removeIdx = (x - r).coerceIn(0, w - 1)
                val addIdx = (x + r + 1).coerceIn(0, w - 1)
                val cOut = pixels[rowOffset + removeIdx]
                val cIn = pixels[rowOffset + addIdx]
                rSum += ((cIn shr 16) and 0xff) - ((cOut shr 16) and 0xff)
                gSum += ((cIn shr 8) and 0xff) - ((cOut shr 8) and 0xff)
                bSum += (cIn and 0xff) - (cOut and 0xff)
            }
        }
        // Vertical sliding-window pass
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -r..r) {
                val sy = k.coerceIn(0, h - 1)
                val c = temp[sy * w + x]
                rSum += (c shr 16) and 0xff
                gSum += (c shr 8) and 0xff
                bSum += c and 0xff
            }
            for (y in 0 until h) {
                pixels[y * w + x] = (0xff shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val removeIdx = (y - r).coerceIn(0, h - 1)
                val addIdx = (y + r + 1).coerceIn(0, h - 1)
                val cOut = temp[removeIdx * w + x]
                val cIn = temp[addIdx * w + x]
                rSum += ((cIn shr 16) and 0xff) - ((cOut shr 16) and 0xff)
                gSum += ((cIn shr 8) and 0xff) - ((cOut shr 8) and 0xff)
                bSum += (cIn and 0xff) - (cOut and 0xff)
            }
        }
    }
    dst.setPixels(pixels, 0, w, 0, 0, w, h)
}
