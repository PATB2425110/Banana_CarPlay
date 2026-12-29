# Apple CarPlay (DBPlay) 9 项改造设计文档

- **日期**：2026-12-28
- **目标仓库**：`D:\源码\CarPlay`（包名 `io.dushu.car`，当前基线 v2.1.3 / versionCode 389）
- **目标车机**：吉利 / 领克 CS11 / CX11（高通 Android 9 / SDK 28，基准画布 `1920×1080`）
- **参考约束**：`AGENTS.md`、`PATCHES.md`（改动 `shared/` 必须先在 `PATCHES.md` 登记；未获明确指令不手改 `version.properties`、不出 release 包）

---

## 1. 意图与目标

集中解决当前真车使用中的 9 项问题与体验升级：

1. **无障碍自动处理 C341 与 USB 权限弹窗**：免去车机重启/插拔时的手动确认或误触。
2. **切换分屏尺寸消除黑块与闪现**：松手/切换瞬间保留末帧画面，待新分辨率实帧抵达后再无缝衔接。
3. **修复第三次切换分屏尺寸复现重连卡顿**：消除硬解槽位耗尽、空视频配置包干等超时、RTSP 指令拥堵及跨组重连。
4. **修复主页「沉浸式导航」按钮失效**：切回 `CarPlayScreen` 保活页时正确切到 `111` 沉浸画面。
5. **分屏模式剥离至设置页独立分区（位于「投屏仪表」上方）+ 新增「主屏样式」设定**：「显示状态栏」「预留 Dock 栏显示」双开关可同时打开，仅连接时声明安全区。
6. **开启分屏模式时锁定「显示 → 主屏安全区」**：禁止手动填写、调整或清除。
7. **修复车机仪表盘专辑图与播放状态偶发消失**：依据 2026-12-21 12:18 与 2026-12-28 15:57 服务器真实诊断包根因修复。
8. **开机自启动并在后台静默建连**：不自动把 `MainActivity` 打开到前台，同时在设置页引导自启动与电池优化白名单。
9. **分屏单窗融合与苹果风格大圆角**：只要开启分屏模式，`110` 始终声明 `1920×1080` 全屏分辨率让壁纸铺满整屏，仅随分屏比例调整 `safeArea`；只要存在 `110` 分屏画面，`111` 高度固定减掉 `72` 与 `128` 为 `880px`，贴边居中显示（`y = 72..952`，四周不留壁纸缝），仅裁 4 个苹果连续大圆角露出底层 `110` 壁纸，并同步下调 `111` 的 `1/3` 安全区。

### 非目标与反目标

- **非目标**：不修改 `CarDockBar`、`Banana_HudBridge` 或其他仓库；不修改 `version.properties` 或擅自打包 release APK；不通过绕过 Android 权限机制或隐藏系统开关强行开启无障碍。
- **反目标**：不得引入 `status=2` 假暂停闪烁；不得在 `111` 四周保留额外壁纸边距缝；不得删除原有「丝滑版 / 重连版」选项；不得在主线程执行 `CarVinReader` / `FdBookBroadcaster` 心跳等阻塞或时序敏感操作。

---

## 2. 实现方案与已选定取舍

### 2.1 取舍 A（需求 9 + 5）：分屏 `110` 分辨率与 `111` 融合方式
- **考虑过的方案**：
  - *A1*：仅在 `111=1/3`、`1/2` 下让 `110` 声明 `1920×1080`，`111=2/3`（`110=1/3`）仍用 `640×1080` 并靠边缘壁纸衬底补圆角。
  - *A2（用户选定）*：**只要打开分屏模式，`110` 始终声明 `1920×1080` 分辨率**，更改分屏窗口大小时**只把 `110` 的 `safeArea` 调整到对应比例的宽高与左右位置**（`drawUIOutsideSafeArea = true`）。
