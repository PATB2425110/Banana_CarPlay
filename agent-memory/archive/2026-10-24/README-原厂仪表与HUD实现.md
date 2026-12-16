# 原厂仪表地图投屏 / TBT 卡片 / 底部 HUD —— 拉取存档与实现结论

> 拉取时间：2026-10-24（Asia/Shanghai）
> 设备：CS11（ADB 序列号 `1234567`），Android 9（SDK 28）
> 现场状态：显示 id=2（DIM 仪表屏）处于「地图投屏界面」

## 一、现场结论（已核实）

仪表屏（DIM display id=2）当前画面由三个独立窗口叠成：

| 层 | 谁在画 | 证据 |
| --- | --- | --- |
| 全屏地图 | `com.geely.map` 的 `SurfaceView`（Sys2037 窗口，高德车机版） | `surfaceflinger-layers.txt`：`SurfaceView - Sys2037:com.geely.map` |
| 中上部 TBT 转向卡 | `com.geely.dimmenu` 的 `FullMapPresentation.updateTbtNavView` | `dimmenu-nav-events.log.txt`：`updateTbtNavView model : RspGuideModel{...}` |
| 底部 HUD 横条 | `com.geely.hud` 的 `HUDActivity` 窗口，710x187，frame `[0,720]-[710,907]` | `hud-events.log.txt`：`host=w:710, h:187`、`relayout: frame=[0,720][710,907]` |

DBPlay 主界面（`io.dushu.car`）的窗口在另一块屏上，不在这张仪表屏。

## 二、DIM 导航事件流（协议号）

数据源头是车机自带导航（`com.geely.map`，`mapVendor='6'` = 高德车机版），
经 `ecarx.dimprotocol.service`（framework）→ `vendor.ecarx.xma.dimprotocol@1.0-service`（HAL）
→ 仪表侧各消费者。

| 协议号 | 内容 | 关键字段（日志实证） |
| --- | --- | --- |
| 3407 | 转向引导信息 RspGuideInfo | `turnId`、`curRoadName`、`nextRoadName`、`segRemainDistance`、`segRemainTime`、`routeRemainDistance`、`routeRemainTime`、`etaText`、`cameraType`、`limitedSpeed`、`nextNextRoadName` 等 |
| 3808 | 红绿灯信息 | `lightStatus`、`waitCount`、`redLightCountdown`、`dir` |
| 1009 | 路线分段（路况条） | `getTotalDistance`、`getRemainDistance`、`getTotalTime`、`getRemainTime`、`trafficSegInfos[]` |
| HUDMode | HAL↔服务心跳 | `DIMProtocolServiceImpl: HUDMode come from DIM:1`（约 0.5s 一条） |

## 三、原厂 TBT 卡（dimmenu）实现要点

- 包：`com.geely.dimmenu`（`/system/priv-app/oneOS_DimMenu/oneOS_DimMenu.apk`，v `1.0.20251121L(d2)`，2 个 dex）。
- 链路：`MainActivity.onGuideInfoUpData` → `RspGuideModel` → `FullMapPresentation.updateTbtNavView / updateHevNavView`。
- 转向箭头 = 皮肤图片资源，按转向号取：`DimMenuSkin SkinIMageView 资源 resName skin_nav_turn_to_<turnId>`；
  APK 内已确认 `skin_nav_turn_to_101~129` 深浅两套 PNG + `hev_fullmap_tbt_bg(_white).png` 卡片背景。
- 文本直接来自 RspGuideInfo 字段：大字 = `segRemainDistance`，路名 = `curRoadName`/`nextRoadName`，小字 = 剩余里程/时间/ETA。

## 四、底部 HUD（com.geely.hud）实现要点

- 包：`com.geely.hud`（`/system/priv-app/oneOS_HUD/oneOS_HUD.apk`，versionCode 210，v `1.0.20251121L(d2)`，2 个 dex）。
- 拉起：`HudService.onCreate → naviStatus 观察者 → openHud() → startActivity(HUDActivity)`，`FLAG_ACTIVITY_NEW_TASK`。
- 窗口：普通 Activity（非 Presentation）落在显示 id=2，透明窗口 + FULLSCREEN/LAYOUT_IN_SCREEN；
  decor `710x187`，位置 `[0,720]-[710,907]`（仪表屏底部横条）。
