# DiPlay 0.2.13 更新分析（对 DBPlay 的可移植性评估）

> 对象：`github.com/shihabal3amri/DiPlay`（`xcertplay` 的二开，包名 `com.shihab.diplay`）
> 版本：**0.2.13**（versionCode 32，2026-10-06），距 v0.2.12 合并 **35 个 PR**
> 对照基线：DBPlay `dev`（上游基线 `3753867`）@ 本次评估时刻
> 视角：**只回答"哪些我们真的能用"**，每条都对着我们自己的代码验证过。
> 泛泛的更新概述见用户提供的 0.2.13 release notes；本文件只做**移植判据**。

---

## 0. 一句话结论

**有 1 条是真 bug、能直接照抄；有 3 条是"我们已经做了、只是形态不同"；其余大多不适用
（BYD 专属 / 我们架构里根本没有那条路径）。**

| 优先级 | 项 | 结论 |
|---|---|---|
| 🔴 **P0** | **Opus 24 kHz Siri 流的 RTP 时间戳时钟**（PR #295） | **我们有同样的 bug，且可精确照抄** |
| 🟡 P1 | 热点优先可用 IPv4 端点（PR #283） | 我们基本已做，值得补一条"地址消失不复用" |
| 🟡 P1 | Auto 信道选择考虑当前 Wi-Fi 连接（PR #309） | 我们只做了"避开本机热点同频"，可加强 |
| 🟢 P2 | Bonjour/NSD 缺失时不崩（PR #313） | **不适用**：我们没有 NSD 路径 |
| 🟢 P2 | 视频交接回退（PR #258） | 参考价值有限，需现场证据 |
| ⚪ — | BYD 仪表盘 / DiLink 3/4 / 车辆状态 / HUD | **不适用**（我们做的是 Lynk OSN） |
| ⚪ — | TCP_NODELAY 触摸 | **上游已有**（`socket.tcpNoDelay = true`） |
| ⚪ — | 多窗口 / 繁体中文 / ExoPlayer 车载视频 | 不适用 |

---

## 一、🔴 P0：Opus 24 kHz 的 RTP 时间戳时钟（PR #295）

### 1.1 DiPlay 修的是什么

> **Observed Siri microphone clock:** correct RTP timestamps for the captured
> `0x20000000` 24 kHz CarPlay Siri stream while capture/encoding stay at 48 kHz.
> Telephony and unobserved Opus formats retain 48 kHz timestamps.

即：**采集与编码仍 48 kHz，但给 iPhone 的 RTP 时间戳要按它协商的那个时钟走** ——
Siri 用的是 24 kHz（`0x20000000`）⇒ 每个 20 ms 包时间戳只前进 **480**；
通话用 48 kHz（`0x40000000`）⇒ 前进 **960**。

### 1.2 我们的现状（**有两处不一致，都在上游 `ff081b1` 里**）

**不一致 ①：RTP 时间戳时钟写死 48 kHz**

`shared/.../airplay/MicrophonePacketizer.kt:22-23`：

```kotlin
val rtpSamplesPerPacket: Int
    get() = if (codec == AudioCodecKind.OPUS) 48_000 * frameMillis / 1000 else samplesPerPacket
```

**`48_000` 是写死的**，不看协商值。⇒ Siri（`0x20000000`）请求 24 kHz 时，
我们仍按 48 kHz 走时钟，时间戳**快一倍**。
`MicrophoneUplink.kt:154` 把这个值作为 `samples` 累加进 RTP 头。

**不一致 ②：Opus 的 `format.sampleRate` 被解析成 24 kHz（并在下游真的降采样）**

我们有 `AudioStreamCodec.opusCaptureRate()`（`AudioStream.kt:194-199`），
`0x20000000` → **24_000**；`CarPlayMediaEngine.kt:351-355` 把它当作
`MicrophoneConfig.sampleRate`。于是 `MicrophoneUplink`：

