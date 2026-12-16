# GeelyCarPlay 0.3.2 ——「仪表与导航」版块反编译台账

> 来源：`Geely/GeelyCarPlay-0.3.2-cs11-routed.apk`
> SHA256 `909D6282FD3576A0B26ACD7F4B718AE1999C558B1B192B02CBD3F476C5F88E97`
> 包名 `io.dushu.car`，`versionName=0.3.2-debug` / `versionCode=23`，minSdk 28 / targetSdk 37
> 证据来源：`GeelyCarPlay-反编译/geelycarplay_smali/`（baksmali 2.5.2）+ `_decompile/GeelyCarPlay-0.3.2-cs11-routed_src/`（jadx 1.5.1）+ `_decompile/geely_badcode/`（jadx `--show-bad-code` 补全）
>
> 标注约定：**✅ = smali 逐字/逐支核实**；**🔸 = jadx 结构化输出（已与 smali 抽查一致）**；**⚠️ = 推断或未复核**；**❌ = 曾被记录但已推翻（见 §12）**

---

## 0. 本版块边界

「仪表与导航」= iAP2 路线引导解码 → 统一快照 → 三条输出（HUD 桥 / 副屏投屏 / 自绘叠层）+ 仪表抢屏与生命周期 + 设置与持久化。

上游对照：本 APK 与 `shilapi/xcertplay`（DiPlay 的同一上游）同源，包名整体重写为 `io.dushu.car`，并新增：
`geely/`（吉利厂商层，73 类）与 `navigation/`（iAP2 路线引导 TLV 解码，7 类）。
`navigation/` 与 `GeelySelfDraw*`、`GeelyCluster*`、`GeelyHud*` 在 DiPlay / `_diplay-0215` 中**不存在**（已递归搜索确认）⇒ 属二次开发新增。

---

## 1. 类清单 ✅

| 包 | 类 | 职责 |
| --- | --- | --- |
| `navigation`（7） | `Iap2RouteState` / `Iap2Maneuver` / `Iap2LaneDecoder` / `Iap2LaneStore` / `Iap2RouteChange` / `RouteTlv` / `RouteGuidanceTlvsKt` | iAP2 路线/机动点/车道 TLV 解码与状态机 |
| `geely` 导航侧（8） | `GeelyNavigationOutput` / `GeelyNavigationSnapshot` / `GeelyNavigationStabilityGate` / `GeelyManeuver` / `GeelyLane` / `GeelyLaneGuidance` / `GeelyHudAdapter` / `GeelyHudPayload` | 快照产出、防抖、HUD 协议 |
| `geely` 仪表侧 | `GeelyDisplaySelector` / `GeelyDisplaySelection` / `GeelyDisplayDescriptor` / `GeelyClusterPresentation` / `GeelyClusterAirPlayConfig` / `GeelyClusterSurfaceOwner` / `GeelyClusterSurfaceSink` / `GeelyClusterSessionPolicy` / `GeelyClusterUiRequestGate` / `GeelyClusterContent(Store)` / `GeelyClusterModeState` / `GeelyClusterModeAction` / `GeelyClusterSafeArea(Store/EditorView)` / `GeelyClusterCalibrationPresentation` / `GeelyClusterSettingsActivity`(+`$calibrationMode$2$1`) / `GeelyAvmAvoidanceStore` / `GeelySourceRect` | 副屏选屏、投屏、会话策略、抢屏、安全区、设置 |
| `geely` 自绘侧 | `GeelySelfDrawContent` / `OverlayView` / `OutputWindow` / `Painter` / `Palette` / `Settings` / `Store` / `SettingsActivity`(+`SourcePreview`) / `SelfDrawTurn` / `GeelyFactoryArrows` / `GeelyMarquee` | 叠加层自绘导航 |
| `geely` 交互 | `GeelyDimModeController` / `GeelyDimModeObserver` / `GeelyFourFingerGesture` / `GeelyGestureAction` / `GeelySoftwareExit` / `GeelyCalibrationMode` / `GeelyCalibrationOverlay` | 抢屏反射、外部模式侦测、四指手势、退出还原、标定 |
| 宿主/编排 | `CarPlayController` / `CarPlayHostActivity` / `CarPlayBackgroundSession` / `Iap2IdentificationClient` / `Iap2Endpoints` | 接线、订阅、后台会话、端点表 |

---

## 2. 导航数据链与协议

- **调用链** ✅：`CarPlayController$sessionListener$1` → `geelyNavigationSessionId += 1` → `GeelyNavigationOutput.begin(id)`；
  `CarPlayController.onRouteFrame(frame)`（0x5001 转发 `onNowPlayingFrame`）→ `geelyNavigationOutput.onFrame(geelyNavigationSessionId, frame)`；
  关闭 → `clearAll()` + `removeCallbacks(geelyNavigationExpiryTick)` + `onGeelyNavigationClosed()`。
- **订阅（实证）** ✅：`Iap2IdentificationClient.MESSAGES_RECEIVED_FROM_PHONE = {43520,43522,43524,43525,59904,59905,0x5001,0x5201,0x5202,0x5204,44545,16728,16725,CARPLAY_AVAILABILITY}`，
  走 IdentificationInformation 的 **字段 7 `MessagesReceivedFromDevice`(U16_LIST)**；字段 6 为 `MessagesSentByAccessory`。
- **端点表（`Iap2Endpoints`）** ✅：`0x5200 StartRouteGuidanceUpdates`(配件→手机)、`0x5201 RouteGuidanceUpdate`、`0x5202 RouteGuidanceManeuverUpdate`、`0x5203 StopRouteGuidanceUpdates`(配件→手机)、`0x5204 LaneGuidanceInfoUpdate`(均手机→配件)、`0x5001 NowPlayingUpdate`。
  ⇒ `accept()` 对 `0x5203` 落 NONE 是因为它是 App **发出**的命令。
- 字段 30 `RouteGuidanceDisplayComponent`：`Identifier/Name/MaxCurrentRoadNameLength/MaxDestinationNameLength/MaxAfterManeuverRoadNameLength/MaxManeuverDescriptionLength/MaxGuidanceManeuverStorageCapacity/MaxLaneGuidanceDescriptionLength/MaxLaneGuidanceStorageCapacity`。
- TLV 格式与 `0x5201/0x5202/0x5204` 全表、`validFieldWidths` 白名单、HUD 协议全表：见 `.ai/HUD-BRIDGE-REVERSE.md`（**注意其 §4/§5.3/§6/§7.2/§7.4 已由本文件 §12 勘误**）。

---

## 3. 仪表模式状态机 `GeelyClusterModeState` ✅

状态位：`enabled(默认 true)`、`routeActive`、`manualCruise`、`manualCruiseAllowed`、`displayAvailable`、`firstFrameReady`、`modeActive`、`suppressedForRoute`