- 内容：`GuideFragment`（`GuideFragBinding`）+ `ARHUDFragment`：
  - 转向条：`RoadGuideAdapter` / `ItemRoadGuideBinding` / `ItemRoadGuide2Binding` / `getRoadGuideIconIv`；
  - ADAS 车道：`ADASLaneSyncInfo` / `LaneInfo` / `LanePressureView` / `canvasLaneLineView` / `numberOfLane`（含左右车道线坐标、压线状态）；
  - 其他：`CommonBtPhone`（电话区）等。
- 数据：同一 DIM 事件流，`GuideInfoObserver.onGuideInfo` 消费 3407/3808/1009。

## 五、存档文件清单

| 文件 | 大小 | 用途 |
| --- | --- | --- |
| `oneOS_DimMenu.apk` | 20.8 MB | 原厂仪表 App（TBT 卡主体，含 turn 箭头资源） |
| `oneOS_HUD.apk` | 27.7 MB | 底部 HUD App（GuideFragment / 车道 / 电话） |
| `DIMProtocolService.apk` | 29 KB | DIM 协议 framework 侧服务 |
| `vendor.ecarx.xma.dimprotocol@1.0-service` | 69 KB | DIM HAL 二进制 |
| `GeelyMap.apk` | 136.6 MB | 车机高德地图（导航数据源头） |
| `oneOS_NaviService.apk` | 8.8 MB | 车机导航服务 |
| `oneOS_NaviServiceUI.apk` | 3.0 MB | 车机导航 UI |
| `oneOS_ThemeManager.apk` | 38.9 MB | 皮肤管理（DimMenuSkin 换肤资源来源） |
| `dimmenu-nav-events.log.txt` | 1.1 MB | 940 条 onNaviEvent / 138 条 updateTbtNavView 样本 |
| `hud-events.log.txt` | 306 KB | HUDActivity 窗口/生命周期/HUDMode 样本 |
| `dim-nav-events.log.txt` | 4.5 KB | DIM HAL 与服务的轮询样本 |
| 车机分析-20261024/截图与录像/display2-dim.png | 410 KB | 仪表屏（地图投屏界面）单帧截图（仅本机，不入库） |
| 车机分析-20261024/截图与录像/dim-display2-recording.mp4 | 657 KB | 仪表屏 15 秒录像（仅本机，不入库） |
| 车机分析-20261024/截图与录像/display0-main.png | 501 KB | 主屏截图（仅本机，不入库） |
| 车机分析-20261024/截图与录像/display1-hdmi.png | 10 KB | HDMI 屏 1 截图（仅本机，不入库） |
| 车机分析-20261024/截图与录像/display3-psd.png | 2 KB | PSD 屏截图（仅本机，不入库） |
| `surfaceflinger-layers.txt` | 4.3 KB | 各屏合成层清单（谁画在哪块屏） |

另：`车机分析-20261024/反编译中间/hud-dex/` 是 oneOS_HUD.apk 解出的 classes.dex / classes2.dex（仅本机，不入库）。

> 仓库提交说明：APK、截图、录像等大体积/厂商二进制文件不随 Git 仓库提交，
> 原始副本保留在本机 `车机分析-20261024/`；本 README 与各 `.log` /
> `.txt` 文本日志已归档到 `DBPlay/agent-memory/archive/2026-10-24/`
> （日志因仓库 `.gitignore` 的 `*.log` 规则，入库时改名为 `*.log.txt`）。

## 六、后续要做的（等编译阶段）

1. jadx 解 `oneOS_DimMenu.apk`：还原 `FullMapPresentation` TBT 布局、turnId→`skin_nav_turn_to_*` 映射、卡片尺寸与配色。
2. jadx 解 `oneOS_HUD.apk`：还原 `HUDActivity.kt`、`GuideFragment`/`GuideFragBinding`、`RoadGuideAdapter`、车道绘制（`canvasLaneLineView` / `LanePressureView`）。
3. 对照 `dimmenu-nav-events.log.txt` 把 3407/3808/1009 的字段与视图一一对应。
4. 用 `车机分析-20261024/截图与录像/dim-display2-recording.mp4` 逐帧核对卡片/HUD 的切换时机与动画。
5. 需要时把结论并入 DBPlay 的 `agent-memory/`。