- 建 `OpusEncoder(24_000, ...)`（`MicrophoneUplink.kt:54-55`）；
- 建 `PcmMonoResampler(48_000 → 24_000)`（`MicrophoneUplink.kt:89-93`）
  —— **真的把采集降到 24 kHz**；
- `samplesPerPacket = 24_000*20/1000 = 480`。

**DiPlay 的解法（= 参考实现的最终形态）**：

- **删掉 `opusCaptureRate`**，`fromFormatBits` 对 Opus 一律返回
  `AudioFormat(OPUS, 48_000, 1, ...)` ⇒ `sampleRate` 恒 48 kHz，
  **采集与编码保持 48 kHz、不降采样**；
- RTP 时钟单独用一个字段 `opusClockRate` 承载（Siri=24k、通话=48k）；
- `samplesPerPacket` 对 Opus **钉死 960**（= 48 kHz × 20 ms）。

⇒ 我们的 ①② 与 DiPlay 的差异是**同一处设计的两面**：
我们"把时钟写成 48k、把格式写成 24k"；DiPlay"把格式写成 48k、把时钟按需写 24k"。
**DiPlay 的形态与协议观测一致**（"capture/encoding stay at 48 kHz"）。

### 1.3 建议改法（照抄 DiPlay，最小侵入）

DiPlay 的 diff 是 4 个文件、共 +24/−2，且**类名与我们有逐字同构的基础**
（同源 `xcertplay`）⇒ 可直接搬：

1. `AudioStreamCodec.fromFormatBits` 的 Opus 分支改成 `sampleRate = 48_000`（本就是），
   **删除 `opusCaptureRate`**，`CarPlayMediaEngine.microphoneConfig()` 里
   `micRate` 直接用 `format.sampleRate`；
2. `MicrophoneConfig` 新增 `opusClockRate: Int = 48_000` 字段 + 伴生对象工厂：
   ```kotlin
   fun opusClockRate(formatBits: Long): Int = when {
       formatBits and 0x40000000L != 0L -> 48_000   // 通话
       formatBits and 0x20000000L != 0L -> 24_000   // Siri（唯一被实测的例外）
       else -> 48_000                                // 未观测格式维持 48 kHz
   }
   ```
3. `samplesPerPacket` 对 Opus **钉死 960**；
4. `rtpSamplesPerPacket` 改成 `opusClockRate * frameMillis / 1000`；
5. `microphoneConfig()` 传 `opusClockRate = MicrophoneConfig.opusClockRate(formatBits)`，
   并改用 DiPlay 那套显式 `opusBitrate`（48K→96k / 24K→64k / else→48k）。

⚠️ 这会连带改掉我们的**降采样行为**（24 kHz 编码 → 48 kHz 编码）
与 `opusBitrate`。这**正是 DiPlay 想要的**，但属行为变更 ⇒
建议**单独一次改动 + 真机验证按钮 Siri**，不要顺手夹带。

⚠️ **同时要注意**：我们 `AudioStream.kt:193` 的注释
"its RTP timestamp clock remains 48 kHz" 与 `CarPlayMediaEngineTest.kt:91-93`
的 `opusCaptureRate` 断言**都要一起改**，否则测试会钉住错误行为。

### 1.4 风险与验证

- DiPlay 自己声明："This targets the supplied packet pattern and contributor results,
  **rather than claiming every Siri issue is fixed**"——**不是万能 Siri 修复**。
- 我们必须回答的问题：**我们的按钮 Siri 现在到底有没有坏？**
  如果有现场证据（Siri 按了没反应 / 计时不对），这条就是**高优先级**；
  如果没有证据，它仍是"已知与参考实现不一致"，但优先级要降。
- 验证方式：改完在真机上按长按按钮唤起 Siri，看诊断包里的
  `microphone uplink started` 日志 + iPhone 侧是否正常响应。

---

## 二、🟡 P1：热点优先可用 IPv4 端点（PR #283）