- **选定理由**：与用户明确指令一致；全比例 `1/3 ↔ 1/2 ↔ 2/3 ↔ 全屏` 共享同一 `1920×1080` 画布，壁纸天然铺满整屏并透出在 `111` 的 4 个圆角缺口及上下 `72px / 128px` 区域，无需额外壁纸复制衬底，且天然避免跨 Dock 组断开重连。
- **细节说明**：保留原有「丝滑版 / 重连版」（`splitScreenSmoothDock`）UI 与设置项；`111` 在存在 `110` 分屏画面时，竖向高度固定减 `72` 和 `128` 变为 `880px`（`y = 72..952`），若 `110` 隐藏（仅全屏 `111`），`111` 恢复 `1920×1080` 且不裁圆角。

### 2.2 取舍 B（需求 7）：车机仪表盘专辑图与播放状态消失修复
- **服务器日志实锤根因**：
  1. **2026-12-21 12:18 日志**：`CarVinReader.kt` 的 `readViaCarProperty()` 将 `car.getCarManager("property")` 抛到主线程执行，每 60 秒卡死主线程 `880~1088ms`（`12:18:07/08` 连续卡死 2 次）。同时 `FdBookBroadcaster` 的 `2000ms` 心跳也跑在主线程，叠加后超过 `com.geely.online.service` 的 `3000ms` 超时（`2000 + 1088 > 3000ms`），触发车机清空卡片（日志实锤：`12:17:05.793` 卡死后，`12:17:07.317` 广播立即触发车机重新 `GET /cover.jpg?v=5`）。
  2. **2026-12-28 15:57 日志**：`CarVinReader` 将 logcat 中的 17 位噪声词 `SECURITYEXCEPTION` 误缓存为车架号；此外切歌/换图时 `FdBookBroadcaster` 在 1ms 内连发 `status=0` 与 `status=3` 两条有序广播且两者回执都会发 `TX_REFRESH(17)`，存在乱序/晚回执冲掉状态的风险。
- **考虑过的方案**：
  - *B1*：修主线程阻塞 + 独立心跳线程 + 串行化 `0→3` + 额外增加 15s 低频元数据保活重推。
  - *B2（用户选定）*：**仅修根因（主线程阻塞 + 独立心跳线程 + 串行化 `0→3` + 过滤误缓存），不做 15s 低频补推**。
- **选定理由**：保持最克制的广播频率，避免无谓的 `TX_REFRESH` 事务打扰车机。

### 2.3 取舍 C（需求 1）：无障碍自动处理 C341 与 USB 弹窗
- **考虑过的方案**：
  - *C1（用户补充实车文案并确认双信号判定）*：新增标准 Android `AccessibilityService`，结合弹窗文案与 `UsbManager` 设备列表判定：
    - **C341 弹窗（用户实车确认）**：文案显示 **「连接null后一律打开AppleCarplay」**（匹配特征：`contains("null", ignoreCase = true)` 且 `contains("AppleCarplay", ignoreCase = true)`，同时兼容 `CH341`/`C341`/`1a86`/`USB2.0-Ser` 兜底关键词）→ **自动点击「确定」**。
    - **其他 USB / iPhone 权限弹窗**：读取当前设置连接模式（`CarSessionSettings.transport`）→ **无线连接（`WIRELESS`）自动点击「取消」**；**有线连接（`WIRED`）自动点击「确定」**。
  - *C2*：仅匹配文本关键词。易在通用系统 USB 弹窗不含设备名时漏判。
- **约束**：只使用用户主动开启的标准 Android `AccessibilityService`，监听范围限定系统 USB 授权弹窗（如 `com.android.systemui`），点击后加去抖防止重复触发；在设置页提供状态展示与跳转系统无障碍设置入口。

---

## 3. 各需求详细设计

