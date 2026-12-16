# DiPlay 两项改进的移植评估（2026-10-06）

参考实现：`carlito12345/DiPlay`（fork 自 `xcertplay`，与 DBPlay 同源）
对照基线：DBPlay `dev` @ `c9638f6`

---

## 一、先说结论

用户列出的 4 条改进里，**①③ 我们已经有（且 ③ 查得比 DiPlay 更深）**，**④ 未做但优先级低**。
真正值得移植的是 **②「同一 Wi-Fi / Same LAN」** 与一条 DiPlay 有、我们没有的独立改进
**「等 iPhone 反向连接」的有界超时**（下表记作 **⓪**，它不在用户列的 4 条里，是查证 ③ 时发现的）。

| # | 项目 | DBPlay 现状 | 建议 |
|---|---|---|---|
| ① | Android 9 读当前热点名/密码 | ✅ 已实现 | 不动 |
| ⓪ | 等 iPhone 反向连接的有界超时 | ❌ **缺口** | **做**（小、低风险） |
| ② | 同一 Wi-Fi / Same LAN 模式 | ❌ **缺口** | **做**（大、需改上游） |
| ③ | 治"热点已开却卡在准备界面" | ✅ 已更深 | 不动（但 ⓪ 是它的**另一个**根因） |
| ④ | iPhone USB 接入/授权识别 | ⚠️ 未做 | 暂缓（无现场证据） |

---

## 二、逐条判据

### ① 读当前热点名 / 密码 —— 已实现

`car/core-bridge/.../hotspot/LocalSoftApReader.kt`
- 新路径 `getSoftApConfiguration().passphrase`（:175）
- 旧路径 `getWifiApConfiguration().preSharedKey`（:219，经 `unquote`）

`car/core-bridge/.../network/CarHotspotResolver.kt:541-549`

```kotlin
private fun usablePassphrase(info, settings) = when {
    info.security == CarHotspotSecurity.OPEN -> ""
    !info.passphrase.isNullOrEmpty() -> info.passphrase          // 系统读到的优先
    settings.manualHotspotPassphrase.length in 8..63 -> ...      // 才回退保存值
    else -> null
}
```

与 DiPlay 新版的 `systemPassphrase ?: passphrase` **逐字同构**。
DiPlay 额外做的只是把凭据来源记进诊断（`credentialsSource=system|saved`），
**我们也有**：`CarNativeHotspotInfo.credentialSource` + `credentialSourceNote`
（`CarPlaySessionBridge.kt:800-811`）。

> ⚠️ **不要被本地快照骗了**：`Desktop/CarPlay/DiPlay/` 那份是 **0.2.0**，
> `ManualHotspotManager` 里 `ManualApConfiguration` **没有 passphrase 字段**，
> 密码靠用户在 UI 手输（`DiPlayActivity.kt:327 textInput("Car hotspot password"…)`）。
> 读密码是 **0.2.12 之后**才加的。**评估参考实现前先核 `versionName`。**

### ⓪ 等 iPhone 反向连接的有界超时 —— 缺口（**这是真正该先做的**）

**现象**：界面停在「无线通道就绪」，**整份诊断包里没有一句报错**。

**代码级成因链**（已逐行核实）：

1. `CarPlayController.kt:988` 置 `RunningWireless`（"无线通道就绪"）。
   **它只表示"蓝牙 CSM 通道通了"，与 iPhone 是否连 Wi-Fi 无关。**
2. 之后等 iPhone 反向打开 AirPlay TCP：
   `shared/.../network/CarPlayVpnService.kt:193` 的 `server.accept()`
   —— **全文没有 `setSoTimeout`**（已 grep 确认，`ServerSocket()` 在 :173）。
   若 iPhone 从不连，这一行**永久挂起且零日志**。
3. 控制循环 `Iap2WirelessControlClient.kt:97` 的 `recv(60_000)` 超时后
   **只 `continue`**（:111，注释明写 "poll timeouts only wake this loop; they do not end it"）。
4. `bringUpDeadlineNanos`（:43-47）**在 `onReady()`（:85）之后就不再被检查**，
   `while(true)` 循环里没有 deadline。
5. **现有 45 秒 watchdog 救不了这个场景**：
   `armWirelessHandoffWatchdog` 只在 `:281` 被调用，而那一支的前提是
   **已收到 iPhone 的 `disableBluetooth` 命令** —— 该命令只在 iPhone
   **已经建立 AirPlay 之后**才可能下发。
   ⇒ **"iPhone 从不连接"时，watchdog 根本不会被武装。**

**DiPlay 的修法**（`RELEASE-NOTES-0.2.12.md`，PR #229）：

