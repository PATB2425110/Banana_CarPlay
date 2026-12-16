# DBPlay 二开功能长尾细节（配套 MEMORY.md）

工程根：`C:\Users\Santali\Desktop\CarPlay\xcertplay`。碰到对应主题先读这里。

---

## A. 离线 MFi（本机软件认证）

- 枚举 `CarMfiTarget.LOCAL_OFFLINE`（`:car:api`，默认值）→ 映射上游 `MfiTarget.REMOTE`，
  地址指向 `car/core-bridge` 起的 `127.0.0.1` 环回服务。
- 实现全在 `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/mfi/`：`CarMfiDerSignature` /
  `CarMfiSigner`(+`UnavailableCarMfiSigner`) / `CarMfiAccessoryKey` / `CarMfiLoopbackServer` /
  `CarMfiIdentityStore`。单测在 `car/core-bridge/src/test/`。
- 身份资产随包内置 `car/app/src/main/assets/offline-mfi/`（已 gitignore），用
  `scripts/install-mfi-identity.ps1 -FromApk <apk>` / `-FromDirectory <目录>` 安装；
  用户也可在设置页导入（优先级更高，存 `noBackupFilesDir/offline-mfi`）。

## B. Ecarx / OneOS 方控

- 模块 `:car:platform-ecarx`（`com.dbtool.carplay.ecarx`），继承 `AndroidCarPlatform`，
  只覆写 `input` 与 `system`。
- 核心 `OneOsKeyInputBridge`：**binder 直连** OneOS KeyInput，不依赖 SDK、不需要 root：
  `bindService(com.geely.service.oneosapi/.OneOSApiService)` → `getService(8)` →
  `registerListener(binder, clientId, keyCodes)` → `IInputListener.onKeyCodeEvent/onShortClick`。
- 键码 `EcarxKeyCodes`：200085 播放暂停 / 200087 下一首 / 200088 上一首 / 200024 音量+ / 200025 音量−。
  这些是车机自己的 `swsm` 键码，**不是** `KeyEvent.KEYCODE_*`，`AndroidCarInputAdapter` 一个也不命中。
- 三个**未在真机确认**点：`getService` 的 TX 号（强类型 1 与裸 transact 2 都试）、
  `onKeyCodeEvent` 的 action 值、`registerListener` 的 clientId（默认伪装 `io.dushu.car`）。
  - ✅ **action 值已于 2026-10-19 由反编译证实**：carplaybox_v32 的 `IInputListener` 实现
    （`p000/BinderC0364wa`）分发条件是 `action >= 0 && action < 2` ⇒ 合法值只有 **0=DOWN / 1=UP**。
    ⚠️ 两个都放行 ⇒ **按下与抬起都会回调**，去抖必须自己做（`CarInputRouter`）。
  - ✅ **事务码范围也已证实**：`if (1 > code || code >= 7) super.onTransact(...)` ⇒ 服务端只用
    **1..6**，其中**只有 code 1 分发**，2..6 都是"读两个 int 什么都不做"。
    `OneOsKeyInputBridge` 原先 3..6 走 `else -> false`（落回 super、连日志都没有），
    2026-10-19 改为消费参数 + debug 日志。
  - ⚠️ 只有 `getService` 的 TX 号仍是双路试探，别把它当成已确认。
- 平台选择在 `CarPlayApplication.selectPlatform()`：探测到 OneOS 用 `EcarxCarPlatform`，否则退回
  `AndroidCarPlatform`；探测靠 `PackageManager.resolveService`，必须有 `<queries>` 声明。

## C. 方控 → CarPlay HID（已闭环）

- **`CarKeyHidMap`（`:car:core-bridge`）** 纯映射、**不引用 upstream 类型**，可脱离 Android 单测。
  `Intent` = `Media(index)` / `Siri` / `Knob(select,home,back)`；`planFor(key, action)` 是唯一决策入口；
  执行方 `CarPlaySessionBridge.forwardToCarPlay`。
- **`mediaReport(index)` 的 index 来自 `AirPlayHid.mediaDescriptor`（HID Usage Array）**：
  0 无 / 1 Play / 2 Pause / 3 Play-Pause / 4 Next / 5 Previous / 6 Alternate Audio
  （`0x15,0x00, 0x25,0x06`）。`sendMedia(index)` 先发 index 再发 `0`（按下+抬起）。
  ⚠️ 读描述符得出、非抓包；真机若"播放暂停只播不停"就改 `MEDIA_PLAY_PAUSE` 取值。
- **两条硬约束**：① 只转发 `DOWN`/`MULTIPLE`（抬起由 upstream 补，转发 UP 会一次按键跳两首）；
  ② 音量键**不转发也不消费**（媒体描述符无音量 usage，音量归车机功放）。
- 零上游改动拿 `AirPlaySession` 的唯一入口 = 公开回调 `AirPlaySessionListener.onSessionActive(session)`。
- 清引用必须 `AtomicReference.compareAndSet(session, null)`：重连时旧会话 `onSessionEnded` 可能晚于
  新会话 `onSessionActive`，直接置 null 会顶掉新会话（"重连后方控失灵"）。
- ⚠️ **`onSessionClosed` 不在 `AirPlaySessionListener` 上**，属 `AirPlayMediaHandler`；
  写错报 `'onSessionClosed' overrides nothing`。且不需要它——`AirPlaySession.close()` 在 `teardown()`
  后必定调一次 `onSessionEnded`（`notified` 的 CAS 保证不重复），远端断开也走这里。
- **消费语义四条分支刻意分开**：音量/MENU → false（交回车机）；**会话未建立 → false**；
  **同键重复上报 → true（已消费）**；真转发了 → true。
- **同键去重（2026-09-30 落地，0.8.2）**：`CarKeyRepeatGuard`（`:car:core-bridge`，纯逻辑、时钟注入），
  **300 ms** 窗口内同键**再按下**即丢（**只对 `DOWN`**：`MULTIPLE` 是长按自动重复，不能吃）。
  起因：车机方控驱动把**一次**物理按键上报成**两次** `ACTION_DOWN`
  （`Ecarx-Input action=0/1/0`，实测 **187 ms** / **128 ms**），只转发 DOWN ⇒ 一次按键 = 2 条媒体命令。
  接线在 `forwardToCarPlay`，**旋钮 `Intent.Knob` 必须排除**（转动本来就是高频重复）。
  `reset()` 挂在新会话 `onSessionActive`。丢弃时每次都记一行 `steering wheel key repeat dropped: …`。
  ⚠️ `:car:steering` 的 `CarInputRouter` **仍是死代码**，不要再在那边实现一份去重。
- ⚠️ **`XCExt.session steering wheel driving CarPlay HID` 每会话只打一次**
  （`steeringWheelForwardLogged.compareAndSet`）⇒ **绝不能**用它判断"这一次有没有转发"。
- kill switch：`CarSessionSettings.forwardSteeringWheelToCarPlay`（默认 `true`），
  设置页 `CarSettingsSection.INPUT("方向盘与按键")`。
- ⚠️ **车机会反控我们的 `MediaSession`**（`DimMenu`/`MediaCenter`/`##NotificationMonitor` 抓走 media3
  通知后调 `play()/pause()`）⇒ 经 `handleSetPlayWhenReady` → `sendMediaRemoteCommand` → `0x6802` 发给 iPhone，
  与方控直连 HID **重复转发同一次按键**。这条通道**尚未处理**（修法 B 要动上游文件，等裁决）。
  详见 `REF-debug.md` §L.9。

## D. AirPlay 自定义图标链路（上游）

- 上游入口 `common/.../CarPlayHostActivity.kt`：
  `loadAirPlayIcon()` → `AirPlayPersistence.loadCustomAirPlayIconFile()`，无自定义则
  `defaultAirPlayIconBytes()` = `R.raw.placeholder_icon`；
  `decodeAirPlayIcon()` **要求正方形**（`outWidth != outHeight` 直接丢弃）；
  `icons = listOf(loadAirPlayIcon())`。
- 持久化 `AirPlayPersistence`：prefs `xcertplay_airplay`，`CUSTOM_ICON_FILE = "airplay-icon.png"`
  存 `context.filesDir`；`saveCustomAirPlayIcon` / `clearCustomAirPlayIcon`。
  另有 `DEFAULT_MANUFACTURER = "xcertplay"` / `DEFAULT_MODEL = "xcertplay"` / `DEFAULT_OEM_LABEL = ""`。
- 配置侧 `shared/.../airplay/AirPlayConfig.kt`：`AirPlayIcon(widthPixels, heightPixels, data)`；
  `AirPlayConfig.icons: List<AirPlayIcon> = emptyList()`、`oemLabel`。
- 输出侧 `shared/.../airplay/AirPlayInfoPlist.kt` 第 63-71 行写
  `oemIconVisible` / `oemIconLabel` / `oemIcons`（`imageData` / `widthPixels` / `heightPixels`）。
- **DBPlay 断点**：`car/core-bridge/.../CarPlayConfigBuilder.airPlayConfig()` 里 `icons = emptyList()`。
- ⚠️ 二开侧设置持久化**不复用** `xcertplay_airplay`，用 `SharedPreferencesCarSettingsStore`
  （prefs `car_ui_settings`）。

## E. 上游无线热点链路

- `CarPlayController.startWirelessHotspot(generation)` 用 `when (hotspotMode)` **硬编码 new** 出
  `WifiP2pGroupManager` / `LocalOnlyHotspotManager` / `ManualHotspotManager`，**无注入点**。