## 七、DBPlay 中央遮罩优化建议（2026-10-24）

车机当前遮罩参数（`dbplay_cluster_mask.xml`，enabled=true / FADE）：

- 几何：TL(489.8, 0)、TR(1506.0, 0)、BL(489.8, 705.3)、BR(1445.6, 720)
- 左边缘：width 81.9、strength 1.0；右边缘：width 133.6、strength 0.94
- 上/下边缘：width 0（未开启）；模式 FADE

问题：

1. 左右渐隐宽度不对称（82 vs 134，差 60%），视觉重心偏。
2. `ClusterMaskView.drawEdgeFade` 用单停点 `LinearGradient`，线性衰减在末端戛然而止，有可见边界与条带感。
3. 相邻边在角部叠加同色渐变，直角角落发闷。

建议（先按参数调，后改渲染）：

- 左右对称：`left_w = right_w = 96`（1920 的 5%），`strength = 1.0`。
- 改用缓动曲线（平滑步进/余弦 S 曲线）或多停点：`[0=solid, 0.25=0.90, 0.55=0.55, 0.80=0.22, 1.00=0]`，末端加 16~24px 低 alpha 长尾。
- 四角加圆角过渡（圆角半径 ≈ fade 宽度），或每角用 `RadialGradient`（半径 ≈ 1.4×fade）。
- 浅色主题把 strength 降到 0.85，避免白边感；mask 色继续跟随主题背景色。
- 若需要上下柔边：top/bottom 用 120~140（720 的 17%~19%）、strength 0.8；不需要时保持 0。

## 八、DBPlay HUD 打开无效果 —— 诊断结论（2026-10-24，待处理）

### 结论：投错屏

本车（VIN `L6T7854ZXPZ381425`）的 HUD 玻璃内容由 **displayId=2（DIM 仪表屏）底部横带**渲染：

- 原厂 `com.geely.hud` 的 `HUDActivity` 挂在 display 2，窗口 `710x187`，位置
  `[0,720]-[710,907]`，DIM 再把该区域投到 HUD 玻璃。
- DBPlay 的 HUD 地图投屏实现（`HudDisplayRouter` + `GeelyHudProjection`）按
  `1024x274 + FLAG_PRESENTATION` 固定选屏，实际挂到了 **displayId=3（PSD）**，
  且代码明确「找不到就报错，绝不回退 display 2」。
- 结果：DBPlay 侧一切正常（窗口挂载 display 3、111 流、镜像解码器 config 就绪、
  首帧到达、帧计数持续增长），但画面落在用户看不见/非 HUD 玻璃的屏上，
  玻璃上自然“没有用”。

### 现场参数与日志

- 设置：`hud_projection_enabled=true`、`hud_push_enabled=true`、
  `hud_guidance_enabled=true`；裁剪 `left=0, top=0.55, right=1, bottom=0.803`，
  缩放 `FIT`（FIT 下 1920x182 的带子缩到 1024x274 里只有约 97px 高，上下大黑边）。
- 关键日志：
  - `HUD 投屏：窗口已挂载 displayId=3 面板=1024x274 name=HDMI 屏幕 flags=0xb`
  - `HUD 投屏：Surface 已收到首帧（HUD 玻璃是否可见仍待肉眼确认）`
  - `GeelyHudAdapter：com.autonavi.amapauto / com.baidu.naviauto 车机没有该服务（bindService 返回 false）`
  - `xcertplay-hud：CB_VF_HUD_ActvReq(1) 返回 SUCCEED`
- 三条 HUD 通道现状：
  - `hudGuidanceEnabled`（转向提示桥）：本车两个候选 hudbridge 服务均未安装 → 推不到车机 HUD。
  - `hudProjectionEnabled`（地图投屏）：功能正常，但目标屏是 display 3，本车应为 display 2 底部横带。
  - `hudPushEnabled`（使能通道）：ActvReq(1) 返回 SUCCEED，只点亮原厂 HUD 栈。

### 待办（编译阶段）

1. HUD 投屏增加「目标屏/区域」配置：保留 display 3 行为的同时，新增
   display 2 底部横带目标；几何对齐原厂 HUD 横带 `710x187 @ (0,720)`（约 3.8:1）。
