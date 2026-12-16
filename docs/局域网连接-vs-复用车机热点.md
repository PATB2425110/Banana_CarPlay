# 「局域网连接」与「复用车机热点」的区别

> 对应设置项：**设置 → 连接 → 热点身份 → 形态**
> 代码：`CarHotspotMode`（`car/api/.../settings/CarSessionSettings.kt`）
> 解析：`CarHotspotResolver.explicit()`（`car/core-bridge/.../network/CarHotspotResolver.kt`）

---

## 一句话区别

| | **局域网连接（`SAME_LAN`）** | **复用车机热点（`MANUAL`）** |
|---|---|---|
| 谁提供网络 | **第三方路由器 / 手机热点**（不是车机，也不是我们） | **车机自己**（车机的热点功能已经开着） |
| 我们做什么 | **什么都不做**，只把车机的 IPv4 通告给 iPhone | **接管（attach）车机已开的那张 AP**，把它的 SSID/密码转给 iPhone |
| 车机需要先做什么 | **先自己连上一张 Wi-Fi**（连别人的 AP） | **先自己开热点**（当 AP） |
| iPhone 需要做什么 | 连**同一张**网 | 连**车机那张**热点 |
| 网卡方向 | 车机是**客户端**（station） | 车机是**热点**（AP） |
| 凭据从哪来 | 由路由器决定，**与我们无关**（SSID/密码字段只用于让 iAP2 的 `0x5703` 不为空） | 从车机热点读回来（`runningSsid` 优先） |
| 上游枚举 | `WirelessHotspotMode.SAME_LAN`（PATCH-0010 新增） | `WirelessHotspotMode.MANUAL` |
| 建热点吗 | **不建** | **不建**（只 attach，从不 `startSoftAp`） |

⚠️ 注意最后一行：**两个都不"建"热点**。区别在于**那张网由谁拥有**——
`SAME_LAN` 的网是路由器/手机热点的，`MANUAL` 的网是车机自己的。

---

## 一、局域网连接（`SAME_LAN`）的逻辑

### 它解决的问题

有些车机的热点功能被厂商锁死（或本来就没有），但车机能像普通设备一样连 Wi-Fi。
此时让**车机和 iPhone 连同一个路由器**（或手机开的个人热点）也能跑无线 CarPlay ——
只要双方在同一个二层局域网里，mDNS 与反向回连本就通。

### 我们具体做什么

1. **读车机当前的局域网地址**（`CarSameLanReader.read()`）：
   - 首选 `ConnectivityManager` 的 **`activeNetwork` + `LinkProperties`**，
     并**用 `TRANSPORT_WIFI` 过滤**——否则 4G 车机（`rmnet`）会把蜂窝地址通告出去，
     日志看起来一切正常但必然连不上；
   - 回落：枚举网卡，找"有全局 IPv4 且不是回环"的那张；
   - 只接受**非 link-local 的 IPv4**（AirPlay 通告与 iPhone 反连都走 IPv4）。
2. **把地址塞进 `CarHotspotPlan.sameLan`** → `CarPlayConfigBuilder` 的 `sameLanHostAddress`
   → 上游 `WirelessHotspotMode.SAME_LAN`。
3. 上游 `sameLanHotspotInfo()`（`CarPlayController.kt:1766`）**一个热点都不建**，
   只把那个地址包成一个 `WirelessHotspotInfo` 发给 iPhone。

### 为什么"不建热点"是**刻意的**

上游注释写得很清楚：本模式前提是双方**已经在同一张网**上，再起一张 AP 只会有害——
多层 NAT 让 mDNS 与反向回连更容易断，还逼用户在两张网之间做选择。

### 关键坑（都已写进设置页文案）

1. **路由器"客户端隔离 / AP 隔离"**：开了之后同一张网内也互相不通。
   **车机侧完全看不出来，但 CarPlay 必然连不上**——这是最难查的一条。