- `WirelessHotspotManager : Closeable { fun start(timeoutMillis: Long): WirelessHotspotInfo }`。
- `WirelessHotspotInfo`：`ssid / passphrase / security / channel / frequencyMHz / bssid /
  interfaceName / hostAddress / bandLabel / backend`。
- `ManualHotspotManager` 校验：`ssid` 非空且不含 `\u0000`；`passphrase` 空或 **8..63**；
  `channel in 0..196`；非 OPEN 必须有密码。读已有 AP 用反射 `getSoftApConfiguration`（:306）/
  `getWifiApConfiguration`（:344）。`start()` 有非主线程断言。
- `CarPlayRuntimeConfig`：`wirelessHotspotMode`、`manualHotspotSsid/Passphrase/Band/Channel/Security`。
- **二开侧 `CarHotspotResolver`**（`car/core-bridge/.../bridge/network/`）：把 `CarHotspotMode.AUTO`
  解析成上游能吃的模式 —— 探测到车机热点 → `MANUAL`（attach），否则 → `ADB_HOSTAPD`（自建）。
  ⚠️ `getSoftApConfiguration()` 返回**持久化配置**（热点关着也有值）⇒ 必须先用 `isWifiApEnabled()`
  （反射）+ AP 网卡判据确认"真的在跑"，否则会把"上次开过的热点"当成"现在开着"。
  返回 `CarHotspotPlan(targetLabel, summary, ssid, passphrase, security, reused, …)`。
- `CarAppServices.hotspotBriefing()` → `CarHotspotBriefing(target, detail, phoneHint)`；
  `phoneHint` **只在 `reused` 时非空**，措辞分三档（开放网络 / 读得到密码 / 读不到密码）。

### E.1 `ADB_HOSTAPD`：借道 `MANUAL` 的独立热点（2026-09-29 落地）

**完整实现与实测记录在仓库根 `ADB-HOTSPOT.md`**，这里只留索引与最容易忘的几条：

- 上游 `ManualHotspotManager` 的语义是"attach 到本机**已经在跑**的热点"（只读配置、
  **从不** `startSoftAp`）⇒ 我们自己用随包 adb + 系统 hostapd 把热点起好再交给它。
  **零上游改动**，PATCH-0002 依然不需要（见 `PATCHES.md` 2026-09-29 条）。
- 随包二进制放 `car/core-bridge/src/main/jniLibs/armeabi-v7a/`（`libdbplayadb.so` /
  `libdbplaybusybox.so`）。**三个必须知道的前提**：
  1. 要开 `useLegacyPackaging`（AGP 8 默认 false ⇒ 不解压 ⇒ lib 目录里没有真实文件）；
  2. 安装器**只解压首选 ABI**，目录名是**旧式名**（实测 `lib/arm/`）。车机首选 ABI 是
     arm64 时 `lib/arm/` 不会被创建 ⇒ 必须 `-Pdbplay.abi=armeabi-v7a` 重新构建；
  3. busybox 靠 `argv[0]` 找 applet，叫 `lib*.so` 就 `applet not found`
     ⇒ 必须 `cp` 成 `/data/local/tmp/busybox` 再跑。
- `startInternal()` 已从主线程移到 `workExecutor`（拉起热点要秒级到十几秒，否则 ANR）；
  配套加了 `generation` 世代号挡住"启动任务排队时用户点了停止"。
- 自检入口：开发者页「ADB 独立热点」；**已验证到第 5 步**（二进制可执行 + adb server +
  自连），第 6 步（`su 0` 提权）起需要车机。

### E.2 `MANUAL`（复用车机热点）两条路与 `eth` 排除表拆分（PATCH-0104，2026-10-12）

**链路**：`CarHotspotResolver` 判定"探测到车机热点"→ 走 `MANUAL` = attach 到本机已在跑的热点。
用户填的 `manualHotspotHostAddress` 只是**一个地址**，真正"这个地址在哪张网卡上、能不能用"
由上游 `ManualHotspotManager` 决定，它有**三条互不相干的路**：

| 路 | 入口 | 前缀排除 |
| --- | --- | --- |
| 严格 | `findInterfaceCarryingVerifiedAddress()`（Ecarx 已验证 route 时） | **无**（iface+IP 精确匹配） |
| 宽松 | `findInterfaceCarryingAddress()`（用户填了地址、无 verified route） | ~~`EXCLUDED_INTERFACE_PREFIXES`~~ → 现只排通用表 |
| 猜 | `isUsableInterface()` / `findLocalHotspotInterface()` | `GUESS_EXCLUDED_INTERFACE_PREFIXES`（含 `eth`/`usb`） |

- 🔴 **2026-10-12 之前 `eth` 在通用表里** ⇒ 宽松路被连带挡死（日志 4：本机承载
  `198.18.34.15` 的全是 `eth0/eth0.2~6/eth0.11`）⇒ 每次 `null` ⇒ **60 s 超时**。
  修复 = PATCH-0104 **拆表**（"猜"是我们猜、"找"是用户说了算），**严格路一个字节没动**。
- 二开层秒级闸门 `car/api/.../hotspot/CarManualEndpointGate.evaluate(address, interfaces, verifiedRouteInterface)`
  → `OK / NOWHERE / WIRED_ONLY(ifaces)`；接线在 `CarPlaySessionBridge` 预检
  （`onInterface == null || verdict != OK` 才拦），把 60 s 英文超时换成秒级中文
  （Ecarx 版点明"只挂内部有线网口 + SDK 没报任何客户端"，给出两条出路）。
  **不改变"什么算可用"的定义，只改变什么时候说出来。**
- ⚠️ 遗留：闸门只让失败说得早，**没让这条路变得能连上**。真机上 iPhone 挂原厂热点、
  地址在 `eth0.11`、SDK `getWifiApClients()` 读不到客户端（`Wifi6ApImpl` ClassNotFound）时
  仍会走 WIRED_ONLY 文案提示改用自建热点；要能复用须先修客户端读取或让上游接受用户填的地址。

## F. 零上游改动扩展上游能力（手法与判据）

按可靠性排序：

1. **借道上游后端枚举 + 网络契约**（最可靠）：`MfiTarget.REMOTE` → `RemoteMfiAuthenticationClient`
   是普通 HTTP/JSON 客户端，自己在 `127.0.0.1` 起同契约服务即可（`shared` 已开
   `usesCleartextTraffic="true"`）。同类点：`WirelessHotspotMode.MANUAL`、`MfiTarget.I2C`（`linuxI2cPath`）。
2. **实现上游窄接口 + 已有枚举值间接注入**：`MfiAuthenticator` 只有 4 个成员，但
   `CarPlayController.mfiSession` 是 `private var` 且无注入入口 ⇒ 只能走 1 或 3。
3. **借道公开回调拿上游对象**（方控→HID 用的就是这个）：`activeSession` 是 `private var` 且无转发方法，
   但 `AirPlaySessionListener.onSessionActive(session)` 是公开的。
   **判据：上游把对象经回调/构造参数交出来时，就不必反射。**
4. 向上游提 PR（最干净但最慢）。
5. 反射写私有字段 —— **不采用**（上游一改签名就静默失效）。

## G. 媒体卡片 / 仪表盘封面（伪装帆书，2026-09-29 落地）

参考实现 **DBTOOL2.0**（`…\Desktop\DBXM\DBBBBB\DBTOOL2.0`，吉利车机实车验证）：
`app/src/main/java/com/dbtool/car/fandong/` 下的
`session/metadata/FdBookBroadcaster.java`、`session/LocalCoverHttpServer.java`、
`session/OneOSMusicStateProvider.java`、`bridge/ThirdPartyPlayerBridge.java`、
`service/DBToolBridgeService.java`（封面接线 + `mSongEpoch`）、
`session/OneOSClient.java`（键码）。**再动这块先回去读这几个文件。**

### G.1 两条链路要分清

| | 方控按键 | 卡片/封面 |
|---|---|---|
| 走哪 | HID（`sendMedia`）→ iPhone | **广播** → 车机服务进程 |
| 数据源 | 无（只是把键送过去） | 上游 Media3 MediaSession |

**方控播放/暂停**：iOS **不认** `0xCD`(Play/Pause toggle)，只认 `0xB0`(Play)/`0xB1`(Pause)
⇒ `CarKeyHidMap.playPauseIndex(isPlaying)` 读状态后显式发；`isPlaying == null` 退回 toggle。
（DBTOOL2.0 的 `sendPlayOrPauseCommand()` 同理：读 `PlaybackState` 再 `play()`/`pause()`。）

**卡片/封面**：车机卡片由 `com.geely.online.service` 渲染，只认白名单媒体源；帆书那条是
**广播**，服务端**不校验发送方** ⇒ 伪装帆书即可。链路：
`sendBroadcast` → `com.geely.online.service/com.media.control.MediaControlReceiver`
→ 内置 `FDBookManager.setMusicInfo` → `…WithSource(info,"fandeng")` → MediaCenter → 卡片/DimMenu。
**不抢** OneOS 活动源、**不抢**音频焦点 ⇒ 不打断第三方播放器。

### G.2 帆书广播的四条硬事实

1. **心跳与数据是两条广播**，混在一起就什么都不显示。带 `RECEIVER_MEDIA_APP_STATUS=true`
   的那条在记完心跳后**直接 return，不处理元数据**。
2. 心跳周期 **必须 < 3s**（取 2s）。超时服务端 `notifyAppStausChanged(false)` 清卡片。
3. 服务端去重 **只看播放状态**：`if (playStatus == 上次) return;` ——
   **播放中切歌（3→3）会被整条 return，连歌名都不读**。解法：歌名变了但状态没变时
   **先发一条相反状态（2）再发真实状态（3）**，骗过它。暂停时（2）不做跳变——
   会真把车机显示成"正在播放"。抽成 `FdBookBroadcastPlan.statusSequence`（有单测）。