2. 裁剪预设按 HUD 目标比例出图（3.74:1 左右），FILL 模式避免 FIT 的 97px 窄条。
3. 实车确认 ActvReq(1) 后玻璃是否点亮、并核对显示的是哪块屏的内容。
4. 转向提示桥：本车无 hudbridge 服务，需另定是否改走 VF/其他通道。

## 九、仪表导航安全区「拖不动」 —— 诊断结论（2026-10-24，待修）

现象：设置 → 仪表导航 → 导航安全区，画框拖动/四角缩放没有反应（或只有横向偶尔能动）。

根因：

1. 设置页右栏是 `SettingsTwoPane.kt` 的 `verticalScroll(rightScrollState)` 滚动容器，
   而 `SafeAreaFrameEditor` 的画布手势是 `detectDragGestures`，两者没有手势仲裁：
   竖着拖时父容器滚动抢先消费事件，画框收不到纵向分量 ⇒ 四角缩放、上下移动全部失效。
2. 画框处于整屏/贴边状态时，「框体拖动 = 整体移动」会被 `normalized` 夹回原位，
   看起来也像拖不动；此时只有四角缩放有效，而手柄视觉 15dp / 触摸 34dp 偏小。
3. 当前车上存的安全区值 `(x=351, y=96, 979x913)` 合法可编辑，不是数据问题。

待修（编译阶段）：

- 手势改造：命中角点/框体就消费本次触摸（吃掉 down），未命中才放行给页面滚动。
- 整屏贴边时把框体拖动解释为对角缩放，或提示「拖四角缩小」。
- 手柄视觉/触摸半径加大，适配车机触屏。

## 十、DBPlay 启动与连接速度 / 车机性能优化 —— 测量计划（2026-10-24）

已确认的性能热点（待量化）：

1. `XCExt.carplay-cluster` 每帧打 `仪表 TextureView 帧更新 #N`（30fps 屏幕即 30 条/秒），
   logcat 高频 I 级日志，车机端持续 I/O 开销，应改为每 N 帧/仅状态变化才打点。
2. `dbplay-vehicle` 每 200ms 读转速，旧包每次先读 31495（非法属性，抛异常 + 重建连接）
   再回落 31534 ⇒ 5 次/秒失败 Binder 往返；已提交 `c1e40d1` 改为读 31612，未装机。
3. HUD 与仪表同时挂载时走「共享 111 三路解码」（110 主 + 111 主 + 111 mirror），
   解码实例与内存成本已知，属可用性换取。
4. 无线 attach 两段 watchdog（40s × 最多 2 次）决定了无线上车最长等待；热点候选解析、
   蓝牙 RFCOMM、MFi、AirPlay TCP、隧道建立各阶段耗时需要按日志时间轴量。

测试方式（下一次全新连接）：

- 基线已存本机 `车机分析-20261024/日志/` 与 `截图与录像/`（layers-baseline / d2-baseline / 主题后截图）。
- 触发一次冷启动或断开重连，按 `logcat -v time` 时间轴取各阶段时间戳：
  app 启动 → 设置加载 → 热点解析 → RFCOMM → MFi → AirPlay accept → 隧道 ready → 首帧。
- 同轮对比「复用车机热点」与「自建热点」两条路径。
- 记录总耗时与各段占比，再按占比出优化清单。

### 实测结果（2026-10-24 21:33 冷启动，进程 21043，复用车机热点）

日志落盘：`connect-stream.log.txt`（5920 行）。

| 阶段 | 时间戳 | 累计耗时 |
| --- | --- | --- |
| App 冷启动（首个日志 / onCreate 开始） | 21:33:18.106 | 0 |
| 无线 bring-up 开始 | 21:33:19.425 | +1.32s |
| 热点路由验证 + 蓝牙候选 + AirPlay 监听 + Bonjour | 21:33:19.689 | +0.26s |
| 复用热点 settle 等待（8s 分支） | 21:33:19.689 → 27.691 | **+8.00s** |
| RFCOMM 连接 | 21:33:28.133 | +0.44s |
| iAP2 鉴权完成（RFCOMM 通道） | 21:33:28.798 | +0.66s |
| AirPlay TCP accept | 21:33:28.982 | +0.18s |
| type-130 隧道 + 隧道 iAP2 鉴权完成 | 21:33:30.836 | +1.85s |
| 视频解码首帧 | 21:33:30.433 | **总计 12.33s** |