> "If wireless StartSession succeeds but the iPhone never opens its AirPlay TCP
> connection, **a deadline ends that attempt and starts bounded retries**.
> Cancelled or superseded sessions cannot use an old timer to retry a newer
> connection. **The existing hotspot is not shut down as part of recovery.**"

三个要点：
1. **deadline** 覆盖"从 `RunningWireless` 起等反向连接"这段；
2. **有界重试**（不是无限）；
3. **恢复时不关掉已存在的热点**。

**我们的第 3 点已经天然满足**（已核实）：
`CarPlaySessionBridge.kt:398-400 / 440-442` 只在 `!keepHotspotAlive` 时才 `adbHotspot?.stop()`，
而 `keepHotspotAlive` 默认 `true`；`reconnect()`（:406）完全不碰热点。

**要补的是 1 和 2。**

### ② 同一 Wi-Fi / Same LAN —— 缺口，**且不是纯二开能闭环的**

全仓 grep `same.?lan` / `同一 Wi-Fi` / `joinWifi` **零实现命中**（只命中文档）。

**卡点在上游 `:shared`**，已核实：

`shared/.../orchestration/CarPlayController.kt:1513-1546`

```kotlin
val manager: WirelessHotspotManager = when (hotspotMode) {
    WirelessHotspotMode.WIFI_P2P           -> WifiP2pGroupManager(...)
    WirelessHotspotMode.LOCAL_ONLY_HOTSPOT -> LocalOnlyHotspotManager(...)
    WirelessHotspotMode.MANUAL             -> ManualHotspotManager(...)
}
```

`when` 对 3 个取值**穷尽**，**三个分支都会 `manager.start()`**——
**不存在"不建热点"的路径**。Same LAN 必须在这里新增一条跳过分支，
而 `:shared` 是上游文件（`com.shilapi.xcertplay.*`），改它要走 `PATCHES.md` 登记流程。

**另外两处也确认在 `:shared`**：
- `ManualHotspotManager`（`:220-265 findLocalHotspotInterface`）找的是 **AP 网卡**，
  **认不出 STA 侧**（车机"连着一张 Wi-Fi"而非"开着热点"）⇒ 不能靠复用 `MANUAL` 语义蒙混。
- 通告地址 `ipAddresses = listOf(hostAddressText)`（`CarPlayController.kt:978`）
  取的是**热点地址**，Same LAN 下必须换成**路由器分配的 STA 地址**。

**设置项链路 6 处**（改一个枚举要全改，其中 3 处是穷尽 `when`，会编译报错强制补）：
`:car:api` 枚举 + `CarSessionSettings` 字段 + `SharedPreferencesCarSettingsStore` key/读写
+ `CarDiagnosticSettingsDump` + `SettingsScreen` Choice + `CarPlayConfigBuilder.toUpstream()`。

**UI 影响面**（`SettingsScreen.ConnectionSection`）：
「热点身份」整块（:489-619）在 Same LAN 下应隐藏或改写为"路由器凭据"；
「热点服务」「危险操作」（:621-674）整体隐藏（没有 hostapd / ADB / 常开概念）；
`hotspotStatusOf`（:1988-1993）要加"已连路由器 / 未连"分支。

---

## 三、工作量与风险

| | ⓪ 有界超时 | ② Same LAN |
|---|---|---|
| 改动文件 | 2~3 个（`CarPlayController.kt` 为主） | 10+ 个，**跨 4 个模块** |
| 是否改上游 | **否**（纯加逻辑，可放二开层包装） | **是，必须 PATCH `:shared`** |
| 新增设置项 | 无 | 有（走"改 5 处 + dump"流程） |
| 回归风险 | 低（现有 45s watchdog 逻辑可借鉴） | **中高**（新增第三种物理路径，`isWireless` 分支遍布全链路） |
| 可验证性 | 高（拔掉 iPhone Wi-Fi 即可复现超时） | 低（需真实路由器 + 现场车机） |
| 建议 | **先做** | 评估后再定 |

---

## 四、待用户确认的选项

1. **只做 ⓪**（推荐先做，小步、可立即验证）
2. **⓪ + ② 一起做**（一次做完，但 ② 要动上游、周期长）
3. **只做 ②**（② 是用户列的 4 条里唯一的真缺口，但风险最高）
4. **先只做 ⓪，② 另开一份详细移植方案再定**

> 三个超时常量位置备查：`WIRELESS_HANDOFF_TIMEOUT_MILLIS = 45_000L`（`CarPlayController.kt:2001`）、
> `CONTROL_BRING_UP_TIMEOUT_MILLIS = 5 * 60_000L`（:1997）、
> `NO_TIMEOUT_MILLIS = Long.MAX_VALUE`（`Iap2WirelessControlClient.kt:278`，隧道侧用）。
