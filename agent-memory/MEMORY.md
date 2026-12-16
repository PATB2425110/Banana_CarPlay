# DBPlay 项目长期记忆（薄索引）

上游 `shilapi/xcertplay`(GPL-3.0) 二开（工程根 `xcertplay/`）；产品名 **DBPlay**、`applicationId=io.dushu.car`（PATCH-0042 起**刻意占用帆书车机版包名** ⇒ 车机点「帆书」卡片即开 DBPlay；`namespace` 与 `com.dbtool.carplay.*` **未改**）。代价：与真帆书不能共存、旧包升级须卸载重装。
Git：`origin=git@github.com:corbin1995/DBPlay.git`（**只推这里**）、`upstream`（只 fetch）；主线 `dev`；上游基线 **`17c9243`**(1.3.3)。🔴 仓库含服务端 IP/部署路径/deviceId ⇒ **必须始终保持私有**。
⚠️ **2026-10-15 账号改名**：GitHub 用户名 `xbrooke` → **`corbin1995`** ⇒ 所有 `git@github.com:xbrooke/...` 老地址失效，需 `git remote set-url`。本机 SSH 仍走 `~/.ssh/id_ed25519_xbrooke`（文件名只是本地标识，无需改）。`xcertplay` 的 fetch refspec 是自定义的 `+refs/heads/*:refs/origin/*`（不是 `refs/remotes/origin/*`）⇒ 远端引用是 `refs/origin/dev`。
另一仓库 **`corbin1995/dbapi2.0`**（原 `xbrooke/dbapi2.0`，DBApi 服务端，主线 `main`）**同样必须始终私有、协作者 0 人**：生产密钥（`.env`、`keys/`）已按车主明确要求入库 ⇒ 一旦公开/加协作者/泄露**只能轮换**（删历史没用）。见 `REF-dbapi.md` §J。

> **细则一律读 REF（本文件只做索引）**：
> `REF-rules.md` 上游/版本/签名/代码约定/设置项/UI/热点/USB/显示/v32｜`REF-pitfalls.md` 踩坑 **§1–§139 + 文首速查索引**｜`REF-debug.md` 构建·Git·真机·USB·诊断包·无线·采集｜`REF-ui.md` UI §A–K｜`REF-features.md` MFi·方控·热点·媒体·音量·显示·**仪表盘 §J**·麦克风｜`REF-dbapi.md` 服务端（VIN 灰度·部署·auto_update·公众号·**公告↔图文**）｜`REF-auth.md` 付费与授权（门禁/授权两级、VIN 铁律、**主题付费总开关 `paidMode`：真源 `_gate.json`、客户端不持有开关**）｜`xcertplay/ADB-HOTSPOT.md` 热点。
> **记忆库已纳入仓库**：canonical 在 `CarPlay/.workbuddy-ai/memory/`；仓库内 `xcertplay/agent-memory/` 是**只读快照**，提交时 `cp .workbuddy-ai/memory/*.md xcertplay/agent-memory/`。

## 🔴 两条铁律（用户明令）

1. **出包必须用户明确要求**：版本号是发布资产、不是进度条。默认完成 = 改代码 + 编译验证 + 跑测试 + 提交推送；出包与版本号回写只在用户明确说"出包"时做。⚠️ **出包前一个字都别动 `car/app/version.properties`**（构建脚本自己 `+1` 写回，手改会凭空多跳一号）。见 `REF-rules.md`。
2. **同步上游必须用户明确要求**（2026-10-07）：未获点名**不许 `git fetch upstream`、不许 merge**。**「同步仓库」默认 = `origin/dev` 快进**，与"同步上游"**分开问、分开报**。

## 高频硬约束（全文见 `REF-rules.md` §二–§四）

依赖方向 `:shared`→`:car:core-bridge`→`:car:api`→`:car:ui`/`:car:steering`/`:car:platform-*`→`:car:app`；**只有 `:car:core-bridge` 可 import `com.shilapi.xcertplay.*`**。单测多数放 `car:core-bridge/src/test/`；`car:ui` 也有 test source set；`car:api` 未配 JUnit、`car:app` 无 test source set（接线点只能静态断言）。UI 只用 Design Token、一律中文、**不要启动页**。**改上游先登记 `PATCHES.md`**。**工程模式构建（暂停仪表主题授权）**：`-Pdbplay.engineering=true` ⇒ `BuildConfig.ENGINEERING_MODE`（`car/app` 已开 `buildConfig`，AGP 9.3 默认不生成），默认关、仅构建期（PATCH-0138）；🔴 **不要做成运行时开关**——等于给用户送免费授权。

## 高频必读坑

完整速查索引见 `REF-pitfalls.md` 文首。最常用的三条：**§128** 🔴 排查"修了没生效/又复现"第一步 —— 拿日志里的独有文案 `grep` 当前源码，搜不到 ⇒ **车上装的不是这份代码**（**版本号相同 ≠ 代码相同**）；**§131** 静态读源码取函数体必须配平花括号，`Condition is always false` 警告当红线；**§138** 🔴 `send_file` 下 `Response.call_on_close` **永远不触发**（内部固定 `direct_passthrough=True`）⇒ 临时文件必泄漏，流式响应要自己分块 + `finally` 清理。