DiPlay：优先选**可用 IPv4 端点**，作用域 IPv6 作回退；**有界等待期间不再复用已消失的地址**。

我们：`CarAdbHotspotManager.kt:631-640` **已经**在过滤 `Inet4Address` 并取 `hostAddress`，
且有"地址为空就 continue 试下一个"的逻辑（`:640`）。⇒ **基本已做**。

**唯一可补的**：DiPlay 那条 "a bounded wait no longer reuses an address that disappeared
while waiting for IPv4" —— 我们是"取出即用"，没有"等一会再确认地址还在"的窗口，
所以**我们没有这个 bug**（也就无需修）。结论：**不动**。

---

## 三、🟡 P1：Auto 信道选择考虑当前 Wi-Fi 连接（PR #309）

DiPlay 的 Auto 顺序：**已记忆/对齐信道 → 显式 2.4 GHz → 其他 5 GHz → 系统默认**。

我们：`CarAdbHotspotPlanner.kt:147-155` 只做了一件事——
**避开本机热点正在用的同频信道**（`CHANNEL_CANDIDATES` 在 1/6/11 里挑）。

**差异**：我们**不看"车机当前连着的那个 Wi-Fi"**在哪个信道。
实车场景里，车机常常同时连着一张 4G 转的 Wi-Fi（我们的网段/信道可能与它撞）。

**建议**：低优先。若实车出现"热点起了但 iPhone 连接质量差/掉线"，
再考虑把"当前已连接 Wi-Fi 的信道"也纳入避让集合。**当前无证据 ⇒ 暂缓。**

---

## 四、🔵 单独说一条：Android 9 Wi-Fi Direct（PR #282）

用户单独问这条。**结论：不能用，且不是"Android 9"的问题，是"Wi-Fi Direct"的问题。**

### 4.1 DiPlay 做了什么

PR #282 让 DiPlay 的 `WIFI_P2P`（Wi-Fi Direct）模式在 **Android 9 上也能跑**。在此之前
`WifiP2pGroupManager.start()` 对 `SDK_INT < Q` 直接 `throw IOException`。改动：

- 用**公开的双参数 `createGroup(channel, listener)`** 重载（Android 10 用带 `config` 的重载）；
- 通过**反射**调隐藏的 `setWifiP2pChannels` 选信道（listen 固定 6）；
- Android 9 **不暴露协商频率** ⇒ 报告值一律标 `unverified`、默认模式报 channel 0；
- 关闭时**只移除活动组、不删持久化 profile**；
- 未响应/中断/反射后异常统一当作 `LegacyChannelOutcomeUnknown` ⇒ 停止、不重试。
- 同时删掉 `AirPlayPersistence` / `CarPlayController` 里"Android 9 把 WIFI_P2P 降级"的逻辑。

这是一份**质量很高的实现**（318 行 Robolectric 测试 + 35 行设计文档 + 12 个故障注入用例），
作者也诚实标注"BYD Android 9 的取消与清理验收尚未运行"。

### 4.2 为什么我们**不用**

**根本原因是 Wi-Fi Direct 不满足我们的产品前提，与 Android 版本无关。**

我们的 `CarHotspotMode` **刻意删掉了 `WIFI_P2P`**
（`car/api/.../settings/CarSessionSettings.kt:54-60`，2026-10-03）：

> Wi-Fi Direct 的 **SSID/密码由系统生成、用户改不了**，而"**固定 SSID**"是无线 CarPlay
> 重连可靠的前提（iPhone 会把随机 SSID 当陌生网络反复重学，真机表现为"连一下断一下"）。
> 留在列表里只会让用户选到一个**必然失败**的方案。

⇒ 即使 DiPlay 把 Android 9 的 Wi-Fi Direct 修得再好，**修的是一条我们主动放弃的路**。
我们的两条真正可用的形态是 **自建热点（`ADB_HOSTAPD`）** 与 **复用车机热点（`MANUAL`）**。

### 4.3 Android 9 这个前提对我们**是**成立的