### 3.1 需求 1：无障碍弹窗自动处理
- **新增组件**：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionAccessibilityService.kt`（及 `car/app/src/main/res/xml/usb_permission_accessibility_config.xml`、`AndroidManifest.xml` 注册 `<service>` 与权限声明）。
- **纯逻辑判定抽取**：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionDialogPolicy.kt`（便于 JVM 单测）：
  - 输入：弹窗窗口包名、收集到的文本列表、当前设置 `transport`（`WIRED` / `WIRELESS`）、当前未授权 USB 设备类型摘要（是否仅 CH341 / 是否含 Apple）。
  - 规则顺序：
    1. 非系统弹窗包名或不含 USB 授权特征（`USB` / `AppleCarplay` / `打开` / `允许` / `权限`）→ `IGNORE`。
    2. 文本匹配 C341 特征（`null` + `AppleCarplay`，或 `CH341`/`C341`/`1a86`/`USB2.0-Ser`）→ `CLICK_POSITIVE`（「确定」/「允许」）。
    3. 设备列表仅存在 CH341 且不含 Apple → `CLICK_POSITIVE`。
    4. 其他 USB 弹窗 → `WIRELESS` 返回 `CLICK_NEGATIVE`（「取消」/「拒绝」），`WIRED` 返回 `CLICK_POSITIVE`（「确定」/「允许」）。
- **按钮查找与防抖**：优先按 `android:id/button1` / `android:id/button2` 与文案（确定/允许 vs 取消/拒绝）定位可点击节点；同一弹窗窗口指纹 `1200ms` 内只点击一次。
- **设置页入口**：在设置页「连接」或「高级/权限」区域增加「USB 弹窗无障碍自动处理」状态卡，点击跳转 `Settings.ACTION_ACCESSIBILITY_SETTINGS`。

### 3.2 需求 2：切换分屏尺寸消除黑块与闪现
- **问题根因**：`CarPlayScreen.kt` 松手时立即设 `dragging = false`，`111` 无帧等待立即重置缩放 Matrix，`110` 缩小时无等待、放大时只等 2 个在途旧帧，导致新宽度缓冲区尚未抵达前露出右侧/边缘黑块。
- **改造设计**：
  - 在 `SplitScreenVideoSurface` 的 `FrameLayout` 顶层（`Z=2`，手柄下方）增加一个 **冻结末帧覆盖层 `ImageView`（`freezeOverlay`）**。
  - 在拖动结束（`onDragEnd`）或双击互换（`swap`）的瞬间，将当前 `main` 与 `alt` 画面按当前显示位置与裁切区域合成一张低开销位图（`Bitmap`）贴到 `freezeOverlay` 并立即 `VISIBLE`。
  - 在覆盖层遮挡下，静默更新 `110`/`111` 的 `layoutParams`、圆角裁切与 Matrix，并下发 `updateViewArea`。
  - 记录切换世代号 `transitionToken` 与发出/ACK 时间戳；只有满足以下任一条件才撤除覆盖层（`120ms` 淡出 + 回收位图）：
    1. 目标可见流在 ACK 后收到新的 `onSurfaceTextureUpdated` 实帧（且帧计数器递增 ≥ 1，避免吃到旧缓冲区帧）；
    2. 超过安全兜底超时（如 `1200ms`），避免极端情况下画面永久冻结。

### 3.3 需求 3：修复第三次切换分屏尺寸复现重连卡顿
- 结合需求 9 让 `110` 始终声明 `1920×1080`，分屏切换不再跨 Dock 组重连。同时修复 3 处底层隐患（**改 `shared/` 前须在 `PATCHES.md` 登记**）：
  1. **`AndroidMediaSink.kt`**：`VideoDecoder.close()` 同步等待工作线程退出并确认 `MediaCodec.release()` 完成（带有限超时兜底如 `1500ms`），防止 Android 9 高通硬解槽位尚未释放就创建新实例导致第 3 次卡死。
  2. **`ScreenStream.kt`**：跳过空 `OP_VIDEO_CONFIG`（`codec=H265 body=0 data=0`）时，通过回调向会话层请求一次节流后的 `forceKeyFrame` / 配置恢复，避免 `lastConfig == null` 干等至 6.5s 触发完整 `reconnect()`。
  3. **`CarPlaySessionBridge.kt` & `AirPlaySession.kt`**：
     - 对 `applySplitScreenState` 的 `updateViewArea` 指令做**串行化 + 尾随防抖合并**（快速连切只发送最后一次目标状态）；
     - 消除同一次切换中 `setMainUiShown` / `setClusterUiShown` / `setDisplayViewArea` 重复叠加的多余 `forceKeyFrame`。