## 性能（2026-10-15 出方案，**未实施**）

方案：`xcertplay/docs/DBPlay-车机性能优化方案-20261015.md`。三条最要紧的：
1. 🔴 **上游性能仪表已就绪但没接线** —— `AndroidMediaSink` 构造有 `mediaMetricsMonitor: MediaMetricsMonitor? = null`，但 `car/core-bridge/.../CarPlayMediaSinkSlot.kt:83` 没传，`grep MediaMetricsMonitor car/` 零命中。接一行就有 fps/延迟。
2. **主屏视频层是 `TextureView` + `isOpaque = false`**（`car/ui/.../CarPlayScreen.kt:160`）⇒ 换 `SurfaceView`，同时也是 `CarSessionSettings.kt:970` 早写下的 **HEVC 绿屏验证方向**（两个目标同一处）。
3. **`refreshModel()` 67 处调用点、每次全量重建 `CarUiModel`**（含 `logBuffer.toList()`）⇒ `MainActivity` 的 `by controller.model` 会让整个 `CarPlayApp` 重组。
另：项目**无 baseline profile**（`build/intermediates` 下那些是构建产物）；双路解码（stream 1 + 111）目前共用同一份 fps/分辨率策略。

## 我的车

- `deviceId=d5ddb4312da1`（QUALCOMM CS11 / Flyme Auto / OneOS / **Android 9 / sdkInt 28**）——**用户自己的车**；另两个不是：`eb58f2e85b1b`、`6818be7669d2`。诊断包 deviceId `e46faf699c07`。屏幕 1920x1080、状态栏 72px；`ro.debuggable=1`、`ro.boot.selinux=permissive`。工程 `minSdk=28`、`targetSdk=37`。
- **芯片 = 高通 8155 (SA8155P)**：7nm；CPU 八核 **1+3+4**（1× A76 **@2.96GHz** + 3× A76 @2.42GHz + 4× A55 @1.8GHz）；GPU **Adreno 640**；NPU 8TOPS；**原生 Hypervisor**（车机可能跑在 VM 里 ⇒ 算力 ≠ 整颗芯片）；**解码到 4K120**、显示 3×4Kp60。
  ⇒ 🔴 **我们的负载 1920×1008@60 只有约 0.12× 4K120 ⇒ 瓶颈不在解码器**，在合成路径/UI 重组/调度。
- **Android 9 (API 28) 硬门槛（动手前先查）**：**Perfetto 不可用**（需 29+）⇒ 用 Systrace（4.1+）；`FEATURE_LowLatency` 与 `KEY_LOW_LATENCY` 是 **API 30** ⇒ 车机上 `AndroidMediaSink.kt:508` 那个 `isFeatureSupported(FEATURE_LowLatency)` **恒 false、从来没生效过**；`SurfaceControl.Transaction`(29+)/`Surface.setFrameRate`(30+)/`PerformanceHintManager`(31+) 全不可用。✅ **Baseline Profile 生成需 28+ ⇒ 车机正好够**（安装需 24+）。
- 日志：`p.sosun.cc`(`42.193.230.104`) MySQL `wechat.device_logs`；`39.108.105.65`=APK 商店。SSH 下二进制别 `cat`⇒`base64`。
- **DBApi 线上**：nginx `p.sosun.cc` → **gunicorn `127.0.0.1:5000`**（`gunicorn.conf.py` 的 `bind`；1 master + 4 worker，`kill -HUP <pid>` 热加载）。⚠️ 判部署成别看 `remote_deploy.py reload` 的「本机自检」——它打在 80 端口，**恒 404**；要打 `:5000`。部署走 `REF-dbapi.md` §J，**`MSYS_NO_PATHCONV=1` 必带**（§115），上传后**核对远端 md5**。
- **状态栏/画面尺寸定案 A（避让）**：状态栏是 SystemUI 独立窗口、ROM 拒绝 `insets.hide` ⇒ 画面砍 72px、协商 **1920x1008** + 黑边；**别再引入页面感知 inset 分支**（`FullscreenInsetContractTest` 钉死）；改 inset 后必须重建会话。见 `REF-ui.md` §H。
- **2026-10-24 原厂仪表/HUD/启动连接/性能分析存档**：完整结论与原始日志见
  `agent-memory/archive/2026-10-24/README-原厂仪表与HUD实现.md`。
  要点：原厂仪表卡由 `com.geely.dimmenu`（TBT 卡）+ `com.geely.hud`（底部 710x187 横带）绘制；
  本车 HUD 玻璃由 displayId=2 底部横带渲染（DBPlay 现投 display 3 无效）；
  方向盘语音键 `swsm 200231` 未订阅（需修 `EcarxKeyCodes`）；
  启动慢的 8s settle 占 69%（动态 settle 方案已定稿，未改代码）；
  麦克风 `speechrecognition` 上行已实证可用。APK/截图不在库内，见文档说明。