4. 去重指纹 `歌名|歌手|封面URL|状态|时长` —— **封面 URL 必须在指纹里**，**进度不在**
   （进度每几百 ms 变，放进去＝广播风暴＋封面闪烁）。

### G.3 封面为什么必须走本地 HTTP

⚠️ **先把"两条链路"分清 —— 只有一条会新开 TCP：**

| 段 | 走什么 | 新开连接？ |
|---|---|---|
| **iPhone → 我们**（封面字节） | iAP2 **session-12 文件传输**（`Iap2FileTransferReceiver`，日志 `iap2 artwork received id=… bytes=…`），复用 CarPlay 已建好的 iAP2 link | **不会** |
| **我们 → 车机 MediaCenterUI** | `LocalCoverHttpServer` 在 `127.0.0.1` 上的最小 HTTP 服务 | **会，一条本机 loopback TCP** |

iAP2 link 自己承载在哪由**调用方给的 `BlockingDuplexByteStream` 决定**，
`Iap2CsmChannel.open*` **从不自己建 socket**：
有线 = USB mux（`Iap2UsbMuxHost` / `IphoneUsbHost`，**不是 TCP**）；
无线 = Bluetooth **RFCOMM**（`openWireless`）或 AirPlay **type-130 隧道**（`openTunnel`）。
元数据（歌名/歌手/状态）走 iAP2 `NowPlayingUpdate`，同一条 link，同样不新开连接。

车机 MediaCenterUI 在**另一个进程**（uid 10026），`file://` 跨进程读不到我们的私有目录，
只认 `http(s)://` 或 `content://` ⇒ 用纯 JDK `ServerSocket` 起最小 HTTP/1.0 服务，
**只监听 127.0.0.1**（`LocalCoverHttpServer`）。URL 带 `?v=<tag>` 破车机端 Glide 缓存。
⚠️ 端口是 `ServerSocket(0,…)` 的**随机临时端口**，每次会话启动可能不同 ⇒
车机只能从我们广播的 URL 里拿端口，URL 不能写死/缓存死。
⚠️ `accept()` 循环在 `dbplay-cover-http`（daemon）线程上，不占主线程；
但**绑定那一步（`coverServer.start()`）跑在调用线程上，而调用方是主线程** ——
实测压在首帧里约 80–100 ms，见 `REF-debug.md` §F.9。

⚠️ **tag 的语义我们比参考实现收紧了一格**：参考用"切歌计数"，因为它的封面来自第三方
播放器的 `getIconBitmap()`、与元数据**同一次回调**到达，700ms 防抖窗口内已写好。
**我们的封面走 iAP2 文件传输，比元数据晚、很可能晚过防抖窗口** ⇒ 照抄会"歌名换了、
封面永远停在上一首"（tag 变了但本地还是旧字节 ⇒ 车机缓存旧封面；封面到了 tag 又没变
⇒ 指纹不变 ⇒ 不再重发）。改成 **tag = 封面字节的代次**：切歌 ⇒ +1 **并清空**本地封面
（宁可暂时没封面也不喂上一首的）；收到新字节 ⇒ +1 并写入。
**"封面 URL 在发送时才求值"（`CoverUrlSupplier`）这条必须保留** —— 否则元数据先到时
URL 就定死了。

### G.4 零上游改动读上游媒体数据

上游 `CarPlayMediaSessionBridge` 是 `internal`（**Kotlin internal 是模块级**，
`:car:core-bridge` 能 import `com.shilapi.xcertplay.*` 也读不到）。不要为它加补丁，
**走 Media3 公开接口**：上游 `CarPlayMediaSessionService` 是标准 `MediaSessionService`
（manifest `exported=true` + `androidx.media3.session.MediaSessionService` intent-filter）
⇒ `MediaBrowser` + `MediaController` 就能读 `title/artist/album/时长/进度/isPlaying/artworkData`。
`onGetSession` 恒返回 session ⇒ **会话没起来也连得上**，只是 `controlsAvailable=false`。
`shared` 的 media3 是 `implementation` **不传递** ⇒ `:car:core-bridge` 必须自己再声明一次
（版本走上游 `libs.versions.toml`，别名 `libs.androidx.media3.session`）。

⚠️ **`artworkData` 跨 Binder 传（Media3 同进程也走 binder），单次事务上限 1MB** ⇒
客户端加了 512KB 上限，超限丢弃并大声记日志（宁可没封面，也不能让整个媒体会话服务崩）。
现场"歌名在、封面不出来"先看这行日志。

**已从 media3-session 1.11.1 字节码核对过两件事**（不用再猜）：

1. `MediaSessionImpl` 里**一个字都没提 artwork** ⇒ 它把 `PlayerInfo`（含 `MediaItem`
   → `MediaMetadata`）原样交给 controller，`artworkData` 不做任何处理。
   media3 里所有 artwork 代码都在 **legacy 兼容路径**（`LegacyConversions` /
   `MediaSessionLegacyStub` / `MediaControllerImplLegacy`，即 `MediaSessionCompat` 桥），
   与 media3 controller 无关。
2. media3-session 1.11.1 里**搜不到 `TransactionTooLargeException`** ⇒ 它**不会**替我们
   兜底，512KB 上限是唯一的保护。

**读取链路已全部静态验证过（2026-09-29，别再重新推一遍）**：

| 环节 | 证据 |
|---|---|
| session 把 `PlayerInfo`（含 `MediaItem`→`MediaMetadata`→`artworkData`）发给 controller | `MediaSessionImpl` 里零处提到 artwork |
| controller 收到后触发我们的 `Player.Listener.onEvents` | `MediaControllerImplBase.onPlayerInfoChanged` → `notifyPlayerInfoListenersWithReasons` → `Listener.onEvents` |
| `player.mediaMetadata` 真的返回当前项元数据 | `SimpleBasePlayer.getMediaMetadata()` 是 **public final**，走 `getCombinedMediaMetadata(MediaItem, Tracks)` |
| `isPlaying` 的语义 | `SimpleBasePlayer` 里是 `private static isPlaying(State)` ⇒ 由 State 推导（上游 `setPlayWhenReady(active)` + `STATE_READY`） |

**方控链路也静态验证过**：`EcarxKeyCodes.SUBSCRIBED` 里**含 200085**（播放暂停）⇒ 键会到
`keyCodeToCarKey` → `CarKey.PLAY_PAUSE` → `forwardToCarPlay` → `sendMedia(playPauseIndex(...))`。
`acceptByControlIndex` 是**失败即放行**的（与参考一致），不是闸门。

⚠️ `OneOsKeyInputBridge` 对 `onKeyCodeEvent` 与 `onShortClick` **两条回调都照发、不去重**
（与参考一致，**别自己加去重**）。现状是一次按压只产生一条 DOWN，判据是"上一首/下一首正常"
——若两条都投递，那两个键会一次跳两首。**将来出现「下一首跳两首」或「播放/暂停要按两次」
先看 `方控 key=… action=…` 那行是不是一次按压打了两条**，而不是去改 HID 映射。

### G.6 ⚠️ 会话结束必须 `disconnect()`，否则车机凭空多一条媒体通知

上游 `CarPlayMediaSessionService.onCreate` 里有
`setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)`
⇒ media3 的语义是**只要服务活着，即使播放器 idle 也挂一条媒体通知**。

而 `MediaBrowser` 用 `bindService(BIND_AUTO_CREATE)` 连 ⇒ **绑定会重建刚被
`stopService` 停掉的服务**。所以"会话停了但客户端还在每 3s 重连"＝服务一直复活
＝车机上挂一条"没在放任何东西"的媒体通知。

⇒ `CarPlaySessionBridge.stop()` 里除撤订阅外**必须** `nowPlayingClient.disconnect()`。
实现上要有一个可反复开关的 `enabled`（区别于终态 `closed`）与可精确取消的
`pendingConnect`；内部重连走 `attemptConnect()`，**不要让重连任务重新置 `enabled`**
（否则排队中的任务会把刚关掉的连接又打开）；`onBrowserReady()` 里补 `!enabled` 检查，
断开之后才连上的也要立刻放掉。

⚠️ **补一条更硬的事实**：`stopService()` 停的是"被 start 过的服务"，
**绑定关系还在时服务不会被销毁**（bound service 活到最后一个客户端解绑）。
所以只要我们还 bind 着，上游那个 `stopService` 根本杀不掉它 ——
断开连接不只是"避免重连把它拉起来"，而是**唯一能让它退出的手段**。

⚠️ **`disconnect()` 的拆解任务要加 `if (enabled) return@post`**：拆解是 post 到主线程的，
`stop()` 紧接 `start()` 时它会排在新 `connect()` 之后执行 —— 而那时 `attemptConnect()`
已因 `browser != null` 直接返回（不再新建），于是延迟的拆解把**唯一的**连接拆掉，
且不会再重连（`scheduleConnect` 只在 `onBrowserReady`/`onDisconnected` 里调）
⇒ 卡片从此不更新。同理 `connect()` 在 `closed` 之后要直接返回，
否则 `release()` 之后误调会重新置回 `enabled`、把 release 的拆解跳过而漏连接。

### G.5 新增文件的落点

- 契约 `:car:api`：`api/media/CarNowPlaying.kt`（`CarNowPlaying` + `CarNowPlayingSource`）、
  `CarMediaAdapter.attachNowPlaying(source)`（默认空操作）。