### 3.4 需求 4：修复主页「沉浸式导航」按钮失效
- **根因**：`CarPlayApp.kt` 启用 `keepCarPlayAlive = model.session.showVideo` 后，从 `HomeScreen` 跳转 `CarDestination.CarPlay` 不会重建 `CarPlayScreen` 的 `AndroidView`；而 `CarPlayScreen.kt` 仅在 `factory` 读取了 `currentActions.immersiveNavigationWindowSelected`。
- **修复**：在 `CarPlayScreen.kt` 的 `AndroidView` 中保存 `policy` 与 `updateVisible` 同步函数引用；在 `update`（以及 `isActiveDestination` 切为 `true` 或 `immersiveNavigationWindowSelected` 变化）时，若处于 `immersive` 模式且当前状态与 `selected` 不一致，则调用 `policy.requestNavigation(selected)` + `updateVisible()`。
- **测试**：在 `HomeImmersiveNavigationEntryTest.kt` 补充保活复用场景下的断言。

### 3.5 需求 5 & 6：分屏模式独立分区 + 「主屏样式」+ 主屏安全区锁定
- **设置结构调整**（`SettingsTwoPane.kt` / `SettingsScreen.kt` / `CarDestination.kt`）：
  - 在设置左栏新增独立分区 **「分屏模式」**，位置紧邻 **「投屏仪表」上方**。
  - 将原「显示」分区里的分屏模式开关、默认比例、「丝滑版 / 重连版」选项整体迁移至此。
- **新增「主屏样式」持久化字段**（`CarSessionSettings.kt` + `SharedPreferencesCarSettingsStore.kt`）：
  - `splitMainShowStatusBar: Boolean = true`（「显示状态栏」）
  - `splitMainReserveDock: Boolean = true`（「预留 Dock 栏显示」）
  - 纯函数计算规则（仅连接握手 `/info` 声明，不影响连接后切换 `110` 窗口大小）：
    | 显示状态栏 | 预留 Dock 栏 | `safeTop` | `safeHeight` | `safeBottom` |
    | :---: | :---: | :---: | :---: | :---: |
    | 开 | 关 | `72px` | `1008px` | `0px` |
    | 关 | 开 | `0px` | `952px` | `128px` |
    | 开 | 开 | `72px` | `880px` | `128px` |
    | 关 | 关 | `0px` | `1080px` | `0px` |
  - 分屏分区界面实时显示当前自动填入的安全区参数（`top` / `height` / `bottom`）。
- **主屏安全区锁定（需求 6）**：
  - 在设置页「显示 → 主屏安全区」中，当 `settings.splitScreenEnabled == true` 时：禁用全部输入框（左/上/宽/高）与「清除」按钮，并在卡片顶部展示提示说明（已由「分屏模式 → 主屏样式」自动管理）。

### 3.6 需求 7：车机仪表盘专辑图与播放状态偶发消失（方案 B2）
1. **`CarVinReader.kt`**：
   - 将 `readViaCarProperty()` 里的 `car.getCarManager("property")` 移出主线程（使用独立守护线程执行并保留 `500ms` 超时，避免主线程每 60s 阻塞 ~1s）。
   - 在 `isValid()` / `FALSE_POSITIVES` 中拦截 `SECURITYEXCEPTION` 等异常类名噪声词，避免误缓存为车架号（并在读取缓存时自动丢弃历史误缓存值）。
