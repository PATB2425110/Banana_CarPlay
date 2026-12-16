# 同曲媒体稳定性修复与盒子 Smali 对照（2026-11-13）

> 历史版本说明：本文记录1.3.52阶段的实现与分工。用户随后反馈媒体停刷，queue唯一刷新门禁和按传输ID跳过SETUP两条策略已在后续修正中废除。**现行方案与回归测试以 `Media-Lane-Regression-Fix-20261113.md` 为准**，不能用本文旧策略解释当前行为。

## 范围与结论

下文先记录独立媒体子任务的范围与分阶段测试；该子任务未改导航、CarPlaySessionBridge、焦点、设置、图标或音乐卡宽度。主会话随后统一集成桌面/焦点/布局/图标，真实Android模块测试和出包结果以最终交付记录为准。始终未安装设备，不把本机测试说成实车验收。

**代码中确定存在的直接闪动源**：`FdBookBroadcaster.debouncedSend` 原先把 `metadataRefreshPending || coverRefreshPending || name != lastSentName` 当成 `songChanged`，同曲歌词变动会进入 `statusSequence(true, 3, 3)`，主动发送 `2→3`（假暂停→播放）。这不是手机真实暂停。仅稳定封面缓存还不足以消除此问题。

修改后真实 track 变化才允许旧车机兼容跳变，同曲歌词/封面变化只发送一次真实状态。真实暂停/播放仍可正常下发，绝不按“一首歌”锁死按钮。

## 盒子原字节码证据（物理行号）

证据根：`C:\Users\17900\AppData\Local\Temp\opencode\CarPlay-box-v32-code\smali-classes`。以下直接读取 Smali，不使用不可用的 REA/JADX，也没有安装工具。静态指令不是实车观测。

| 问题 | 实际方法/行号与结论 |
|---|---|
| track 身份 | `a9.c(Object,Object,Object,Long,Long,Integer):9642` 起，`10303–10342` 比较旧 `c8.a/b/c` 与新 title/artist/album，产生 trackChanged；`10418–10432` 写出日志键。不是稳定 queue ID，所以不能照搬这一身份判定到歌词标题。 |
| metadata 是否差分 | `b8.qwPublishMeta():2134–2247`：比较 title、artist、album、duration、cover URI、Bitmap 引用（`2153–2205`），全相同跳至返回；不同才 `setMetadata`（`2209–2214`），随后存差分键。播放状态和进度不在该 metadata 键里。 |
| 播放状态是否独立 | `b8.f():1484–1529` 先 `g()`→metadata 差分，再按 `c8.f` 构造 `PlaybackState` 并 `MediaSession.setPlaybackState`；**该方法内没有 playbackState 差分门**，不能声称盒子从不重复推状态。 |
| 封面去重 | `z8.b(Object):1776–1821` 对 payload 字节 `Arrays.hashCode`，与 `b8.p` 相同则跳过；不同才建 `carplay-artwork-decoder`（`1860–1877`）。这是 32 位 hash 判定，存在碰撞边界。DBPlay 改用字节内容比较。 |
| 解码与主线程发布 | `y7.run():35–230`：`49` decodeByteArray，`65–187` 最大边128缩放及回收中间图，`202–223` post `z7` 到 Handler。`z7.run():136–147` 保存新 Bitmap，`530` URI、`546` hash、`550` 调 `b8.g()`；`578–594` 补发封面，`614` 回收旧图。 |
| 换元数据是否清封面 | `a9.c:10508–10510` 为无条件 `goto :goto_2fb`；紧随其后的 `10513–10529` 清 Bitmap/URI/hash 和 recycle 块，在这条落入路径上被跳过。不能只看到残留 clear 指令就说换歌词会清封面。`b8.close():1290–1312` 是明确终结时清理。 |
| 原车卡片推送 | `b8.f:1871–1973` 对 `p6` 的标题/歌手/封面/时长/状态比较，`1994–2044` 另有2秒放行，再调 `va.a`。`va.a:134–200` 使用 title+NUL+artist 作身份；`296–307` 身份变化会先 `b(...,0)` 再发真实状态。**这部分也会把歌词标题误判，不能照搬。** |
| Binder 与广播边界 | 上述 Android 媒体会话调用是标准 `MediaSession.setMetadata/setPlaybackState` 的系统媒体会话路径；原车帆书卡片则是 `va.b:389–415` 显式广播接收组件，`436–701` 写媒体 extras，`719` `sendBroadcast`，不是 `b2` 的 HUD Binder transact。原导航报告里的 HUD transact 不能当成音乐 Binder 协议。此次没有接收端字节码/运行跟踪，不能证明接收端如何按状态去重。 |