- 实现 `:car:core-bridge`：`bridge/media/CarPlayNowPlayingClient.kt`（连接/退避重连/多订阅方）；
  接线在 `CarPlaySessionBridge`（`start()` connect+注入、`stop()` 撤订阅、终态 release）。
- 车机侧 `:car:platform-ecarx`：`ecarx/media/` 下 `EcarxCarMediaAdapter` /
  `FdBookBroadcaster` / `FdBookBroadcastPlan` / `LocalCoverHttpServer`；
  `EcarxCarPlatform.media` 覆写接入。
  `<queries>` 补了 `com.geely.online.service`。

⚠️ **`EcarxCarMediaAdapter` 不做"探测不到就放弃"**：参考实现从不探测。
探测（`queryBroadcastReceivers`）受 `<queries>`/导出标志/用户 ID 影响，
"探不到"经常只是"看不见"；而向不存在的组件发广播是无害的 ⇒ **只报告、不阻断**。
（这正是 MEMORY.md §五"自造判据比参考更严"那条坑的第五次出现。）


### G.7 现场开关：`reportMediaCardToCar`（2026-09-29 落地）

本仓库约定：**没有真机验证过的链路必须留一个能现场关掉的开关**（方控那条是
`forwardSteeringWheelToCarPlay`）。媒体卡片链路符合该条件 —— 车机侧接收者
（`com.geely.online.service/com.media.control.MediaControlReceiver`）在这台车上是否
存在尚未确认；而且**会话活着时我们每 2s 维持心跳，会占住车机卡片**，用户想放车机
自己的媒体源时得能关掉。

接线共 5 处 + UI：`CarSessionSettings.reportMediaCardToCar`（默认 `true`）→
`SharedPreferencesCarSettingsStore`（新 key `report_media_card_to_car`，
**不复用他人 key**；新 key ⇒ 老用户自动取默认值 ⇒ **不需要补迁移**）→
`CarPlaySessionBridge.startInternal()` 条件调用 `attachNowPlaying` →
新增设置分区 `CarSettingsSection.MEDIA`（"媒体卡片"，排在「方向盘与按键」之后）。

⚠️ **刻意的不对称：`nowPlayingClient.connect()` 不受本开关控制。** 方控的播放/暂停键
要靠 `current()?.isPlaying` 决定发 Play 还是 Pause（`CarKeyHidMap.playPauseIndex`），
"关掉车机卡片上报" ≠ "关掉这个状态来源"。关掉开关后：不广播、不起本地封面服务，
但读取照常 ⇒ **方控按键依然生效**。这条要写进代码注释，否则下次会被当成漏改。

**已核实"关掉就是真的关掉"**：`LocalCoverHttpServer.start()/stop()` 都在
`EcarxCarMediaAdapter.attachNowPlaying` 内部（`start` 在方法里、`stop` 在返回的句柄里）
⇒ 不调 `attachNowPlaying` 就**不会开监听端口**，没有"留一个没人用的端口"的问题。
车机侧靠**心跳超时**清卡片（`FdBookBroadcastPlan` 心跳周期 2s < 服务端 3s 阈值，
见 §G.2 第 2 条）⇒ 停止上报后约 3 秒卡片自动消失，无需额外"清卡片"动作。

⚠️ **一个容易写错的 UI 文案点**：本开关只管**我们伪装帆书那条广播**。上游
`CarPlayMediaSessionService` 在会话期间本来就会挂一条**自己的媒体通知**
（`setShowNotificationForIdlePlayer(ALWAYS)`，见 §G.6），**不受本开关影响** ——
描述里要写清，否则用户"关了开关还看到媒体通知"会来报障。

**生效时机**：与既有分区一致（`updateSettings` 声明"不立即生效、下次 start/reconnect 应用"），
不做实时响应 —— `nowPlayingDetach` 是会话级持有；`stop()` 里 `disconnect()` 是**无条件**调用的
（不看开关），顺序也对（先 `detach` 再断开，服务才能被销毁）。

### G.8 两条已核验的安全性/正确性声明（2026-09-29，无需再核）

- **封面 HTTP 服务只监听 loopback**：`LocalCoverHttpServer` 用的是
  `ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1"))` —— **不是** `0.0.0.0`。
  封面没有理由暴露给车机局域网，这条成立（类文档里也写了这个理由）。
- **`<queries>` 已声明 `com.geely.online.service`**（`car/platform-ecarx/src/main/AndroidManifest.xml`）。
  ⚠️ 注意**本车机是 Android 9（API 28），包可见性限制从 API 30 才生效** ⇒ 在这台车上
  `<queries>` 是"无害且无用"，探测一直能成功。它是为**换车**准备的；别把
  "探测成功"归功于它，也别在 API 28 上用"探测失败"去推断 `<queries>` 没写。

### G.9 入向：车机卡片按钮 → iPhone（2026-10-19 补，此前一直是空的）

G.1 那张表只说了"我们 → 车机"的**出向**。**入向**（用户在车机卡片上点播放/暂停/
上一首/下一首）走的是另一条广播，2026-10-19 才补上：

| 项 | 值 |
|---|---|
| action | `ecarx.intent.broadcast.action.MEDIA_CONTROL_RECEIVER`（**隐式**广播） |
| extra key | `RECEIVER_MEDIA_CONTROL` |
| 四个取值 | `MEDIA_CONTROL_PLAY` / `MEDIA_CONTROL_PAUSE` / `MEDIA_CONTROL_SKIP_TO_NEXT` / `MEDIA_CONTROL_SKIP_TO_PREVIOUS` |
| 接收者 | `io.dushu.car.receiver.MediaControlReceiver`（**包名+类名是契约**，照抄反编译） |
| 落地 | `CarMediaControlCommand`（`:car:api`）→ `CarAppController.onCarMediaControl()` → `CarNowPlayingSource.play/pause/next/previous()` |

四条别踩：

1. 🔴 **包路径不能挪**：反编译 `carplaybox_v32` 的类就叫 `io.dushu.car.receiver.MediaControlReceiver`
   （和我们 `applicationId` 同包，与 clientId 伪装帆书同一套路）。车机若按**组件名显式**发，
   挪进 `com.dbtool.carplay.*` 就静默收不到。
2. 🔴 **清单里 action 是硬写的字符串**，与 `CarMediaControlCommand.ACTION` 只能人肉同步
   ⇒ 改一处必须改两处，`CarMediaControlCommandTest` 钉住了代码这一侧。
3. ⚠️ **显式命令，不是 toggle**：与底栏 `onDockMediaToggle()`（读 `current()` 反推方向）
   是两个入口，别合并 —— 广播里已经带了方向，再推一次会在"刚切歌那一瞬"发反。
4. ⚠️ 同一个 action 上还挂着车机自己的其它命令（音量/音源等），`fromWireValue` 认不出来
   是**正常**的，返回 null 静默忽略，不要当错误。

**与方控不冲突**：方向盘 = OneOS `IInputListener` → `CarKeyHidMap` → HID 报文；
中控卡片按钮 = 本广播。来源与物理通路都不同，两条各接各的。

## H. 分通道音量（2026-09-30 落地，PATCH-0008）

`设置 → 音频 → 分通道音量`：五条通道各自 0~200% 增益，100% = 原始音量。
开关 `perChannelVolumeEnabled`（出厂**打开**）+ 五条滑杆。**改完要点「重连生效」生效**（PATCH-0103 起设置页已改自动保存，落盘不再需要手动点）
（与设置页其余分区一致，不做实时响应）。

### H.1 为什么必须落在上游（先读这一段，别重新论证一遍）

三条**已经排除**的路，别再试：

1. **协议层给不了。** AirPlay 的 `SET_PARAMETER volume` 是**全局单值**，wire 上没有分通道字段。
2. **`AudioManager` 不行。** 它只有 `STREAM_*`，而 media 与导航提示音**都落在
   `STREAM_MUSIC`** ⇒ 动它等于动整台车机的音量，不是本接收端的分通道混音。
3. **系统音频效果器不行。** `LoudnessEnhancer` **只能增强不能衰减**；
   `Equalizer` 拉平各频段 ≠ 线性增益；而且很多车机把音频效果器裁剪掉了。

**上游 GitHub 提交记录里没有任何 volume 实现**（只有 `feat: microphone gain control`，
那是**上行麦克风**）。LIVI 那类靠 PulseAudio，不适用。⇒ **没有现成实现可抄。**

唯一正确落点：**解码后的 PCM 与 `AudioTrack.write` 之间**，逐样本缩放。

### H.2 二开层为什么够不着（`private class` 三重锁）

`CarPlayMediaSink` / `CarPlayMediaSinkFactory` 这个接缝**换不掉音频渲染**：

- `AudioRenderer` 是上游 `AndroidMediaSink.kt` 里的 **`private class`**（文件级），
  既不能继承也不能包装；Kotlin 的 `internal` 是**模块级**，两种都跨不过
  `:shared` → `:car:core-bridge`。
- 自己实现 = 重写 AAC-LC/Opus 解码 + AudioTrack 缓冲 + 预缓冲 + fade-in，
  等于抄一份上游协议代码。
- `UpstreamMediaSinkBridge` 的 `by delegate` **不能"拦截 + 透传"**：接口方法一旦在类体里
  覆写就**不能用 `super`**（`MediaSink` 是接口）⇒ 只能引用 `delegate` 字段手工转发全部 11 个方法。
  而且那一层拿到的是**压缩后的 RTP**，做增益还得自己解码。

⇒ 只能在上游加钩子，登记 **PATCH-0008**（约 +30/-2 行 + 新增 `AudioGain.kt`）。

### H.3 钩子的形状（照抄这个模式，别再发明）