| 事件 | 行为 | 返回 |
| --- | --- | --- |
| `onEnabled(v)` | 未变→None；`!v` 清 manualCruise | `v ? enterIfReady() : exit()` |
| `onRoute(active)` | 未变→None；清 manualCruise；`!active` 清 suppressedForRoute+firstFrameReady | `active ? enterIfReady() : exit()` |
| `onDisplay(available)` | 未变→None；`!available` 清 firstFrameReady | `available ? enterIfReady() : exit()` |
| `onFirstFrame()` | firstFrameReady=true | `enterIfReady()` |
| `onStreamStopped()` | firstFrameReady=false | `exit()` |
| `onManualCruiseAllowed(v)` | `!v && manualCruise` → 清 manualCruise；若 `!routeActive` 清 firstFrameReady | `exit()` |
| `onManualOpen()` | 需 `canManualOpen`；`manualCruise = !routeActive`；清 suppressedForRoute 与 firstFrameReady | None（等新帧） |
| `onExternalOff()` | modeActive=false；清 manualCruise/firstFrameReady；`routeActive` 时置 `suppressedForRoute=true` | None |
| `onEnterFailed()` | modeActive=false；suppressedForRoute=true | — |
| `reset()` | 清全部 | `exit()` |

- `enterIfReady()` 需同时满足：`enabled && (routeActive||manualCruise) && displayAvailable && firstFrameReady && !modeActive && !suppressedForRoute`
- `isUiEligible() = enabled && (routeActive||manualCruise) && displayAvailable && !suppressedForRoute`
- `canManualOpen = enabled && (routeActive||manualCruiseAllowed) && displayAvailable && !modeActive`
- ⇒ **「首帧」是独立门槛**：窗口/Surface 就绪后仍须有解码帧才会 Enter（`onFirstDecodedFrame()` 或 `TextureView.onSurfaceTextureUpdated`）。

---

## 4. 抢屏与外部模式检测（三条独立路径）✅

1. **`GeelyDimModeController`（反射 eCarX）**：`Class.forName("com.ecarx.xui.adaptapi.diminteraction.DimMenuInteraction")`，`(Context)` 构造，方法 `switchNaviMode(int)` / `getNaviMode()`。
   `enterFullNavi()=switchNaviMode(3)`、`exitFullNavi()=switchNaviMode(1)`；失败 `Log.w("GeelyDimMode", "Mode N unavailable: …")`。
2. **`GeelyDimModeObserver`（logcat 线程）**：守护线程 `"geely-dim-observer"` 执行
   `logcat -T 1 -v raw DimMenuInteraction:D *:S`，行内含 `switchNaviMode naviMode:1` 且 `elapsedRealtime() > ignoreOwnOffUntilMillis` → 主线程 `onModeOff()`。
   `markOwnModeOff()` = `ignoreOwnOffUntilMillis = now + 1500ms`（防自己退出被回弹侦测）。
3. **`modePoll`（1.5 s 轮询）**：`mode.modeActive && dim.currentNaviMode() == 1` → `onExternalModeOff()`，再 `postDelayed(1500)`。

---

## 5. 画面与通道 ✅

- 副屏媒体通道号 **`ALT_TYPE = 111 (0x6f)`**，`TAG = "GeelyCluster"`（`GeelyClusterSurfaceOwner` 常量）。
- 媒体流类型语义：**110 = 主屏视频流**（`onStreamStopped(110)` → `mainFrameRenderedGeneration = generation` + `syncAvmAvoidance()`），**111 = 仪表副屏流**（→ `owner.onFirstDecodedFrame()`，带 generation 校验）。
- **`GeelyClusterPresentation extends Presentation`**：root(FrameLayout) → 裁剪容器 `canvasW×videoH`（gravity TOP|START）装 `TextureView`(opaque=false, alpha=0) → 叠加 `GeelySelfDrawOverlayView(canvasW×canvasH)`；
  `SurfaceTextureListener`：available → `onSurface(new Surface(texture))`；**updated → `onFirstFrame`**；destroyed → `onSurfaceGone(surface)` + `surface.release()`。
  对外 `setFullScreen / setNightMode / setNavigation(snapshot) / refreshSelfDrawSettings / setLocalNavigationVisible / setVideoVisible`。
- **`GeelySelfDrawOutputWindow`（独立浮窗路径）**：`createDisplayContext(display)`，SDK≥30 时 `createWindowContext(2038)`；`LayoutParams(canvasW, canvasH, 2038, 824, -3)`，gravity TOP|START，x=y=0；
  `show()` 先查 `Settings.canDrawOverlays`，`addView` 抛 `RuntimeException` → 诊断串 `"SelfDraw: 2038 unavailable <Ex>; using presentation"`。
- `syncSelfDrawWindow()` 启用判据 ✅：
  `enabled = (cardEnabled && card.valid()) || (hudEnabled && hud != null && hud.inside(GeelySourceRect.HUD)) || (extensionEnabled && extension != null && extension.valid()) || fullScreenCardEnabled || (lanesEnabled && laneCardY != null)`
  最后 `presentation?.setLocalNavigationVisible(selfDrawWindow == null)`（独立窗缺席时才用 Presentation 自带叠层，避免双绘）。
- `removePresentation()`：`applyMode(mode.onDisplay(false))` → 关独立窗 → `presentation.dismiss()` → `sink.clearSurface(111, surface)` → `displayId = null`。

---

## 6. 自绘渲染管线

### 6.1 内容模型 `GeelySelfDrawContent.from(snapshot, now)` ✅

过期为 null；`maneuver == null && lane == null` → null；`turn = classify(maneuver)`；
车道仅在 `laneCount ∈ 1..12` **且** `lanes.size == laneCount` **且** 索引集合 == `0 until laneCount` 时采用（按 index 排序），否则空；
`distance` 取 `maneuver.distanceMeters ≥ 0`；`road` = `maneuver.road`（空白 → `description`，再空白 → `snapshot.currentRoad`）；
`remainingDistance/Time` 取 `remainingMeters/Seconds ≥ 0`（时间向上取整分钟，≥60 分输出 `"H 小时 M 分钟"`）；
`roundaboutExit = type - 27`（仅 `type ∈ 28..46`）；`leftHandTraffic = drivingSide == 1`。
`distance(m)`：`<1000` → `"<m> 米"`，否则 `"%.1f 公里"`。

### 6.2 转向分类 `classify(maneuver)` ✅（smali 逐支）

先做三条文案特判（仅 `type ∈ {0,3,5}`）：隧道正则 `^(进入|驶入|通过).{0,60}隧道(?:[，,。].*|数字+单位)?$` → TUNNEL；沿路正则 `^(继续前行|保持直行|继续行驶|继续直行|沿当前道路继续行驶)(约?数字+单位)?(…)?$` → FOLLOW_ROAD。
再做途经点特判（`type ∈ {0,5,10,12,24,25,27}` 且 `^(到达|抵达|经过|途经|通过)(途经点|途径点|经由点|中途点).*$`）→ WAYPOINT。

| type | turn | type | turn |
| --- | --- | --- | --- |
| 1, 20 | LEFT | 4, 18, 26 | `(exitAngle != null ? exitAngle ∈ 1..180 : drivingSide == 1)` ? UTURN_RIGHT : UTURN |
| 2, 21 | RIGHT | 6 | ROUNDABOUT |
| 22, 49 | SLIGHT_LEFT | 7, 28..46 | ROUNDABOUT_EXIT |
| 23, 50 | SLIGHT_RIGHT | 19 | ROUNDABOUT_UTURN |
| 47 | SHARP_LEFT | 10, 12, 24, 25, 27 | ARRIVAL |
| 48 | SHARP_RIGHT | 3 | STRAIGHT |
| 13, 52 | KEEP_LEFT | 5 | FOLLOW_ROAD |
| 14, 53 | KEEP_RIGHT | 11 | START |
| 其他 | UNKNOWN | | |