2. **`FdBookBroadcaster.kt`**：
   - 新增独立后台 `HandlerThread("dbplay-fd-heartbeat")` 专责运行 `heartbeat`，将 `HEARTBEAT_MILLIS` 由 `2000ms` 收紧至 `1200ms`（严格 `< 3000ms` 且不受任何主线程卡顿影响）。
   - 在 `release()` 中安全 `quitSafely()` 该线程并移除回调。
   - **严格串行化 `status=0 → status=3` 刷新序列**：当 `sequence` 包含 `[0, 3]` 时，先发 `status=0` 有序广播，在其 `resultReceiver` 回调里（带超时兜底 `250ms` 防异常阻塞）再发 `status=3` 有序广播；并且 **仅在最终真实状态（`status=3` 或 `2`）的回执里调用 `TX_REFRESH(17)`**，`status=0` 刷新脉冲不再触发 `TX_REFRESH`。
   - 按用户选定的 **B2**，不增加 15s 低频元数据保活重推。

### 3.7 需求 8：自启动并在后台静默建连
- **新增后台保活服务**：`car/app/src/main/java/com/dbtool/carplay/app/AutoConnectService.kt`（前后台无界面 `Service`，启动时展示低打扰常驻通知，满足 Android 8+ `startForegroundService` 约束）。
- **清单变更**（`AndroidManifest.xml`）：
  - 增加 `FOREGROUND_SERVICE` 与 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限；
  - `BootReceiver` 增加 `android.intent.action.QUICKBOOT_POWERON` / `com.htc.intent.action.QUICKBOOT_POWERON`；
  - 注册 `AutoConnectService`（`exported="false"`）。
- **`BootReceiver.kt` 改造**：
  - 收到开机广播且 `autoStartOnBoot == true` 时，**不再调用 `startActivity(MainActivity)`**，改为 `ContextCompat.startForegroundService(context, AutoConnectService.intent(context))`。
- **后台无 Surface 建连核对**：
  - `AutoConnectService.onStartCommand` 在应用控制器就绪后静默调用 `startSession()`，连接建立后保持在后台（音乐、导航、仪表卡片、HUD 正常工作），用户点击桌面图标打开 `MainActivity` 时直接复用已活跃会话并挂上 `TextureView` Surface 秒出画面。
- **设置页引导**：提供「开机自启动 / 忽略电池优化」开关与系统白名单跳转按钮（`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`）。

### 3.8 需求 9：单窗融合分屏 + `110` 恒为 `1920×1080` + `111` 880px 贴边 4 圆角
- **`SplitScreenLayout.kt` 几何规则**：
  - `110`（开启分屏后任意分屏比例）：
    - `viewArea` 始终为 `1920×1080`（`originX=0, originY=0`），`drawUIOutsideSafeArea = true`；
    - `safeArea` 水平范围跟随左右槽位与互换状态：
      - `MODE_ONE_THIRD`（未互换）：`110` 在左 `x=0, w=640`；互换后在右 `x=1280, w=640`
      - `MODE_HALF`（未互换）：`110` 在左 `x=0, w=960`；互换后在右 `x=960, w=960`
      - `MODE_TWO_THIRDS`（未互换）：`110` 在左 `x=0, w=1280`；互换后在右 `x=640, w=1280`
      - `MODE_FULL_LEFT / FULL_RIGHT`：`110` 显示时 `x=0, w=1920`
    - `safeArea` 垂直范围遵循需求 5 的「主屏样式」开关（`72/1008`、`0/952`、`72/880`、`0/1080`）。
  - `111`（当 `110` 可见时，即 `MODE_ONE_THIRD` / `MODE_HALF` / `MODE_TWO_THIRDS`）：
    - 竖向分辨率固定减掉 `72`（顶）和 `128`（底）= **`880px`**，屏幕放置位置为 `y = 72..952`（垂直居中于状态栏与 Dock 之间）；
    - 水平方向紧贴对应侧边与分界线（`0px` 壁纸缝），宽为 `640` / `960` / `1280`；
    - `111` 的 `1/3` 安全区同步下调为 `safeTop = 135, safeBottom = 0`（`safeHeight = 745`，等价于原 `1080` 画布下 `207/745/128` 减掉已裁去的顶部 `72` 与底部 `128`）；其他比例 `safeTop = 0, safeBottom = 0`（`safeHeight = 880`）；
    - 仅全屏 `111`（`110` 隐藏）时，`111` 恢复 `1920×1080`，无圆角裁切。