- 上游 `AndroidMediaSink` 构造参数：`audioGainPercent: (String) -> Int = { AudioGain.DEFAULT_PERCENT }`
  —— **带默认值 ⇒ 上游宿主 `CarPlayHostActivity.createMediaSink` 一字未动**
  （它用的是**具名参数**，新参数有默认值就不影响；这是本次唯一可能碰 `common/` 的风险点，已排除）。
- `AudioGain.applyPcm16InPlace(buffer, offset, count, percent, fromPercent)`：
  S16 小端逐样本缩放 + **饱和限幅**（`coerceIn(Short.MIN, Short.MAX)`，**不能用 Int 截断**
  —— 截断会把 +40000 变成负数，听感是"响的地方爆出一声破音"）+ 跨缓冲区线性斜坡。
- 插在 `writePcm` 里 `applyFadeIn(...)` **之后**、`track.write(...)` **之前**。
- **`100 == 100` 时立即返回 `NOT_APPLIED`，一次乘法都不做** ⇒ 出厂状态与"没有这个功能"
  **逐字节一致**，所以默认打开是零风险的。

### H.4 三个非直觉点（踩过）

1. **provider 必须是函数，不能是 `Map<String, Int>`。** sink 只在 `buildSession()` 建一次，
   传 Map 等于把音量**冻在建栈那一刻**；函数是**每次写 PCM 现问一次**，
   配合桥里 `@Volatile var settings` 就能中途改。
   代价：`CarPlaySinkRequest` 是 data class，函数字段让 `equals`/`hashCode` 退化成引用比较
   （已确认全仓无人比较它，KDoc 里写明）。
2. **斜坡不是装饰。** 滑杆按 5% 一档跳变，跳变落在缓冲区边界上就是一个台阶，听感是"咔"。
   必须把**上一缓冲区结束时的实际档位**存成 `lastGainPercent` 并作为下一次的 `fromPercent`
   —— 否则每个缓冲区都从目标值起跳，斜坡形同虚设。
3. **常量必须在两个模块各写一份。** 界面区间在 `CarSessionSettings`（`car:api`）、
   DSP 夹取在 `AudioGain`（`shared`），依赖方向 `shared` ← `car:core-bridge` → `car:api`
   ⇒ **`car:api` 看不到 `shared`，不可能共享**。
   `CarVolumePercentConsistencyTest`（在 `:car:core-bridge`，唯一同时看得到两边的模块）
   断言它们相等。不一致的后果是**行为分叉不是崩溃**：界面能拖到 200%、DSP 只认到 150%
   ⇒ 滑杆后半段静默失效，现场是"拖到底也没更响"。

### H.5 ⚠️ 顺带修正的枚举命名 bug（`CarAudioChannel`）

原枚举 `NAVIGATION` ← `speechrecognition`、`ALERT` ← `alert`，而 `AndroidCarAudioAdapter.routeFor`
又把它们分别路由到 `CarAudioUsage.ASSISTANT` 与 `CarAudioUsage.NAVIGATION`
—— **名字和它实际去的总线正好互换**。改名后 `routeFor` 变成一一同名，
也与 upstream `AudioChannelMapper` 的口径一致（upstream 把 `alert` 当导航提示、
`speechrecognition` 当语音助理）。

起因：分通道音量的界面要**逐条显示通道名**，沿用旧名会把"Siri 音量"标成"导航音量"。
改名只动符号名、不动行为，全仓只有 `routeFor` 一处穷尽式 `when`，编译器保证没漏改。
`CarVolumePercentConsistencyTest` 里的映射表把新口径钉住。


## I. 显示协商（2026-09-30）

- **CarPlay 协议里没有 dpi 字段**：上游只有像素 + `widthPhysicalMm`/`heightPhysicalMm` + fps。
  iPhone 按「像素 + 物理尺寸」推算密度 ⇒ **`mm = px / dpi * 25.4`**，**给 dpi 就等于给物理尺寸**。
- **分辨率两个来源**：默认 = "UI 视频 View 实测尺寸 × `displayScaleTenths`"；
  开 `customDisplayEnabled` 则用用户填的像素并**跳过缩放**。
- **判据与换算在 `CarCustomDisplay`**（`car:api` 纯函数、有单测）：宽高 320..4096、dpi 60..480、**向下取偶**。
- ⚠️ **自定义像素只在一处夹取**：`CarPlaySessionBridge`（且在 `CarVideoSizeLimiter` **之前**）。
  `CarPlayConfigBuilder` **不再二次 `resolve`** —— 夹两次会让"界面上写的"和"实际协商的"不一致。
- ⚠️ **数字输入框不能直接绑 `Int`**：删空那一刻 `toIntOrNull()` 为 null ⇒ draft 不变 ⇒ 输入框**弹回原值**。
  必须用本地文本状态（`SettingsScreen.DisplayCustomFields`）。
- ⚠️ **设置项互斥要"隐藏"不要"禁用"**：判据是**输出落到同一个协商值的控件必须二选一**；
  开启新的时把旧的**隐藏**（禁用态会被读成"它还生效、只是点不动"）。后端也要真的跳过旧字段。
- ⚠️ **`CarVideoSizeLimiter` 在 API 29 以下有假上限**：无 `isHardwareAccelerated`，按命名约定反判会落到
  `usable.first()` 那个声明上限只有 256x256 的条目（实车日志 `decoderMax=256x256`，**无害噪音**：
  真用的 `OMX.qcom.video.decoder.avc` 上限 1920x1088，首帧与 23.8fps 均正常）。缺 `decoder=<名字>` 时**别下性能结论**。


## J. 仪表盘地图（CarPlay 标准第二显示，2026-09-30 落地）

### J.1 落点：上游早就支持，我们只填字段（别再论证一遍）

| 位置 | 已有的东西 |
|---|---|
| `shared/.../airplay/AirPlayConfig.kt` | `val cluster: AirPlayDisplayConfig? = null` |
| `AirPlayInfoPlist` | 把 `cluster` 放进 `/info` 的 `displays[]`，**type = 111** |
| `AirPlaySession` | `features += "altScreen"`，按 **110 / 111** 分流视频 |
| `CarPlayMediaEngine` | 110 与 111 同等对待 |
| `AndroidMediaSink` | `surfaces: ConcurrentHashMap<Int, Surface>` + `videoDecoders[type]` **本来就按 type 分开** |

⇒ **协议侧一行不用改**。要做的事只有两件：① `CarPlayConfigBuilder` 填 `cluster`；
② 给 111 路一个**属于仪表屏的 Surface**。盒子那套 `CLUSTER_JSON`/`CLUSTER_VIDEO` 私有包**完全不要碰**。

### J.2 ⚠️ 参考实现 16 项里只有 6 项有效（逐项结论，别再试）

**有效（已实现）**：启用 / 分辨率 / 帧率 / 输出屏幕 / 发送显示区域 / 显示区域编辑器。

| 项 | 为什么不实现 |
|---|---|
| `overlay`（覆盖显示）、`scale`（缩放系数）、`welcomeMessage`（欢迎语） | **只写不读**。铁证：发给固件的参数表 `m240W` 只有 12 项、**不含这三项**；配置指纹 `m271x` 也是同样 12 项 ⇒ 改它们连"重发配置"都不触发 |
| `darkMode`（暗色模式） | 上游 `AirPlaySession.setNightMode()` 存在，但**唯一调用点**在 `common/CarPlayHostActivity#syncAirPlayDarkMode()`（私有），且是**会话级**（会连带主屏一起变），不是 per-display |
| `showEta` / `etaPosition` | 由**盒子固件**渲染卡片。标准 CarPlay 里导航卡片是 iPhone 画的，**协议没有开关** |
| `disableBonjour` | 盒子关的是**自己的 mDNS 广告**；上游 `CarPlayBonjour` 是"**发现 iPhone**"的客户端，不是一回事 |

⚠️ 结论写进了设置页的只读说明行（`ClusterSection` 顶部那个 `CarSettingInfo`）。
**别照抄盒子的设置页**——摆一排假开关比没有更糟。

### J.3 盒子把"安全区域"当 `viewArea` 用（已核实）

编辑器叫「仪表地图显示区域（**安全区域**）」，但键是 `cluster_viewarea_enable`，
发给固件的是 `CLUSTER_SAFE_X/Y/W/H` + `CLUSTER_VIEWAREA_ENABLE`
⇒ **那一个矩形就是 `viewArea`**（地图画在哪），**不是**协议里的 `safeArea`（哪些区域不被遮挡）。
⇒ DBPlay 只映射 `viewArea`，**刻意不发明第二个矩形**（`CarClusterDeclaration` 只声明 `viewArea`）。

### J.4 ⚠️ 双 Surface 拆分是启用仪表盘的**前置条件**

`CarPlayMediaSinkSlot.attachSurface(type, surface)` 必须按 type 各记各的。
历史上它把主屏与副屏**绑到同一个 Surface**（照抄上游 `CarPlayHostActivity.attachSurface`——
上游只有一块屏所以无害）。一旦真声明 `cluster`，两路视频抢同一个 Surface ⇒ **两块屏都花**。
判据：`SCREEN_TYPE_MAIN = 110` / `SCREEN_TYPE_ALT = 111`（与上游一致），未知 type **抛异常**（别静默忽略）。

### J.5 ⚠️ 仪表屏投屏必须用 `Presentation`，且窗口属性有三条硬约束

`Presentation`（`Dialog` 子类，窗口类型 `TYPE_PRESENTATION`，**不需要 Activity token**）——
所以它可以从进程级 `CarAppController` 创建，与"会话跨 Activity 存活"的要求一致。