未命中则按文案兜底：`^(向|往)?(右前方|右前)([行驶转入].*)?$`→SLIGHT_RIGHT；左前→SLIGHT_LEFT；`^(靠右|保持右侧|沿右侧).*$`→KEEP_RIGHT；`^(靠左|保持左侧|沿左侧).*$`→KEEP_LEFT；{继续前行,继续行驶,沿当前道路继续行驶}→FOLLOW_ROAD；{进入隧道,驶入隧道,通过隧道}→TUNNEL；否则 UNKNOWN。

### 6.3 绘制 `GeelySelfDrawPainter.draw()` 🔸

设计空间恒为 **1920×1080**（`OverlayView.onDraw` 里 `canvas.scale(w/1920, h/1080)`）。返回「是否需要下一帧」（任一文本溢出触发跑马灯）。

| 区域 | 条件 | 内容（局部坐标） |
| --- | --- | --- |
| card `(1165,720,364,112)` | cardEnabled | scale `w/364,h/112`；`baseCard` = 箭头(6,16,80) + 距离(108,16,250,40) + 路名(108,68,250,28,次要色) |
| hud `(0,720,228,186)` | hudEnabled 且 `hud.inside(HUD=(0,720,728,186))` | scale `w/228,h/186`；箭头(86,50,56,白) + 距离(0,121,228,19,居中) + 路名(0,145,228,18,居中) + 车道(0,10,228,25,带分隔) |
| fullScreenCard `(1435,273,364,166)` | fullScreen && fullScreenCardEnabled | scale `w/364,h/166`；baseCard + y=113 分隔线(α77) + `"剩余" + [剩余距离, 剩余时间(分钟→分)] 非空项空格连接`(18,126,328,26,staticFit) |
| extension（可 null） | extensionEnabled | 剩余距离(8, 5%, w−16, 40%) + 剩余时间(8, 55%, w−16, 40%, 次要色) |
| laneCard | fullScreen && lanesEnabled && 车道非空 && laneCardY != null | `laneCardRect(n,y)`：`w = n*50+80+(n−1)*10`、`x = (1920−w)/2`、`h = 93`；仅当 `y+93 ≤ 720` 才画（背景 α77，车道带 gap=10） |
| menu 背景 `(728,720,437,360)` | `drawMenuBackground()`（设置页预览用） | 圆角背景 |

- `region(area){draw}`：`valid()` 时 save → clipRect → translate(area.x, area.y) → draw → restore（唯一区域合成原语）。
- `background()`：圆角半径 10；默认不透明度 255，车道卡 77。
- `paintFor(v,h,color)`：按 `textSize=h` 量高度后乘 `h/bounds.height()`，把字高**精确拟合**到 h。
- `textRow(...)`：距离行按 `^([0-9.]+)\s*(.*)$` 拆数值/单位；单位 `h*0.68`、间隔 2px、空单位补 `"米"`；垂直居中 `baseline=(h−b.height)/2+y−b.top`；**返回「非 staticFit 且 width > w」作为动画标志**。
- `lanes(...)`：separators 模式 `step=min(40, w/n)`、图标 `min(25,step)`；否则 `step=gap+50`、图标 50；每角度 `filter{ -180..180 }.distinct()`，逐个 `rotate(angle, cx, y+h/2)` 画 `STRAIGHT` 形状；**高亮角满色，其余 `color&0xFFFFFF|0x80000000`**；分隔线 α77。

### 6.4 调色与跑马灯 ✅

- `GeelySelfDrawPalette.forNight(night)`：背景 `rgb(38,50,65)` / `rgb(239,239,239)`；前景 白 / 黑；次要色 = 前景 `| 0x80000000`。
- `GeelyMarquee.offset(tw, aw, t)`：`overflow=max(tw−aw,0)`；`travel=(overflow/30)*1000`；`cycle=max(3000+travel,1)`；`phase=t%cycle`；返回 `min(max(phase−1500,0)/1000*30, overflow)` ⇒ 停 1.5 s 后以 **30 px/s** 单向滚动回绕。
- 夜间态 = `DarkModeKt.isDarkMode(uiMode)`，并跟随 `onConfigurationChanged`。

---

## 7. 坐标系、默认几何与持久化 ✅

| 项 | 值 |
| --- | --- |
| 设计空间 | **1920×1080**（`GeelyClusterSafeAreaEditorView.WIDTH/HEIGHT`） |
| 副屏 selection | `(displayId, 1920, 1080, 720)` ⇒ `transparentLowerHeight = 360` |
| 选屏条件 | `isEcarx && 唯一 非默认 && 1920×1080` 的 Display，否则 null |
| `isEcarx` | `(MANUFACTURER+" "+BRAND).lowercase` 含 `ecarx`/`geely`，**或** 存在系统级 `com.ecarx.*` / `com.geely.*` 应用（`flags & FLAG_SYSTEM`） |
| 安全区默认 | `(0,0,1865,660)`；`normalized` 约束 `w∈[min(300,W),W]`、`h∈[min(200,H),H]`，x/y 夹入 |
| HUD 条 | `GeelySourceRect.HUD = (0,720,728,186)` |
| 自绘默认 | card `(1165,720,364,112)`、hud `(0,720,228,186)`、fullScreenCard `(1435,273,364,166)`；开关 true/true/false/true/true |
| laneCardY 合法域 | `0..627`（`GeelySelfDrawStore` 用 `< 628`；对话框用 `0..627`） |
| prefs 文件 | `geely_cluster_safe_area` |
| 键 | `cluster_enabled`(true)、`display_id`(**2**)、`allow_manual_cruise`(false)、`x/y/width/height`(435/118/1378/544)、`canvas_width/height`、`iphone_navigation_card`(false)、`iphone_navigation_alignment`(0，夹 0..2)、`iphone_map_layout_trial`(false)、`self_draw_*`（其中 `self_draw_<name>` = `"x,y,w,h"`；`self_draw_hud_cleared`；`self_draw_lane_card_y` 默认 −1；旧键 `self_draw_media_strip_enabled` 被 remove） |
| AVM | prefs `geely_avm_avoidance`；`enabled`(false)；`area()` 只产**左内边距** `MainViewAreaGeometry.leftInset(width, hostWidth, hostOriginX)`；按 `Build.FINGERPRINT` 记忆 `open`/`closed` 原始值判可见性；`nativePropertySupported() = Build.DEVICE == "kx11_high"` |
| AirPlay cluster 配置 | `GeelyClusterAirPlayConfig.forSelection(selection, area, content)` → `AirPlayDisplayConfig(canvasW, canvasH, …, insets=AirPlayInsets(0, transparentLowerHeight, 0, 0), safeArea=area.toInsets(canvasW,canvasH), safeAreaDrawOutside=false, videoOutsets=content.url(), …)` |
| 内容 URL | `maps:/car/instrumentcluster?showCompass=user&showETA=yes&showSpeedLimit=user&maneuverLayout=<left|right|top>Aligned`（卡片模式）/ `maps:/car/instrumentcluster/map[?maneuverLayout=…]`（纯地图、试版式）；对齐数组 `[leftAligned, rightAligned, topAligned]`，`coerceIn(alignment,0,2)` |