结论：总耗时 12.3s 里 8s（65%）是 `REUSE_CLIENT_SETTLE_MILLIS = 8_000L`
（`CarPlayController.kt` 复用热点且客户端计数为 0 时的保守等待；已有 2s 的
「客户端已在网」快路径 `REUSE_CLIENT_SETTLE_CLIENT_PRESENT_MILLIS`）。
本次 iPhone 实际在 0x5703 后 0.17s 就完成了 AirPlay 连接，说明 8s 白等。

优化建议（按收益排序）：

1. settle 动态化：保留 8s 上限，等待期间每 500ms 复检热点客户端计数，
   客户端出现即提前结束（最小 2s）。安全性与原 8s 相同，本次可省约 6~8s。
2. 客户端已在网时坚定走 2s 快路径：本次蓝牙 `directlyConnected=1`，
   却仍走了 8s 分支，判定时机需要前移/复检。
3. 冷启动并行化：bring-up 前的 1.3s（MFi 服务探测、热点 verified route、
   主题皮肤构建）并行执行，AirPlay 监听与 Bonjour 尽早启动。
4. 跨会话缓存 verified route / Bonjour 结果，减少重复探测。

车机侧性能优化（另列）：

- `XCExt.carplay-cluster` 每帧 `TextureView 帧更新` 日志（30fps = 30 条/秒）
  改为每 N 帧或状态变化才打点，减少 logcat I/O。
- 车辆信号轮询旧包每 200ms 一次无效 31495 Binder 往返（已修 `c1e40d1`，未装机）。
- 主题/遮罩着色器按需重建（现有 2° 色相桶已控），避免 onDraw 内 new。
- 仪表 + HUD 同时投屏的「三路解码」是固定成本，测速时可单独对比关 HUD 的差异。

### 第二轮实测（2026-10-24 21:36，初始化后，进程 22306）

- App onCreate 21:36:16.978；期间弹出过系统权限授予页（packageinstaller GrantPermissionsActivity），
  随后无线 bring-up 于 21:36:25.476 开始。
- 21:36:25.503 bring-up 失败：`No bonded PHONE_SMART devices found; pair an iPhone and retry`
  —— 初始化把蓝牙配对清掉了，车机侧没有已配对的 iPhone，连接在蓝牙选择阶段即返回。
- 本轮因此**没有连接时间轴**；要重测必须先重新配对 iPhone 蓝牙。
- 注意：初始化后热点路径仍解析为「复用车机热点 eth0.11 / Manual」，与第一轮一致。

### 第三轮实测（2026-10-24 21:39 重新配对后冷启动，进程 24197）

| 阶段 | 时间戳 | 累计 |
| --- | --- | --- |
| onCreate 开始 | 21:39:37.278 | 0 |
| 无线 bring-up 开始 | 21:39:38.493 | +1.22s |
| 复用热点 settle（客户端数=未知 → 8s 分支） | 21:39:38.693 → 46.694 | **+8.00s** |
| RFCOMM 连接 | 21:39:46.822 | +0.13s |
| iAP2 鉴权成功 | 21:39:47.315 | +0.49s |
| AirPlay TCP accept（0x4301 后 89ms） | 21:39:47.450 | +0.14s |
| type-130 隧道 + 隧道鉴权完成 | 21:39:48.963 | +1.51s |
| 视频解码首帧 | 21:39:48.872 | **总计 11.59s** |

三组样本结论一致：settle 固定 8s（客户端数未知/0 时都走 8s 分支），
占全链路约 69%；去掉它后剩余链路约 3.6s。动态 settle（等待期间复检客户端，
出现即提前，最小 2s）预计可把「启动→首帧」压到 4~5s。

### 待办（下次编译优先，已定稿）

1. settle 动态化：`REUSE_CLIENT_SETTLE_MILLIS=8000` 改为上限，
   等待期间每 500ms 复检热点客户端，客户端出现即提前结束（最小 2s）。