1. **窗口必须透明**（`setFormat(TRANSLUCENT)` + `ColorDrawable(TRANSPARENT)`）：
   eCarX 仪表屏上 CarPlay 只占上面 3/8，下面留给原车仪表。窗口不透明 ⇒ 整块仪表被盖黑。
2. **不能有 dim**（`clearFlags(FLAG_DIM_BEHIND)` + `dimAmount = 0f`）：
   否则原车内容整体变暗，容易被误判成"背光坏了"。
3. **用 `SurfaceView` 而不是 `TextureView`**——与主界面 `CarPlayScreen` **故意相反**：
   主界面视频区会随分辨率/分屏频繁改尺寸（`TextureView` 更好）；
   仪表这块区域**建好就不变**，`SurfaceView` 少一次 GPU 合成，对弱 GPU 是实打实的收益。

⚠️ `show()` 可能抛（车机拒绝 `TYPE_PRESENTATION`）⇒ **必须 `runCatching`**，
否则会把"仪表没画面"升级成"整个会话崩掉"。
⚠️ `onStop()` 里要补一次 `onSurfaceDestroyed()`：窗口被系统收走时若不告诉会话，
解码器会继续往失效 Surface 送帧 ⇒ **主界面正常、仪表卡在最后一帧、日志什么都不报**。

### J.6 ⚠️ 目标车机没有第二块 Display ⇒ "未检测到仪表屏"是**正常状态**

本车（`日志/DBPlay_Diagnostic`）的 logcat 只有 `Display id 0: 内置屏幕 … 1920 x 1080`。
很多车机把仪表屏交给 MCU / T-Box 驱动，**根本不向 Android 暴露第二块 Display**。
此时选屏返回 `null` ⇒ 设置页写「未检测到仪表屏」、开关打不开。
⚠️ **参考实现在这里会 NPE**（`c0036c32` 为 null 紧接着取字段）⇒ DBPlay 改成返回 `null` 是**有意偏离**。

### J.7 纯函数里的四个"抄错不报错"点

- **夹取顺序**：`clamp` 必须**先夹宽高、再用夹完的宽高夹 x/y**（`CarClusterSafeAreaSpec`）。
  反过来写只在"区域比画布还大"时分叉——而那正是用户乱拖之后的状态。
- **两套下限不是一套**：`clamp` 用 **300 / 200**，`rescale`（改分辨率时等比换算）用 **1**。
  缩放后按 300/200 夹会把"分辨率改小"变成"区域纹丝不动"。
- **`describeOutputDisplay` 的判据是 `-2 || -1`，不是 `<= 0`**：`0` 是**主屏**（具体但不可用）。
  写成 `<= 0` 会把用户手输的 `0` 显示成"自动：未检测到"，而且**两边都不报错**。
- **帧率上限是 60**（参考实现 `m128c(fps, 1, 60)`），不是 120。

### J.8 编辑器（`ClusterSafeAreaEditor`）的两个非直觉点

- **命中半径必须除以 `scale`**（`36 / max(scale, 0.1)`，画布坐标）：
  画布缩小时若用 36 个**屏幕像素**判命中，相邻两角判定区会重叠 ⇒ 拖左上角抓到右上角。
- **`MOVE` 的"贴边回推"不能交给 `clamp`**：参考实现是整体平移后把越界的边推回来、
  **对边一起带走**（保持大小）。交给 `clamp` 压宽度 ⇒ 贴着画布边缘拖动时矩形越拖越小。
- 绘制几何（线宽 3/4、虚线 16/10、圆点半径 10、文字 28、命中 36）**是设备像素、不随 scale 缩放**，
  所以放在 `CarClusterEditorTokens`（与 `CarColors` 分开：那是示意图图例色，不随浅深主题变）。

### J.9 落点清单

- `car:api/…/cluster/`：`CarClusterSettings`（值对象 + `CarClusterSafeAreaSpec`）、
  `CarClusterDisplayPicker`（选屏 + 平台判定 + 文案，**纯函数**）、`CarClusterDeclaration`（`viewArea`）、
  `CarClusterTarget`。
- `car:core-bridge/…/cluster/CarClusterDisplayProbe.kt`：读 `DisplayManager` / 平台判定（**平台缓存、屏列表不缓存**）。
- `car:app/…/cluster/ClusterPresentation.kt`：`Presentation` + `ClusterPresenter`。
- `car:ui/…/components/ClusterSafeAreaEditor.kt`、`CarInputDialog`（新）、`theme/CarClusterEditorTokens.kt`（新）。
- 设置页 `SettingsScreen.ClusterSection` + `summaryCluster`；索引页入口在 `DISPLAY` 之后、`WINDOW` 之前。
- 存储：10 个新 key（`cluster_*`），**全新建、不复用别人的** ⇒ 不需要迁移。
- 诊断：`CarDiagnosticSettingsDump` 的 `[仪表盘]` 段，**每行都带 `cluster.` 前缀**
  （白名单完整性测试按 `CarSessionSettings` 的存储字段名找字面量）。
- ⚠️ **零上游改动** ⇒ `PATCHES.md` 不需要新条目；上游足迹复核仍只有既有的那几个。

### J.10 副屏「核心安全区」的默认值 = **1920×720，且只给副屏**（PATCH-0093，2026-10-11）

- **口径**：车主「仪表核心安全区改成 1920*720，现在的太大了」。坐标空间 = **副屏面板**：
  宽取整面板宽、高取 720px ⇒ 1920×1080 面板上 `bottom = 360` 让给油量/车速表。
- 🔴 **"核心安全区"是主屏与副屏共用的设置项**（`CarSessionSettings.safeArea`，矩形模型）。
  默认值**只加在副屏那条回退上**（`CarClusterSafeAreaPolicy`），**绝不改共用项本身**
  —— 改出厂默认会把**主屏**可用区也收到上方 720px（`CarPlayConfigBuilder` 主屏分支读同一份矩形）。
  通用规律见坑 §104。
- **策略是纯对象**：`car/api/…/display/CarClusterSafeAreaPolicy.kt`（`:car:api` 无 test source set
  ⇒ 单测放 `car/core-bridge/src/test/`）。`defaultInsetsFor(面板W,面板H)` / `resolve(drawn, 主屏画布W, 主屏画布H, 面板W, 面板H)`。
- **四条边界**：① 面板本就 ≤1920×720（如 1024×274）⇒ 返回 `null` **不声明**（硬套会算出负高度
  ⇒ iPhone 拆会话，PATCH-0079）；② 画过框一律以用户的为准（含画得比默认还小）；
  ③ 拉满整屏 ≡ 没画过（PATCH-0085 同口径）；④ 画布未知 ⇒ 走默认且**不抛**
  （少了守卫 `toInsets(0,0)` 会撞 `require(canvas>0)`；该函数每次建栈都被调）。
- **接线点唯一**：`CarAppController.resolveClusterSpec()`（`:car:app`，无 test source set）
  ⇒ 靠 `ClusterSafeAreaContractTest` 里的**静态源码断言**兜"策略写好了却没接上"。
- **没照抄原版**：原版 `GeelyClusterSafeArea.DEFAULT` 是 `(0,0,1865,660)` ⇒ `bottom=420,right=55`；
  `1865` 会在副屏左右各留一条没用的边、`660` 比车主口径矮 60px。


### J.11 仪表投屏改「手势按需触发」= 建窗从「会话事件」挪到「手势事件」（PATCH-0100，2026-10-12）

**车主口径**：功能**默认开**，但**连上不再自动投屏**；只在 **CarPlay 画面页三指左滑投屏 / 三指右滑收起**；未触发手势不投，避免影响车机正常使用。

- 🔴 **根因**：`GeelyClusterPresenter.attach()` 末尾 `seizeCluster()` ⇒ **建窗即抢屏**。
  旧代码在 `CarAppController.onEvent(SessionStarted)` 里调 `startClusterIfPossible()` ⇒ **一连上就抢车机仪表**。
  **修法 = 删掉这一句**，把建窗入口改到手势回调（`onClusterGesture(Show)` → `showClusterByGesture()`）。
- **`projectionEnabled` 语义已重定义**：从"立刻投"→"**功能是否可用**"，默认 `false`→`true`。
  同时删掉 `CarPlaySessionBridge.updateSettings` 里 `projectionWanted = next.projectionEnabled`
  （那是把"持久开关"当"运行时意图"灌，与手势触发互斥）；`onSessionEnded()` 补 `projectionWanted=false; clusterUiShown=false` 归零。
- **手势识别器** = `car/ui/…/CarThreeFingerGesture.kt`（**纯逻辑，不 import Android**，用私有字面量代替 `MotionEvent` action 值）：
  触点**质心**位移 + `SWIPE_THRESHOLD=72f`(dp) + 方向占优 `DOMINANCE=1.15f`；`isConsuming` 吞事件、`fired` 一次手势只触发一次。
  判据移植自原版 `GeelyFourFingerGesture`（**原版是四指**：左滑=开仪表、下滑=开设置），**指数量按车主口径改 3**。
  ⚠️ **单测落 `car:ui/src/test/`**（该模块已预置 JUnit；`car:api` 目录在但**未配依赖**）——见坑 §127。
- **触摸分流三分支**（`CarPlayScreen.CarPlayVideoSurface`）：① 未进入手势 → **完全照旧转发**；
  ② 进入手势那一刻 → 发一次 `onTouch(emptyList())` **清幽灵触点**；③ 手势期间 → **吞掉不转发**。
  `pointerCentroid()` 用 `coerceAtLeast(1)` 防 div-by-zero 得 NaN。