---

## 8. 手势 / 校准 / AVM ✅

- **`GeelyFourFingerGesture.onEvent(pointerCount, action, cx, cy)`**：`action==0` reset；`action==5 && pointerCount==4 && !consuming` → 进入 consuming/tracking 并记起点；`!consuming` → None；`action∈{1,3}` → reset；`action==2 && pointerCount==4 && tracking && !fired` 时 `dx=cx−startX, dy=cy−startY`：
  `−dx ≥ 72 && −dx ≥ 1.15*|dy|` → **OpenCluster**（置 fired）；否则 `dy ≥ 72 && dy ≥ 1.15*|dx|` → **OpenSettings**（随后 reset）；否则 None。**返回 selected**（不是 None）。
- **`GeelyCalibrationMode`**：`start()` → `switch(3)` 且记录 entered；`stop()` → 若 entered 则 `switch(1)` 并清标志。`GeelyClusterSettingsActivity$calibrationMode$2$1` = 方法引用 `GeelyDimModeController::switchNaviMode`。
- **`GeelyCalibrationOverlay`**：顶部 720px 90α 黑罩 + 6px 绿框标安全区（从 1920×1080 缩放）。
- **`GeelySoftwareExit.restore(context)`**：仅当 `GeelyDisplaySelector.detect(context) != null` 时；`currentNaviMode()==3` 才 `exitFullNavi()`；日志 TAG `"GeelyDimMode"`。
- **AVM 联动**：`syncAvmAvoidance()` 依 `enabled && nativePropertySupported` 启停 `GeelyAvmPropertyObserver`；raw → `GeelyAvmPropertyState.parse` → `mainViewAreaState.setAvmVisible`；活动会话 `supportsMainViewAreaControl()` 且主屏首帧已出时 `avmSequence++` → `sendAvmArea(session, seq, 0)` → `mainViewAreaState.pendingIndex()` → `session.requestMainViewArea(index)`；`applyAvmOutputFraction()` 用 `MainVideoRenderer.setOutputFraction`，退化为 `Matrix.setScale(f,1)+postTranslate(w*(1−f),0)`。

---

## 9. 宿主接线 ✅

- **`createAirPlayConfig(size)`**：算 display/safeArea 后：
  `selectedDisplayId = store.displayId()` → `clusterSelection = selector.detect(this, selectedDisplayId)` → `clusterArea = store.load()` → `clusterEnabled = store.isEnabled()` → `clusterSessionPolicy = GeelyClusterSessionPolicy(clusterEnabled, selectedDisplayId, clusterSelection)`；
  `AirPlayConfig(…, display, cluster = GeelyClusterAirPlayConfig.forSelection(policy.advertisedSelection, clusterArea, GeelyClusterContentStore.load(this)), …)`；
  日志 `"Cluster request enabled=… displayId=… canvas=WxH visibleHeight=V core=WxH@x,y"`。
- **回调分发（关键差异）**：`onGeelyNavigationSnapshot` → **仪表直连** `owner.onNavigationSnapshot(snapshot)` **且** `gate.accept(snapshot)`；稳定门输出 → `hud.onSnapshot(snapshot)`。
  ⇒ **副屏吃原始快照；只有 HUD 经过 `GeelyNavigationStabilityGate`（2 s 防抖）**。`onGeelyRouteActive` → `owner.onRouteActive(active)`；`onGeelyNavigationClosed` → `owner.onNavigationSnapshot(null)` + `gate.close()` + `hud.close()`。
- **`createMediaSink(videoW, videoH, clusterW, clusterH, generation)`**：回调解引用见 §5（110/111）。
- **`syncClusterSessionSettings()`**：`policy.onSettings(enabled, selectedId)` 非空 → `owner.onGlobalEnabled(v)` + 日志 `"Cluster: enabled/disabled during current connection"`；`displayChangeDeferred` → 日志 `"Cluster: selected output ID N applies at next connection"`。
- **`wireClusterUiRequests(owner, target, generation)`**：
  `gate = GeelyClusterUiRequestGate({controller===target && generation==restartGeneration && !shuttingDown}, {visible -> controller.requestClusterUi(visible, GeelyClusterContentStore.load(this).url())})`；
  `owner.onClusterUiRequest = {gate.request(…)}`、`owner.onClusterUiShowRequest = {done -> …}`，均在 `airPlayCommandExecutor` 上调度；generation/状态不符时回调 `false`。
- **`CarPlayBackgroundSession`**：静态单例持 `controller/sink/width/height/owner/geelyClusterOwner/clusterSessionPolicy/stopAction`；`stop()` 串行化（`stopping` + `stopWaiters`）；`clear(expected, keepOwner)` 关闭 owner 并清引用，`keepOwner=false` 时额外 `AndroidMediaSink.resetMediaFocusContinuity()`。
- **`GeelyClusterSurfaceOwner` 对外三口**：`onClusterUiRequest:(Boolean)->Unit`、`onClusterUiShowRequest:((Boolean)->Unit)->Unit`、`onFirstFrame:()->Unit`；手动重开走 **token 校验**（`manualRequestToken`，过期回应丢弃）。
- **`GeelyClusterSurfaceOwner` 构造**：`(context, diagnostic: (String)->Unit = {}, selectedDisplayId: Int = store.displayId(context))`；注册 `DisplayManager.DisplayListener`（added/changed/removed → `refresh()`）、prefs 监听（键以 `self_draw_` 开头 → `refreshSelfDrawSettings()`）；`mode.onManualCruiseAllowed(store.manualCruiseAllowed())`、`mode.onEnabled(store.isEnabled())`；`modeObserver.start()`；`postDelayed(modePoll, 1500)`。
- `applyMode(action)`：**Enter** → `dim.enterFullNavi()`（`switchNaviMode(3)`），失败 → `mode.onEnterFailed()`，成功 → `setVideoVisible(true)`；**Exit** → `setVideoVisible(false)` + `modeObserver.markOwnModeOff()` + `dim.exitFullNavi()`（`switchNaviMode(1)`）；末尾统一 `syncLocalMode()`（把 `mode.modeActive` 同步给 Presentation 与独立窗的 fullScreen）。

---

## 10. 设置页 ✅

### 10.1 `GeelyClusterSettingsActivity`

标题「仪表地图与安全区域」；开关「启用仪表全屏地图（默认开启）」→ `store.setEnabled`；「选择 HDMI 输出 ID」→ `descriptors()` 列表（`ID n · W×H · 副屏/主屏（不可用于仪表）`）；摘要规则：找不到→「未检测到该屏幕」、主屏→「这是主屏，不能用于仪表」、非 1920×1080→「当前版本仅支持 1920×1080 仪表画布」、`detect()==null`→「当前车机不支持此仪表输出」、否则「可用；更改 ID 后下次连接 CarPlay 生效」。
编辑器高 **480dp**（smali `const/16 0x1e0`）；「手动输入坐标」（`x,y,w,h`，按 `,`/`，`/空格切分且须 4 个，标题 `Cluster coordinates: x,y,width,height`）、「恢复吉利默认安全区域」、「在仪表预览／关闭预览」（`GeelyClusterCalibrationPresentation` + `calibrationMode.start/stop`，失败日志 TAG `"GeelyClusterSettings"`）、「导航卡片与 HUD」→ `GeelySelfDrawSettingsActivity`、「完成」；`onStop()` 必 `stopPreview()`。