2. 「客户端已在网」的 2s 快路径判定时机前移/复检（本次三轮均误入 8s 分支）。
3. 冷启动并行化：bring-up 前 1.3s（MFi 探测 / verified route / 主题皮肤）并行执行。
4. 车机性能：`XCExt.carplay-cluster` 帧更新日志降频；装上 c1e40d1 的新转速读取；
   HUD 三路解码成本单独量化。

原始日志：

- 第一轮 `connect-stream.log.txt`
- 第二轮（配对丢失，失败）`connect-stream-2.log.txt`
- 第三轮 `connect-stream-3.log.txt`

## 十一、方向盘麦克风唤不出 Siri —— 诊断结论（2026-10-24，待修）

### 现象

按方向盘麦克风键，唤醒的是车机自带语音（百度 DuerOS），不是 CarPlay Siri。

### 根因（已实证）

1. 这台车的方控语音键 = `swsm keycode:200231`（`KEYCODE_R_VOICE_ASSIST`）。
   日志（`swsm-keys.log.txt`）：
   `ECarXCarHardKeyService: swsm keyevent keycode:200231 action:0/1`
   `InputServiceLog-KeyCodeActionImpl: KEYCODE_R_VOICE_ASSIST->200231---mIsHiCarBusy---false`
   键随后由 `com.geely.inputservice` 路由给 DuerOS 语音助手。
2. DBPlay 的 OneOS 按键桥只订阅 `200085/200087/200088/200024/200025`
   （`EcarxKeyCodes.SUBSCRIBED`），**没有订阅 200231**，`keyCodeToCarKey` 也没有
   `VOICE` 映射 ⇒ 语音键永远到不了 DBPlay 的 `CarKey.VOICE → requestSiri` 链路。
3. 采集里没有任何 `Ecarx-Input` / `Ecarx-OneOS` 语音键事件，与结论 2 一致。

### 修复方案（编译阶段）

1. `EcarxKeyCodes` 增加 `VOICE = 200231` 并加入 `SUBSCRIBED`。
2. `EcarxCarInputAdapter.keyCodeToCarKey` 增加 `EcarxKeyCodes.VOICE -> CarKey.VOICE`。
3. `acceptByControlIndex` 对语音键放行（当前它要求方控焦点在媒体控制器上）。
4. 实车验证：按麦克风键应看到 `方控 key=VOICE raw=200231` + `requestSiri`
   （siriAction 2/3）；同时确认 DuerOS 不会同步弹出（OneOS 对注册客户端是否独占投递，
   若双响则需另外处理 clientId 白名单或按键竞争）。
5. 兜底：若方控键被系统抢占无法独占，可在 DBPlay 界面加一个 Siri 按钮直接调
   `session.invokeSiri()`。

### 麦克风链路（已确认，供后续验证）

- `/info` 声明 `microphone=true`，音频 `audio=wireless PCM+Opus`。
- Siri 激活后 iPhone 开 `speechrecognition` 流，`MicrophoneUplink` 用
  `AudioRecord(VOICE_RECOGNITION)` 采集上行（无线 Opus / 有线 PCM），
  日志 TAG `xcertplay-usb`（`microphone start failed` 是现场判据）。

## 十二、车机性能优化 —— 基线与本轮方案（2026-10-24）

### 实测基线

- 进程内存：RSS 约 **141 MB**（历史 `ps -A` 采样 144672 KB；本次未取到存活进程）。
- 帧日志：`XCExt.carplay-cluster` 的 `TextureView 帧更新` 实测 **17.5 条/秒**、
  连续 51 秒 893 条（来源 `connect-stream.log.txt`），每条约 120 字符，持续写 logcat。
- 视频：1920x1080@60 H.264 硬解（`OMX.qcom.video.decoder.avc`），
  实测 `inputFps≈21 / decodedFps≈21`；max-input-size 8388608。
- 转速轮询（旧包）：每 200ms 一次无效 31495 读取 + Binder 重建，5 次/秒异常往返。
- 连接：11.6~12.3s，其中 8s 为 settle（见第十节）。
- HUD 与仪表同开：共享 111 的三路解码。

### 优化项（按收益/风险排序）

1. **日志降频（最优先，零风险）**：帧更新日志改为每 N 帧（如 300 帧）或仅状态变化；
   消除 17.5 条/秒持续 I/O 与字符拼接。附带 `dbplay-vehicle` 失败日志随 c1e40d1 消除。