采用盒子中的 **metadata 差分、封面内容去重、不随短暂元数据清封面**；不照搬 title-based trackChanged 或假停播刷新。

## DBPlay 真实接线和实现

### 1. 音频生命周期不是音乐按钮真相

`shared/media/AndroidMediaSink.onAudioStarted/onAudioStopped` 管 AudioRenderer；`car/core-bridge/UpstreamMediaSinkBridge` 旁路通知 `CarMediaAdapter.onAudioStreamActive`。这条链不发布 iAP2 NowPlaying 状态，音频流重建不应翻转 UI；未修改两者，也未触碰 navigationSpeechFocus 接口。

NowPlaying 链是 iAP2 accumulator → `CarPlayMediaSessionBridge` → `CarPlayRemotePlayer` → Media3 `CarPlayNowPlayingClient` → 平台媒体/InstrumentCards。iAP2 accumulator 本来就保留未携带字段，本次没有重写协议解析。

### 2. 区分 track、显示文字、播放状态

- `NowPlayingStability.kt` 使用有记忆的 `NowPlayingIdentityContinuity`；已知 queue 真正改变才计换曲，首个 queue/app 补全、暂缺 queue 不改变 MediaItem 身份。artist/album/duration/title 只用于显示 metadata，不是换曲证据。已知应用切换会另开 MediaItem 身份，但不在 Ecarx 端授权 legacy flip。
- `CarPlayRemotePlayer` 仅 identity 变化才创建 `MediaItem`/新 media ID；歌词变化更新 `MediaItemData.mediaMetadata`，而非重复造当前 `MediaItem`。进度/播放状态继续复用现有 metadata key/playlist 缓存。
- 本机已用 JDK `javap -c -p` 核对缓存的 media3-common **1.11.1**：`SimpleBasePlayer.MediaItemData.Builder` 的 `setMediaItem` 与 `setMediaMetadata` 分别赋两个字段，不要求每个歌词重新构造 MediaItem。
- Bridge 只对 UNKNOWN 状态继承旧值；明确 PLAYING/PAUSED/STOPPED/SEEKING 全部原样保留。同 queue/app 短暂空白标题/歌手/专辑继承旧文字，新的非空歌词仍立即更新。
- `CarPlayNowPlayingClient` 使用 `playWhenReady`（远端意图），不把 `isPlaying` 的 READY/抑制依赖当成真暂停。事件中的临时空 timeline 忽略；明确 disconnect/release 仍 publish(null)。

### 3. 封面会话缓存

- 新增有界 `NowPlayingArtworkCache`，记录最近4个 transfer ID；hasArtwork 不再要求瞬时 NowPlaying 必须正好带相同 ID，不因 title/ID空值反复清 idempotence 缓存/重取图。
- 字节相同（包括不同 transfer ID 的相同图）复用当前 `CarPlayArtwork` 对象，避免 metadata artwork 引用假变化；字节不同即使 ID 相同也更新。空 payload 不替换已有图；复制输入避免协议 buffer 修改。
- attach/detach 清会话缓存。旧 `shouldPublishArtwork` 仅为既有测试保留，实时链已改用内容缓存，不再用旧的 ID-only 判定。
- Ecarx 使用 `MediaQueueContinuity`，只有前后两次已知 queue 不同才授权 legacy flip；不再使用 metadata fallback key 判断换曲。artist变体、album/duration补全、首次queue补齐/暂缺均不清图、不flip。实际封面字节变化允许更新，不再仅在 lastArtwork==null 时接收。
- `FdBookBroadcaster` 新增独立 trackChanged 输入；metadata/cover flags 不再触发假暂停。真换歌仍保留原车旧接收端兼容序列。异步封面补发使用最新 playStatus，不重放防抖前的旧暂停状态。

### 4. 原生 View 边界