### 10.2 `GeelySelfDrawSettingsActivity`（748 行，程序化 UI）

- 分区「显示控制」四个开关：「仪表导航卡片」「全屏导航卡片」「HUD 导航提示」「车道提示」（说明文案已取全文）。
- 位置校准：`editRegion("card")` / `("fullscreen")` / `("hud")` / `editLaneY()`；`SourcePreview` 实时预览；分区「自定义扩展」：开关「自定义剩余信息」+ `editRegion("extension")`。
- 「管理悬浮窗权限」（无权限页则 Toast「车机未提供此权限页面」）；`onResume` 写 `self_draw_permission_refresh = System.nanoTime()` 触发 owner 刷新。
- 「恢复原厂导航位置？」只重置 card/fullScreenCard/hud；「清除区域」把 hud 置 null。

**`editRegion` 掩码（smali 字面量已逐条命中）**

| key | 掩码 | smali | 含义 |
| --- | --- | --- | --- |
| `hud` | 991 | `0x3df` ×2 | 只替换 hud（保存 / 清除） |
| `card` | 1007 | `0x3ef` ×1 | 只替换 card |
| `fullscreen` | 767 | `0x2ff` ×1 | 只替换 fullScreenCard |
| `extension`（默认分支） | 959 | `0x3bf` ×2 | 只替换 extension（保存 / 清除） |
| laneCardY（`editLaneY`） | 511 | `0x1ff` ×2 | 只替换 laneCardY（保存 / 清除） |

校验：4 值均可 `toIntOrNull` → `GeelySourceRect` 须 `valid()`；`hud` 还须 `inside(GeelySourceRect.HUD)`；否则 Toast「请输入有效源区域；HUD导航区域必须位于已知HUD取画范围内」。`editLaneY` 须 `0..627`，否则 Toast「请输入0～627的源Y」。

**`SourcePreview.onDraw`（预览示意）**：letterbox 缩放居中，底色 `rgb(8,13,20)`；描边并标注 7 个区域 —— (0,0,1920,720) 绿 `0xFF00FF00`「仪表地图源区 1920×720」；`HUD` 红 `0xFFFF0000`「HUD源区」；(728,720,437,360) 橙 `rgb(255,150,20)`「仪表菜单源区」；card 青 `0xFF00FFFF`「卡片源区」；hud 黄 `0xFFFFFF00`「导航子区」；extension 品红 `0xFFFF00FF`「自定义扩展」；fullScreenCard 青「全屏导航源区」。
用**内建样例快照**真实渲染：`maneuver(type=3 直行, drivingSide=0, road="进入 人民路 · 长文字横向滚动样例", remainingMeters=12500, remainingSeconds=900, index=0)`、`lane(eventId=0, laneCount=2, [lane0(角度[-90], status=1 GOOD, highlight=-90), lane1(角度[0], status=0 NOT_GOOD)])`、`expiresAt=now+10s`；预览强制 `cardEnabled=true / hudEnabled=(hud!=null) / extensionEnabled=(extension!=null) / lanesEnabled=false / fullScreenCardEnabled=true`；`draw(..., fullScreen=true)`；`isAttachedToWindow()` 时每 33 ms 重绘。

---

## 11. 箭头矢量库 `GeelyFactoryArrows`

- `icons: Map<String, Icon>`，`Icon(width, height, List<Path>)`，Path 由 `PathParser.createPathFromPathData(<SVG 串>)` 生成（多数 `setFillType(EVEN_ODD)`）。
- **43 图标 / 58 条 path**；42 个为 140×140，`autosdk_auto_landback_0`（车道箭头）为 **44×58**。
- `pathAlphas`（8 条，均 `[0.2f, 1.0f]`）：`sou11 / sou12 / sou17 / sou18 / sou24 / sou28 / sou70 / sou71` —— 与清单交叉核对一致（这 8 个均恰好 2 条路径；路径 0 为环/头，路径 1 为箭杆）。
- `turn → 图标名`：LEFT→sou2、RIGHT→sou3、SLIGHT_LEFT→sou4、SLIGHT_RIGHT→sou5、SHARP_LEFT→sou6、SHARP_RIGHT→sou7、FOLLOW_ROAD→sou20、UTURN_RIGHT→sou19、TUNNEL→sou16、WAYPOINT→sou10、START→neutral_start、UTURN→sou8、KEEP_LEFT→sou71、KEEP_RIGHT→sou70、ROUNDABOUT→(左行?sou17:sou11)、ROUNDABOUT_EXIT→(左行?sou18:sou12)、ROUNDABOUT_UTURN→(左行?sou28:sou24)、ARRIVAL→sou15、UNKNOWN→neutral_start、**STRAIGHT 与其他→sou9**；`ROUNDABOUT_EXIT && roundaboutExit∈1..10` → `"autosdk_hud_sou" + ((左行?59:49) + exit)`（50–59 / 60–69）；`lane=true` → `autosdk_auto_landback_0`。
- 绘制：`scale = size / max(icon.w, icon.h)` → `clipRect(x,y,x+size,y+size)` → 居中 `translate` → `scale` → 逐路径 `alpha = color.alpha × pathAlphas?[i] ?: 1` → `drawPath`。
- **全量数据**：`.ai/GEELY-ARROWS-EXTRACT.md`（43 图标 × 命名 SVG path-data，62 KB）。

---

## 12. 勘误台账 ❌→✅

| # | 位置 | 曾记录（错） | 实测（正确） | 证据 |
| --- | --- | --- | --- | --- |
| 1 | `Iap2RouteState.validFieldWidths` | 极性反（命中白名单即失败） | 宽度**不在**白名单即失败；`0x5201 && id13 && 偶数且 ≤64` 放行 | smali 分支逐条 |
| 2 | `.ai/HUD-BRIDGE-REVERSE.md` §7.2 `turnKind` | 2/21/23/53→2、4/18/26→2、10/12/24/25/27→10、13→7、14→3、默认→3 | →3 / →5 / →24 / →11 / →12 / →0 | `GeelyHudAdapter$Companion.turnKind` smali 逐支 |
| 3 | 同上 §4 清空车道事务码 | 3 | **12**；发布车道 **11** | `clearLanes` smali（`const/16 v2, 0xc`） |
| 4 | 同上 §5.3 `writeLegacy` | 7 字段 | **12 个写入**（见 HUD 台账勘误块） | `writeLegacy` smali |
| 5 | 同上 §6 `lanePublished` 门闩 | 有「只发一次」门闩 | **不存在**；该字段只被 `clearLanes` 读 | 全类引用扫描（仅 5 处） |
| 6 | 同上 §7.4 `nativeTurnId` | 缺 13/14/19 | 13→0x95(149)、14→0x96(150)、19→0x75(117) | `Companion.nativeTurnId` smali |
| 7 | `GeelyFourFingerGesture.onEvent` | jadx 渲染为「永远 return None」 | 实际 **return selected** | 该法 smali（`return-object v3`） |
| 8 | 箭头路径数（我用的「分块计数法」） | sou7=6、sou10=2 等 | 采用「名称区间计数 + 数组长度」两法互证 | 见 §13 |
| 9 | 编辑器 `GeelyClusterSafeAreaEditorView` 的 HUD 条颜色 | `rgb(26,42,48)`（按 jadx 的 `ComposerImplKt.nodeKey` 符号名猜的） | **`rgb(125,42,48)`**（smali `const/16 v2, 0x7d`） | `onDraw` smali 逐字 |