值得记一笔：**我们的车机确实是 Android 9（sdkInt 28 / QUALCOMM CS11 / Flyme Auto，
`23.01.10.30531.54761`）**（见 `ADB-HOTSPOT.md:1240`）。
所以"Android 9"这几个字对我们的**其他**判断是有意义的 ——
例如 `ADB-HOTSPOT.md:912` 那条"**LOH 中毒**"、以及 `SoftApConfiguration` 需要 API 30 的事实。
只是 Wi-Fi Direct 这条恰好被"固定 SSID"这条硬需求挡在门外。

**⇒ 结论：这条不移植。不需要进 backlog。**


## 五、🟢 不适用的项（快速说明为什么）

| 项 | 为什么不做 |
|---|---|
| **Android 9 Wi-Fi Direct**（PR #282） | 见 §四：我们**刻意删掉了** `WIFI_P2P`（固定 SSID 前提不满足），修的是我们主动放弃的路 |
| **Bonjour/NSD 缺失时崩溃**（PR #313） | 我们是**接口绑定的 mDNS**，代码里根本没有 `NsdManager`（grep 零命中）⇒ 没有这条崩溃路径 |
| **USB 与无线之间切换 / 权限核验**（PR #268） | 我们 `CarTransportMode` 是二选一的**重启式**切换，不存在"会话中途换传输" |
| **USBMUX 四字节尾部回复**（PR #298） | 属**有线**路径。我们的有线是备选，且 `Iap2UsbMuxHost.kt` 的 framing 与上游同源；**无现场证据**⇒暂不动（⚠️ 真要有线问题，这条可回头捡） |
| **无系统 USB 服务时启动无线**（PR #300） | 我们无线启动路径本来就不 eager 构造 USB helper |
| **正方形画布旋转 / 实时侧栏 / 分屏视区**（PR #246/#277/#284） | 属**显示布局**新增能力，我们是固定 16:9 车机屏；正方形画布还要改设备能力上报 |
| **解码器能力检查**（PR #284） | 我们 `CarVideoSizeLimiter` 已有"选中的解码器拒绝就回落"的思路（`ClampResult`），暂无新增需求 |
| **仪表盘/方控留卡**（PR #304）、**125% 仪表地图**（PR #306） | BYD 专属仪表盘；我们是 Lynk OSN 方控（不同实现） |
| **DiLink 3/4 集群投影**（PR #296/#260/#265） | BYD 专属串口协议，与我们无关 |
| **电池协议回退 `ro.car.protocol`/`sys.car.protocol`**（PR #285） | BYD CAN 专属 |
| **轮速服务恢复**（PR #297） | 同上 |
| **DiLink 3 通话按键**（实验性） | BYD 专属 |
| **Buffered music（AAC-LC 缓冲）**（PR #308） | 实验性、默认关；属"新功能"，非我们目标 |
| **TCP_NODELAY 触摸**（PR #311） | **上游已有**：`CarPlayVpnService.kt:195` 就是 `socket.tcpNoDelay = true` |
| **繁体中文 / 多窗口 / ExoPlayer 车载视频** | 本地化 / 启动器 / 车载播放器，非我们范围 |

---

## 六、结论：建议的动作

1. **先确认现场证据**：我们的按钮 Siri 是否真的有问题？
   - **有问题** ⇒ P0 立做（照抄 §1.3，配真机验证）。
   - **没问题** ⇒ 记为"与参考实现不一致"，但**不急着改**（它可能改坏现有正常路径）。
2. **P1 两条**（IPv4 / 信道）：**暂无证据，不动**。
3. 其余：**不适用**，不进 backlog。

> ⚠️ **重要纪律**：DiPlay 每一条改动都带"**这不是万能修复**"的声明。
> 我们移植前必须先有**现场证据**或**可复现的失败模式**，
> 否则就是"照抄参考实现"——那正是本工程反复强调要避免的
> （见 `REF-rules.md` 的"参考实现不逐条判、只认最终结果"）。