2. **转速新版本装机**：c1e40d1 已把无效 31495 换成 31612，5 次/秒 Binder 异常往返消失。
3. **连接提速**：动态 settle（8s 上限 + 500ms 复检 + 最小 2s），见第十节定稿。
4. **视频/渲染**：
   - DIM 屏 30Hz，但流声明 60：评估向 iPhone 声明 30fps 省解码/合成（先验证流畅度，
     注意 110/111 两流声明一致性，谨慎改）。
   - 保持 H.264 硬解、HEVC 关闭；主题层已有按需重建，继续避免 onDraw 内 new。
   - HUD 关闭时少一个 mirror 解码器；开着时接受三解码成本。
5. **内存 141 MB 偏高**：优先排查解码缓冲（8 MB/实例 × 多实例）、Compose 位图与
   主题资源缓存；用 profiler 抓堆再决定砍哪些。
6. **冷启动并行化**：bring-up 前 1.3s 的 MFi 探测 / verified route / 主题构建并行；
   热点简报缓存已生效（87ms→17ms）。
7. **监控**：周期性性能打点（RSS / 线程数 / 帧率 / 解码统计）并入诊断包，
   每次出包前对比，防止回退。

### 活体补充采样（2026-10-24 21:55，进程 30162，空闲态）

- RSS **146 MB** / HWM 197 MB；线程 **68**；空闲 CPU ≈ 0%（两次 20s 间隔采样均为 0%）。
- DBPlay 常驻 **2 个子 logcat 进程**（30187 / 30224，各约 3.8 MB RSS）：
  方控/DIM 模式观察者这类长驻读取器，建议合并成单个 logcat 进程、多过滤器复用，
  省一个进程与一份日志解析。
- 空闲态目标标签日志≈0 条/秒；投屏活跃时 `TextureView 帧更新` 17.5 条/秒
  （见上文），日志开销集中在活跃期。

## 十三、第四轮日志补充结论 + 启动提速方案定稿（暂不改代码，仅记录）

### 第四轮采集（connect-stream-4.log.txt，21:57~22:00，4 次冷启动样本）

- 每次冷启动均走「复用热点 → 客户端数=未知 → 8s settle」，启动到首帧仍约
  11.5~12.5s；8s settle 占比约 69%，与前三轮一致。
- OneOS 方控桥实证：`registerListener(clientId=io.dushu.car, keys=5) ok=true`
  —— 只注册 5 个媒体键，语音键 200231 不在其中，印证第十一节结论。
- 麦克风上行实证可用：`microphone uplink started type=speechrecognition codec=OPUS
  captureRate=16000 outputRate=48000 source=VOICE_RECOGNITION`
  —— 只要 Siri 被唤起，车机麦克风采集与 Opus 上行已正常工作。

### 启动提速方案（已定稿，待用户允许后再改代码）

目标文件：`shared/src/main/java/com/shilapi/xcertplay/orchestration/CarPlayController.kt`
约 1153~1170 行的 `MANUAL_HOTSPOT` settle 分支。

方案：

1. 新增常量 `REUSE_CLIENT_SETTLE_POLL_MILLIS = 500L`。
2. 把固定 `Thread.sleep(settleMillis)` 换成动态等待：
   - 初始客户端数 > 0 → 直接等 2s（沿用 `REUSE_CLIENT_SETTLE_CLIENT_PRESENT_MILLIS`）；
   - 初始为 0 / 未知 → 上限 8s，每 500ms 复检 `hotspotClientCountProvider`，
     客户端出现即提前结束，且保证总等待 ≥ 2s；始终不出现则等满 8s（与原行为一致）。
3. 日志改为「动态 settle 等待 Xms 后进入 iAP2」。
4. 新增纯函数 + JVM 单测（注入时钟/睡眠）：>0 快路径、轮询中提前退出、
   始终无客户端等满 8s、provider 抛异常按未知处理。

预期收益：三轮实测去掉 8s 后剩余链路约 3.6s，即启动到首帧约 4~5s。

### 状态

- 代码**未修改**（本次已还原，工作区干净；仅 rpm 修复 c1e40d1 未推送）。
- 本方案与 Siri 键码修复（第十一节）均待用户发令后再动代码。
