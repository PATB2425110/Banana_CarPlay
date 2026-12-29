# Apple CarPlay 9 项改造实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 `subagent-driven-development`（推荐）或 `executing-plans` 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 按已批准的 9 项改造设计文档完成 Apple CarPlay（DBPlay `io.dushu.car`）的分屏单窗融合与苹果大圆角、设置页独立分屏分区与主屏样式、切换防黑块与第 3 次卡顿根因修复、主页沉浸导航入口修复、车机仪表盘专辑图/状态保活（方案 B2）、无障碍自动处理 C341/USB 弹窗以及后台静默自启动建连。

**架构：** 以纯函数/策略单元优先（`SplitScreenLayout`、`UsbPermissionDialogPolicy`、`CarVinReader`、`FdBookBroadcaster`、`SettingsTwoPane`）配合 TDD 单测先行，再按模块顺序落地 `:car:api` → `:car:core-bridge` / `:car:platform-ecarx` → `:shared`（先登记 `PATCHES.md`）→ `:car:ui` → `:car:app`。

**技术栈：** Kotlin、Jetpack Compose、Android SDK 28–37、Media3、AirPlay/iAP2（`:shared`）、JUnit 4

**规格：** [2026-12-28-carplay-9-items-design.md](file:///D:/源码/CarPlay/docs/superpowers/specs/2026-12-28-carplay-9-items-design.md)

---

## 全局约束

- 包名 `io.dushu.car`，产品名 `Apple CarPlay`，基线 `v2.1.3 (389)`；不修改 `version.properties`，未获明确出包指令不运行 release 打包。
- 不修改 `CarDockBar`、`Banana_HudBridge` 或其他仓库。
- 改动 `shared/` 目录下任意文件前，必须在 `D:\源码\CarPlay\PATCHES.md` 登记。
- 只要开启分屏模式，`110` 始终声明 **`1920×1080`**（`drawUIOutsideSafeArea=true`），切换分屏比例只改变 `safeArea` 宽高与左右位置。
- 只要画面中存在 `110` 分屏画面，`111` 竖向分辨率固定减 `72` 与 `128` 为 **`880px`**（`y = 72..952`），四周贴边无壁纸缝，仅裁 4 个苹果大圆角透出底层 `110` 壁纸；`111` `1/3` 安全区同步下调为 `originY=135, height=745, safeBottom=0`。全屏 `111` 恢复 `1920×1080` 无裁切。
- 保留原有「丝滑版 / 重连版」（`splitScreenSmoothDock`）选项。
- 需求 7 按 **方案 B2**：不做 15s 定期元数据重推；只修 `CarVinReader` 主线程阻塞与 `SECURITYEXCEPTION` 误缓存、`FdBookBroadcaster` 独立后台心跳（`1200ms`）与严格串行 `status=0 → 3`（仅终态发 `TX_REFRESH`）。
- 需求 1 使用标准 Android `AccessibilityService`；C341 弹窗文案为 `「连接null后一律打开AppleCarplay」` 一律点「确定」；其他 USB 弹窗无线点「取消」、有线点「确定」。
- 注意中文路径 `D:\源码\CarPlay` 下 Gradle 测试 worker 若遇 `ClassNotFoundException`，需如实记录并区分编译验证与测试运行结果。

## 审查重点（Review Focus）

1. **分屏左右互换 (`swapped=true`) 下 `110` 安全区 `originXPixels`**：未互换时 `110` 在左 `originX=0`；互换后 `110` 在右，`originX` 必须是 `1920 - mainWidthPx`，绝不能留在 `0`。
2. **`111` 全屏（`110` 隐藏）与分屏（`110` 可见）切换**：仅当 `mainVisible && altVisible` 时 `111` 为 `880px` + 4 圆角；`mainVisible == false`（全屏 `111`）时必须恢复 `1920×1080` 无裁切，玻璃卡纵坐标同步恢复。
3. **`FdBookBroadcaster` `status=0` 回执异常/超时**：若车机未回调 `status=0` 有序广播的 `resultReceiver`，`250ms` 兜底定时器必须保证 `status=3` 仍能发出，绝不能让卡片永远停在 `status=0`。
4. **保活 `CarPlayScreen` 切回前台时的 `111` 沉浸导航同步**：`HomeScreen` 点击「沉浸式导航」后切回 `CarPlayDestination`，`isActiveDestination` 由 `false → true` 且 `immersiveNavigationWindowSelected == true` 时必须立即把 `policy` 切到 `111`；用户从 `111` 按返回键退回 `110` 后，不应被 `update` 再次强制拉回 `111`。
5. **`UsbPermissionDialogPolicy` 误点非 USB 系统弹窗**：系统升级/权限/输入法弹窗即使含有「确定/取消/允许」字样，只要不满足 USB 授权弹窗特征，必须返回 `IGNORE`。

---

## 文件结构总览

- **Task 1（`:car:api` + `:car:core-bridge`）：分屏几何与「主屏样式」配置**
  - 修改：`car/api/src/main/java/com/dbtool/carplay/api/display/SplitScreenLayout.kt`
  - 修改：`car/api/src/main/java/com/dbtool/carplay/api/settings/CarSessionSettings.kt`
  - 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/SharedPreferencesCarSettingsStore.kt`
  - 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlayConfigBuilder.kt`
  - 测试：`SplitScreenLayoutTest.kt`、`SplitScreenConfigPhysicalSizeTest.kt`
- **Task 2（`:car:core-bridge` + `:car:platform-ecarx`）：需求 7 仪表盘专辑图/状态保活（B2）**
  - 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVinReader.kt`
  - 修改：`car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/FdBookBroadcaster.kt`
  - 修改：`car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/FdBookBroadcastPlan.kt`（如需抽取串行序列辅助）
  - 测试：`CarVinReaderTest.kt`、`FdBookBroadcastPlanTest.kt`、`FdBookReceiverRefreshTest.kt`
- **Task 3（`PATCHES.md` + `:shared` + `:car:core-bridge`）：需求 3 第 3 次切换卡顿根因修复**
  - 修改：`PATCHES.md`
  - 修改：`shared/src/main/java/com/shilapi/xcertplay/media/AndroidMediaSink.kt`
  - 修改：`shared/src/main/java/com/shilapi/xcertplay/airplay/ScreenStream.kt`
  - 修改：`shared/src/main/java/com/shilapi/xcertplay/airplay/AirPlaySession.kt`
  - 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlaySessionBridge.kt`
- **Task 4（`:car:ui`）：需求 5/6 设置页独立「分屏模式」分区 + 「主屏样式」+ 主屏安全区锁定**
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/navigation/CarDestination.kt`
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsTwoPane.kt`
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt`
  - 测试：`SettingsTwoPaneTest.kt`
- **Task 5（`:car:ui`）：需求 4 沉浸导航入口修复 + 需求 9 单窗融合 4 圆角 + 需求 2 末帧冻结层**
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/CarPlayScreen.kt`
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardLayout.kt`
  - 测试：`HomeImmersiveNavigationEntryTest.kt`、`ImmersiveGlassCardsTest.kt`
- **Task 6（`:car:app`）：需求 1 无障碍弹窗自动处理 + 需求 8 后台静默自启动建连**
  - 创建：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionDialogPolicy.kt`
  - 创建：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionAccessibilityService.kt`
  - 创建：`car/app/src/main/res/xml/usb_permission_accessibility_config.xml`
  - 创建：`car/app/src/main/java/com/dbtool/carplay/app/AutoConnectService.kt`
  - 修改：`car/app/src/main/java/com/dbtool/carplay/app/BootReceiver.kt`
  - 修改：`car/app/src/main/AndroidManifest.xml`
  - 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt`（无障碍与电池优化入口引导）
  - 测试：`car/app/src/test/java/com/dbtool/carplay/app/UsbPermissionDialogPolicyTest.kt`

---

### 任务 1：分屏 `110` 恒 `1920×1080` + `111` `880px` 几何与「主屏样式」配置

**文件：**
- 修改：`car/api/src/main/java/com/dbtool/carplay/api/display/SplitScreenLayout.kt`
- 修改：`car/api/src/main/java/com/dbtool/carplay/api/settings/CarSessionSettings.kt`
- 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/SharedPreferencesCarSettingsStore.kt`
- 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlayConfigBuilder.kt`
- 测试：`car/api/src/test/java/com/dbtool/carplay/api/display/SplitScreenLayoutTest.kt`

- [ ] **步骤 1：更新 `SplitScreenLayoutTest.kt` 添加失败断言**
  - 断言 `mainSafeVertical(showStatusBar, reserveDock)` 4 种组合分别返回 `(72, 1008, 0)`、`(0, 952, 128)`、`(72, 880, 128)`、`(0, 1080, 0)`。
  - 断言 `ALT_PRESETS` 中 `1/3` 高度为 `880`、`safeTop=135`、`safeBottom=0`（`safeHeight=745`），且当 `mainVisible && altVisible` 时 `111` 高度为 `880`、`y=72`；全屏 `111` 恢复 `1920×1080`。
  - 断言 `110` 在 `1/3`、`1/2`、`2/3`、`Full` 下 `mainStreamWidthPx` 恒为 `1920`、`mainHeightPx` 恒为 `1080`，`swapped=true` 时 `safeArea.originXPixels = 1920 - mainWidthPx`。
- [ ] **步骤 2：在 `CarSessionSettings.kt` 与 `SharedPreferencesCarSettingsStore.kt` 增加主屏样式开关**
  - 新增 `splitMainShowStatusBar: Boolean = true`、`splitMainReserveDock: Boolean = true` 及其 Prefs 持久化 key。
- [ ] **步骤 3：在 `SplitScreenLayout.kt` 实现 `MainSafeVertical`、`mainSafeVertical()` 及 `110` 恒 `1920×1080` + `111` `880px` 规则**
- [ ] **步骤 4：在 `CarPlayConfigBuilder.kt` 按新规则生成 `110` 与 `111` 的 `viewAreas`**
  - `110` `viewArea` 恒为 `1920×1080 (origin 0,0)`，`drawUIOutsideSafeArea=true`，`safeArea` 使用水平槽位 + `mainSafeVertical(...)`。
  - `111` 在 `ALT_PRESETS` 中提供分屏 `880px` 档位（`topInsetPx=72, bottomInsetPx=128` 或 `heightPx=880` 并在 `AirPlayInfoPlist` 呈现准确尺寸），`1/3` `safeTop=135, safeBottom=0`；全屏 `111`（`VIEW_AREA_FULL`）维持 `1920×1080`。
- [ ] **步骤 5：编译验证 `:car:api` 与 `:car:core-bridge` 并运行单测**

---

### 任务 2：需求 7 车机仪表盘专辑图与播放状态保活（方案 B2）

**文件：**
- 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVinReader.kt`
- 修改：`car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/FdBookBroadcaster.kt`
- 测试：`car/core-bridge/src/test/java/com/dbtool/carplay/bridge/developer/CarVinReaderTest.kt`
- 测试：`car/platform-ecarx/src/test/java/com/dbtool/carplay/ecarx/media/FdBookBroadcastPlanTest.kt`

- [ ] **步骤 1：修复 `CarVinReader.kt`**
  - `readViaCarProperty()` 不再把 `car.getCarManager("property")` 抛到 `Looper.getMainLooper()`，改为在已有后台守护线程内调用（必要时用子线程 + `500ms` 超时 + 临时 `Looper.prepare()`/`Handler`）。
  - 在 `FALSE_POSITIVES` 中加入 `"securityexception"` 及常见异常类名噪声，在 `readCached()` 命中非法值时自动清除缓存。
- [ ] **步骤 2：修复 `FdBookBroadcaster.kt`**
  - 创建独立 `HandlerThread("dbplay-fd-heartbeat")` 专责 `heartbeat`，`HEARTBEAT_MILLIS` 从 `2_000L` 收紧为 `1_200L`；`release()` 时 `quitSafely()`。
  - 当 `sequence` 为 `[0, 3]`（或 `[0, 2]`）时严格串行发送：先发 `status=0` 有序广播，仅在 `resultReceiver.onReceive` 或 `250ms` 超时兜底后发送终态 `status=3/2` 有序广播；**仅终态回执调用 `refreshOnlineMusic()`**。
  - 不添加 15s 定期元数据重推（遵守用户选定的 **B2**）。
- [ ] **步骤 3：补单测断言并编译验证 `:car:core-bridge` 与 `:car:platform-ecarx`**

---

### 任务 3：需求 3 第 3 次切换分屏尺寸复现重连卡顿修复（先登记 `PATCHES.md`）

**文件：**
- 修改：`PATCHES.md`
- 修改：`shared/src/main/java/com/shilapi/xcertplay/media/AndroidMediaSink.kt`
- 修改：`shared/src/main/java/com/shilapi/xcertplay/airplay/ScreenStream.kt`
- 修改：`shared/src/main/java/com/shilapi/xcertplay/airplay/AirPlaySession.kt`
- 修改：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlaySessionBridge.kt`

- [ ] **步骤 1：在 `PATCHES.md` 顶部登记本次 `shared/` 改动**
- [ ] **步骤 2：`AndroidMediaSink.kt` 中 `VideoDecoder.close()` 等待工作线程退出与 `MediaCodec.release()` 完成（`1500ms` 超时兜底）**
- [ ] **步骤 3：`ScreenStream.kt` 跳过空 `OP_VIDEO_CONFIG` 后触发节流回调 `onEmptyVideoConfigSkipped` 请求关键帧/配置恢复**
- [ ] **步骤 4：`CarPlaySessionBridge.kt` 串行防抖合并分屏 `updateViewArea` 切换，避免连续指令与重复 `forceKeyFrame` 堵塞 RTSP**
- [ ] **步骤 5：编译验证 `:shared` 与 `:car:core-bridge`**

---

### 任务 4：需求 5 & 6 设置页独立「分屏模式」分区 + 「主屏样式」+ 主屏安全区锁定

**文件：**
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/navigation/CarDestination.kt`
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsTwoPane.kt`
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt`
- 测试：`car/ui/src/test/java/com/dbtool/carplay/ui/screens/SettingsTwoPaneTest.kt`

- [ ] **步骤 1：`CarSettingsSection` 新增 `SPLIT_SCREEN`（「分屏模式」）**
- [ ] **步骤 2：`SettingsTwoPane.kt` 将 `SPLIT_SCREEN` 置于 `CLUSTER`（「投屏仪表」）上方**，更新图标映射与窄屏索引清单
- [ ] **步骤 3：`SettingsScreen.kt` 迁移分屏开关/比例/丝滑版·重连版至 `SPLIT_SCREEN` 分区，新增「主屏样式」（显示状态栏、预留 Dock 栏显示）双开关及实时安全区数值只读预览**
- [ ] **步骤 4：「显示 → 主屏安全区」在 `settings.splitScreenEnabled == true` 时禁用全部输入框与清除按钮并展示锁定说明**
- [ ] **步骤 5：更新 `SettingsTwoPaneTest.kt` 并编译验证 `:car:ui`**

---

### 任务 5：需求 4 沉浸导航入口修复 + 需求 9 单窗融合 4 大圆角 + 需求 2 末帧冻结层

**文件：**
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/CarPlayScreen.kt`
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardLayout.kt`
- 测试：`car/ui/src/test/java/com/dbtool/carplay/ui/screens/HomeImmersiveNavigationEntryTest.kt`

- [ ] **步骤 1：修复需求 4（`CarPlayScreen.kt`）**：保存 `policy` / `updateVisible` 同步器，当 `isActiveDestination` 切为 `true` 且 `immersiveNavigationWindowSelected` 改变时主动调用 `policy.requestNavigation(selected); updateVisible()`，且不干扰用户按返回键主动退回 `110`。
- [ ] **步骤 2：实现需求 9 单窗融合与苹果 4 大圆角（`CarPlayScreen.kt` + `ImmersiveGlassCardLayout.kt`）**：
  - `110` 全屏 `1920×1080` 置于 `Z=0`；
  - 存在 `110` 分屏画面时，`111` `TextureView` 与 `ImmersiveGlassCards` 同装入 `Z=1` 圆角容器（`y=72, h=880`, 贴边无缝, `ViewOutlineProvider` 圆角半径 `44f` + `clipToOutline=true`）；全屏 `111` 时 `y=0, h=1080, radius=0f`；
  - 调整 `GlassOneThirdCardLayout` 局部顶部偏移适应 `y=72` 的 `111` 容器（分屏态 `y=3`，全屏态保持原视觉位置）。
  - 触摸分发：命中 `Z=1` 仅玻璃卡按钮响应不透传 `110`；其余区域按 `1920×1080` 1:1 映射给 `110`。
- [ ] **步骤 3：实现需求 2 末帧冻结层（`CarPlayScreen.kt`）**：
  - 增加 `Z=2` `freezeOverlay: ImageView`；拖动松手或互换瞬间合成当前双屏显示画面贴上；
  - 底层布局与 `updateViewArea` 就位后，等待目标流收到新的 `onSurfaceTextureUpdated`（或 `1200ms` 超时兜底）后 `120ms` 淡出撤除并回收位图。
- [ ] **步骤 4：编译验证 `:car:ui`**

---

### 任务 6：需求 1 无障碍自动处理 C341/USB 弹窗 + 需求 8 后台静默自启动建连

**文件：**
- 创建：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionDialogPolicy.kt`
- 创建：`car/app/src/main/java/com/dbtool/carplay/app/UsbPermissionAccessibilityService.kt`
- 创建：`car/app/src/main/res/xml/usb_permission_accessibility_config.xml`
- 创建：`car/app/src/main/java/com/dbtool/carplay/app/AutoConnectService.kt`
- 修改：`car/app/src/main/java/com/dbtool/carplay/app/BootReceiver.kt`
- 修改：`car/app/src/main/AndroidManifest.xml`
- 修改：`car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt`（无障碍与电池优化引导入口）
- 测试：`car/app/src/test/java/com/dbtool/carplay/app/UsbPermissionDialogPolicyTest.kt`

- [ ] **步骤 1：实现 `UsbPermissionDialogPolicy.kt` 与单测**：
  - 匹配 C341 文案 `「连接null后一律打开AppleCarplay」`（以及 `CH341`/`C341`/`1a86`/`USB2.0-Ser` 或仅 CH341 设备列表）→ `CLICK_POSITIVE`（确定/允许）；
  - 其他 USB 弹窗：`WIRELESS` → `CLICK_NEGATIVE`（取消/拒绝），`WIRED` → `CLICK_POSITIVE`；
  - 非 USB 系统弹窗 → `IGNORE`。
- [ ] **步骤 2：实现 `UsbPermissionAccessibilityService.kt` + 配置 XML**：
  - 监听系统弹窗窗口事件，按 `1200ms` 窗口指纹去抖，调用策略查找对应按钮节点执行 `ACTION_CLICK`。
- [ ] **步骤 3：实现 `AutoConnectService.kt` 并改造 `BootReceiver.kt`**：
  - `BootReceiver` 接收 `BOOT_COMPLETED` / `QUICKBOOT_POWERON` 时改为 `startForegroundService(AutoConnectService)`，**不拉起 `MainActivity`**；
  - `AutoConnectService` 挂载低打扰常驻通知并在后台静默触发 `CarAppController` 启动会话。
- [ ] **步骤 4：更新 `AndroidManifest.xml`**（`FOREGROUND_SERVICE`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`QUICKBOOT_POWERON`、注册两个 Service）。
- [ ] **步骤 5：全工程 Debug 编译与验证（含 `:car:app:compileDebugKotlin` 及各模块单测）**