> 教训（已作为后续流程）：**jadx 会把常量替换成库符号（`ComposerImplKt.nodeKey`、`PointerIconCompat.TYPE_CROSSHAIR`、`TextFieldImplKt.AnimationDuration`、`SieveCacheKt.NodeLinkMask`…），一律回 smali 取字面量，不再按符号名推断。**

### 12.1 第二轮（还原产物对抗式自审）勘误 —— 全部为「Kotlin 合成默认构造掩码」类误差

> 方法：把 `geely/` + `navigation/` 两包内**所有** `DefaultConstructorMarker` 构造与 `*$default/copy$default` 调用的**掩码寄存器**机械抽取（脚本 `_scratch/audit-default-masks.ps1`，共 89 处），逐条与还原源码对照。
> 掩码语义：`mask & (1 shl i) != 0` ⇒ 第 i+1 个参数**被省略**，取默认值 —— 因此「源码里显式写了某个参数」与「掩码位为 1」互斥，可机械判定。

| # | 位置（还原产物） | 曾记录（错） | 实测（正确） | 证据 |
| --- | --- | --- | --- | --- |
| 10 | `GeelyClusterAirPlayConfig.forSelection` | `primaryInputDevice = 0` | **省略 ⇒ 取上游默认 `1`** | smali 掩码 `0x42c`（bit5=0x20 置位）+ `AirPlayDisplayConfig` 合成构造 `and-int/lit8 p13, p12, 0x20 … const/4 p6, 0x1` |
| 11 | 依赖桩 `AirPlayDisplayConfig` 默认值 | `fps=0`、`primaryInputDevice=0`、`alternateViewAreas=null` | `fps=60`(0x3c)、`primaryInputDevice=1`、`alternateViewAreas=emptyList()`（**非空**，真构造有 `checkNotNullParameter`） | 同上一行 smali |
| 12 | `GeelySelfDrawSettingsActivity$SourcePreview.settings` 初值 | 四个开关全 false、hud=null | **`GeelySelfDrawSettings()`**（cardEnabled/hudEnabled/lanesEnabled/fullScreenCardEnabled 全 true，card=(1165,720,364,112) 等默认值） | smali 构造掩码 `0x3ff`（全参省略）+ `GeelySelfDrawSettings` 合成构造默认表 |
| 13 | 预览 `settings.copy(...)` | 多传了 `lanesEnabled = false` | **省略**（保持当前值） | smali `copy$default` 掩码 `0x378`：仅 cardEnabled/hudEnabled/extensionEnabled/fullScreenCardEnabled 传入 |
| 14 | `GeelySelfDrawPainter`：baseCard / HUD 的箭头 | `segmented = false` | **省略 ⇒ 默认 `true`** | 两处 `arrow$default` 掩码 `0x40` + `arrow$default` 内 `const/4 v1, 0x1` |
| 15 | ~~`GeelySelfDrawPainter.draw` 全屏车道条判据~~ **（本条为误判，已撤销）** | 原稿 `area.y + area.height <= 720` | ❌ **原稿本来正确**。当时误判成因：读 smali 时用正则行过滤器，把 `:3184 add-int/2addr v7, v9` 滤掉，误以为 `getHeight()` 取值被丢弃 | 未过滤原文 `GeelySelfDrawPainter.smali:3176-3188`（getY→v7、getHeight→v9、**add-int/2addr v7,v9**、const/16 v9,0x2d0、if-gt v7,v9）；第三方 REA+JADX 独立反编译得 `area3.getY() + area3.getHeight() <= 720` |
| 16 | `GeelyClusterSurfaceOwner.syncSelfDrawWindow` 建窗判据 | `if (!candidate.show()) selfDrawWindow = candidate` | **`if (candidate.show()) selfDrawWindow = candidate else candidate.close()`** | smali `if-eqz v2, :cond_d2 → close()`；`GeelySelfDrawOutputWindow.show()` 成功路径 `move v1, v2(=1)` 返回 true |
| 17 | 依赖桩 `MainViewAreaGeometry.leftInset` | 整数除法后再取整 | **先双精度乘除、再 `Math.round`**：`Math.round(blocked.toDouble() * canvasWidth / hostWidth)` | smali `int-to-double / mul-double / div-double / Math.round` |
| 18 | `GeelyClusterModeState` 访问器命名 | `modeActiveValue` / `routeActiveValue` / `isModeActive` | **`isFullMapActive` / `hasActiveRoute`**（JVM `isFullMapActive()` / `getHasActiveRoute()`，无第三个访问器） | smali 方法表 + `d2` 元数据 |

> **第二轮追加教训（#15 撤销后新增）**：**读 smali 一律整段读，禁止用正则行过滤器筛行。**
> 本轮 #15 的错误正因过滤串里没有算术指令（`add-int`/`sub-int`/`mul-int`…），关键行被静默滤掉后做出了错误推断。
> 对冲手段：关键判断必须同时用**未过滤原文** + **第二套独立引擎**（本项目用 REA/JADX headless 0.7.1，见 `仪表与导航-还原/docs/09`）交叉验证；两者不一致时以未过滤原文为准并复查。

---

## 13. 复核方法与证据清单

| 结论 | 方法 | 结果 |
| --- | --- | --- |
| 箭头 43 图标 / 58 path | ①smali `createPathFromPathData` 调用计数 ②jadx Path 局部变量计数 ③「名称→上一名称区间」计数 ④数组字面量元素数 | 四处一致，**0 差异** |
| `classify()` 类型→转向 | 逐支读 `GeelySelfDrawContent$Companion.classify` smali，确认比较常量 v1=2/v2=3/v6=5/v7=10/v9=12/v10=24/v11=25/v12=4/v13=27/v15=6/v3=7 与字面量 0x14/0x15/0x16/0x31/0x17/0x32/0x2f/0x30/0xd/0x34/0xe/0x35/0xb/0x12/0x1a/0x1c/0x13 | 与本文 §6.2 表一致 |
| copy 掩码 991/1007/767/959/511 | 在 `GeelySelfDrawSettingsActivity.smali` 中检索字面量 `0x3df`/`0x3ef`/`0x2ff`/`0x3bf`/`0x1ff` | 出现次数 2/1/1/2/2，且与 `copy$default` 位序自洽 |
| 几何常量 | 回查 `GeelySelfDrawSettings` / `GeelyClusterSafeArea` / `GeelySelfDrawPainter` / `GeelySourceRect` smali 中的 `const/16` 字面量 | 1165/720/364/112/228/186/1435/273/166、1865/660、300/200、728/437/360、93/50/80/10、728/186 全部命中 |
| 编辑器/预览颜色 | `onDraw` smali 逐字读 `Color.rgb(...)` 实参 | 编辑器 25,31,40 / 38,91,55 / **125,42,48** / 39,96,143；预览 7 区颜色全部命中（含 255,150,20 与四个 `const` 形式） |
| laneCardY 域 | `GeelySelfDrawStore` 的 `0x274`(628) + `if-ge`；对话框的 `0x273`(627) | 有效域 0..627 |
| jadx 符号常量 | `Ch341I2cTransport.START/STOP`、`CarUnit.MILES_PER_HOUR`、`LocationRequestCompat.QUALITY_LOW_POWER`、`DNSConstants.RESPONSE_MAX_WAIT_INTERVAL`、`TextFieldImplKt.AnimationDuration`、`WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND`、`SieveCacheKt.NodeLinkMask` | 依次 116/117、103、104、115、150、480、Int.MAX —— 均回 smali 取字面量 |