2. **车机必须真的连上 Wi-Fi 并拿到 IPv4**。读不到地址时**不静默滑回自建**，
   而是如实报错（上游抛 `IOException`）+ 设置页给出下一步。
   这与本仓"不再回落 LOH"是同一条纪律。
3. **手填地址优先**：个别 ROM 的 `LinkProperties` 给不出 IPv4，那时人工值
   是唯一出路。手填也要校验（非法 IPv4 / 回环 / link-local 一律拒绝）。

---

## 二、复用车机热点（`MANUAL`）的逻辑

> ⚠️ **2026-10-11 更新（PATCH-0087）：地址改由用户填，我们不再"认网口"。**
>
> 车主口径：*"复用车机热点是要用户自己手动设置，而不是自动识别"*。
> 设置页「热点身份」里新增一栏 **车机热点地址**（车机 AP 网卡的网关，本车 `192.168.15.1`）；
> 复用时**必须填**，不留空就连接会在连接前被拦下并提示。
> 上游据此**按地址找网卡**（`ManualHotspotManager.hostAddressOverride`），
> 不再按网卡名打分 —— 那条打分在 `wlan0` 上分不清"车机热点"与"我们自己自建热点的残留"
> （2026-10-11 两份日志分别认错：一次把 `192.168.176.1` 通告给 iPhone ⇒ 40 秒超时，
> 一次把 `192.168.176.1` 写进诊断包当"车机热点网口"）。
> 下面这套"探测 + attach"仍成立，只是**通告地址**不再由探测结果决定。

### 它解决的问题

车机的热点功能正常可用时，**没必要再自建一张**——直接用车机那张最省事、
最贴近车机原生行为。

### 我们具体做什么

1. **探测车机热点**（`CarNativeHotspotProbe`）：读出网卡名、**正在广播的 SSID**
   （`runningSsid`）、存储配置名（`ssid`）、密码、信道、地址。
2. **attach**（不是 start）：上游 `ManualHotspotManager` 只读
   `SoftApConfiguration` 找接口，**从不调用 `startSoftAp`**。
3. 把**实际广播的名字**（`runningSsid`）与密码发给 iPhone。

### 关键坑（都已修）

1. **SSID 必须用"广播名"而不是"配置名"**（2026-10-04 修 Bug3）。
   现场铁证：车机网卡广播 `DBPlay`、配置里写 `Lynk`；发配置名 ⇒ 扫不到 ⇒ 必然连不上。
   （另一台：广播 `car` / 配置 `小蛤蟆`。）
   ⇒ 与"通告地址必须是 iPhone 实际能到的地址"是同一条原则。
2. **安全类型由最终密码现推**（2026-10-04 修 Bug1）：
   空密码 ⇒ `OPEN`，非空 ⇒ 探测值。避免"OPEN 却带非空密码"被上游
   `ManualHotspotValidation` 硬校验拒绝（现场刷过 15+ 次 `IllegalArgumentException`）。
3. **手填 SSID 静默失败**：上游 `takeIf { it.ssid == expectedSsid }` 让填错名字
   反而**不报错** ⇒ 已加 `CarManualHotspotMatch` 显式告警。

---

## 三、怎么选

| 场景 | 选 |
|---|---|
| 车机热点能用（大多数 Lynk OSN） | **复用车机热点**，或干脆用**自建热点（`ADB_HOSTAPD`）** |
| 车机热点被锁死 / 没有热点功能，但车机能连 Wi-Fi | **局域网连接（`SAME_LAN`）** |
| 车机热点能用、但你想完全掌控网段/信道/SSID | **自建热点（`ADB_HOSTAPD`）** |

> 出厂默认是 **`ADB_HOSTAPD`（自建热点）**：因为 `AUTO` 探测要跑 21 条 adb 命令、
> 实车 3~23 秒，且本工程的场景是"固定 SSID 才可靠"。