- **`CarPlayScreen.kt` 融合视图与苹果大圆角**：
  - 将 `110` 全屏 `TextureView`（`1920×1080` 1:1 渲染）置于 `Z=0`；
  - 将 `111` 的 `TextureView` 与对应 `ImmersiveGlassCards` 共同装入 `Z=1` 叠加容器（定位 `x=altX, y=72, w=altW, h=880`），四周贴边无边距缝；
  - 在存在 `110` 分屏画面时，对 `Z=1` 叠加容器应用 **4 个苹果风格大圆角裁切**（`ViewOutlineProvider` + `clipToOutline = true`，半径取与 iOS/CarPlay 一致的大圆角，例如 `40px`～`44px` 在 1080p 屏上），裁切出的 4 个圆角缺口直接透明露出底下 `Z=0` 的 `110` 壁纸延伸部位！
  - 触摸路由：命中 `Z=1` 的触摸由 `111` 消费（仅玻璃卡控件响应，不透传给 `110`）；其余区域（包括 `110` 安全区与上下壁纸带）按 `1:1`（`1920×1080`）映射发送给 `110` HID 触摸。
  - **1/3 沉浸玻璃卡纵坐标对齐**：因 `111` 叠加容器已从 `y = 72` 开始，内部 `GlassOneThirdCardLayout` 的局部顶部偏移需同步减掉 `72`（由 `75` 改为 `3`），保证屏幕绝对位置仍在 `y = 75..210` 与之前一致。

---

## 4. 留给实现者决定的工程细节

- `111` 四角圆角半径精确像素值（初定 `44f` 物理像素，后续真车按视觉效果微调）。
- `freezeOverlay` 截图合成缩放比例（优先 1:1 或 0.5x，保证松手瞬间低延迟 < 16ms 且不触发 OOM）。
- `UsbPermissionDialogPolicy` 节点匹配中对多语言/车机定制按钮文案的兼容清单（默认含「确定」「允许」「始终允许」vs「取消」「拒绝」）。
- 单元测试覆盖：
  - `SplitScreenLayoutTest`（`110` 恒 `1920×1080`、`safeArea` 4 开关矩阵、`111` 880px 与 `1/3` safeArea `135/745/0`）
  - `AirPlayInfoPlistTest`（`110` 恒 `1920×1080` + `drawUIOutsideSafeArea=true` + 垂直安全区）
  - `SettingsTwoPaneTest`（独立「分屏模式」分区位于「投屏仪表」上方 + 分屏开启锁定主屏安全区）
  - `HomeImmersiveNavigationEntryTest`（保活态切回 `CarPlayScreen` 同步切到 `111`）
  - `FdBookBroadcastPlanTest` / `FdBookReceiverRefreshTest`（独立心跳周期 `< 3000ms`、串行 `0→3` 与仅终态触发 `TX_REFRESH`）
  - `CarVinReaderTest`（过滤 `SECURITYEXCEPTION` 等异常噪声词）
  - 新增 `UsbPermissionDialogPolicyTest`（C341 `"连接null后一律打开AppleCarplay"` → 确定；无线 USB → 取消；有线 USB → 确定）

---

## 5. `shared/` 变更清单（实现前需登记 `PATCHES.md`）

1. `AndroidMediaSink.kt`：`VideoDecoder.close()` 等待释放完成（带超时兜底）。
2. `ScreenStream.kt`：空 `OP_VIDEO_CONFIG` 跳过后通知会话层请求恢复关键帧/配置。
3. `AirPlaySession.kt`（如需）：串行化/去重 `forceKeyFrame` 与 `updateViewArea` 调度。