### 13.1 第二轮机械核对（脚本化、可复跑）

| 核对项 | 方法 | 结果 |
| --- | --- | --- |
| 全量「省略参数」掩码 | `_scratch/audit-default-masks.ps1` 扫 `geely/`+`navigation/` 全部 `.smali`，抓 `DefaultConstructorMarker` 构造与 `$default` 调用的掩码寄存器并回溯其 `const` 赋值 | **89 处**全部列出并逐条人工判定（产出 12.1 的 #10–#18） |
| 类覆盖完整性 | `_scratch/audit-inventory.py`：按 `.source "X.kt"` 倒排，统计本模块 27 个原文件对应的全部 smali 类 | **82 类 / 27 文件**，与还原源码逐一对应（唯一“缺”项 `RouteGuidanceTlvsKt` 为顶层函数的文件门面类，Kotlin 隐式生成） |
| 字面量对账 | `_scratch/audit-literals.py`：还原 `.kt` 的字符串/数值字面量 vs 对应原文件全部 smali 的字面量集合（含指令立即数、`const-wide`、字符串内数字） | 数值差异 **0**；字符串差异全部为 Kotlin 模板展开/拼接（`"前缀" + "$x"`）与注释文字，逐条人工判定无实质差异 |
| 字符串近似复核 | `_scratch/audit-strings-diff.py`：对“不完全一致”的字符串用 difflib 找 smali 最近邻并给出比值 | 仅 6 条，全部确认为拼接/正则分段，无文案错字 |

---

## 14. 剩余未转写项：**已清零** ✅

| 原项 | 状态 |
| --- | --- |
| 1. `GeelyFactoryArrows` 43 条 SVG path-data 本体 | ✅ 全量提取 → `.ai/GEELY-ARROWS-EXTRACT.md`（43 图标 / 58 path） |
| 2. `GeelySelfDrawSettingsActivity` 文案与控件逐字副本 | ✅ 完成 → 本文件 **§16.1 / §16.2** |
| 3. `GeelyClusterSettingsActivity$calibrationMode$2$1` | ✅ 确认 = 方法引用 `GeelyDimModeController::switchNaviMode`；该页全部文案 → **§16.4** |

⇒ 「仪表与导航」版块 **80 类**的实现（含全部私有方法与内部类）、箭头矢量数据本体、两页设置界面的全部文案与控件，均已逐字落实，**无遗留项**。

---

## 15. 索引

- HUD 协议与导航解码：`.ai/HUD-BRIDGE-REVERSE.md`（**含勘误块**）+ 本文件 §2
- 箭头矢量：`.ai/GEELY-ARROWS-EXTRACT.md`
- 自绘视觉（早前版本）：`.ai/SELFDRAW-REVERSE.md`（注意其结论以本文件为准，本文件为最新一次 smali 复核）

---

## 16. 设置页 UI 全量清单（逐字，§14 清零用）

### 16.1 `GeelySelfDrawSettingsActivity` 结构 🔸（掩码/条件为 smali 实证）

**主题常量**（类静态字段）：`BG = rgb(12,17,27)`、`SURFACE = rgb(21,30,44)`、`BORDER = rgb(42,56,75)`、`ACCENT = rgb(166,200,255)`、`TEXT = rgb(241,245,252)`、`MUTED = rgb(168,182,202)`。

**窗口**：`WindowCompat.setDecorFitsSystemWindows(true)`；状态栏/导航栏色 = `BG`；`WindowInsetsControllerCompat.hide(statusBars)`。

**骨架**：根 `column()`（padding 24/16/24/20，背景 `BG`）
→ 头部行：`‹ 返回`（action，144×52dp，点击 `finish()`）+ 标题 `导航卡片与 HUD`(24sp，左 padding 24) + 右侧 `修改即时生效`(15sp MUTED)
→ 主体行：左侧页签列（宽 **220dp**）：「显示控制」「位置校准」「效果预览」「高级」（各 64dp 高、下间距 12dp，选中项用 `ACCENT` 底色 / `BG` 字色）
→ 右侧 `ScrollView`（`fillViewport=false`）承载当前页签内容。

**各页签内容（逐字）**

| 页签 | 内容 |
| --- | --- |
| **显示控制** | 区段「仪表导航」：开关 `仪表导航卡片` / `全屏导航卡片`；区段「HUD 与车道」：开关 `HUD 导航提示` / `车道提示`；脚注：`导航结束、连接断开或信息过期后自动清空。上述开关不控制仪表地图视频；卡片背景与图标跟随车机明暗主题。` |
| **位置校准** | 标题 `位置校准`(24sp)；说明 `原厂位置已预设。只有显示区域不匹配时才需要调整；这里的坐标属于内容输出源，车机负责最终取画。`；区段「导航显示位置」：按钮 `仪表导航卡片` / `全屏导航卡片` / `HUD 导航区域` / `全屏车道条位置`；摘要标签（内容见 §16.2）；按钮 `恢复原厂导航位置` |
| **效果预览** | 标题 `导航效果预览`(24sp)；说明 `样例展示各导航区域的布局，不发送模拟导航、不切换仪表模式。实际显示仍取决于已开启的选项及收到的导航数据。`；`SourcePreview`（高 **350dp**）；按钮 `切换预览明暗主题`（`preview.night = !night` 后 invalidate） |
| **高级**（default 分支） | 区段「输出权限」：说明 `允许悬浮窗权限可提高独立导航输出的兼容性。权限不足时使用兼容方式，是否正常显示需要在车机上确认。` + 按钮 `管理悬浮窗权限`；区段「其他导航输出」：说明 `如果同时使用 HUD 桥或 iPhone 绘制的导航卡片，请避免在同一区域重复显示。各输出方式可在上一级仪表设置中管理。`；条件区段「旧版自定义区域」：开关 `自定义剩余信息`（说明 `保留已有自定义区域。常规使用建议开启全屏导航卡片，由卡片统一显示剩余信息。`）+ 按钮 `调整或清除自定义区域` |