当前 `GeelyClusterPresentation` 给 `ClusterIndependentCardsView.nowPlaying` 赋 `InstrumentCards.music()`；这个 View 的 drawMusic 只有 Canvas 文本，没有封面 ImageView/播放按钮/setBitmap/Crossfade。`ClusterSkinView` 当前也不是专辑图/播放按钮更新点。不能虚构“已修复某个 setBitmap”。

本次只为 `ClusterIndependentCardsView.nowPlaying` setter 加等值短路，未改 drawMusic、620/496宽度或裁剪；主会话可并行改布局。App dock 原已有按字节内容缓存 Bitmap 的 `dockArtworkOf`，未修改。

## 测试

执行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\test-media-stability.ps1
```

本机仅利用已有缓存 Kotlin 2.2.10/JUnit 4.13.2 编译并运行纯逻辑测试 fixture，不运行 Gradle、不编译 Android 项目、不递增版本。输出写到 approved Temp 的 `dbplay-media-stability-tests`，不写项目 build 副本。

实跑关键输出（exit 0）：

```text
JUnit version 4.13.2
....................
Time: 0.044
OK (20 tests)
```

覆盖：歌词/queue/回退身份、同queue短暂空metadata、真实暂停/恢复/停止/seek、UNKNOWN、空白文字回退、新歌词继续变、重复/变化/空/可变buffer封面、缓存界限与会话清理、真实track与同曲状态序列、MediaItem身份门/实时title接线、客户端意图状态与显式清理、原车封面按字节变化及track flag接线。新增/更新测试：`NowPlayingStabilityTest`、`MediaArtworkTrackKeyTest`、`FdBookBroadcastPlanTest`（最后一份既有完整 suite 留给主会话统一 Gradle审核；standalone runner 跑前两份，共20项）。

首次直接运行 ps1 被 Windows execution policy 拒绝，随后只对该测试进程使用 Bypass 后成功，未修改机器持久策略。

## 边界与后续审核要点

1. 当前协议模型没有持久 track UID：没有 queue 时，metadata 不能可靠区分换曲与歌词/补全，故不再用其创建换曲事件或legacy flip；仍更新新标题、真实播放状态和实际变化的封面，不冻结 UI。
2. 4项 transfer 缓存是会话内有限去重；若手机不换 ID 就复用同一 transfer ID 表示新曲封面，单靠 hasArtwork 无法预知内容已变。主动送来的不同内容仍可替换。会话结束全部清理。
3. 为避免空白闪动，原有旧图粘滞到新图到达行为保留；真换歌时可能短暂显示上一曲图，而不是清空。并未引入“始终显示旧图”的锁。
4. 对只按状态去重的旧 ROM，同曲单条真实状态 metadata 广播可能不刷新系统自带歌词；自绘歌词和 Media3 metadata 仍更新。不能同时依赖“假暂停强刷歌词”又要求按钮完全不闪。接收端行为此次未运行验证。
5. 未做设备安装、截图验证或 Android 编译。20项通过是纯状态与源码接线验证，不等于实车验收。请主会话统一跑模块测试/编译、审核 Media3 controller metadata 与打包。

## 完整改动清单

- `shared/src/main/java/com/shilapi/xcertplay/media/NowPlayingStability.kt`（新增）
- `shared/src/main/java/com/shilapi/xcertplay/media/CarPlayMediaSessionService.kt`
- `shared/src/test/java/com/shilapi/xcertplay/media/NowPlayingStabilityTest.kt`（新增）
- `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/media/CarPlayNowPlayingClient.kt`
- `car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/MediaArtworkTrackKey.kt`（新增）
- `car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/EcarxCarMediaAdapter.kt`
- `car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/FdBookBroadcaster.kt`
- `car/platform-ecarx/src/main/java/com/dbtool/carplay/ecarx/media/FdBookBroadcastPlan.kt`
- `car/platform-ecarx/src/test/java/com/dbtool/carplay/ecarx/media/MediaArtworkTrackKeyTest.kt`
- `car/platform-ecarx/src/test/java/com/dbtool/carplay/ecarx/media/FdBookBroadcastPlanTest.kt`
- `car/platform-geely/src/main/java/com/dbtool/carplay/geely/ClusterIndependentCardsView.kt`（仅nowPlaying setter局部）
- `scripts/test-media-stability.ps1`（新增）
- 本说明文档。

## 主会话审查后的边界收紧（续修）

主会话指出首版 fallback key 的 artist/album/duration 变化或首次 metadata→queue 补齐，仍可能被判换曲。本节及上文已修订机制为准；首轮20项输出保留作为历史记录，不代表续修后的测试数。

### 已落实

1. 删除无状态 `nowPlayingIdentity` 与 `mediaArtworkTrackKey` 旧 fallback 函数，不让描述性 metadata key 冒充真实换曲证据。Ecarx 只比较记住的已知 queue；缺失 queue 不覆盖已知值，首次发现只记住，不产生跳变。
2. Ecarx **不再因任何 track key 变化清空 HTTP 封面**，包括真实 queue 改变；保持当前同图 URL，直到实际新字节到达。`refreshCover = artworkChanged`，与 `trackChanged = queueContinuity.observe(nowPlaying)` 分开。已知 queue A→B 可兼容flip一次，后续 B 更新不flip。
3. shared 改用有记忆的 MediaItem 连续性代次；没有queue的元数据修订、首次queue补齐、known→null→同known均不重建当前MediaItem。MetadataKey仍比较title/artist/album/duration以更新显示，不能把“缓存内容变了”当作“换曲”。
4. 实读 `Iap2Messages.kt:404–405`：accumulator 对 omitted queueIndex/queueCount 已粘滞，正常增量帧本来不会省略就归null；Bridge额外容忍同app的不完整快照，沿用旧queue。明确 PAUSED/STOPPED 不继承旧播放态，相关回归继续通过。
5. `FdBookBroadcaster.release` 现在是终态：取消待发，清 pending/debounce/lastSent*/payload，publish/startHeartbeat/onCoverUpdated/待执行Runnable拒绝release后的更新。当前 `EcarxCarMediaAdapter.attachNowPlaying:109` 每次attach新建 broadcaster，并无合法复用旧实例的生产路径，因此不提供同实例restart。
6. release后迟到回调是确实存在的可达路径：`CarPlayNowPlayingClient.observe:253–260` 会先post初始listener，再返回unsubscribe；unsubscribe只移除listeners，不能撤掉已post闭包。若attach后马上detach，旧闭包仍可能调用旧fd.publish。终态闸门阻止其重新拉起心跳/补发旧状态；adapter订阅还以 `broadcaster === fd` 校验当前attachment，阻止旧闭包修改新会话的queue/cover缓存。没有为此修改client/其他任务文件。

### 续修测试

同一 standalone命令实际运行成功：`OK (23 tests)`，exit 0。替换掉旧的“duration变化证明新曲”断言，新增/改为：artist仅变体、album补全、duration补全、首个queue补齐都只产真实状态；已知queue改变flip一次；known→null→同known不flip；shared连续性及会话reset；暂停/停止保留。release清理和迟到回调闸门使用源码接线断言，**未冒充Android Handler运行测试**。

```text
JUnit version 4.13.2
.......................
Time: 0.049
OK (23 tests)
```

ROM取舍不变：只按状态去重的接收端可能忽略同曲歌词metadata。发送端不再为刷歌词伪造暂停；自绘与Media3标题继续实时更新。未编译Android项目、未改build副本、未打包。

## 最终整合复核：封面缓存回切

终审发现并修复多ID缓存的新边界：A封面ID1→B封面ID2→回到A时，上游hasArtwork(ID1)已命中并跳过文件SETUP，不能再等一次不会到来的字节回调。生产Bridge.publish现在按新已知metadata ID从缓存重新选择对应封面；未知ID继续保留当前图直到新字节到达。重复或暂缺metadata ID不反选，避免旧歌词帧把已允许显示的预取图回滚。

新增CarPlayMediaArtworkSelectionTest：仅通过反射建立测试owner，不调用Android Context/startService；实际执行生产publish/publishArtwork/hasArtwork/observe，验证A→B→A无需再次传图即可恢复A，以及未知ID粘滞；另直接测试缓存的预取/暂缺ID不回滚。它不是ART/Binder测试，也不只是检查contains()。

主会话另为Ecarx attachment的清理闭包加入同一broadcaster身份门禁：旧attachment延迟释放不能停止新attachment封面HTTP服务或清新队列缓存。相关源码接线断言随真实Gradle套件运行。

1.3.51只作为本机候选，发现上述边界后不交付；最终修正重新测试并由真实构建自动递增，不手动回退版本号。