- **收起 = 完全拆窗**：`hideClusterByGesture()` → `stopCluster()`（拆窗 + `dim.exitFullNavi()` **仪表还原厂**），不是只停画。
- ⚠️ **别误当"已有手势"复用**：`toggleProjectionUi()` 在**全工程零个触摸侧调用点**（那条链是悬空的）。
- ⚠️ **别顺手改出画逻辑**：出画真因是 `/info` 声明里的 `initialUrl`（`CarPlayConfigBuilder.toAirPlayDisplay()`），
  **不是**我们的 `showUI`（5 个诊断包里 `showUI` 一次都没发成功）⇒ PATCH-0100 **刻意不动** `initialUrl`。
- **未真车验证三件事**：① 延迟挂窗能否**立刻出画**（`MediaCodec.setOutputSurface()` 支持运行中换 Surface；
  不行则补 `requestClusterKeyFrame()`）；② `exitFullNavi()` **投屏中途收回**的效果；③ `clusterManualCruise` 目前**无生产消费点**（手势刻意不读该门）。
- 相关：`CarClusterCruiseGate` 已加「⚠️ 当前没有任何生产消费点」整节；`CarProjectionState` 文案「三指上滑」→「三指左滑」。


### J.12 手势加独立开关（PATCH-0101，2026-10-12 同日）

🔴 新设置项 `clusterGestureEnabled`（**默认 true**），与 `projectionEnabled` **两个键**
（合并就没法表达"关手势但留功能"）。
闸门在 `CarAppController.onClusterGesture()` **开头、动作分派之前** ⇒ Show/Hide 一起拦。
⚠️ **触摸侧刻意不做判断**：关手势后三指触摸**照旧被吞掉**
（CarPlay HID 触摸只有 2 点，截断转发会在 iPhone 上变成没人要的双指手势）——
"关手势"改的是**投屏动作**不是触摸分流。
设置页「三指手势投屏」在功能关着时**置灰不隐藏**（REF-ui §4）；
`summaryCluster()` 新增"三指手势已关闭"且排在"未选副屏"之前。
契约测试 `ClusterGestureGateContractTest`（10 例，**静态读源码**：`:car:app` 无 test source set）。


### J.13 HUD 导航推送（转向提示卡）的两个现场缺陷已修（PATCH-0111，2026-10-13）

车主是**在车机侧用 smali 打补丁**修掉这两个缺陷的（工作目录
`C:\Users\Santali\Desktop\dbplay`，版本标记 `v40-road-20261013`，**已装机验证通过**，
现场说明见该目录 `v40-移植文档/README.md`）；本次把改动**回写进源码**。
🔴 **别再重新论证下面两条**：

1. **路名恒显示英文 `Next Road`** —— 根因：`0x5201` 的 `0x0003 CURRENT_ROAD_NAME`
   在百度 / 高德 / Apple **三家导航 App 下全部为 NULL**（实测）。真正的中文路名在
   `0x5202` 的 `0x0002 DESCRIPTION`（"八一西路" / "进入环岛"），而 xcertplay 的
   `mergeManeuver()` **早就把它解析进 `CarNavigationState.maneuverDescription`**
   ⇒ 数据层零改动，缺的只是"接到 HUD 上"。映射：第一行
   `maneuverDescription ?: currentRoad`，第二行 `destination ?: nextRoad`。
2. **卡片一闪一闪** —— iPhone 会以不规律频率重发同一份内容（实测 59 个相邻间隔里
   21 个 < 3 秒，最小 **0.0 秒**），还穿插切源空帧。修法 = **内容去重**（距离与秒数
   都没变就丢弃，纯逻辑在 `HudPushDeduper`）。
   🔴 **不要加时间节流**：现场试过 800ms 节流，两次因寄存器状态崩溃。
   ⚠️ 现场补丁语义照抄：上次值 `null ⇒ 0` 参与比较（`null` ≡ `0`）；
   **本次值为 `null` 时一律放行**（空帧仍会推一次）。
   ⚠️ 唯一刻意偏离：`connect()` 复位去重基线（否则"导航结束 → 重新导航"后，
   新会话首帧若与末帧同值会被丢掉 ⇒ 车机提示一直空着）。

🔴 **`GeelyHudBridge` 里三处"看着像错"的值都是车机实测值，别"顺手修正"**：
组件包名 `com.baidu.naviauto`（上游原写 `com.autonavi.amapauto`，且 KDoc 明确说
"照抄不要改"）、清车道事务码 **12**（上游 3）、`writeLegacy()` 帧首常量 `1`
+ `routeSeconds` **写两次**。另外补了 `onBindingDied` / `onNullBinding`：
现场实测该服务会走**静默绑定失败**（`bindService()` 返 true 后一直不回调
`onServiceConnected`，只在最后回调 `onBindingDied`）⇒ 不补这两个回调，
`binding` 永远停在 true，HUD 一次绑不上就**永久不可用**。

🔴 **iPhone 只在识别帧里看到组件本体才会下发导航数据**：
`Iap2IdentificationClient` 末尾追加 86 字节 RGD 组件宣告（id `0x1E`、
componentId `0x2A`(42)、名 `"RouteGuidanceDisplayComponent"`，字节表逐位照抄）。
只声明 `MESSAGES_RECEIVED_FROM_PHONE` 里的 `0x5201/0x5202` **不够**。

🔴 **现场补丁里"没移植"的三样（有意，别再问为什么少）**：
① `HudDebug`（`/sdcard` 落盘 + 上报 `dbplay-hud-log.app.workbuddy.host`）——纯诊断
脚手架，不属于界面/交互/数据；且它在现场补丁里被 `:shared` 调用，而 `:shared` 是
**最底层模块**、不能反向依赖 `com.dbtool.carplay.geely.*`，要移植必须先改成走
`debugLog` 钩子；② BIND 探针 / `logTransact` / raw TLV dump（纯日志）；
③ `CarPlayController.resendRgdSubscription()` + `rgdFrameCounter` —— 在 v40 APK 里
**定义了但从未被调用**（死代码）。

接线由 `HudGuidanceWiringContractTest`（4 例，静态读源码）+ `CarHudGuidancePushTest`
（14 例，纯逻辑）钉住——这两处行为**在手机上完全看不出来**，只能真机 + 车机验证。
（⚠️ 计数已被 §J.14 更新为 6 例 / 15 例 —— 这里保留当时的数字。）


### J.14 HUD **实车验证通过** + 之后的完善（PATCH-0112，2026-10-13）

🔴 **状态定案：J.13 那套方案已在实车上验证可用**（车主 2026-10-13 确认：仪表能出转向
卡片、路名是中文、卡片不再闪烁）⇒ 上面那些"看着像错"的值与判据**都属已实证**，
改动前先确认不是在推翻车机上验证过的表现。**唯一回退入口 = `GeelyHudBridge.PACKAGE`**
（换非吉利/非百度车机时第一个回退它）。

本轮四件完善，**全部不影响行为**（只加可观测性 / 契约 / 文档）：

1. **发帧成功路径留痕**（`GeelyHudBridge.dispatch()`）。过去**只有失败**才打日志
   ⇒ 实车说"HUD 能用"时诊断包里 `GeelyHudAdapter` 一行都没有，**无法区分**
   "推成功了"与"整条链路没跑"（桥没绑上 / iPhone 没下发 / 去重全丢）。
   现补 `HUD 已受理本帧（request=… generation=… 距离/秒数 转向语义(kind) 路名 目的地）`，
   摘要抽成 `summarize()`。量级可控：上游已按内容去重 ⇒ 行驶中约每秒一行、静止零行。
   🔴 **车机侧是裸 Parcel、不给任何回执** ⇒ "车机到底被告知了什么"**只能**在发送端记。
2. **诊断包白名单补 HUD + 真正切一刀系统日志**（`CarDiagnosticPackager`）：
   - `KEEP_TAGS` 显式加 `GeelyHudAdapter`。它本来也能靠关键字 `hud` 命中
     （整行小写后含 `geelyhudadapter`），但那是**巧合** ⇒ 显式写明，谁精简白名单都滤不掉它。
   - 新增 `logcat_system_filtered.txt`：**同一张白名单，切的是 adb 通道那份全系统日志**。
     ⚠️ 起因：`logcat_filtered.txt` 抓的是 `--pid=<本进程>` ⇒ **只可能**有我们自己的行，
     车机侧（百度 hudbridge 服务、WMS、SurfaceFlinger）说了什么**一行都没有**
     ⇒ "HUD 连不上/卡片不出"只能靠上车次数猜。**不额外跑命令**：复用刚取到的
     `logcat_system.txt` 文本在内存里过滤（已按 `LOGCAT_MAX_LINES` 截断 ⇒ 结果有界）。
   - ⚠️ **顺带订正 PATCH-0072 的一处归因**：当时把"`WifiP2p|p2p|softap` 命中数 0"
     归因于"被白名单滤掉了"，**站不住** —— `logcat_system.txt` 是**原样落盘、从不过滤**的；
     真正原因是那 8000 行尾巴里没轮到它们。加了上面这一刀之后，那几条 framework 标签
     才真正开始起作用。