**开关说明文案（逐字）**：`仪表导航卡片` → `普通仪表模式显示转向箭头、距离和道路信息。`；`全屏导航卡片` → `全屏地图模式显示导航卡片，并附带剩余里程与时间；剩余信息固定显示。`；`HUD 导航提示` → `在 HUD 导航区域显示转向箭头、距离和道路信息。`；`车道提示` → `收到车道数据时显示在 HUD 和全屏仪表中。全屏车道位置可在“位置校准”中设置；未收到数据时保持隐藏。`

**对话框（逐字）**

| 触发 | 标题 | 正文/提示 | 按钮 |
| --- | --- | --- | --- |
| `恢复原厂导航位置` | `恢复原厂导航位置？` | `恢复仪表卡片、全屏卡片和 HUD 的位置与大小。显示开关和全屏车道条位置保持当前设置。` | `恢复` / `取消` |
| `editRegion(card/fullscreen)` | 传入 title（`仪表导航卡片` / `全屏导航卡片`） | 首行 `填写源画布坐标和尺寸，不是物理仪表的显示位置。`；四个输入框 hint `源X`/`源Y`/`宽度`/`高度`（`inputType=2`，初值 = 当前 rect 或空） | `保存` / `取消`（card/fullscreen **无**「清除区域」） |
| `editRegion(hud/extension)` | 传入 title（`HUD 导航区域` / `自定义剩余信息区域`） | hud 首行 `填写HUD内导航子区域。必须位于源矩形(0,720)728×186内。`；其余同上 | `保存` / `取消` / `清除区域` |
| `editLaneY` | `全屏车道条顶部源Y` | 正文 `高度93，箭头50×50、间隔10、两端40、整体横向居中。填写你确认的顶部源坐标；未配置时不输出。`；输入框 hint `源Y（0～627）` | `保存` / `取消` / `清除` |
| 校验失败 | — | Toast `请输入有效源区域；HUD导航区域必须位于已知HUD取画范围内` / `请输入0～627的源Y` | — |
| `管理悬浮窗权限` 失败 | — | Toast `车机未提供此权限页面`（Intent 为 `android.settings.action.MANAGE_OVERLAY_PERMISSION` + `package:<pkg>`） | — |

**摘要标签（`refresh()`）**：`"仪表卡片：" + region(card) + "\nHUD 导航：" + region(hud) + "\n全屏卡片：" + region(fullScreenCard) + "\n全屏车道顶部：" + (laneCardY?.toString() ?: "未配置，暂不显示")`；
`region(r)` = `r == null` → `未配置`，否则 `"(x,y) W×H"`。

**生命周期副作用**：`onResume()` 写 `self_draw_permission_refresh = System.nanoTime()`（触发 SurfaceOwner 的 prefs 监听 → `refreshSelfDrawSettings()`）；`onSaveInstanceState`/`onCreate` 用 `category` 键保存/恢复当前页签（默认 `显示控制`）；`onConfigurationChanged` 重新 `render()`；任何 `save()` = `GeelySelfDrawStore.save(settings)` + `refresh()`。

**`SourcePreview`**：`settings` 初值为全默认（掩码 1023）、`night = isDarkMode(uiMode)`、`started = uptimeMillis()`；每 33 ms 重绘；`onDetachedFromWindow` 取消动画。

### 16.2 掩码总表（smali 字面量已逐条命中）

| 场景 | 掩码 | smali 字面量 | 替换字段（bit CLEAR） |
| --- | --- | --- | --- |
| 开关 `仪表导航卡片` | 1022 | `0x3fe` ×1 | cardEnabled(bit1) |
| 开关 `HUD 导航提示` | 1021 | `0x3fd` ×1 | hudEnabled(bit2) |
| 开关 `自定义剩余信息` | 1019 | `0x3fb` ×1 | extensionEnabled(bit4) |
| 开关 `车道提示` | 1015 | `0x3f7` ×1 | lanesEnabled(bit8) |
| 开关 `全屏导航卡片` | 895 | `0x37f` ×1 | fullScreenCardEnabled(bit128) |
| `editRegion("card")` | 1007 | `0x3ef` ×1 | card(bit16) |
| `editRegion("hud")` | 991 | `0x3df` ×2 | hud(bit32) |
| `editRegion("extension")`/默认分支 | 959 | `0x3bf` ×2 | extension(bit64) |
| `editRegion("fullscreen")` | 767 | `0x2ff` ×1 | fullScreenCard(bit256) |
| `editLaneY` 保存/清除 | 511 | `0x1ff` ×2 | laneCardY(bit512) |
| `恢复原厂导航位置` | 719 | — | card / hud / fullScreenCard（三个位置），其余全部保留 |

> 掩码语义已用 `719` 反推验证：719 = 0b1011001111，置位 = 保留旧值 ⇒ 保留四个开关 + extension + fullScreenCardEnabled + laneCardY，只替换 card `(1165,720,364,112)`、hud `(0,720,228,186)`、fullScreenCard `(1435,273,364,166)` —— 与对话框文案「显示开关和全屏车道条位置保持当前设置」完全一致。✅

### 16.3 两处需注意的 jadx 渲染 artifact（以 smali 为准）⚠️→✅

1. **「旧版自定义区域」区段出现条件** = **`extension != null || extensionEnabled`**。
   smali：`getExtension() → if-nez v1, :cond_28f`（非空即显示）；为空时再看 `getExtensionEnabled() → if-eqz v1, :cond_299`（关则不显示）。
   jadx 在「显示控制」「效果预览」「高级」三处分别渲染成 `extension == null → 跳过`、`extension == null || extensionEnabled`、`extension == null → 跳过` —— **三处互不一致**，属 artifact，勿采信。
2. **`SourcePreview.onDraw` 的 7 个区域顺序**：smali 中 `onDraw$area` 调用顺序为 地图源区 → HUD源区 → 仪表菜单源区 → 卡片源区 → 导航子区(条件) → 自定义扩展(条件) → 全屏导航源区，与 §10.2 表一致 ✅。

### 16.4 `GeelyClusterSettingsActivity` 文案补充（逐字）

标题 `仪表地图与安全区域`(24sp 白)；开关 `启用仪表全屏地图（默认开启）`；按钮 `选择 HDMI 输出 ID`、`手动输入坐标`、`恢复吉利默认安全区域`、`在仪表预览／关闭预览`、`导航卡片与 HUD`、`完成`。
说明 1：`关闭后立即退出仪表全屏地图。若连接时已启用，重新开启可在本次连接生效；若连接时关闭，需重新连接 CarPlay。更换 HDMI 输出 ID 也需重新连接。`
说明 2：`拖动矩形或角点调整导航核心内容的位置。仪表输出区域为 1920×1080，上方 720 像素显示地图；调整在下次 CarPlay 连接时生效。`
摘要：`核心区域 W×H，位置 (x, y)`；显示摘要：`仪表输出 ID n：<reason>`（reason 取值见 §10.1）。
坐标对话框：标题 `Cluster coordinates: x,y,width,height`，按钮 `Save` / `Cancel`（**英文**，与原版一致）。
Toast：`未检测到显示器`、`当前仪表输出 ID 不可用`；预览失败日志 `GeelyClusterSettings` + `"Calibration preview unavailable: <Ex>"`。
布局：`content` 背景 `rgb(18,24,32)`，padding 24；编辑器高 **480dp**（smali `const/16 0x1e0`）。