3. **RGD 86 字节加"字节级"契约测试**（`:shared` 新增 `Iap2RgdComponentDeclarationTest`，5 例）。
   J.13 那个静态读源码的断言只能证明"代码里有这几个字面量"，证明不了**产出的字节对不对**；
   而它是整条 HUD 链路的**咽喉**（错一位 ⇒ 桥绑得上但永远收不到帧，表现与"车机没装服务"
   一模一样）。三层断言：**结构**（参数存在/在最后/长度自洽 `4+body==0x56`）+
   **语义**（内层 TLV 解出 componentId 42、组件名 29 字符 + NUL、各 Max 长度字段）+
   **黄金向量**（整段 86 字节逐字节比对）。
   黄金向量取自现场补丁的生成器 `gen_rgd.py`（`tlv(0x001E, inner)`）**独立重算**，
   所以能抓到"有人顺手重排字节表"。顺带**逐位复核**了生产代码的字节表：
   56 个非零位与 `gen_rgd.py` 输出**完全一致**（0x0E..0x2A 是 29 字符名，0x2B 留 0 作 NUL）。
4. **把去重键的"已知取舍"写下来并钉成用例**（别留着让人重新论证）：
   去重键只有 `(距离, 剩余秒数)`，**不含转向与路名** ⇒ 若手机在"全程剩余距离与剩余时间
   都没变"的瞬间换了转向提示（理论场景：停车等灯时手机细化转向），这一帧会被丢弃，
   车机箭头保持旧值直到距离变化。**现在刻意不改**：键越宽 ⇒ 推得越多 ⇒ "防闪烁"这一
   **已验证**行为就有回退风险。万一现场真的复现"箭头卡住"，改法是把 `maneuverType`
   并入键 —— `CarHudGuidancePushTest` 里 `已知取舍——去重键只有距离与秒数…` 那条用例
   就是届时必须一起改的地方。

接线测试随之扩到 **6 例**（新增"成功发帧必须留痕"与"白名单必须留住 HUD 留痕"），
去重单测扩到 **15 例**。`:shared` 244/0、`:car:core-bridge` 922/0、`:car:platform-geely` 51/0。


## K. 「麦克风录音延时」在参考实现里是**死设置**（2026-09-30 查实，别再找一遍）

### K.1 结论

盒子的「麦克风录音延时」（键 `rangeCS11VoiceSleeps`，存 `carplay_settings`，String，默认 `"0"`）
**只写不读**：写完只用来在设置页那行显示，**没有任何运行时代码读它**，
**也没有下发给盒子固件**。

### K.2 证据（两条独立链路）

1. **jadx 源码**：全仓只有 3 处引用 ——
   `SettingsActivity.java:1387`（设置行）、`C0142id.java:40`（行摘要 `m401e("rangeCS11VoiceSleeps","0")`）、
   `DialogInterfaceOnClickListenerC0229o4.java:111`（对话框写入）。
2. **baksmali 反汇编**（`_decompile/smali`）：同样只有 3 个文件引用 ——
   `SettingsActivity.smali` / `id.smali` / `o4.smali`。**与 jadx 一致，没有漏掉的引用。**
3. **不在固件配置表里**：`AbstractC0217n8.m240W(cluster)` 是唯一下发给固件的参数列表，
   **只有 12 项、全是 `CLUSTER_*`**，不含它（`m271x` 配置指纹同样 12 项）。
4. **APK 只有 1 个 `classes.dex`、没有任何 `.so`** ⇒ 不存在"原生库读它"的可能。
5. **麦克风采集线程里没有 sleep/delay**：`RunnableC0305t`（`carplay-microphone` 线程）与
   `C0321u` 全文零 `sleep`/`delay`。

⇒ 和 `overlay` / `scale` / `welcomeMessage` 是**同一类**：UI 摆着，改了什么都不发生。

### K.3 ⚠️ DBPlay 想"做真的"就必须改上游（零改动路走不通）

上游麦克风链路的落点是 `shared/.../media/MicrophoneUplink.kt`，它是 **`internal class`**，
且**只由 `AndroidMediaSink` 内部 `new` 出来**（`AndroidMediaSink.kt:128`）。
Kotlin 的 `internal` 是**模块级** ⇒ `car:core-bridge` 既拿不到这个类，也换不掉它的构造。
⇒ 只能照 PATCH-0007/0008/0010 的同一形状改上游
（`AndroidMediaSink` 构造尾加一个带默认值的参数 + 一处转发到 `MicrophoneUplink` + 一处使用）。

⚠️ **语义得我们自己定**：参考实现从没实现过它，所以"延时"到底指
① 打开麦克风**前**先等 N 毫秒（让车机侧先释放麦克风），还是
② 采集链路里插一段固定延时，**无从考证**。对话框文案只给了数值建议
（"CS11 建议 800，820A 建议 1000"）。⇒ **做之前必须让用户裁决语义**，别自己发明。

### K.4 复核工具（这次补齐了）

`_decompile/tools/baksmali.jar` 曾是一个 554 字节的 404 HTML（坏的）。已重新下载：
`baksmali-2.5.2.jar` / `dexlib2-2.5.2.jar` / `util-2.5.2.jar` / `jcommander-1.78.jar` / `guava-30.1.1-jre.jar`
（**注意 `dexlib2` 与 `util` 的 groupId 是 `org.smali`，不是 `org.smali.baksmali`**，第一次下错过）。

```bash
cd _decompile
java -cp "tools/baksmali-2.5.2.jar;tools/dexlib2-2.5.2.jar;tools/util-2.5.2.jar;tools/jcommander-1.78.jar;tools/guava-30.1.1-jre.jar" \
     org.jf.baksmali.Main disassemble carplaybox_v32/classes.dex -o smali
grep -rl "<字符串>" smali
```

---

## L. ⚠️ `CarPlayMediaSessionService` 是 `exported=true`（媒体键的注入面）

`shared/src/main/AndroidManifest.xml` 里：

```xml
<service android:name="...CarPlayMediaSessionService"
         android:exported="true"
         android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaSessionService" />
    </intent-filter>
</service>
```

⇒ **车机上任何应用都能连上它**，而它的 `handleSetPlayWhenReady` 会**真的把
PLAY / PAUSE 转发给 iPhone**（`Iap2MediaRemoteCommand.PLAY` / `PAUSE`）：

```kotlin
// CarPlayMediaSessionService.kt:222-227
override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
    if (playWhenReady != snapshot.nowPlaying?.status.isPlaybackActive()) {
        send(if (playWhenReady) Iap2MediaRemoteCommand.PLAY else Iap2MediaRemoteCommand.PAUSE)
    }
    return Futures.immediateVoidFuture()
}
```

**已排除自激回环**：`javap -p -c` 反汇编 media3-common-1.11.1 `SimpleBasePlayer.class`，
`handleSetPlayWhenReady` **只有一个调用点**（`setPlayWhenReady()` 自身，且没有
"值相同就跳过"的守卫）。⇒ 一旦被调到，就一定是**外部**有人在调。

**但要先看证据再动手**：0.8.0 实车包里 `IAP2 TX` 计数 **0**、`0x68xx` 计数 **0**
⇒ 「歌曲总是暂停」**不是我们发的命令**，是 iPhone 侧（QQ音乐）自己在交替上报
PLAYING / PAUSED。完整证据链见 `REF-debug.md` §L.6 / §L.7。

⇒ 要确认"谁在调"，看诊断包的 `system/media_session.txt`（每个会话的 controller 包名与 pid）
与 `system/audio.txt`（焦点栈）。**别凭直觉去改 `exported`** ——
改成 `false` 会同时影响车机媒体卡片与方控（见 §G），属上游文件，改前必须先问用户。

> **2026-10-19 追加：还有第二个同性质的注入面。**
> `io.dushu.car.receiver.MediaControlReceiver`（`car/app`，`exported=true`，
> action `ecarx.intent.broadcast.action.MEDIA_CONTROL_RECEIVER`）同样能被车上
> 任何应用 `sendBroadcast` 打到，效果是**直接控制 iPhone 的播放**。
> 这是照抄反编译契约的必然结果（见 §G.9）。若将来要收紧，只能加
> `android:permission` 限定发送方，前提是**先拿到车机系统应用的签名权限名**。

## M. 仪表皮肤：三套布局并列分派（2026-10-19）

`theme.layout` 决定用哪个 View，**未知/拼错一律回落 `dual_dial`**
（`ClusterThemeSpec.KNOWN_LAYOUTS`）：

| layout | View | 基准画布 |
| --- | --- | --- |
| `dual_dial`（默认，6 个内置主题） | `ClusterSkinView` | 1920×**720** |
| `linear` | `LinearClusterSkinView` | 1920×**760** |
| `ultra_dual` | `UltraClusterSkinView` | 1920×**680** |

🔴 **预览宽高比不能写死 `1920/720`**：三套基准高不同，写死会让 680 那套纵向拉伸 6%
（表盘从正圆变椭圆，**没有任何日志**）。统一走 `clusterSkinBaseHeight(theme)`
（`ClusterThemeScreen.kt`），`renderClusterBitmap` 与两处 `aspectRatio` 都用它。
`ClusterSkinLayoutTest` 已钉住 720/760/680 三个数字。

⚠️ **加内置主题只需往 `assets/cluster-themes/` 放一个 JSON** —— 列表自动扫目录，
没有枚举、没有白名单、没有 count 断言。

⚠️ **`ultra_dual` 的 `colorMode`**：`fixed`（默认，用 `accent`）/ `speed`（色相随车速，
设计稿默认）。**只有 `ultra_dual` 读它**；`speed` 模式下 `theme.accent` 不生效
（26 个 token 全由色相推导）。新增任何主题时若写 `colorMode: speed`，别再指望改 accent 变颜色。

设计稿溯源与逐项差异、P0 已落地清单、P1 遗留（进度亮带终点跟角度走、色相 2° 桶重建 shader）
全在仓库 `xcertplay/docs/DBPlay-双表皮肤与设计稿差异-20261019.md`，**动手前先读那份**。
