# ADB 独立热点（逆向 + 实现说明）

> 本文对应 **DBPlay 的「ADB 独立热点」**：不走系统热点开关，而是先开通车机 ADB，
> 拿到 shell 权限后由 DBPlay 自己用 `hostapd` + `busybox udhcpd` 起一张热点。
>
> **参考样本**：`FUCK-Lynk&Co-ADB-作者：水果互联.apk`（包名 `cn.cmvideo.car.play`，
> 8,445,477 字节，v1.0/1000，minSdk 28 / targetSdk 34）。该 APK 已完整反编译核对，
> 结论见 §2；DBPlay 的落地见 §3。

## 热点决策顺序

> ⚠️ **2026-10-05 起：不再探测，直接自建。** 下表描述的"两级"是历史设计，
> 现行行为是**只有一级**——斌哥口径："不探测，直接按默认配置使用 DBPlay 热点"。
> `CarHotspotResolver.resolve()` 现在**一次探测都不做**，直接落到默认配置。
> 保留下表是因为探测链的代码与文档（§6）仍在自检 / 开发者页里使用。

| 优先级 | 方案 | 做什么 | 本文位置 |
|--------|------|--------|----------|
| ~~第一~~（**已停用**） | ~~**复用**车机原生热点~~ | ~~开通 ADB → 只读探测车机现在有没有在跑的热点 → 有就交给上游 `WirelessHotspotMode.MANUAL` attach~~ | §6 |
| **第一（现行）** | **自建**一张热点 | 按水果互联方案自己起一张：SSID `DBPlay` / 密码 `12345678`，网络参数取默认常量配置 | §2 / §3 |

### ⚠️ 例外：`CarHotspotMode.SAME_LAN`（PATCH-0010，2026-10-06）

用户在设置页把「热点模式」选成 **`SAME_LAN`（同一 Wi-Fi）** 时，**本文描述的整条链
完全不执行**——不自建、不探测、不 attach 任何热点。DBPlay 只做一件事：把车机
**作为客户端**在当前局域网里拿到的 IPv4（读 `ConnectivityManager`，见
`CarSameLanReader`）通告给 iPhone，让它沿同一张网直连 AirPlay 7000。

适用场景：车机本身就连着一张 Wi-Fi（手机热点 / 车内路由器），iPhone 也连同一张。
⇒ 判断"要不要走本文这条自建链"的唯一依据是设置里的 `hotspotMode`，
不是"车机有没有 ADB"。详见 `PATCHES.md` 的 PATCH-0010。

⚠️ **两条路径共用同一把 adb shell**（同一个自建 adb server + 同一个序列号）。
`AdbShellRunner.killServer()` **不幂等**——一条链路收尾会把另一条正在用的 server 踢掉。
所以两者都挂在同一个 `AdbShellSession` 单例上（见 §6.5）。

⚠️ **探测链是"先读后写"**：探测只读（唯一例外是"开通车机 ADB"这个前置，它幂等且可逆），
自建才写。这样即使探测结果不可用，也不会因为探测本身破坏车机现有网络。
（现行路径已不探测，此条仅约束 §6 的代码。）

---

## 1. 为什么不能沿用系统热点

系统热点（`startLocalOnlyHotspot` / `startSoftAp`）在车机上有两个死结：

1. **拿不到我们要的 SSID/密码**：`startLocalOnlyHotspot` 每次随机生成，
   部分车机又把它藏在 `getSoftApConfiguration()` 后面（该方法需要
   `NETWORK_SETTINGS` 系统权限，三方 App 反射调用会抛 `SecurityException`）。
2. **通告给 iPhone 的地址可能不可达**：LOH 把地址交给系统选网卡，车机上可能选到
   `rmnet_data*`（蜂窝）或只给出 link-local IPv6 ⇒「iPhone 拿到 DHCP 却永远不连 AirPlay 7000」。

ADB 路线的价值在于：**完全绕开 Android 的 Wi-Fi 框架**，由我们自己决定
网卡、网段、网关、信道、SSID 与密码，行为完全可预期。

### 1.1 旁证：同车机上的 ICCOA CarLink 是怎么开的（2026-10-06 补）

上面两条是"我们拿不到"，属于**能力不足**的论证。同一台车机上的
`ICCOA CarLink`（`com.geely.carlink`）给了一份更硬的旁证——**它有权限，也照样不走系统热点 API**：

| 项 | ICCOA CarLink 的值 |
|---|---|
| 包名 | `com.geely.carlink` |
| `sharedUserId` | `android.uid.system` ← **平台签名，系统级身份** |
| 特权权限 | `TETHER_PRIVILEGED`、`NETWORK_SETTINGS`、`OVERRIDE_WIFI_CONFIG` |
| 开热点方式 | 反射隐藏 API `TetheringManager.startTethering` + `SoftApConfiguration.Builder` |
| SSID | `DIRECT-ICCOA-<UUID 派生>`，PSK 由 UUID 推导 |
| 带外协商 | BLE GATT 传 JSON（ssid / psk / port） |

**结论（这才是 §1 真正想说的）**：一个 `android.uid.system` + `TETHER_PRIVILEGED`
的应用，**开热点仍要反射隐藏 API 才能成功**。反过来说，**第三方应用没有
`TETHER_PRIVILEGED` 时，`setWifiApEnabled` / `startTethering` / `startSoftAp`
一律被系统拒绝**——不是"参数不对"，是权限直接挡住，**没有任何 workaround**。

所以 §1 里"不从系统 API 走"不是保守选择，而是**唯一可行解**。
这也解释了为什么 DBPlay 必须走 §2 的 ADB + `hostapd` 路线。

⚠️ **同源旁证**：ICCOA 的 PSK 是 UUID 派生的随机值，DBPlay 的 SSID/密码是
产品硬要求固定的（`DBPlay` / `12345678`）。若将来考虑 P2P / 系统 API 方案，
**随机凭据这一点直接违背产品要求**——这也是 `CarHotspotMode.WIFI_P2P`
被删除的原因之一（见 `CarSessionSettings.kt`）。

---

## 2. 水果互联 APK 的完整实现（已逐条核对）

### 2.1 骨架

| 项 | 值 |
| --- | --- |
| 包名 / 入口 | `cn.cmvideo.car.play` / `com.example.osnadber.MainActivity`（伪装成「咪咕视频车机版」） |
| 权限 | **只有 `android.permission.INTERNET`**（没有任何 Wi-Fi / 系统权限） |
| 组件 | 1 个 Activity + `androidx.startup` Provider；无 Service、无 Receiver |
| 签名 | 普通个人证书（别名 `CAIJINHU`），**非平台签名** |
| 核心类 | `OSNwifi`（编排）、`Adbtool`（自带 adb 客户端）、`MainActivity`（一个按钮） |
| 界面文案 | `ADB 正在开启中...` → `ADB 已开启` / `开启热点 car 成功` / `开启热点失败：…` |

> 全流程由 `MainActivity.onCreate` 直接调 `OSNwifi.start(this)` 触发，**没有开关**，
> 打开 App 就等于"开 ADB + 开热点"。

### 2.2 随包携带的两个二进制（关键）

APK 里**没有** `assets/`、`lib/`、`res/raw/` 目录，二进制被放在**混淆过的 `res/` 文件名**下：

| APK 内路径 | 真身 | 大小 | 架构 | 链接 | SHA-256 |
| --- | --- | --- | --- | --- | --- |
| `res/dV` | `adb` | 2,546,616 B | **ARM 32 位**（`ELFCLASS32` / `EM_ARM`） | **静态**（无 `PT_INTERP`、无 `NEEDED`） | `878f258d…ecbeb138` |
| `res/yt` | `busybox`（含 `udhcpd` applet） | 836,560 B | **ARM 32 位**（PIE） | **静态** | `dc1975c5…7a48000` |

通过 `R.raw.adb` / `R.raw.busybox` 引用（资源 id `0x7f0f0000` / `0x7f0f0001`）。

`Adbtool.prepareExec(context, name, rawId)` 做释放：

```java
File f = new File(context.getFilesDir(), name);      // → filesDir/adb、filesDir/busybox
if (!f.exists()) copy(context.getResources().openRawResource(rawId) → f);   // 4KB 缓冲
Os.chmod(f.getAbsolutePath(), 0755);                 // 0x1ED = 0755
```

> ⚠️ **这一步在 Android 10+（targetSdk ≥ 29）上会被 SELinux 挡住**：
> `app_data_file` 不再允许 `execute`。水果互联 `targetSdkVersion=34` 却仍能跑，
> 说明它的目标车机要么是 **Android 9**，要么 SELinux 宽松。
> **DBPlay 不复刻这个做法**，改用 `jniLibs`（`apk_data_file`，可执行）—— 见 §3.2。

### 2.3 开通 ADB（`FxBridge`，无需 root）

`OSNwifi.lambda$start$2` 的开头，用一个叫 `android.fxbridge.FxBridge` 的类
直接读写系统属性：

```java
String port = FxBridge.getProperties("service.adb.tcp.port", "");
String adbd = FxBridge.getProperties("init.svc.adbd", "");

if (TextUtils.isEmpty(port)) {                    // 端口没配 → 配 5555 并重启 adbd
    FxBridge.setProperties("service.adb.tcp.port", "5555");
    FxBridge.setProperties("ctl.stop",  "adbd");
    FxBridge.setProperties("ctl.start", "adbd");
} else if (!"running".equals(adbd)) {             // 端口已配但 adbd 没跑 → 拉起来
    FxBridge.setProperties("ctl.start", "adbd");
}

// 复检，两个条件都满足才继续
if (!"5555".equals(port) || !"running".equals(adbd)) {
    callback("adb 服务期待失败：" + diag);          // 原文如此（应为"启动失败"）
    return;
}
```

- `FxBridge.getProperties/setProperties(String, String)` 是**静态**方法。
- 这是整个方案里**唯一不依赖 root 的一步**。

#### ⚠️ 关键更正（2026-10-06）：`FxBridge` **不是平台专有框架**，它就在 APK 里

> 早先的分析（含本文件旧版、以及 `FUCK-Lynk&Co-ADB-深度反编译分析-v2.md`）
> 把 `android.fxbridge.FxBridge` 写成"**领克/亿咖通车机固件自带的私有框架**"。
> **这是错的。** smali 实证：
>
> ```
> _decompile/fuck-lynkco-adb_smali/android/fxbridge/FxBridge.smali      (355 行)
> _decompile/fuck-lynkco-adb_smali/android/fxbridge/FxBridge$1.smali   ( 53 行)
> ```
>
> 这两个文件**在 APK 自己的 dex 里**（`android/` 这个包名是作者故意伪装成系统的）。
> 它的实现是**纯转发**：
>
> ```smali
> .method public static getProperties(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
>     invoke-static {p0, p1}, Landroid/os/SystemProperties;->get(...)   # ← 直接调系统 API
>
> .method public static setProperties(Ljava/lang/String;Ljava/lang/String;)V
>     invoke-static {p0, p1}, Landroid/os/SystemProperties;->set(...)   # ← 直接调系统 API
> ```
>
> **没有任何需要特殊身份的动作。** 它就是一张"把 `SystemProperties` 包起来"的皮。

#### 由此得到的**真正**结论（与我早先的判断相反）

水果互联的 manifest 实证（`_decompile/fuck-lynkco-adb/AndroidManifest.xml` 逐字节核对）：

| 项 | 实测值 |
|---|---|
| `uses-permission` 出现次数 | **1**（仅 `android.permission.INTERNET`） |
| `sharedUserId` | **0 次** —— 没有声明 |
| 签名 | 普通个人证书 `CAIJINHU`，**非平台签名** |
| `minSdkVersion` | 28 |

⇒ **水果互联就是一个普通三方应用，权限比 DBPlay 还少。**
它能调通 `SystemProperties.set` 并把 `adbd` 拉起来，说明：

> **在这台 OneOS 车机上，普通应用写系统属性 / `ctl.start adbd` 这条路是通的。**

真问题从来不是"有没有 `FxBridge` 这个类"（可以自己写一个），而是
**`SystemProperties.set` 有没有被 SELinux 拦**。人家的实测答案是：**没拦**。

#### 因此 DBPlay 可以复刻 —— 而且比旧代码更干净

旧代码的错在于"用 `Class.forName("android.fxbridge.FxBridge")` 去**找**一个不存在的系统类"。
正确做法是**自己写一个同名同签名的小壳**，直接调系统 API：

```kotlin
// DBPlay 自己的壳，不依赖任何车机固件
@Suppress("PrivateApi")
internal object FxBridge {
    fun getProperties(key: String, def: String): String =
        runCatching { SystemProperties::class.java.getMethod("get", String::class.java, String::class.java)
            .invoke(null, key, def) as? String ?: def }.getOrDefault(def)

    fun setProperties(key: String, value: String) {
        runCatching { SystemProperties::class.java.getMethod("set", String::class.java, String::class.java)
            .invoke(null, key, value) }.onFailure { /* 记 avc denied */ }
    }
}
```

**关键收益：不再有 20 秒 ART 扫描。** 旧代码卡顿的根因是 `Class.forName` 要遍历
**整条 class path** 去找一个**不在里面**的类；我们自己写的类就在 `classes.dex` 里，
第一次用就走已加载路径，没有那趟全盘扫描。

#### ✅ 已落地（2026-10-06 晚）：DBPlay 现在**自己开通 ADB**了

用户要求「对齐 `FUCK-Lynk&Co-ADB`，但独占 5556」⇒ `DeviceAdbEnabler`
**不再是 no-op**，改为真的去写系统属性。实现与参考实现的关系：

| | 参考实现 `OSNwifi.openAdb()` | DBPlay `DeviceAdbEnabler` |
|---|---|---|
| 读 | `getProperties("service.adb.tcp.port", "")` + `("init.svc.adbd", "")` | 同（多读一条 `persist.adb.tcp.port`） |
| 判据 | `isEmpty(port)` → 写口 + stop/start；否则 `!="running"` → 只 start | **同** |
| 端口 | 写死 `5555`（厂商口） | **`5556`**（[CarAdbHotspotDefaults.DEVICE_ADB_PORT]） |
| 写几条 | 只有瞬态 `service.adb.tcp.port` | **瞬态 + `persist.adb.tcp.port`** |
| 通道 | `SystemProperties.set`（无 root、无需已建立连接） | **同**（`SystemPropertiesBridge` 反射） |

**`SystemPropertiesBridge` 用反射而不是抄一个 `android.fxbridge.FxBridge`**：
两者最终都落到同一个 `@hide` 的 `android.os.SystemProperties`，
反射与项目里已有的 `AndroidCarSystemAdapter.systemProperty()` **走同一条已验证可行的路**，
不必再维护一份"伪装成 `android.*` 包名"的源码。

> ⚠️ **仍未实车验证。** 上面"能复刻"是从"水果互联能跑通"**推**出来的，
> 而它跑的是**同一台 OneOS 车机**（用户 2026-10-06 确认）。
> 仍需实车确认三项：① `set` 是否真的生效（**读回** == 5556，该值会写进
> `Outcome.detail`，诊断包里直接可见）；② `ctl.start adbd` 之后
> `init.svc.adbd` 是否变 `running`；③ `logcat` 里有没有 `avc: denied`。
>
> 📌 **若验证通过**，下面的"用户必须手动开 ADB"就**降级为兜底**，不再是唯一出路。
> **若 `persist.*` 被拒**（三方应用常被 SELinux 单划区拦）也不影响本次连接——
> 连接建立后的 `switchToDedicatedPort()` 还能靠 root 补上（见 §2.3.2）。

### 2.3.1 ⚠️ OneOS 车机出厂 **ADB 默认是关闭的**（2026-10-06 用户确认）

> ⚠️ 本节部分内容已被上面的「已落地」小节取代：DBPlay **现在有**自动开通 ADB 的代码。
> 保留下表是因为"出厂默认关闭"这个**事实**没变，且装车验证前
> `DeviceAdbEnabler` 的降级路径仍然要求用户手动开。

| 事实 | 影响 |
|---|---|
| OneOS 出厂 ADB **默认关闭** | 用户点「立即建立热点 + ADB」时，第 ② 步 `adbSession.ensure()` 拿不到 shell |
| ~~DBPlay 目前**没有**自动开通 ADB 的代码~~ ✅ **已实现**（2026-10-06 晚） | 第 ① 步 `DeviceAdbEnabler.enable()` 现在会写属性尝试开通；失败则降级为提示用户手动开 |
| ✅ **参考实现证明"普通三方应用能开"** | 见 §2.3 —— 水果互联实测能 `ctl.start adbd`，**这条路是通的** |

**在实车验证通过前，仍应假定用户可能需要手动在车机设置里打开「ADB 调试」。**

> ✅ **更正**：本节初版写着"水果互联那套依赖 FxBridge 所以学不来"——
> 该结论基于"FxBridge 是平台固件类"的**错误前提**，已作废。
> 事实上 FxBridge 就是 APK 内的一个 `SystemProperties` 转发壳（§2.3 已实证），
> 水果互联作为**权限更少**的普通三方应用在**同一台 OneOS 车机上跑通了**。
> ⇒ **DBPlay 自己写这么个壳就能开 ADB**，不必依赖用户手动操作。

> 📌 **待办**：
> 1. **【唯一剩余项】实车验证**上面三项（`set` 生效 / adbd `running` / 无 `avc: denied`）；
> 2. 首次运行时在 UI 上**明确引导**用户去车机设置打开 ADB（作为验证通过前的过渡；
>    当前提示语只在失败后出现一行小字，不够）。

### 2.3.2 ⚠️ 车机 adbd 端口要「持久化到 5556」（2026-10-06 加）

实车（CS11）系统侧的厂商值是：

```
persist.adb.tcp.port = 5555     ← 持久，init 开机从 /data/property 回填
service.adb.tcp.port = 5555     ← 瞬态，adbd 本次实际监听的口
```

**问题**：我们自己 `setprop service.adb.tcp.port 5556` 只改到**瞬态**那条 ⇒
车机一重启，init 又把 `service.adb.tcp.port` 按 `persist.adb.tcp.port=5555` 恢复，
adbd 回到厂商的 5555，**下次上车又跟厂商 ADB 抢端口**——正是"避免冲突"要解决的问题。

**做法**（`AdbShellRunner.switchToDedicatedPort()`，拿到 root 之后那一步）：
**两条属性无条件写同一个值**。

```
setprop service.adb.tcp.port 5556
setprop persist.adb.tcp.port 5556
setprop ctl.start adbd
```

| 属性 | 性质 | 作用 |
|---|---|---|
| `service.adb.tcp.port` | 瞬态（`ADB_PORT_PROPERTY`） | adbd **本次**监听的口；`resolveDevicePort()` 读的就是它 |
| `persist.adb.tcp.port` | 持久（`ADB_PORT_PROPERTY_PERSIST`） | 只为"下次开机回填"；本次**不参与判定** |

三条纪律：

1. **复检只读瞬态那条**。若某台 ROM 拒绝写 `persist.*`（只读 / SELinux），
   但瞬态写成功了、本次连接完全正常 ⇒ 不能因为"持久值没跟上"误判成切换失败
   （见 §3.1.1 判据纪律：自造判据比参考更严 = 把无害情况判成致命错误）。
2. **两条必须写成同一个值**。只改瞬态不改持久，重启后会出现
   "持久 5555 / 本次 5556"的撕裂，届时 adbd 听哪个口取决于 init 实现细节，
   排障时极难解释。
3. **`resolveDevicePort()` 不许改读 `persist.*`**。切过端口但**还没重启**时，
   两者故意不同；只有瞬态那条等于 adbd 本次真正监听的口。

失败不阻断：属性只读 / 被拒 ⇒ `ok=false`，保留原 `resolvedDevicePort` 继续用，
不会因为"切不过去"把整条热点流程拖死。

### 2.3.3 ⚠️ 「复用车机热点」下手填 SSID 填错 = 静默失败（2026-10-06 加）

> 这一节讲的是**设置页「热点模式 = 复用车机热点」**（`CarHotspotMode.MANUAL`）
> 那条链，与上面的自建链互不影响。

上游 `ManualHotspotManager.start()` 有个**反直觉的短路**：

```kotlin
val apConfiguration = readApConfiguration()?.takeIf { it.ssid == expectedSsid }
validateApConfiguration(apConfiguration)
```

| 用户填的名字 | 后果 |
|---|---|
| 与车机热点**一致** | 会校验信道/频段/加密，**任一不符直接抛 `IOException`** |
| 与车机热点**不一致** | `apConfiguration = null` ⇒ **校验全跳过**，只靠"找到一张像 AP 的网卡"就返回成功 |

也就是说 **填错时反而"不报错"** —— 上游把用户填的字面量直接发进 `0x5703`，
而那张网**没有人广播** ⇒ iPhone 找不到网络 ⇒ iAP2 无线隧道起不来
⇒ 界面永远停在「无线通道就绪」，**全链路无一句报错**。
这与 §3.1.2 记的"广播名 vs 配置名"是**同一个坑的两个入口**。

而 DBPlay 的 MANUAL 默认 SSID 是 `DBPlay`（`CarSessionSettings.DEFAULT_HOTSPOT_SSID`），
**不是车机热点的名字**（实车配置里是 `Lynk`）⇒ 用户不改这一栏就必然踩。

**修复（2026-10-06，按用户要求"手动输入即可"，不自动填充、不硬拦）：**

1. 新增纯函数判据 `CarManualHotspotMatch.evaluate(typedSsid, nativeInfo)`
   —— 比对"用户手填值"与"探测到的车机热点名"，不一致时给一句
   **带上正确名字**的人话（用户要照着改）。**判不准时（没探测到 / 没读到名字）一律不告警**
   （判据纪律：凭缺失下结论 = 把无害情况判成致命错误）。
2. `CarHotspotBriefing` 新增 `warning` 字段，设置页把这条警告**排在 SSID 输入框正下方**，
   紧挨着它，用户改对就消失。
3. `phoneHintOf()` 在名字不匹配时**不再说"iPhone 请连「X」"** —— 那是谎话，
   改为"先把名字改成车机实际的热点名「Y」"。
4. 设置页 MANUAL 的说明文字从留白改为"必须是车机已开启热点的准确名字（区分大小写）"。

**为什么不做自动填充**：用户明确要求手动输入。判据只比对，**不改任何输入值**。

**测试**：`CarManualHotspotMatchTest`（12 项，纯函数）+ 
`HotspotManualReuseContractTest`（9 项，源码级契约，钉住"填错时不给请连 X"）。

### 2.4 自建 adb server 并连本机（`Adbtool`）

`Adbtool` 是一个**用命令行包装 adb** 的极薄客户端，**独占端口 5038**
（`server_port = 5038`，与系统 adbd 的 5555 不冲突）：

```java
// ENVIRON = context.getFilesDir().getAbsolutePath()

Adbtool.start(ctx)      // /bin/sh -c "<filesDir>/adb -P 5038 start-server"
                        //   ProcessBuilder.environment(): HOME=<filesDir>, TMPDIR=<filesDir>
Adbtool.connect("127.0.0.1")   // <filesDir>/adb -P 5038 connect 127.0.0.1   → 默认 5555
                               //   要求输出含 "connected"，否则 "adb 服务连接失败：…"
Adbtool.devices()       // <filesDir>/adb -P 5038 devices
Adbtool.command(addr, cmd, cb)  // <filesDir>/adb -P 5038 -s <addr> shell <cmd>
Adbtool.stop()          // <filesDir>/adb -P 5038 kill-server
```

所有 `ProcessBuilder` 都是 `{"/bin/sh", "-c", cmd}` + `redirectErrorStream(true)`，
输出用 **GBK** 解码逐行读（`BufferedReader.readLine`），
**先读完再 `waitFor()`**（否则管道缓冲区满会死锁）。

> `-s 127.0.0.1` 能匹配上：adb 对 `connect 127.0.0.1` 注册的序列号就是 `127.0.0.1:5555`，
> 而 adb 的 `-s` 允许用**不带端口的主机名**匹配 `host:port` 形式。DBPlay 侧仍按实测校准。

### 2.5 写配置文件（`OSNwifi.saveSoftAPConf`）

两份配置都写在 `filesDir`，随后把 `softap.conf` 拷到 `/data/`。

> ⚠️ **`/data/` 就是 `/data/softap.conf`——而 2026-09-30 实车证明那个路径上有 hostapd 在读**
> （诊断包 `ps -A` + `/proc/<pid>/cmdline`：`/vendor/bin/hw/hostapd /data/softap.conf`）。
> 也就是说它不是"一块空地"，而是**一张正在被使用的运行配置**。
>
> ⚠️ 本节下面的 `ssid=car` 是**逆向这个样本得到的内容**，**不等于**实车 `/data/softap.conf`
> 里现在就写着 `car`（那次探测没读它，所以没有依据）。两件事别混：
> - **日志证实的**：那个路径上有 hostapd 在读、`wlan0` 广播 `car`、车机存储配置是 `Lynk`；
> - **未证实的**：`car` 是谁写进去的。
>
> ⇒ 无论 `car` 出自谁，**DBPlay 都不照抄这个落点**（见 §3.1.1 第 6 条、§3.3 与 §3.1.2）。

**`filesDir/softap.conf`**（注意 `nl80211` 后有**一个尾随空格**）：

```ini
interface=wlan0
driver=nl80211 
ieee80211n=1
ieee80211ac=1
auth_algs=1
wpa=2
wpa_key_mgmt=WPA-PSK
rsn_pairwise=CCMP
ssid=car
wpa_passphrase=12345678
hw_mode=a
channel=36

```

拼接方式（`StringBuilder`，`\n` = `0x0A`）：
`interface=wlan0\ndriver=nl80211 \nieee80211n=1\nieee80211ac=1\nauth_algs=1\nwpa=2\nwpa_key_mgmt=WPA-PSK\nrsn_pairwise=CCMP\n`
`+ "ssid=" + "car" + '\n'`
`+ "wpa_passphrase=" + "12345678" + "\n"`
`+ "hw_mode=a\n"`
`+ "channel=36\n\n"`

**`filesDir/udhcpd.conf`**：

```ini
start 192.168.175.2
end 192.168.175.254
interface wlan0
max_leases 234
opt router 192.168.175.1

```

（常量里就带结尾的 `\n\n`；**没有** `opt dns`、**没有** `lease_file`/`pidfile`。）

### 2.6 建热点（7 条 `su 0` 命令，顺序即字节码顺序）

全部经 `Adbtool.command("127.0.0.1", …)`，即 **adb shell**（车机上 adbd 的 uid，
配合 `su 0` 提权到 root）：

```sh
# 1) 把 softap.conf 放到 hostapd 能读的位置
su 0 /system/bin/cp <filesDir>/softap.conf /data/
# 2) hostapd 对配置文件权限有要求
su 0 /system/bin/chmod 0644 /data/softap.conf
# 3) 给 AP 网卡配网关地址并拉起
su 0 /system/bin/ifconfig wlan0 192.168.175.1 up
# 4) 清掉上一轮残留（含 busybox，见 §2.7 的线程模型）
su 0 /system/bin/killall -s KILL hostapd busybox
# 5) ★ 路由规则：去往本网段的包走 wlan0，而不是默认路由
su 0 /system/bin/ip rule add to 192.168.175.0/24 priority 200
# 6) 顺手把 USB ADB 也置为常开
su 0 /system/bin/setprop persist.sys.usb.adb on
# 7) 校验：输出里必须出现 "UP"
/system/bin/ifconfig wlan0
```

第 7 条返回不含 `UP` → `开启热点失败：<原始输出>` 并**直接结束**（不起 hostapd）。
含 `UP` → `开启热点 car 成功`，进入 §2.7。

### 2.7 起两个守护进程（各自重试 5 次 × 500ms）

```
线程 "udhcpd" → 循环 5 次：
    SystemClock.sleep(500);
    su 0 <filesDir>/busybox udhcpd -f <filesDir>/udhcpd.conf
                    ↑ 注意 busybox 与 udhcpd.conf 都在 filesDir，不在 /data

线程 "hostapd" → 循环 5 次：
    su 0 /vendor/bin/hw/hostapd /data/softap.conf
    SystemClock.sleep(500);
```

- `hostapd` **用系统自带的** `/vendor/bin/hw/hostapd`（Ecarx 车机上有），不随包携带。
- `udhcpd` 用自带的 busybox；`-f` = 前台运行，所以那条 shell 命令会**一直挂着**，
  这也正是要单独开线程 + 重试的原因（进程死了才轮到下一轮）。

### 2.8 网络参数汇总

| 项 | 值 |
| --- | --- |
| 网段 | `192.168.175.0/24` |
| 车机（AP）地址 | `192.168.175.1` |
| DHCP 池 | `192.168.175.2` ~ `192.168.175.254`，`max_leases 234` |
| 下发网关 | `192.168.175.1`（`opt router`） |
| 下发 DNS | **无** |
| 频段 / 信道 | `hw_mode=a` + `channel=36` + `ieee80211ac=1` ⇒ **5 GHz / 36 信道** |
| 加密 | WPA2-PSK / CCMP（`wpa=2` + `wpa_key_mgmt=WPA-PSK` + `rsn_pairwise=CCMP`） |
| SSID / 密码 | `car` / `12345678` |
| 路由规则 | `ip rule add to 192.168.175.0/24 priority 200` |
| NAT / 转发 | **没有** —— 全 DEX 里 `iptables` / `masquerade` / `ip_forward` / `dnsmasq` / `nf_tables` **零命中** |

⇒ **热点只提供本地三层可达性，不共享上网。** 这对 CarPlay 完全够用，
也说明 §2.6 第 5 条 `ip rule` 是「手机连上了但 AirPlay 不通」的关键：
车机默认路由在 `rmnet_data*`（蜂窝）上，不加重定向的话
192.168.175.0/24 的包会被丢到蜂窝口。

### 2.9 CarPlay 侧怎么用这张热点

水果互联**不碰 CarPlay**。它只把热点建好；DBPlay 侧则是把这张网
交给上游 `ManualHotspotManager`（"attach 已有热点"语义）——
后者扫描网卡、挑出带 IPv4 的那张（`192.168.175.1`），
把它作为 `WirelessHotspotInfo.hostAddress` 通告给 iPhone，
AirPlay 服务就绑在这个地址上。详见 §3.4。

---

## 3. DBPlay 的落地

### 3.1 总原则

- **零上游改动**：新增 `CarHotspotMode.ADB_HOSTAPD`，映射到上游既有的
  `WirelessHotspotMode.MANUAL`（"attach 已有热点"），热点由我们自己起。
  ⇒ 不需要 PATCH-0002（`hotspotFactory` 构造参数），`PATCHES.md` 保持现状。
- **不动 CarPlay 连接逻辑**：只在 `buildSession()` 里"建栈之前"多一步热点拉起，
  失败就回落 `LOCAL_ONLY_HOTSPOT`（现有行为）。
- **不改车机原有热点**：`hostapd` 用的是我们自己的配置与网段，
  与系统 SoftAP 完全无关；也绝不调用任何 `startSoftAp`。

### 3.1.1 ⚠️ 判据纪律：参考实现**不逐条判，只认最终结果**

> 全项目最该记住的一条。同一模式已在一条链上出现 **6 次**。

参考实现里 7 条 `su 0` 的退出码**一律不看**（`waitFor()` 的返回值被丢弃），
它只认"最终结果对不对"。我们自己发明的判据**一旦比参考更严，就会把无害情况判成
致命错误** ⇒ 整条链放弃 ⇒ 回落 LOH ⇒ 中毒。

**新增任何判据前先问：参考实现会不会因为这个放弃？**
修法两种别混：能**重试**就重试（打错设备比失败更危险）；只是**报告**就降级成报告。

**六条"看起来成功其实没成"的坑**（过程、代码位置、单测见 §3.8 + §4）：

1. **`ip rule add` / `ip addr add` 不幂等**（已存在 ⇒ `RTNETLINK answers: File exists`、
   退出码非 0）。触发条件：上一次没走到 `tearDown`（进程被杀）就留下规则 ⇒ 现象是
   **「第一次连得上，之后再也起不来」**。已修：`del` 再 `add` + 把 `File exists` 判为无害
   （`CarAdbShellQuirks`，有单测）；且这一步**不阻断**整条链。
2. **配置阶段只有"配置文件落到设备上"是阻断的**（`ConfigStep.blocking`）；
   配地址 / `killall` / `ip rule` / `setprop` / 部署 busybox 失败都**只记录**。
3. **就绪判据 = `CarAdbHotspotReadiness.isReady(hostapd, dhcp, 地址, 网卡上不是别人的 AP)`，
   四项缺一不可**（缺 hostapd ⇒ "hostapd 已退出但地址还在"会被判成就绪 ⇒ iPhone 搜不到 SSID，
   而日志说"已就绪"；缺第四项 ⇒ "hostapd 在跑、地址也配上了，但网卡广播的是**别人的** SSID"
   会被判成就绪 ⇒ **iPhone 去连一个不存在的网络**，见 §3.1.2）。
   ⚠️ 第四项是**三态**的：只有**明确读到**别人的名字才否决，`iw dev` 读不到（厂商 ROM
   不打印 `ssid` 行 / 信标还没起）**算放行** —— 凭"读不到"否决正是本纪律要防的那类错误。
4. **`hw_mode` / `ieee80211ac` 必须由信道推导**（`hwModeOfChannel` / `isFiveGigahertz`），
   不许各自写死 —— `hw_mode=g` + `channel=36` 会让 hostapd 拒绝启动。
5. **`hostapd` 路径探测必须带提权前缀，且探不到不许阻断**：`/vendor/bin/hw/` 下的二进制
   在部分 ROM 上是 `0700 root:root`，以 `shell` uid 跑 `test -x` **看不到它** ⇒ 把"有"
   误判成"没有"。命令形如 `su 0 /system/bin/sh -c '<脚本>'`；⚠️ **不能写 `su 0 for f in …`**
   （`su 0` 把后面当一个命令，`for` 不是命令名 ⇒ `for: not found` ⇒ 又被误读成"设备上没有"）。
   探不到就退回参考实现的位置继续试，让真正的启动去报错。抽成纯函数 `CarAdbHotspotCommands`
   （有单测，含反向断言）。
6. **绝不能写别人的配置文件**：`/data/softap.conf` 上**有一个 hostapd 在读**
   （2026-09-30 日志实证：`/proc/<pid>/cmdline` = `/vendor/bin/hw/hostapd /data/softap.conf`）。
   ⚠️ **它是谁留下的、日志证明不了**（`ps` 只给出父进程是 `adbd`，看不出意图）——
   但这不影响结论：写它 = 覆盖一份**正在被使用**的凭据，并让"网卡广播什么名字"与
   "车机配置什么名字"长期漂移。见 §3.1.2 与 §3.3。自建只写自己的落点
   （`SOFTAP_CONF_CANDIDATES`，文件名一律带 `dbplay-` 前缀；有单测钉死候选表**不含**
   `/data/softap.conf` 这类"别人正在用"的路径）。

**出厂默认值**：`hotspotMode = AUTO`、SSID `DBPlay`、`WPA2`、密码 **8 位 `12345678`**
（`CarAdbHotspotDefaults` 同值）。

⚠️ **自建热点固定 2.4 GHz**（`hw_mode=g`，信道 `1`/`6`/`11`）—— **2026-09-29 用户确认为硬事实：
车机射频只有 2.4 GHz**。参考实现的 5 GHz/36 在这台车上**必然失败** ⇒「按参考 APK 修复」
**不能连频段一起照抄**；5 GHz 候选留在 `CHANNEL_CANDIDATES_5G` 只作记录与换车逃生口，
**有单测钉死不许拼回实际尝试表**。

**自建三条硬前提**：① 必须开 `useLegacyPackaging`；② **两个 32 位二进制必须同时放进
`jniLibs/armeabi-v7a/` 与 `jniLibs/arm64-v8a/`**（安装器只解压**首选 ABI** 那一个目录，
arm64 首选的车机只会建 `lib/arm64/`；`-Pdbplay.abi=armeabi-v7a` 是**逃生开关**不是常规做法
——它会把整个应用压成 32 位进程，见 §3.2）；③ busybox 必须 `cp` 成 `/data/local/tmp/busybox`
才能跑（否则 `applet not found`，见 §3.2.1）。

**实车环境**（从诊断包 `system_property.txt` 读到，不用猜）：`userdebug` / `ro.debuggable=1` /
`ro.boot.selinux=permissive` / **`ro.adb.secure` 不存在 ⇒ adbd 不要求授权** /
`service.adb.tcp.port=5555` + `init.svc.adbd=running` ⇒ **车机 ADB 本来就是开的**，
"无法开启 adb"不是属性层面问题，`FxBridge` 那步不影响成败。
✅ **2026-09-30 实车更正：「裸命令就是 root」在本车机上**成立**。**
诊断包 `logcat_app.txt` 第 8–32 行：`127.0.0.1:5555 device`（车机自带 adbd 在 loopback 上
**可达且已授权**），`[5/1] adb shell 本身就是 root：uid=0(root) gid=0(root)`。
原因：**`service.adb.root=1`** ⇒ adbd 直接以 root 跑，`ro.secure=1` 的降权被它盖过。
（⚠️ 本文此前写的"`ro.secure=1` ⇒ 必须靠 `su 0`"**是错的**——那是**没有** `service.adb.root` 时的结论。
`su 0` 仍保留为兜底，但**不是硬前提**。）
`ro.debuggable=1` 意味着 `adb root` 也可用，但参考实现零命中它 ⇒ 只在「没有 su」时才启用（见 §4.1）。
**车机原生热点网卡是 `eth0.3`（以太网 VLAN，不是 `wlan*`）**——绝不能拿它当自建 AP。
**仍未验证**的只有三项：`su 0` 是否可用、自建要用的 AP 网卡叫什么、`hostapd` 在不在。

### 3.1.2 2026-09-30 实车故障：封面能投、音视频上不来、卡在「无线通道就绪」

> ⚠️ **本节只写日志能证明的事。** 每条都给出 `logcat_app.txt` 的时间戳，可逐条回查。
> 日志证明不了的（"那张 AP 是谁开的"）一律进"未证实"一节，**不许当结论用**。

**现象**（用户原话）：手机端提示 CarPlay 已连接成功，车机页面一直停在「无线通道就绪」；
手机音乐封面能正常投到车机，但声音和画面都上不来。

**日志实证（时间戳取自 `日志/DBPlay_Diagnostic/logcat_app.txt`）**：

| # | 事实 | 日志原文 / 时间戳 |
| --- | --- | --- |
| 1 | `wlan0` 处于 **AP 模式**，广播的 SSID 是 **`car`**，MAC `a4:04:50:b9:b9:9e` | `[13] iw dev` → `Interface wlan0` / `ssid car` / `type AP`（`09:03:02.953`，`09:07:13.839` 两次一致） |
| 2 | `wlan0` 上的地址**只有** `192.168.175.1/24` | `[7] ip addr` → `inet 192.168.175.1/24 brd 192.168.175.255 scope global wlan0`（`09:03:02.033`） |
| 3 | 车机上有 **两个** `hostapd` 在跑，父进程分别是 `adbd` 与 `init` | `[14] ps -A` → `wifi 11487 5327 … hostapd` / `wifi 11554 1 … hostapd` / `root 11555 11494 … udhcpd`（`09:03:03.055`） |
| 4 | 其中**由 adb 启动**的那个，读的配置是 **`/data/softap.conf`** | `[20] /proc/<pid>/cmdline` → `pid 11487` ⇒ `/vendor/bin/hw/hostapd /data/softap.conf`；`pid 11554` ⇒ `/vendor/bin/hw/hostapd /vendor/etc/softap.conf`（`09:03:03.797`） |
| 5 | 平台**存储**的热点配置名是 **`Lynk`**，而网卡**实际广播**的是 **`car`** | `WifiManager: call tcam getWifiApConfiguration callpkg: com.dbtool.carplay`（`09:03:03.821`）→ `native hotspot probe result: … ssid=Lynk runningSsid=car credentialSource=LOCAL_REFLECTION`（`09:03:03.825`） |
| 6 | DBPlay 把 **`Lynk`** 发进了 `0x5703` 给 iPhone | `0x5703` 载荷 `[1] SSID: "Lynk"` / `passphrase: "12345678"` / `channel: u8=0`（`09:03:22.460`；`09:03:21.980` 起每轮都发） |
| 7 | 自建热点**被判成"就绪"**，而同一份日志里 `wlan0` 广播的仍是 `car` | `adb hotspot RUNNING: 热点已就绪：192.168.176.1（信道 6，SSID 见设置页）`（`09:03:20.888`）与`（信道 1）`（`09:03:43.774`）——对照第 1 行（`09:03:02` 与 `09:07:13` 都是 `car`） |
| 8 | 通告给 iPhone 的 AirPlay 主机地址**换过一次**：先是我们自建的 `192.168.176.1`，之后变成 `192.168.175.1` | `wireless hotspot backend=Manual hotspot iface=wlan0 host=192.168.176.1 …`（`09:03:20.991`、`09:03:43.834`）；`host=192.168.175.1 …`（`09:04:41.194` 起） |
| 9 | **全程没有进入 AirPlay 会话**：日志尾部仍只有蓝牙 iAP2 的流量 | 最后一行仍是 `IAP2 RX [wireless-rfcomm] 0x5001 NowPlayingUpdate`（`09:07:32` 前后），无 AirPlay 握手/失败记录 |
| 10 | 车机上另有一份**老式**热点配置，内容里能读出 `LYNK&CO` 与 `12345678` | `[17] cat /data/misc/wifi/softap.conf` → `������LYNK&CO������12345678`（`09:03:03.489`） |
| 11 | 09:03→09:07 之间两个 `hostapd` **被杀过并重新拉起**（pid 变了） | `[14] ps -A`（`09:07:14.041`）→ `wifi 13547 5327 … hostapd` / `wifi 13884 1 … hostapd`——与 `configure()` 里那句 `killall -s KILL hostapd busybox` 一致 |
| 12 | `adbd` 是 **root**、父进程 `init`；读 `/data/softap.conf` 的那个 hostapd 的父进程**正是它** | `[14/1] ps -A` → `root 5327 1 … adbd`（`09:03:03.055`）与 `wifi 11487 5327 … hostapd`（同刻） |
| 13 | `0.6.5` 的自建落点**第一候选就是 `/data/softap.conf`**（写进了一个**有 hostapd 在读**的文件） | `git show HEAD:…CarAdbHotspotContract.kt` → `SOFTAP_CONF_CANDIDATES = ["/data/softap.conf", "/data/local/tmp/dbplay-softap.conf"]` |
| 14 | 上游**从未**拒绝过这个 SSID，也**从未**回落 LOH | 全文无 `Manual hotspot SSID does not match`、无 LOH 回落记录 |
| 15 | 自建是**逐候选信道**试的，成功那一轮的信道**不等于** plan 里写的那个 | `hotspot plan: 自建热点「Lynk」… 信道 1`（`09:03:03.830`）→ `CONFIGURING: 正在配置信道 1（第 1/3 次尝试）`（`09:03:03.951`）→ `CONFIGURING: 正在配置信道 6（第 2/3 次尝试）`（`09:03:16.645`）→ `adb hotspot ready … channel=6`（`09:03:20.884`）。⚠️ 第二次自建（`09:03:39`）第 1 次尝试就成功（`channel=1`）⇒ plan 与实际**恰好一致**——同一份包里两次行为不同，**别拿一次解释另一次** |
| 16 | 上游**明知** `expectedChannel` 也不回退：`0x5703` 的 `channel` 报 **0** | `W xcertplay-usb: Could not read the active hotspot channel from Android public APIs; reporting iAP2 channel 0 (auto) **instead of configured channel 1**`（`09:03:20.989`）；`wireless hotspot backend=Manual hotspot … channel=0 frequency=unknownMHz`（`09:03:20.991`）；`0x5703` 载荷 `[4] channel: u8=0 (0x00)`（`09:03:22.460`）。第二次同样：`… instead of configured channel 0`（`09:04:41.194`，复用分支我们故意传 0） |

**由这些事实能推出的失败链（每一步都是日志里的原文，不是推测）**：

1. `wlan0` 上有一张**不属于 DBPlay 的** AP 在广播 `car`（第 1 行），地址 `192.168.175.1`（第 2 行），
   由一个读 `/data/softap.conf` 的 hostapd 持有（第 3、4 行）。
2. 我们**发给 iPhone 的名字是 `Lynk`**（第 6 行），而 `Lynk` **没有被广播**（第 1、5 行）⇒
   iPhone 关联不上任何网络。
3. AirPlay 走 Wi-Fi，iPhone 连不上那张网 ⇒ `:7000` 永远不可达 ⇒ iAP2 无线隧道起不来（第 9 行）。
4. 而**封面走蓝牙 iAP2**（第 9 行里的 `wireless-rfcomm`），与 Wi-Fi 无关 ⇒ 所以"封面能投、
   音视频不能"。
5. 界面停在「无线通道就绪」：那句话在 `onStatus(CarPlayStatus.RunningWireless)` 处发出，
   **早于** AirPlay 真正握手；而整条链**没有一句报错**（第 7 行是唯一异常之处，但它当时
   只是一条"⚠️"步骤记录，且**没进 logcat**）。

**三个放大器**（都在这条链上、都让问题更难查）：

- **自建热点的落点照抄了参考实现**（`/data/softap.conf`，第 13 行 = `0.6.5` 的实际行为）。
  第 4 行证明**那个路径上有一个 hostapd 在读**——它不是空地，而是一份**正在被使用**的
  运行配置。我们每一轮自建都在写它。（⚠️ **"是谁在读"日志证明不了**，第 3、12 行只说明
  父进程是 root `adbd`；无论它是谁的，结论都一样：**不能写**。）
- **就绪判据不查"网卡实际在广播谁的名字"**：第 7 行里"hostapd 起了、地址配上了、udhcpd 起了"
  三项全真 ⇒ 判成就绪 ⇒ 我们把一个没人广播的 SSID 发给了 iPhone。
  而当时的"校验实际广播的 SSID"步骤**刻意不参与判据、也没进 logcat** —— 这是整份包里
  最难查的一处。
- **通告地址可能落在 iPhone 到不了的子网**：第 2 行（`09:03:02`）`wlan0` 上**只有**
  `192.168.175.1`；我们自建时**另选**了 `192.168.176.0/24`（第 7、8 行）⇒ 网卡上同时挂着
  两个地址。之后上游按"第一个地址"通告（第 8 行 `09:04:41` 起变成 `192.168.175.1`）——
  即使 iPhone 连上了我们的 AP（在 `192.168.176.0/24`），也**到不了** `192.168.175.1`。

**⚠️ 未证实（日志不足以判定，别当前提）**：

- **`/data/softap.conf` 里写的是什么** —— 本次探测的候选路径里**没有**它（读的是
  `/data/vendor/wifi/hostapd/hostapd.conf` 那份**厂商模板**：`interface=wlan1`，而 `ip addr`
  里根本没有 `wlan1`）。⇒ 所以"`car` 是参考实现写死的 SSID"这句话**在日志里没有依据**
  （那只是另一份文档的逆向结论）。**已修**：新增一步直接读它（见下面第 6 条）。
- **`car` 是谁启动的** —— 只知道父进程是 `adbd`（第 3 行），即由某个 `adb shell` 拉起；
  `ps` 看不出意图。**已修**：新增"网卡占用者"一步把 pid + argv + 配置原文摊出来。
- **车机自带热点 `Lynk` 的网段是 `192.168.15.1`** —— 用户告知；日志里读不到，
  因为那张 AP 当时**根本没在跑**（第 1、2 行说明 `wlan0` 被 `car` 占着）。
- **哪张 AP 真正占着 `wlan0`（`car` 是哪个 hostapd 广播的）** —— 两个 hostapd 的
  cmdline 指向 `/data/softap.conf` 与 `/vendor/etc/softap.conf`（第 4 行），而**这两份都没读过**；
  只知 `/vendor/etc/softap.conf` 是厂商模板（`interface=wlan1`，而 `ip addr` 里没有 wlan1，
  见第 4 行与 §3.1.2 上文），**排除不掉**它。**已修**：新增一步读这两份（见下面第 6 条）。
- **我们自建的那张 AP 到底有没有广播成 `Lynk`** —— 两次 `iw dev` 分别在 `09:03:02` 与
  `09:07:13`（第 1 行），**都落在自建窗口之外**（自建是 `09:03:20`～`09:04:41`）。
  ⇒ "自建失败"这句话**在日志里没有依据**。**已修**：把"网卡广播的名字"升级成**就绪判据**，
  自建的每一步（含成功路径）都写进 logcat（见下面第 6 条）。
- **iPhone 有没有尝试关联** —— 采集到的系统视角日志（`logcat_system.txt`）时间跨度只有
  `09:07:25.714`～`09:07:33.039`，**不含关联窗口**；应用侧日志里也没有客户端关联记录。
  ⇒ "iPhone 连不上"是从**名称对不上**推出的（第 5、6 行），**不是**直接观测到的。

**已修（本轮）**：

1. `SOFTAP_CONF_CANDIDATES` 删掉 `/data/softap.conf`，只写自己的落点（文件名带 `dbplay-`；
   单测 `CarAdbHotspotConfPathTest` 钉死候选表**不含** `/data/softap.conf` 这类
   "**有 hostapd 在读**"的路径）。
2. `CarAdbHotspotReadiness` 增加第四项"网卡上不是别人的 AP"（三态，读不到算放行）。
3. `CarAdbHotspotState.foreignApSsid` 把"占着网卡的是谁"结构化地带给会话层；
   `CarPlaySessionBridge` 据此**跳过** LOH 回落（网卡被占着时 LOH 用同一张网卡必然也失败，
   而本车 LOH 一次即永久中毒），改抛可执行中文提示（关/开车机热点、改一次名字、必要时重启车机）。
4. `CarHotspotResolver` 判据改成 `safeToReuse`（`reusable && !ssidMismatch`）：名字对不上时
   **不复用**，改走自建，让网卡真的广播那个名字。
5. `CarAdbHotspotPlanner` 在"接管残留 AP"时**沿用网卡已有的地址**（本次是 `192.168.175.1`）：
   否则网卡上会同时挂着两个地址（第 8 行就是这个状态的现场：`192.168.176.1` 是我们在
   `192.168.175.1` 之外**另加**的），而下游 `ManualHotspotManager` 取 `inetAddresses` 的
   **第一个**（顺序不保证）⇒ 通告给 iPhone 的 AirPlay 地址可能落在**另一个**子网里，
   iPhone 连上我们的 AP 后**根本到不了它**。
6. 可诊断性：自建热点的**每一步**（含成功路径）都写进诊断日志（第 7 行那条 ⚠️ 就是这么漏掉的）；
   新增"网卡占用者"一步（`CarAdbHotspotCommands.hostapdOwners`，只读 `ps` + `/proc/<pid>/cmdline`）；
   探测新增一步读"运行中 hostapd 实际读的配置"（`/data/softap.conf`、`/vendor/etc/softap.conf`、
   `/data/misc/wifi/Tcamsoftap.conf`，**只记录、不喂给 `info.ssid`**）。
7. 自建成功时把**实际生效的信道**写回 plan（`CarPlaySessionBridge.ensureAdbHotspot`：
   `if (state.channel > 0) plan.copy(channel = state.channel) else plan`，第 15 行是它的依据）。
   ⚠️ **它不会改变 `0x5703` 报的值**——第 16 行证明上游明知 `expectedChannel` 也照样报 0。
   它防的是另外两件事：
   - **上游会直接抛**：`ManualHotspotManager.validateApConfiguration()` 里
     `expectedChannel > 0 && configuration.channel > 0 && configuration.channel != expectedChannel`
     ⇒ `IOException("Manual hotspot channel X does not match configured channel Y")`。
     也就是说**凡是平台 API 能报出真实信道的车机**，传一个过期的候选信道 = 会话直接失败；
     本车平台报 0 所以没抛，**纯属运气，不能当设计依据**。
   - 一旦上游补上"读不到就回退 `expectedChannel`"（见 §3.1.1 判据纪律：这是**参考实现之外**的
     上游改动，要先登记 `PATCHES.md`），我们给出的才会是真实信道（6）而不是过期候选（1）。
8. 本地 SSID 长度校验（`CarHotspotNameRules` + 设置页中文提示 + 10 条单测
   `CarHotspotNameRulesTest`）：上游只判"非空"与"不含 `U+0000`"，**不判长度**；超 32 **字节**
   的名字会一路传到 `hostapd.conf` / `SoftApConfiguration`，由厂商驱动在我们看不见的地方失败。
   ⚠️ **32 是字节不是字符**（UTF-8 一个汉字 3 字节 ⇒ 11 个汉字就超；按 `String.length` 写会静默漏）。

**现场怎么恢复**：让 `wlan0` 广播的名字回到车机设置里那个名字（`Lynk`）—— 在车机设置里把自带热点
关掉再打开（或改一次名称），必要时重启车机；之后 DBPlay 会直接复用它。

### 3.2 二进制怎么带（与样本的唯一实质差异）

样本把 `adb` / `busybox` 释放到 `filesDir` 再执行。**这在 Android 10+ 会失败**：
targetSdk ≥ 29 的 App 不允许执行自己家目录（`app_data_file`）里的文件。

DBPlay 改为放进 **`jniLibs`**：

```
car/core-bridge/src/main/jniLibs/armeabi-v7a/libdbplayadb.so       ← adb
car/core-bridge/src/main/jniLibs/armeabi-v7a/libdbplaybusybox.so   ← busybox
```

- `jniLibs` 里的文件落到 `/data/app/…/lib/<abi>/`，SELinux 标签是 `apk_data_file`，
  **可读可执行**，Android 10+ 也不受限。
- 同时获得 ABI 过滤：**只带 `armeabi-v7a`**（样本的两个二进制就是 32 位 ARM 静态链接）。
- ⚠️ **必须打开 `useLegacyPackaging`**。AGP 8 起它的默认值是 `false` ⇒ 合并清单写
  `android:extractNativeLibs="false"` ⇒ 安装时**不解压**原生库，`lib/<abi>/` 里
  根本没有真实文件（库直接从 APK 里 mmap），`File(...).isFile` 全为 false。
  落地位置：`car/app/build.gradle.kts` 的 `android { packaging { jniLibs { useLegacyPackaging = true } } }`。
- ⚠️ **运行时目录不能直接取 `nativeLibraryDir`**。它返回的是**首选 ABI** 的目录，
  且目录名用**旧式 ABI 名**（实测：`…/lib/arm/`，**不是** `…/lib/armeabi-v7a/`）。
  实现见 `AdbShellRunner.locateBinaryDir()`：先看首选目录，再在同级里按
  `arm` / `armeabi-v7a` / `armeabi` 依次找。

#### ⚠️⚠️ 最大的一个前提：安装器**只解压首选 ABI**（2026-09-29 实测）

这是整套方案最可能整体失效的地方，必须提前知道：

```
小米 2304FPN6DC（Android 12）
  primaryCpuAbi = armeabi-v7a
  /data/app/…/lib/          →  只有 arm 一个目录
  /data/app/…/lib/arm/      →  libdbplayadb.so      -rwxr-xr-x ✅
                                libdbplaybusybox.so  -rwxr-xr-x ✅
对比其它应用：com.shihab.diplay → lib/x86_64  ；com.dbtool.car → lib/x86_64
```

⇒ 一个 APK 装完后，`lib/` 下**只有一个** ABI 目录，就是设备为它选定的首选 ABI。
我们的 APK 里同时有 `arm64-v8a`（上游的 `libxcertplay_i2c.so` 等）和 `armeabi-v7a`。

**所以：车机若把首选 ABI 选成 `arm64-v8a`，`lib/arm/` 根本不会被创建，
两个二进制虽然躺在 APK 里却拿不到可执行路径，热点起不来。**

#### 解法：把两个二进制**镜像**进 `arm64-v8a/`（2026-09-29 定案）

```
car/core-bridge/src/main/jniLibs/armeabi-v7a/libdbplayadb.so       ← adb
car/core-bridge/src/main/jniLibs/armeabi-v7a/libdbplaybusybox.so   ← busybox
car/core-bridge/src/main/jniLibs/arm64-v8a/libdbplayadb.so         ← 同一份文件（32 位 ELF）
car/core-bridge/src/main/jniLibs/arm64-v8a/libdbplaybusybox.so     ← 同一份文件（32 位 ELF）
```

`arm64-v8a/` 下那两份**与 `armeabi-v7a/` 逐字节相同**，都是 32 位 ARM 静态 ELF。
这不是笔误，理由与边界见该目录的 `README.md`，要点：

- 首选 `arm64-v8a` 的设备会解压出 `lib/arm64/`，**应用仍是 64 位进程**
  （`primaryCpuAbi=arm64-v8a`），视频解码不受影响；
- arm64 内核带 32 位兼容（`abilist32` 非空即可）就能 `execve` 这个 32 位 ELF；
- 首选 `armeabi-v7a` 的设备走原来的 `lib/arm/`，行为不变。

`AdbShellRunner.locateBinaryDir()` 天然支持这种形态（**先看 `nativeLibraryDir`**，
没有再找同级 32 位目录），所以**代码不用改**。

#### 实车踩过的坑（2026-09-29）

车上装的是**没有做这份镜像**的包，于是：

```
ADB hotspot failed, falling back to LocalOnlyHotspot:
  第 1 步「随包二进制与 ABI」失败：随包二进制**没有落到磁盘上**，ADB 独立热点无法启动。
nativeLibraryDir=/data/app/com.dbtool.carplay-…/lib/arm64
SUPPORTED_ABIS=arm64-v8a, armeabi-v7a, armeabi
```

接着回落到该车机（Android 9）上**根本不会回调**的 `LOCAL_ONLY_HOTSPOT`，
**白等 60 秒**后失败；而且那次超时的请求**无法释放**，导致同进程内后续每次
尝试都直接抛 `Caller already has an active LocalOnlyHotspot request`
（详见 §3.5 的"LOH 中毒"一条）。

#### 逃生开关：`-Pdbplay.abi`

```bash
./gradlew :car:app:assembleDebug -Pdbplay.abi=armeabi-v7a --no-configuration-cache
```

正常情况下**不需要**。只有两种场合才用：

1. **纯 64 位车机**（`ro.product.cpu.abilist32` 为空）—— 32 位 ELF 无论如何都跑不了，
   限成 `arm64-v8a` 可以少带 3.3 MB 无用负载；
2. 某个 OEM 安装器对"ABI 目录里放错架构的 ELF"有额外校验而拒绝解压时，
   退回 `-Pdbplay.abi=armeabi-v7a`。

⚠️ 用它的代价是**整个应用跑 32 位**（实测 vivo：`primaryCpuAbi=armeabi-v7a`）：
堆上限更低，而车机上 1080p H.264 解码实测只有 20~56 fps，没必要冒这个险；
另外极少数 64-bit-only 车机会 `INSTALL_FAILED_NO_MATCHING_ABIS` 装不上。

**判据**：开发者页「ADB 热点自检」第 1 步会直接报出 `nativeLibraryDir`、
`SUPPORTED_ABIS` 与"二进制有没有落到磁盘上"，失败时把结论与建议一并写出来。

### 3.2.1 busybox **必须改名部署**（2026-09-29 实测）

busybox 是 multi-call 二进制，靠 **`argv[0]` 的 basename** 决定跑哪个 applet。
而随包文件名只能是 `lib*.so`（AGP 只把 `lib*.so` 当原生库打包），于是：

```
$ …/lib/arm/libdbplaybusybox.so --list          → libdbplaybusybox.so: applet not found
$ …/lib/arm/libdbplaybusybox.so udhcpd --help   → libdbplaybusybox.so: applet not found
$ cp …/lib/arm/libdbplaybusybox.so /data/local/tmp/busybox
$ /data/local/tmp/busybox udhcpd --help         → BusyBox v1.28.1 … Usage: udhcpd [-fS] …  ✅
```

v1.28 的行为是：`argv[0]` 的 basename 不是 `busybox` 就直接把它当 applet 名去找，
**不会**再看 `argv[1]` —— 所以 `busybox udhcpd …` 这种"显式指定 applet"的写法也救不了。

⇒ `configure()` 里多一步（由 adb shell 执行）：
`cp <libdir>/libdbplaybusybox.so /data/local/tmp/busybox` + `chmod 0755`，
之后一律用 **`/data/local/tmp/busybox udhcpd -f <conf>`**。
`/data/local/tmp` 是 `shell_data_file`，**允许执行**，且 shell 可写。

> busybox 本身**确实含 `udhcpd`**（v1.28.1 multi-call，`udhcpd` / `udhcpc` 都在）。
> 早期分析里"含 udhcpd"的判断是对的，错的是"可以直接执行它"。

### 3.3 与样本的命令对照

| 样本 | DBPlay | 差异理由 |
| --- | --- | --- |
| `interface=wlan0` | 网卡名**自动探测**，可设置覆盖 | 实测车机 AP 网卡是 `wlan2`，硬编码 `wlan0` 会失败 |
| `ssid=car` / `wpa_passphrase=12345678` | SSID 取设置页（出厂默认 `DBPlay`）/ `12345678` | 产品要求。⚠️ 样本的 `ssid=car` 是**写死**的；而 2026-09-30 实车 `iw dev` 读到 `wlan0` 广播的**恰好也是 `car`**。名字相同，但**日志证明不了是同一个写入者**（§3.1.2 把"已证实"与"未证实"分开列了） |
| 配置拷到 **`/data/softap.conf`** | 拷到**我们自己的落点**（`SOFTAP_CONF_CANDIDATES`：`/data/local/tmp/dbplay-softap.conf` → `/data/misc/wifi/dbplay-softap.conf`，文件名一律带 `dbplay-`） | ⚠️ `/data/softap.conf` 上**有一个 hostapd 在读**（日志实证，见 §3.1.1 第 6 条），写它 = 覆盖一份**正在被使用**的凭据、并让"网卡广播的名字"与"车机配置的名字"长期漂移（§3.1.2）。有单测钉死候选表不含该路径 |
| `hw_mode=a` + `channel=36` | **固定 `hw_mode=g`**（2.4 GHz，去掉样本的 `ieee80211ac=1`），信道**从 `1`/`6`/`11` 候选池里选** | 见下方「为什么固定 2.4 GHz」 |
| `ifconfig <if> 192.168.175.1 up` | **同（主路径）**，但地址是**运行时选出来的** `<subnet>.1`；失败回落 `ip link set up` + `ip addr add`。⚠️ **接管残留 AP 时沿用网卡上已有的地址**（`CarAdbHotspotPlanner` 的 `adopted`） | 网段由 `CarAdbHotspotPlanner` 从候选池选（避开本机已占用的 /24）。命令形态沿用样本，因为 toybox 的 `ifconfig` 是**幂等**的（重复设同一地址不报错），而 `ip addr add` 对已存在地址会回 `RTNETLINK answers: File exists`。**沿用**的理由：网卡被别人占着时上面已经有一个地址，另选网段会让网卡同时挂两个地址，而下游 `ManualHotspotManager` 取 `inetAddresses` 的**第一个**（顺序不保证）⇒ 通告给 iPhone 的 AirPlay 地址可能指向那个残留地址（§3.1.2） |
| `su 0 …` | 先试裸命令，再试 `su 0` | 部分车机 adbd 本身就是 root，`su` 反而不存在 |
| `busybox` 在 `filesDir` | 在 `nativeLibraryDir` | §3.2 |
| `udhcpd.conf` 无 `lease_file` | 补 `lease_file /data/udhcpd.leases` | 样本没写，udhcpd 会去用编译期默认路径（`/var/lib/misc/…`，Android 上不存在），打开失败就**直接退出** |
| `hostapd` / `udhcpd` 各重试 5 次 × 500 ms | 起一次 + 观察 1.5 s 早期输出 | 重试逻辑在样本里是为了盖住 `su` 的抖动；我们已先探过提权，重试收益小于它把启动拖慢的代价 |
| 无停止逻辑 | `stop()`：`killall -s KILL hostapd busybox` + 撤 `ip rule` + `ip addr del`（**绝不 `ifconfig down`**） | 会话结束要能收干净；但若探测选中的网卡同时是车机上行，down 掉会掐断车机自己的网络 |
| `start()` 内同步建热点 | 建热点整体投到 worker 线程 | 拉起要秒级到十几秒，留在主线程会把「连接」卡成 ANR（见 §3.7） |

#### 为什么固定 2.4 GHz（2026-09-29 产品决定）

参考实现写死 5 GHz / 信道 36，我们一度照抄并"优先 5 GHz"。现已改为**固定 2.4 GHz**：

- **5 GHz 的可用性在车机上没有保证**：AP 网卡可能只有 2.4 GHz 射频，车机固件的监管域
  （`country_code`）也可能没开放 UNII-1 / UNII-3。任一条不满足，`hostapd` 直接起不来
  ⇒ 整条自建链路失败、回落 `LOCAL_ONLY_HOTSPOT`。
- **2.4 GHz 是 802.11b/g 的普适频段**，几乎所有车机 AP 都支持。"热点能起来"比"热点跑得快"
  优先级更高。
- 落到配置上就是三处：`hw_mode=g`（恒）、**删掉 `ieee80211ac=1`**（VHT 是 5 GHz 专属，
  2.4 GHz 下带上会让 hostapd 报网卡不具备该能力）、信道从 `1`/`6`/`11` 里选。
  `ieee80211n=1` 保留——HT 在 2.4 GHz 同样有效。

⚠️ **代价是干扰更重**：车机自带蓝牙、手机热点、行车记录仪 Wi-Fi 全在 2.4 GHz。现场若出现
画面卡顿，第一调优手段是**在 1/6/11 里换一个更干净的**（规划器已会避开本机热点正在用的那个）。

⚠️ 这是**有意偏离参考实现**的一处，别"顺手改回 5 GHz"。将来真要做频段自适应，正确做法是
"`hostapd` 起失败后用另一频段重试一次"，而不是靠信道候选表猜网卡能力。

### 3.4 交给上游之后发生什么

`CarHotspotResolver` 把模式解析成 `CarHotspotMode.ADB_HOSTAPD` →
`CarPlayConfigBuilder.toUpstream()` 映射成 `WirelessHotspotMode.MANUAL` →
上游 `startWirelessHotspot()` 构造 `ManualHotspotManager(ssid=DBPlay, pass=12345678, …)`。

`ManualHotspotManager.start()` 只做两件事：

1. 读系统 SoftAP 配置做一致性校验。三方 App 反射调
   `getSoftApConfiguration()` 会 `SecurityException` → 内部 `catch (_: Throwable) { null }`
   → **校验整段跳过**（这是它能"attach"到非系统热点上的前提）。
2. 轮询网卡，挑出「非默认路由网卡 + `isUp` + 不在排除前缀里」的那些，
   按 `interfaceScore()` 打分，最高者胜。上游的权重（已核对源码）：

   | 网卡名 | 基础分 | 地址 | 加分 |
   |---|---|---|---|
   | `ap*` / 含 `softap` | 100 | IPv4 `192.168.x` | +30 |
   | `p2p*` | 80 | 其它 IPv4 站点本地（`10.x` / `172.16~31.x`） | +20 |
   | `wlan*` | 70 | IPv6 link-local | +15 |
   | 其它 | 0 | | |

   所以"`wlan*` + `192.168.x`"= **100 分**，是我们要拿到的组合。

⚠️ **一个已知的耦合风险**（如实记录，暂未改代码）：**我们选网卡、上游又按打分自己重选一次**。
两者不一定一致。当网段落在候选池前五个（`192.168.175~179.0/24`）时我们是 100 分，
通常不会被别的网卡压过；但**候选池末尾的 `172.20.0.0/24` / `10.42.0.0/24` 只能拿 90 分**
（少了 `192.168.x` 那 30 分）。这两个只在五个 `192.168.*` 全被占用时才会被选中，
属极端情况。真遇到"上游通告了错误的地址"时，用设置页的 **AP 网卡名** 手工指定即可绕过打分
——因为一旦手工指定，我们配的地址就在那张网卡上，而它本来就不会是默认路由网卡。

⇒ 上游拿到的 `hostAddress` 是干净的 IPv4 站点本地地址，既不是 link-local IPv6，
也不是蜂窝口，正好绕开历史上「通告了不可达地址」的坑。

### 3.5 失败与回落

```
AUTO  → 探测到车机热点        → MANUAL（复用车机热点）
      → 没探测到              → ADB_HOSTAPD
ADB_HOSTAPD 拉起失败          → 回落 LOCAL_ONLY_HOTSPOT（原行为）+ 诊断里写明失败点
LOCAL_ONLY_HOTSPOT / MANUAL   → 原行为，完全不变
```

⚠️ **上游的 `WIFI_P2P` 不在可选模式里**（`CarHotspotMode` 刻意没有这个值）。
Wi-Fi Direct 的 SSID/密码由系统生成、用户改不了，与"固定 SSID / 密码"这个产品硬要求
根本冲突，而固定 SSID 是无线 CarPlay 重连可靠的前提。留着它只会让用户选到一个必然失败的
方案，所以直接删掉而不是标成"不推荐"。

删掉是安全的：设置存储用 `runCatching { enumValueOf(name) }` 兜底，老安装里持久化的
`"WIFI_P2P"` 会**静默回落到出厂默认 `AUTO`**，不需要写迁移（见
`SharedPreferencesCarSettingsStore.enumOf`）。上游的 `WirelessHotspotMode.WIFI_P2P`
本身照旧存在，只是我们不再映射到它。

#### ⚠️ "LOH 中毒"：Android 9 车机上回落一次就废掉（2026-09-29 实车）

`LOCAL_ONLY_HOTSPOT` 这个回落分支在**老车机上是不可用的**，而且失败方式很恶劣。
实车（Android 9 / QUALCOMM CS11）实测：

```
14:21:46  ADB hotspot failed → 回落 LOCAL_ONLY_HOTSPOT
14:21:48  fixed hotspot credentials unavailable (SoftApConfiguration.Builder is unavailable)
          ⇒ SoftApConfiguration 需要 API 30（Android 11），Android 9 上只能退回系统随机凭据
14:22:47  W Could not establish LOCAL_ONLY_HOTSPOT hotspot:
            Timed out after 60000ms waiting for LocalOnlyHotspot     ← 白等 60 秒
14:22:53  W Could not establish LOCAL_ONLY_HOTSPOT hotspot:
            Caller already has an active LocalOnlyHotspot request    ← 第二次直接失败
          Caused by: java.lang.IllegalStateException
            at WifiServiceImpl.startLocalOnlyHotspot(WifiServiceImpl.java:1416)
```

根因（读 `LocalOnlyHotspotManager` 与框架行为得出）：

1. **回调从不到达**。`awaitStart` 等 60 秒超时抛出，而 `WifiManager` 的
   `onStarted` / `onFailed` / `onStopped` **一个都没来**。
2. **超时后无法释放**。`cleanupFailedStart` 会关掉 `attempt.reservation`——但那个
   reservation 从来没被交付过，**没有东西可关**。框架侧的请求记录只能等
   **调用进程死亡**才回收。
3. ⇒ 同一个进程内，**后续每一次** LOH 尝试都直接抛 `already has an active request`。

**二开层的处理**（已实现，2026-09-29）：

- 上游的 `HOTSPOT_START_TIMEOUT_MILLIS` 是 `CarPlayController` 的私有常量，
  **二开层改不了**，所以"缩短 60 秒"这条路不通。
- 改成**记住"这次回落目标已经废了"**：`CarPlaySessionBridge` 在 `onStatus` 里
  看到 `CarPlayStatus.Failed` 的文案命中判据时，把 `localOnlyHotspotUnusable`
  置位；之后 `ensureAdbHotspot` 的回落分支**直接抛
  `CarHotspotUnavailableException`**，由 `startInternal` 落到首页「连接失败」。
  于是第二次起是**快速失败**，而且文案是**可执行的**
  （"…请打开车机自带热点并在设置里选择复用它，或改用有线连接"），
  不再是那句用户看不懂也做不了什么的 LOH 报错。
- 判据收得很紧，只在**超时**（`waiting for LocalOnlyHotspot`）或
  **`Caller already has an active LocalOnlyHotspot request`** 这两种"已泄漏"的
  失败上打标记；`ERROR_NO_CHANNEL` 这类是正常释放的，重试仍可能成功。
  判定实现在 `bridge/hotspot/LocalOnlyHotspotPoison.kt`（纯函数，有单测）。
- 标记是**进程内**的（`AtomicBoolean`），**刻意不持久化**：泄漏的框架请求
  随进程死亡消失，而"这台车机永远不行"是**没被证实**的结论，不该写进设置。

> ⚠️ 注意：**修好 §3.2 的二进制问题后，这条回落路径在本车机上就不会被走到了**
> （ADB 热点第 1 步会通过）。所以它现在是"第二层保险"，不是首要问题。
>
> ⚠️ 第一次尝试仍然要白等 60 秒——**中毒这件事只能靠试出来**，事先没有任何
> 可靠判据（Android 版本、厂商都不够）。守卫能省的只有第二次及以后。

#### 界面文案

上游 `fail()` 把 `error.message` **原样**塞进 `CarPlayStatus.Failed`，
最终成为首页「连接失败」的副标题。这条链路走的是
`CarPlayStatusMapper.detailOf` → `CarErrorText.of`，所以**不会漏英文**；
但上游给热点失败包了一层 `Could not establish <MODE> hotspot: `，
剥壳逻辑见 `CarErrorText.WRAPPER`（不剥壳的话内层十几条文案一条都匹配不上，
全都落到通用兜底）。

### 3.6 「ADB 热点自检」（开发者页）

车机型号差异大（网卡名、`su` 是否存在、`hostapd` 路径、Android 版本），
**盲写代码没法一次成**。开发者页提供一步到位的自检，**逐条命令输出原始结果**。

⚠️ 自检**只读**：不写任何 `softap.conf`（**包括我们自己的落点** `SOFTAP_CONF_CANDIDATES`）、
不 `ifconfig`、不起 hostapd / udhcpd。⚠️ 尤其**不碰** `/data/softap.conf` —— 那个路径上
**有一个 hostapd 在读**（日志实证，§3.1.1 第 6 条）。
唯一会改系统状态的一步是「开通车机 ADB」（写 `service.adb.tcp.port`、`ctl.start adbd`），
它幂等且可逆——不打开 ADB，后面几步根本无从验证。

实际实现（`CarAdbHotspotManager.runSelfCheck`）的 7 组步骤：

```
1  随包二进制与 ABI   ABI 列表是否含 armeabi-v7a；两个 .so 是否找得到、是否 X_OK；
                      找不到时直接报出 SUPPORTED_ABIS 与"改用 -Pdbplay.abi=…"的办法
2  AP 网卡探测        默认路由网卡、全部候选、选中谁；并列出本机所有网卡名
3  开通车机 ADB       `SystemProperties.set` 是否可用（有无 `avc: denied`）；service.adb.tcp.port / init.svc.adbd 的改前改后值
4  启动本地 adb 服务  adb -P 5038 start-server 的原始输出
5  连接 127.0.0.1     connect + devices 的原始输出，以及解析出的序列号
6  提权探测           裸 id 与 su 0 id 的原始输出
7  只读探测           ifconfig <if> / ip rule show / ls -l /vendor/bin/hw/hostapd /
                      ps -A / /data/local/tmp/busybox udhcpd --help（是否已部署且可用）
```

自检结果直接贴回给我，就能把车机差异一次性收敛掉。

### 3.7 线程约定（不这么做会 ANR）

`startInternal()` → `buildSession()` 里会调 `ensureAdbHotspot()`，而后者是**阻塞**的
（起 adb server、connect、7 条配置命令、再各观察 1.5 s 起 hostapd 与 udhcpd），
实测秒级到十几秒。

而 `CarSessionHost.start()` 的调用方是**主线程**（`MainActivity` 的权限 / VPN 回调、
Compose 里的点击）。所以 `CarPlaySessionBridge.start()` 把 `startInternal()` 投到
自己的单线程 `workExecutor` 上——**与 `reconnect()` 一直以来的做法对齐**，
只换线程、不改流程。

配套：新增 `generation` 世代号。因为启动变成异步后，"点开始"与"点停止"会交错——
停止先把 `activeHandle` 清空，排队的启动任务随后又把会话建起来，
用户看到的是"我明明按了停止，它自己连上了"。`start` / `reconnect` / `stop`
各自让世代号 +1，排队的任务干活前先核对自己的世代号，过期整段丢弃。

---

### 3.8 二次核对：直接抽 dex 字符串表（2026-09-29）

这一轮**不再依赖转述**，而是把 `classes.dex` 里的字符串表按 `[uleb128 长度][字节]`
直接解出来核对。方法与结论：

```python
# dex 字符串是「长度字节 + MUTF-8 + 0x00」，长度字节若落在 0x20~0x7e 就会
# 被"可见字符"正则误当成内容。所以看到 'tinterface=wlan0' 时，
# 前面的 't' = 0x74 = 116 = 这条字符串的真实长度，不是内容。
```

| 核对项 | 结论 |
| --- | --- |
| `softap.conf` 头部 | 是**一整条字符串字面量**，长度 116（0x74）——与 §2.5 逐字一致 ✅ |
| `udhcpd.conf` 头部 | 一整条字面量，长度 97（0x61）——与 §2.5 逐字一致 ✅ |
| `driver=nl80211 ` 尾随空格 | **确认存在**（长度字节的算法也能反证：去掉空格长度就对不上 116） ✅ |
| 7 条 `su 0` 命令 | 逐条命中，含 `su 0 /system/bin/cp ` 与 `/softap.conf /data/` 是**拼接**关系 ✅ |
| 第 7 条校验命令 | `/system/bin/ifconfig wlan0` —— **没有 `su 0` 前缀**、也没拼接 `filesDir` ✅ |
| `iptables` / `masquerade` / `ip_forward` / `dnsmasq` | **零命中**（再次确认：参考实现不做 NAT） ✅ |
| `lease_file` | **零命中**（参考实现不写租约文件，见 §3.3 的偏离说明） ✅ |
| `5038` | **零命中**，但这**不代表端口不是 5038** —— `Adbtool.server_port = 5038` 是 `const/16 #int 5038` 的**整数常量**，整数常量**不进字符串表**。已由 dexdump 字节码证实（见 §3.8.1）⚠️→✅ |
| `hw_mode=a` + `channel=36` + `ieee80211ac=1` | 命中，**配套出现** —— 它们是 5 GHz 的一套，不能只取其中一行 ⚠️（本车机只支持 2.4 GHz，见 §2.8） |
| `hw_mode` / `channel` | 是**独立常量**，且**各自带 `\n`**：`hw_mode=a\n` 10 字节（长度字节 `0x0a`）、`channel=36\n\n` 12 字节（`0x0c`，**两个**换行）。⚠️ 上一轮写成"9 字节、不含 `\n`"是错的，已由 §3.8.3 的字节码更正 |

#### 3.8.1 dexdump 字节码级复核（2026-09-29，纠正上一轮的四个推断）

上一轮只看字符串表，得出过四个**错误或不足**的结论。用 `dexdump -d` 反汇编
（`build-tools/36.0.0/dexdump.exe`，本机 jadx 无 CLI，`dexdump` 可用）
逐条纠正：

| 上一轮的说法 | 字节码实际是什么 | 影响 |
| --- | --- | --- |
| 「端口不是 5038」（因为字符串表零命中） | ❌ **错**。`Adbtool` 构造里 `const/16 v0, 0x13ae` = 5038，赋给 `server_port` 字段 | 无代码影响，但**结论要撤回**：参考实现就是 5038，与我们一致 |
| `OSNwifi.saveSoftAPConf` 可能调了框架 API（`WifiManager.setWifiApConfiguration`），我们"只写文件"可能漏步 | ❌ **错**。它只有两个 `FileOutputStream`，**完全不碰框架 API**；两份配置逐字节与 §2.5 一致（`udhcpd.conf` 写入长度常量 97） | ⇒ 我们"写文件 + 起 hostapd"的方案**没有漏步** |
| `android.fxbridge.FxBridge` 是 ROM 提供的框架隐藏类 | ⚠️ **不准确**。它**打包在参考 APK 自己的 dex 里**，`getProperties`/`setProperties` 就是 `android.os.SystemProperties.get/set` 的**薄封装**（各 4~5 条指令）。参考 APK `targetSdk=34`，所以它能直接调隐藏 API；我们 `targetSdk=37` 不能 | ⇒ 我们用 `Class.forName` 反射找这个类**必然找不到**。但车机 ADB **本来就是开的**（§3.8 属性表），**不影响成败**，只影响"能不能替用户自动开" |
| 7 条 `su 0` 命令的退出码被逐条检查 | ❌ **错，而且是贯穿所有差异的根因**。`Adbtool.command` 里 `invoke-virtual Process.waitFor()` 的返回值**被直接丢弃**（下一条就是 `goto`），**只有最后一条 `/system/bin/ifconfig wlan0` 的输出算判据**（`output.contains("UP")`） | ⇒ 见下面第 4 条修正 |

#### 四处据此修正的实现

1. **`ip rule add` / `ip addr add` 必须幂等。**
   参考实现的 `Adbtool` **只看输出、不看退出码**（§2.4），所以
   `RTNETLINK answers: File exists` 被无声跳过。我们逐条判退出码，于是把
   "规则本来就在"当成"热点配置没写进去"⇒ 放弃 ADB 热点 ⇒ 回落 LOH ⇒
   本车机 LOH 中毒（§3.5）。而这条**极容易触发**：上一次没走到 `tearDown`
   （进程被杀 / 会话异常结束）就会留下 `ip rule`。
   ⇒ 改成 `del` 再 `add`，并把 `File exists` 判为无害
   （`CarAdbShellQuirks.isBenignIpConflict`，有单测）。

2. **频段由信道推导，不再分开写。**
   `hw_mode` / `ieee80211ac` 以前是各自写死的，与 `channel` 无约束关系。
   `hw_mode=g` + `channel=36` 会让 hostapd 直接拒绝启动。
   ⇒ 统一由 `CarAdbHotspotDefaults.hwModeOfChannel` / `isFiveGigahertz` 推导，
   并用单测钉死（`CarAdbHotspotChannelTest`）。

3. **`hostapd` 是否活着必须进"就绪"判据。**
   原判据是 `addressUp && udhcpdOk`，**不含 hostapd**。于是
   "hostapd 已退出、但地址还在、udhcpd 还活着"会被判成 `RUNNING`，
   会话照常继续，而 **iPhone 根本搜不到 SSID** —— 日志里只有一句"热点已就绪"。
   这类"假成功"比直接失败难查得多。
   ⇒ 判据抽成 `CarAdbHotspotReadiness.isReady(hostapd, dhcp, 地址)`
   （三项缺一不可，纯函数、有单测 `CarAdbHotspotReadinessTest`）。

4. **配置阶段的失败不再掐断整条链（对齐参考实现的判据结构）。**
   这是 §3.8.1 那条根因的直接后果：参考实现 7 条 `su 0` 命令的退出码**一律不看**，
   只有最终 `ifconfig` 算数。我们此前**逐条判**，于是任何一条无害报错都会
   让整条 ADB 热点放弃 ⇒ 回落这台车上必然超时的 `LocalOnlyHotspot`。
   ⇒ `configure()` 的步骤改成带 `blocking` 标记：**只有"配置文件落到设备上"
   是阻断的**（hostapd 要从那个路径读配置），配地址 / `killall` / `ip rule` /
   `setprop persist.sys.usb.adb` / 部署 busybox **全部只记录不阻断**，
   判据交给收尾的 `CarAdbHotspotReadiness`。
   特别地 `setprop persist.sys.usb.adb on` 与 AP 网卡本身无关（它管的是 USB 口
   要不要出 adb），某些 ROM 上属性名还不同 —— 用一个跟开热点无关的属性
   否决整条链是没有道理的。

#### 3.8.2 续审：把同一把尺子量到链路**前段**（2026-09-29）

§3.8.1 修的是**配置阶段**判得太严。这一轮把同样的怀疑用到**前段**
（adb 通道：开通 ADB → 二进制 → 起 server → 自连 → 提权探测），逐条对照后
**只发现一处同类问题**，另有一处只是记录：

| 对照项 | 参考实现 | 我们（修前） | 结论 |
| --- | --- | --- | --- |
| `su` 的调用形式 | `su 0 <cmd>`（前缀字面量 `"su 0 "`） | `prefix = "su 0 "` | ✅ **逐字一致** |
| 7 条命令的内容 | 见 §2.6 | 见 §2.6 | ✅ 逐字一致（含 `ifconfig wlan0 192.168.175.1 up` 这条**不带** `ip addr add`） |
| 配地址主路径 | `ifconfig <if> <addr> up` | `ifconfig <if> <addr> up`（`ip addr add` 只是兜底） | ✅ 一致 |
| `adb root` | **零命中**（全表 grep `ro.debuggable` / `adb root` 都没有） | 也不用 | ✅ 一致（应急方案见 §4.1） |
| `adb devices` 的结论 | **不看**（直接拿 `-s 127.0.0.1` 往下跑） | ❌ **当闸门**：解析不到序列号就整条链放弃 | ⚠️ **同类过严，已修** |

**那处修的是什么**：`connect()` 返回后，设备在 adb 侧可能**还短暂处于 `offline`**
（握手未完成），这时 `devices` 读到离线 ⇒ 一次瞬时状态就把整条链掐断。
参考实现根本不看这个结论，我们把它当闸门就必须**给它一点时间**。
⇒ `connect()` 改成最多读 **4 次 × 500ms**（正常一次就中，不加快路径延迟），
并把"哪些行才算可用设备"的判据抽成纯函数 `CarAdbDeviceList.pickSerial`
（`:car:api`，10 项单测）。

> ⚠️ **这条判据不能放松成"`offline` 也算连上"**：我们之后执行的是
> `ifconfig` / `killall hostapd` / `ip rule add`，**打错设备比直接失败危险得多**。
> 所以是"重试"而不是"放宽"。

#### 3.8.3 配置文件逐字节核对（2026-09-29，从 `saveSoftAPConf` 的字节码读出）

§2.5 的两份配置**此前是从字符串表推的**，这一轮直接读 `OSNwifi.saveSoftAPConf` 的
指令序列（`dexdump -d`），把"拼接顺序"也一并确认了。**结论：§2.5 逐字正确**，
而且我们的生成顺序与它**完全一致**。

参考实现的拼接序列（按字节码顺序，`append(C)` 里那个 `#int 10` 就是 `'\n'`）：

| # | 追加的内容 | 字节数 |
| --- | --- | --- |
| 1 | `interface=wlan0\ndriver=nl80211 \nieee80211n=1\nieee80211ac=1\nauth_algs=1\nwpa=2\nwpa_key_mgmt=WPA-PSK\nrsn_pairwise=CCMP\n` | **116**（长度字节 `0x74`） |
| 2 | `ssid=` | — |
| 3 | `car` | — |
| 4 | `'\n'`（`const/16 #int 10`） | 1 |
| 5 | `wpa_passphrase=` | — |
| 6 | `12345678` | — |
| 7 | `"\n"` | 1 |
| 8 | `hw_mode=a\n` | **10**（`0x0a`） |
| 9 | `channel=36\n\n` | **12**（`0x0c`，**两个**换行） |
| 10 | → `toString()` → `FileOutputStream(File(filesDir,"softap.conf"))` | — |

`udhcpd.conf` 是**一条常量**直接写：
`start 192.168.175.2\nend 192.168.175.254\ninterface wlan0\nmax_leases 234\nopt router 192.168.175.1\n\n`
——长度常量 **97**（`0x61`）与字符串长度自洽，**没有 `lease_file` / `pidfile` / `opt dns`**。

**我们的实现（`writeLocalConfig`）对照**：

| 行 | 参考 | 我们 | 结论 |
| --- | --- | --- | --- |
| `interface=` | `wlan0` 写死 | 跟随选择结果 | 有意（参考的写死正是它换车就废的原因） |
| `driver=nl80211 ` | **带尾随空格** | **带尾随空格** | ✅ 逐字 |
| `ieee80211n=1` | 有 | 有 | ✅ |
| `ieee80211ac=1` | 有（5 GHz 配套） | **仅 5 GHz 时加** | 有意（2.4 GHz 下 hostapd 会拒绝） |
| `auth_algs=1` / `wpa=2` / `wpa_key_mgmt=WPA-PSK` / `rsn_pairwise=CCMP` | 有 | 有（OPEN 时省略后三项） | ✅ 顺序一致 |
| `ssid=` + 值 + `\n` | `ssid=car` | `ssid=<设置页的值>` | 有意（产品要求 `DBPlay`） |
| `wpa_passphrase=` + 值 + `\n` | `12345678` | 设置页的值 | 有意 |
| `hw_mode=<x>\n` | `hw_mode=a\n` | `hw_mode=g\n`（2.4 GHz） | ✅ **含 `\n`，与参考同构** |
| `channel=<n>\n\n` | `channel=36\n\n` | `channel=1\n\n` | ✅ **两个换行，与参考同构** |
| udhcpd `start` / `end` / `interface` / `opt router` | `192.168.175.x` 写死 | 动态选出的网段 | 有意 |
| udhcpd `max_leases` | `234` | **`253`**（`254-2+1`，即池的真实大小） | ⚠️ 有意偏离，见下 |
| udhcpd `lease_file` | **没有** | `lease_file /data/udhcpd.leases` | ⚠️ 有意偏离，见下 |
| udhcpd 结尾 | `\n\n` | `\n\n` | ✅ |

> **⚠️ `max_leases`：参考写 234，我们写 253。**
> 两者都只是"同时存在的租约数上限"，而实际只有 1~2 个客户端 ⇒ **功能上无差别**。
> 234 是个**没有来源的魔数**（池是 `.2~.254` = 253 个地址，对不上）；
> 我们的值由池推导，池变了它跟着变。**不改成 234** —— 抄一个无法解释的魔数
> 只会让以后的人以为它有意义。
>
> **⚠️ `lease_file`：参考没有，我们显式指到 `/data`。**
> busybox `udhcpd` 打不开租约文件时**会直接退出**，而它编译期的默认值是
> `/var/lib/misc/udhcpd.leases` —— Android 上这个目录不存在。
> 参考实现能跑通说明**它那份 busybox 的默认值恰好可用**（或编译时去掉了该特性），
> 那是它的运气，不是可复制的做法。我们显式给一个 root 可写的路径，是**必要加固**。
> 它是合法的 udhcpd 配置键，且 udhcpd 逐行解析 ⇒ 顺序（放在 `opt router` 之后）无影响。
>
> 这两处偏离都**不影响 hostapd/udhcpd 能否起来**，属于"参数选择"而非"方案差异"。

#### 3.8.4 第三处"自造判据比参考更严"：`hostapd` 路径探测（2026-09-29）

§3.8.1 修的是**配置阶段**逐条判退出码，§3.8.2 修的是 `connect()` 只读一次 `devices`。
这一轮在**定位 hostapd** 那一步又找到同一个模式的第三例，而且**后果最重**。

| 项 | 参考实现 | 我们（修前） |
| --- | --- | --- |
| 怎么找 hostapd | **不找**，直接 `su 0 /vendor/bin/hw/hostapd <conf>` | 逐个 `test -x` 探测，**不带提权前缀** |
| 探不到时 | —（不存在这个问题） | ❌ `return fail("车机上找不到可用的 hostapd")` **放弃整条链** |

**两个独立的隐患叠在一起**：

1. **探测没带提权前缀。** `/vendor/bin/hw/` 下的二进制在部分 ROM 上是
   `0700 root:root`，那时以 `shell` uid 跑 `test -x` **看不到它** ⇒ 把"有 hostapd"
   误判成"没有"。而参考实现是以 root 身份执行的。
2. **探不到就放弃整条链。** 一个错误的"否"会让我们彻底放弃自建热点、回落这台车上
   必然超时的 `LocalOnlyHotspot`。

**修法（两处都改）**：

1. `detectHostapdPath(prefix)` 改成带提权前缀探测：
   `su 0 /system/bin/sh -c 'for f in …; do …; done; true'`。
   ⚠️ **不能写成 `su 0 for f in …`** —— `su 0 <cmd>` 把后面的参数当**一个命令**
   执行，`for` 不是命令名，只会得到 `for: not found`；必须用 `sh -c '…'` 把复合语句
   交给**内层** shell。这两条（引号 + `su` 的参数语义）抽成纯函数
   `CarAdbHotspotCommands.hostapdProbe`，7 项单测钉死，其中一条是**反向断言：
   命令里不许出现 `su 0 for`**。
2. **探不到不再致命**：退回参考实现的位置（候选表第一项就是它）继续试，
   **真正的判据是 hostapd 能不能启动**。这一步记 `ok = true`（语义是"没挡住流程"），
   detail 里写清"一个都没探到，退回参考位置"。

> 这是同一个模式在一条链上的**第三例**。前两例：`configure()` 逐条判退出码、
> `connect()` 只读一次 `devices`。**规律很清楚**：
> 我们为了让日志更清楚而加的判据，只要**比参考实现更严**，就会把无害情况判成致命错误。
> 新增任何判据前先问一句：**参考实现会不会因为这个放弃？**
>
> 顺带说明为什么 `ifconfig` 校验那一步**故意不带**前缀：参考实现自己那条
> `/system/bin/ifconfig wlan0` **也没有** `su 0`（§3.8 已核对），
> 且它正是参考实现唯一真正的成功判据。带上前缀反而会偏离参考。

#### 实车环境（从诊断包 `system_property.txt` 读到，不用猜）

| 属性 | 值 | 含义 |
| --- | --- | --- |
| `ro.build.type` | `userdebug` | 可 root 的构建 |
| `ro.debuggable` | `1` | **允许 `adb root`**（但参考实现不用它，见 §4.1） |
| `ro.secure` | `1` | 仅表示 adbd **默认**降权；⚠️ 但下面那条 `service.adb.root=1` 把它盖过了 |
| `service.adb.root` | `1` | ✅ **adbd 直接以 root 跑** ⇒ `adb shell` 就是 `uid=0(root)`（2026-09-30 实车验证），**不需要 `su 0`** |
| `ro.boot.selinux` | `permissive` | SELinux 不拦 |
| `ro.adb.secure` | **不存在** | ⇒ adbd **不要求授权**，随包 adb `connect` 不会卡在 `unauthorized` |
| `service.adb.tcp.port` | `5555` | TCP ADB 已经开着 |
| `init.svc.adbd` | `running` | adbd 在跑 |
| `persist.sys.usb.config` | `adb` | USB 也是 adb 模式 |
| 车机原生热点网卡 | `eth0.3` | **不是 `wlan*`** —— 探测到的这张不能拿来当自建 AP |

> ⚠️ 最后一行是重要提醒：车机自己的 AP 跑在 `eth0.3`（以太网 VLAN）上，
> 说明这台车机的 Wi-Fi 是被厂商 daemon 接管、以 VLAN 形式暴露的。
> 自建热点**必须**用真正的无线网卡（`wlan*`），不能跟着探测结果走 `eth0.3`
> ——`hostapd` 驱动不了 VLAN。规划器里"探测到的网卡只在没在跑热点时才用"
> 这条逻辑因此不能放松。

---

## 4. 已知未验证项（需要上车实测）

| # | 项 | 为什么不确定 |
| --- | --- | --- |
| 1 | 目标车机 Android 版本 | ✅ **已确认 Android 9（sdk 28）**（2026-09-29 诊断包）。`targetSdk >= 29` 的 `app_data_file` 执行禁令在**车机上**不适用，但测试机（Android 12/14）适用 ⇒ `jniLibs` 方案仍必需 |
| 2 | 开 ADB 的手段：`SystemProperties.set` 是否被 SELinux 拦 | ✅ **可行性已旁证**（2026-10-06）：参考 APK 把 `FxBridge` 打包在自己 dex 内（⇒ 它不是固件类），且该 APK 只有 `INTERNET` 权限、无 `sharedUserId`，在**同一台 OneOS 车机上**成功 `ctl.start adbd` ⇒ 普通应用写系统属性这条路是通的。⏳ **待实车验证**：本车机上 `setProperties` 是否真生效、有无 `avc: denied`。见 §2.3 |
| 3 | adb shell 的 uid 与 `su 0` 是否可用 | ✅ **已验证（2026-09-30）**：`adb shell` **本身就是 root**（`[5/1] uid=0(root)`，因 `service.adb.root=1`）⇒ `su 0` **不是硬前提**，仅作兜底。参考实现的 `su 0 ` 调用形式已由字节码核对，**与我们逐字一致**（见 §3.8.2） |
| 4 | AP 网卡名 | ✅ **已定策略**（2026-09-29）：优先用参考实现验证过的 `wlan0`（存在且不是上行时），不存在才自动探测。⚠️ 车机原生热点在 `eth0.3`（以太网 VLAN），**不能**拿它当自建 AP —— 见 §3.8 末 |
| 5 | `/vendor/bin/hw/hostapd` 是否存在 | Ecarx 车机上有；否则需随包携带 hostapd（要另找可信二进制） |
| 6 | `armeabi-v7a` 是否在 ABI 列表里 | ✅ **已在**（`abilist32=armeabi-v7a,armeabi`） |
| 7 | **车机的首选 ABI 是不是 32 位 ARM** | ❌ **不是** —— `ro.product.cpu.abi=arm64-v8a`。已用「镜像 ABI」解决（同一份 32 位 ELF 同时放进 `jniLibs/arm64-v8a/` 与 `armeabi-v7a/`），见 §3.2 |
| 8 | `adb -P <port> start-server` / `connect 127.0.0.1` 在**车机上**是否通 | 测试机（小米 Android 12）上能跑通；车机 `adbd` 已在 `5555` 监听且不要求授权（§3.8），**理论上通，但未在车机上实测**。⚠️ 已知风险：`connect` 返回后设备可能**瞬时**处于 `offline`，我们靠 `devices` 解析序列号 ⇒ 已加重试（4 × 500ms），见 §3.8.2 |
| 9 | `useLegacyPackaging` 打开后两个 `.so` 是否真被解压成可执行文件 | **已在测试机上核实**：`lib/arm/` 下 `-rwxr-xr-x`，且 `libdbplayadb.so version` 真能跑出 `1.0.41` |
| 10 | 车机 `adbd` 是否需要授权（`ro.adb.secure`） | ✅ **不需要** —— 该属性在车机上**不存在**（`adbd` 默认不鉴权），且 `ro.debuggable=1`、`ro.boot.selinux=permissive`。所以不会卡在 `unauthorized` |
| 11 | **AP 网卡是否支持 5 GHz** | ✅ **已确认不支持**（用户 2026-09-29 反馈：车机射频只有 2.4 GHz）。自建热点固定 2.4 GHz（`hw_mode=g` + `1`/`6`/`11`），由单测钉死。⚠️ **参考实现的 `hw_mode=a` + `channel=36` 在这台车上必然失败 —— "按参考实现修复"不能连频段一起照抄** |
| 12 | `ip rule` / `ip addr` 的**残留**会不会挡住下一次拉起 | ⚠️ **会**（参考实现因为不看退出码所以无感）。已修：`del` 再 `add` + 把 `File exists` 判为无害，见 §3.8 |
| 13 | **配置阶段逐条判退出码会不会误伤** | ⚠️ **会**（参考实现 7 条 `su 0` 的退出码**一律不看**）。已修：只有"配置文件落到设备上"阻断，其余只记录，见 §3.8.1 第 4 条 |
| 14 | **hostapd 路径探测不到会不会误判成"没有 hostapd"** | ⚠️ **会**（第三例"自造判据比参考更严"）。参考实现**根本不探测**，直接 `su 0 /vendor/bin/hw/hostapd <conf>`；`/vendor/bin/hw/` 下的二进制在部分 ROM 上是 `0700 root:root`，以 `shell` uid 跑 `test -x` **看不到它**。已修：探测**带提权前缀**（`su 0 /system/bin/sh -c '<脚本>'`，注意不能写 `su 0 for …`），且**探不到不再阻断** —— 退回参考实现的位置继续试，让真正的启动去报错。见 §3.8.4 |

> **已经离线验证过的部分**（不需要车机）：
> - 两个二进制被解压成 `0755` 的真实文件（`lib/arm/`）；
> - `libdbplayadb.so version` → `Android Debug Bridge version 1.0.41`；
> - busybox 改名部署后 `udhcpd --help` 正常。
>
> **只能上车验证**：`su 0` 提权、`/vendor/bin/hw/hostapd` 存在、AP 网卡名、
> 以及车机的首选 ABI。

### 4.1 应急方案：如果车机上**没有** `su`（已备好，**未实现**）

`ro.debuggable=1` 意味着 **`adb root` 被允许**（它把 `adbd` 重启成 root）。
这是一条**独立于 `su` 的提权路径**，而本车机正好满足前提：

```
ro.debuggable=1  ⇒  adb -P 5038 root  ⇒  adbd 以 root 重启  ⇒  裸命令即 root
```

**为什么现在不做**：

1. 参考实现**完全不用它** —— 全表 grep `ro.debuggable` / `adb root` **零命中**，
   它只靠 `su 0 `。用户要求"按参考 APK 的可行方案修，不要另起炉灶"；
2. 既然参考实现在这台车上能成，`su` 就应当是存在的（§4 第 3 项）；
3. **它有设备侧副作用**：`adb root` 会让车机的 `adbd` 保持 root 直到重启，
   相当于悄悄放宽了用户设备的 ADB 权限姿态 —— 这个决定该由用户拍板。

**什么时候启用**：车机日志出现
`第 5 步「提权探测（adb shell → root）」失败：既不是 root，也没有可用的 su` 时。
落地要点：`adb root` 会重启 `adbd` ⇒ 必须**重新 `connect` 并重解析序列号**，
且要等 `init.svc.adbd` 回到 `running` 再往下走（参考实现里那个"复检"就是干这个的）。

---

## 4.2 🔴 「开机自启」第 21 步为什么一直 FAIL（2026-10-07 定案）

### 现象

车友实测（`deviceId=c5b5968947f4`，与我车同型 CS11 / Android 9 / userdebug）：
整机重启后热点不回来。诊断包里 step 17（步号 17，流水线内为第 21 步）**每次都 FAIL**：

```
adb hotspot step 17 FAIL 安装开机自启服务（init 服务落 /system）｜退出码 1：
⚠️ /system 无法挂成 rw（可能有 dm-verity 保护），已跳过安装、未修改任何系统文件。
原始输出： SYSTEM_NOT_RW
```

### 根因：判据正则**永久失配**，与 dm-verity 无关（我们自己的 bug）

`CarAdbHotspotBootInstaller` 里两处（install / probe）判据都是：

```sh
mount -o remount,rw /system 2>/dev/null
if mount | grep -q " /system .* rw,"; then SYS_RW=1; fi
```

这个正则要求 `/system` 与 `rw,` **之间只有空白**。但真实 `mount` 输出是：

```
/dev/block/dm-3 on /system type ext4 (rw,seclabel,relatime,data=ordered)
                               ^^^^^ 中间是 " type ext4 ("，不是空白
```

⇒ **即使 `/system` 真的 remount 成功了，这个 grep 也永远不命中** ⇒ 永远报 `SYSTEM_NOT_RW`。
只有老式 `/proc/mounts` 格式（`… /system ext4 rw,…`）才碰巧命中，
所以**这个 bug 在开发机上完全不显形**。

**⇒ 自 2026-10-06 这个判据加进去起，「开机自启服务」从来没能装上过一次。**

那句 "可能有 dm-verity 保护" 是失败分支里的**猜测措辞**，被当成事实读。
佐证：车友车 `system_property.txt` 里 **`verity` / `avb` / `vbmeta` / `slot` 属性一个都没有**
（真 dm-verity 设备通常有 `ro.boot.veritymode`）。

### 修法（`8b990e9`）

判据改成**实测写入**，与 ROM 的 mount 输出格式彻底解耦：

```sh
mount -o remount,rw /system 2>/dev/null
SYS_RW=0
if touch /system/.dbplay-rwtest 2>/dev/null; then SYS_RW=1; rm -f /system/.dbplay-rwtest; fi
if [ $SYS_RW -ne 1 ]; then echo "MOUNT_LINE: $(mount | grep " /system " | head -1)"; echo SYSTEM_NOT_RW; exit 3; fi
```

失败分支新增 `MOUNT_LINE:` —— 下次现场在诊断包 `logcat_app.txt` 里
`grep MOUNT_LINE` 就能看到 `/system` 的真实挂载行，不必再猜。

### ⚠️ 仍未验证（上车第一件事）

**车友车（以及我车）的 `/system` 到底能不能写，目前没有证据** ——
诊断包里没有 `MOUNT_LINE`（那是本次才加的）。所以这次修的是"**判据误判**"本身；
修完至少能拿到真实答案。**必须上车实测才能宣布"开机自启已修好"**：

1. 重建热点（走完 21 步），确认 step 17 是 `OK 已安装` 而不是 `FAIL`；
2. `adb shell ls -l /system/bin/dbplay-hotspot.sh /system/etc/init/dbplay-hotspot.rc`；
3. `getprop persist.dbplay.hotspot.boot` 应为 `1`；
4. **整机重启**，确认热点自动回来；`cat /data/local/tmp/dbplay-hotspot-boot.log` 看脚本执行记录。

若 `MOUNT_LINE` 显示真的是 `ro`（如 `… type ext4 (ro,…)`），那才是真只读，
此时才需要考虑 §4.1 之外的别的自启载体（如 `BOOT_COMPLETED`——车友车已能收广播）。

---

## 5. 首次真机验证结果（2026-09-29，DBPlay 0.0.16）

测试机：小米 `2304FPN6DC`，Android 12（sdk 32），**不是车机**，`primaryCpuAbi=armeabi-v7a`。

### 5.1 走通的部分（1~5 步）

应用自身进程里的日志（`XCExt.session`）：

```
I  adb hotspot CHECKING_BINARIES: 正在检查随包二进制…
I  adb hotspot PROBING_INTERFACE: 正在探测 AP 网卡…
I  adb hotspot ENABLING_ADB:      正在开通车机 ADB…
I  adb hotspot CONNECTING_ADB:    正在启动 adb 服务…
W  ADB hotspot failed, falling back to LocalOnlyHotspot:
     第 6 步「提权探测（adb shell → root）」失败：既不是 root，也没有可用的 su。
I  hotspot plan: 未检测到车机热点，改用 ADB 独立热点「DBPlay」（192.168.175.1）
```

⇒ **第 1~5 步全部通过**，其中最有价值的两条：

1. **第 1 步通过** = 随包二进制在**应用自己的 uid** 下被找到且可执行。
   这是 `jniLibs` 方案成立与否的唯一判据，现在成立了。
2. **第 5 步通过** = 自建 adb server（5038）+ `connect 127.0.0.1` 成功。
   能走到第 6 步就说明前面全过了。

### 5.2 停下的部分（第 6 步，预期内）

`adb shell` 既不是 root，也没有 `su` —— 测试机是零售机，本来就不该有。
**第 6 步之后的所有步骤（写配置 / hostapd / udhcpd）在测试机上无法验证**，
只能上车。

### 5.3 顺带确认的回落行为

第 6 步失败 → 自动回落 `LOCAL_ONLY_HOTSPOT`，且失败原因（含步号与原始结论）
原样进了诊断日志与设置页文案：

```
W  xcertplay-usb: Could not establish LOCAL_ONLY_HOTSPOT hotspot: LocalOnlyHotspot failed: generic error
```

（测试机的 LOH 也起不来，那是它自己的问题，与本功能无关。）

### 5.4 测试机环境的一个坑

这台"设备"是**云手机**，`adb devices` 里同时列出 `emulator-5554`。
后果有两个，都值得记住：

- **必须优先选 loopback 序列号**（已修，见 `AdbShellRunner.parseSerial`）；
- **UI 自动化在这台机器上不可靠**：`uiautomator dump` 有时返回的是云手机
  宿主 App 的界面而不是 DBPlay。截图验证可以，点按导航不要信。

---

## 6. ADB 探测车机原生热点（**2026-10-05 起已停用**，仅自检/开发者页保留）

> ⚠️ **本章已不在正常连接路径上**（见文首「热点决策顺序」）。
> `CarHotspotResolver.resolve()` 不再调用本章的探测链，改为一律走 §2/§3 自建。
> 代码仍在（`CarNativeHotspotProbe` / `LocalSoftApReader` / `resolveLegacyProbeAndReuse`），
> 由开发者页的自检入口使用。
> **不要**照本章把 `resolve()` 改回探测——那会让每次连接多等一次探测（实车 5~13 秒）。
>
> 以下为历史设计说明，保留供自检代码参考。

> 背景：早期版本把参考实现的 `192.168.175.1` / `wlan0` / 信道 36 **当成常量写死**，
> 换一台车就废。探测方案的思路是**先问车机自己**——它本来就在跑一张热点的话，
> 直接把那张热点交给上游复用，比我们另起一张更稳（不抢射频、不抢网段、不动系统配置）。

### 6.1 为什么"探测"当初被认为比"自建"更该当首选

| 维度 | 复用原生热点 | 自建热点（§3） |
|------|--------------|----------------|
| 射频 | 车机已在用，无需重新调信道/功率 | 要自己选信道，可能与车机蓝牙/热点干扰 |
| 网段 | 车机自己选的，与车机路由天然一致 | 要避开已有网段，撞上会留 `ip rule` 残留 |
| 权限 | **只要 shell uid**（`dumpsys` 有 `DUMP` 权限即可） | **必须 root**（`ifconfig` / `hostapd` / 写 `/data`） |
| 风险 | 只读，失败也无副作用 | 要写系统属性、改网卡、起守护进程 |
| 适用面 | 车机自带热点开关的车型 | 车机没有热点功能、或热点不可用的车型 |

关键差异是**权限**：探测只需要 `shell`，自建需要 `root`。很多车机没有 `su`，
于是"没有 su 就什么都做不了"——而现在这类车机恰恰能用上首选方案。

### 6.2 探测命令清单（16 条，全部只读）

按执行顺序。带 🔒 的需要 root；没有 root 时**跳过并在结果里注明"需要 root"**，
不会中断整轮探测。

| # | 标题 | 命令 | 取什么 |
|---|------|------|--------|
| 1 | 系统属性 | `getprop ro.product.cpu.abilist; …abi; …version.release; …model; service.adb.tcp.port; init.svc.adbd; net.dns1; net.dns2` | ABI、ADB 是否就绪、DNS |
| 2 | 网卡与地址 | `/system/bin/ip addr` | AP 网卡名、IPv4、前缀长度 |
| 3 | 路由表 | `/system/bin/ip route show table all` | 默认路由网卡（= 上行）、网段 |
| 4 | 策略路由 | `/system/bin/ip rule show` | 是否已有残留规则 |
| 5 | Wi-Fi 服务转储 | `dumpsys wifi \| grep -i -E '<WIFI_KEYWORDS>' \| head -n 400` | `SoftApConfiguration{}`（SSID / 信道 / 密码密文） |
| 6 | 网络共享转储 | `dumpsys tethering \| grep …` | `mDhcpRange`（DHCP 池） |
| 7 | 连接服务转储 | `dumpsys connectivity \| grep …` | DNS、接口属性 |
| 8 | 无线网卡详情 | `iw dev` | 信道、频段 |
| 9 | 相关进程 | `ps -A \| grep -i -E 'hostapd\|udhcpd\|dnsmasq\|wpa_supplicant\|adbd'` | 谁在跑 |
| 10 🔒 | 运行中热点配置 | `cat /data/{vendor/wifi,misc/wifi}/{,wpa/}hostapd.conf` 等 6 个路径 | **明文密码**（最可靠来源） |
| 11 🔒 | 持久化热点配置 | `cat …/WifiConfigStore.xml`（3 个路径） | SSID 明文、密码**密文** |
| 12 🔒 | 旧式热点配置 | `cat …/softap.conf`（老式 ROM） | 明文 SSID/密码 |
| 13 🔒 | DHCP 池与租约 | `cat …/dnsmasq.{conf,leases}` | DHCP 池、已分配租约 |
| 14 | 监听端口 | `netstat -tlnp \| grep -E ':(67\|5555\|5038)'` | DHCP 67、adb 5555 是否在听 |
| 15 🔒 | hostapd 真正在用的配置 | `for p in $(pidof hostapd); do tr '\000' ' ' < /proc/$p/cmdline; done` + `ls -l` 配置目录 | 运行中 hostapd 的**启动参数**（指向哪份配置）+ 配置目录 mtime |
| 16 🔒 | 运行中 hostapd 实际读的配置 | `cat /data/softap.conf /vendor/etc/softap.conf /data/misc/wifi/Tcamsoftap.conf` | 那两个"**有 hostapd 在读**"的配置内容（**只记录、不喂 parse**，见 §3.1.1 第 6 条） |

⚠️ 15/16 两条是 2026-09-30 实车后补的，**刻意排在最后**：编号是别人引用过的接口
（记忆与诊断包按 `[N]` 指位），插在中间会把已有编号整体挪位。

`dumpsys` 三条（5/6/7）各带 `fallback`：`grep` 出来的结果**为空、为 `not found`、
或命令非 0 退出**时，退回到不带管道的原命令重跑一次——因为部分车机的 `toybox grep`
对 `-E` / `-i` 组合支持不全，过滤反而把内容滤没了。

`cat` 类用 `catMany(paths)` 一次跑完，每个文件前打 `=== <路径> ===` 分隔，
读不到就写 `(读取失败)`——**不因为一个路径不存在就放弃其余路径**。

### 6.3 输出怎么分槽（不要用标题当键）

原始输出按**用途**存进 15 个槽位（`properties` / `ipAddr` / `ipRoute` / `ipRule` /
`wifi` / `tethering` / `connectivity` / `iwDev` / `processes` / `hostapdConf` /
`wifiStore` / `softapConf` / `dnsmasq` / `netstat` / `hostapdRuntime`）。

⚠️ 第 16 条（运行中 hostapd 实际读的配置）**刻意没有槽位**（`slot = { _, _ -> }`）：
它读到的是"网卡当前在用的运行配置"，而 `info.ssid` 必须保持"车机**存储**配置"的语义
（上游 `ManualHotspotManager` 拿它校验并最终发进 `0x5703`）。混进去会让发给 iPhone 的
名字跟着变。原始文本已进 `rawLog` 与 logcat，人眼可接手（§3.1.2）。

⚠️ **槽位在代码里是字段名，不是标题字符串**。曾经想过用标题当 key（`Map<String, String>`），
放弃了：标题是给人看的，改一个字就会静默失配，而失配的后果是"某条命令的输出被丢掉、
结论里少一个字段"，不报错、不崩溃，只在真机上表现为"这个字段怎么老读不到"。
字段名有编译器兜底。

### 6.4 解析：ADB 优先，本地反射补缺

```
probe()
 ├─ AdbShellSession.ensure()          ← 拿 shell（见 §6.5）
 ├─ 逐条跑 specs()                     ← 记录 entries / rawLog / logcat
 ├─ parse(raw, ADB_SHELL)             ← 解析出 CarNativeHotspotInfo
 ├─ LocalSoftApReader.read()          ← 本进程反射读一次（兜底）
 └─ merge(adb, local)                 ← ADB 有值的字段用 ADB，其余用本地
```

**为什么不干脆只用 ADB**：ADB 不通（车机没开 ADB、selinux 拒绝）时，
本地反射至少能给出 SSID 与开关状态。`source` 字段如实标注结论来自哪一边，
界面也分开显示（"来源：ADB" / "来源：本地反射"）。

解析里的几个关键判据：

- **AP 网卡**：优先 `dumpsys wifi` 里的 `apInterfaceName` / `mApInterfaceName` /
  `SoftApInterfaceName`（**只认这三个名字**——`dumpsys wifi` 里 STA 与 p2p 侧
  到处是泛化的 `interfaceName=`，拿错会把 STA 当 AP）；退 `hostapd.conf` 的
  `interface=`；再退"有 IPv4 且**不是默认路由网卡**的那张"。
  ⚠️ **判据是"是不是默认路由网卡"，不是名字**。老代码写的是"`wlan*` 且 `!= wlan0`"，
  **是错的**——部分车机的 AP 网卡就叫 `wlan0`。
- **密码**：`hostapd.conf` 的 `wpa_passphrase`（hostapd 要明文算 PMK，所以必是明文）
  > `softap.conf` 的 `password` > `WifiConfigStore.xml` 的 `<psk>`。
  后者在 Android 10+ 是密文，用 `looksEncrypted()` 识别（长度 > 63，或 > 24 且以 `=` 结尾）。
  **识别为密文时如实报 `passphrase = null`，绝不假装读到了。**
- **DHCP 池**：`dumpsys tethering` 的 `mDhcpRange: a-b` 或 `dnsmasq` 的 `dhcp-range=a,b`。
- **`detected`**：只表达"**是否找到一张正在运行的热点**"，与字段完整度无关。
  字段几乎全是可空的，**读不到就留 null，绝不用默认值填坑**——填了坑，
  日志就会把"没读到"伪装成"读到了 `192.168.43.1`"，排障反而更慢。

### 6.5 与自建共用一把 adb shell（`AdbShellSession`）

`AdbShellRunner.killServer()` **不幂等**：它 kill 的是**整个** adb server 进程。
如果探测与自建各持一个 runner，一条链路收尾就会把另一条正在用的 server 踢掉，
表现为"热点刚起来就断"或"探测到一半 adb 掉了"。

所以两条链路共用 `CarAppServices` 里的**同一个** `AdbShellSession` 实例：

```kotlin
private val adbSession = AdbShellSession(appContext)   // ← 单例，不要 new 第二个
private val adbHotspotManager = CarAdbHotspotManager(appContext, adbSession)
private val nativeHotspotProbe = CarNativeHotspotProbe(appContext, adbSession)
```

`AdbShellSession` 的三件事：

1. **缓存**：`ensure(force)` 双检锁 + 缓存，探测与自建不重复握手；
2. **`Access` 把两件事分开**：`shellOk`（**能否跑只读命令**）与 `rooted`
   （`prefix != null`，即有没有 `su`）。
   ⚠️ **不能合并成一个布尔**。探测只需要 shell uid（`dumpsys` 有 `DUMP` 权限就够），
   自建才需要 root。合并的后果是"没有 su 就连探测都不做"——而那类车机
   恰恰最需要把探测结果打出来看看到底有什么。
3. **`peek()`**：会话收尾路径用。`tearDown()` 若调 `ensure()`，
   会为了"拆"而**重建**一个 adb server，荒谬。`peek()` 只看缓存，不触发获取。

### 6.6 探测结果怎么被用掉

```
开发者页「探测车机原生热点（ADB）」按钮
   └─ CarAppController.runNativeHotspotProbe()
        └─ CarNativeHotspotHost.requestProbe { refreshModel() }   ← 非阻塞，内部开 worker

会话启动（CarPlaySessionBridge.buildSession()）
   ├─ probeNativeHotspot()   ← 先查 5 分钟缓存，未命中才真跑
   └─ CarHotspotResolver.resolve(context, settings, nativeInfo)
        ├─ info.reusable == true  → reuse(info)      ← 第一优先级：复用
        └─ 否则                    → fallback(...)    ← 第二优先级：自建 / LOH
```

`reusable` 的判据是 `detected && !ssid.isNullOrEmpty()`——**必须有 SSID**，
因为上游 `WirelessHotspotMode.MANUAL` 是靠 SSID 去关联的。

⚠️ **缓存时限有两档**，别改混：

| 用途 | 时限 | 常量 |
|------|------|------|
| 会话启动（避免每次建栈都重跑几秒） | 5 分钟 | `CarPlaySessionBridge.NATIVE_PROBE_CACHE_MILLIS` |
| 设置页提示文案（`hotspotBriefing`） | 2 分钟 | `CarAppServices.BRIEFING_CACHE_MILLIS` |

### 6.7 怎么拿到日志（给车机侧回传用）

三条路，任选：

1. **开发者页直接看**（推荐，不用连电脑）：设置 → 关于 → 版本号连点 7 次 →
   开发者模式 → 「车机原生热点探测」区块 → 点「探测车机原生热点（ADB）」→
   下方逐条列出**命令本身 + 原始输出**。每条在界面上裁剪到 4000 字符并**标注被裁**
   （`…（本条已裁剪到 4000 字符，完整内容见原始日志）`）。
2. **logcat**：标签 `XCExt.hotspot.probe`。
   ```
   adb logcat -s XCExt.hotspot.probe
   ```
   每条按 `[序号] 标题  ← 命令` 打一行头，正文按 3000 字符分块
   （`[序号/块号] …⟶第 N 块`）——因为 **logcat 单行上限约 4000 字符**，
   不分块会被截断。
3. **整段复制**：`CarNativeHotspotProbeState.rawLog` 保存**未裁剪**的完整原文
   （上限 300 000 字符），供"一次性上报"。

**回传时请一并带上**：设备型号、Android 版本、`getprop ro.product.model`，
以及第 1 条命令的输出（ABI 与 ADB 状态）。

### 6.8 已知的、要在车机上验证的点

- `dumpsys wifi` 的 `SoftApConfiguration{}` 在不同 Android 版本上字段名不同
  （`mSsid` / `Ssid`、`mChannel` / `channel`），当前按"两种都试"处理，需实测确认覆盖；
- 部分车机把 SoftAP 配置放在厂商私有 service（`dumpsys <vendor>.wifi`），
  当前未覆盖——**如果第 5 条命令的输出里找不到 `SoftAp` 字样，就是这种情况**；
- `iw` 在部分 ROM 上不存在（toybox 没编进去），第 8 条会失败，属正常；
- 明文密码（第 10/12 条）需要 root，多数车机读不到——**读不到不影响复用**，
  因为上游 attach 只需要 SSID（密码由 iPhone 侧输入，或车机热点本就无密码）。

## 7. 「永久开启 ADB（5556）」的状态判据与端口复用（2026-10-16 定案）

> 本章回答一个问题：**按下「设置 → 连接 → 开启永久 ADB」之后，凭什么说它成了/没成？**
> 结论是：**只看能不能连上 + 能不能跑命令**；属性读回、adbd 服务状态、脚本退出码
> 都只是"为什么"的解释，不是"成不成"的判据。

### 7.1 报障现场（用户提供 + 本仓日志）

| 证据 | 现场值 | 说明 |
|---|---|---|
| 运行端口 / 持久端口 / 厂商持久端口 | 都是 `5556` | 三条都写对了 |
| `init.svc.adbd` | `stopping` | `ctl.stop`+`ctl.start`（或 `adb root`）之后的**中间态** |
| ADB Shell 验证 | `退出码 127：/system/bin/sh: 5556: not found` | 端口号落到了**命令位**，被 shell 当成程序名 |
| 界面结论 | 「系统属性读回验证失败」 | ❌ 与三条读回值自相矛盾 → **假失败** |

本仓 `日志/1.1.11/<ts>/…/system/wireless_snapshot.txt` 独立佐证同一台车
（`deviceId=67b3c24af6b5`）当时是**健康**的：
`service.adb.tcp.port=[5556]`、`persist.adb.tcp.port=[5556]`、`init.svc.adbd=[running]`、
`service.adb.root=[1]`。⇒ 问题在**判据与文案**，不在"能不能开"。

### 7.2 四个根因

1. **判据选错**：`switchToDedicatedPort` 把"一条大脚本的进程退出码"当闸门
   （`if (!wrote.ok || …)`）。`sh` 里任何一条子命令 `not found` 都会让整条脚本非零退出，
   于是"读回值全对"也被判失败。
2. **端口进了命令位**：端口号是**裸值拼进脚本正文**的（含 `$()` 命令替换、
   `if…then…fi`、`\"` 转义）。拼接/引号错一处，它就从"参数"变成"要执行的程序"——
   这正是 127 的形态。
3. **读到中间态就下结论**：`ctl.stop adbd` 之后 `init.svc.adbd` **必然是**
   `stopping`/`restarting`。旧实现写命令后**立刻读一次**，撞上中间态就判"adbd 没起来"。
4. **一进来就换口**：旧 `initializeDedicatedPort()` 无条件 `ctl.stop adbd`+`ctl.start adbd`，
   把一条**本来可用**的通道掐断重开；顺带制造了第 3 条的中间态。

### 7.3 新设计（三条独立结论）

```
① 当前可用   ← adb connect 127.0.0.1:5556 + shell 验活通过      ← 唯一权威判据
② 配置对齐   ← service.adb.tcp.port 读回 == 5556              ← "adbd 该听哪个口"
③ 重启后可用 ← persist.adb.tcp.port / persist.adb.tcpip 读回 == 5556
```

判据实现：`car/api/.../hotspot/AdbPortVerdict.kt`（**纯函数**，JVM 可测）。
状态映射：同文件的 `CarAdbChannelStatusPolicy`（**唯一**一处
「可用/持久性/是否初始化过 → `CarAdbChannelStatus`」的映射），界面按钮与状态行都读它。

| 现场 | 状态 | 界面 |
|---|---|---|
| 可用 + 持久已确认 | `READY` | 「5556 可用」，**开启按钮置灰** + 「永久 ADB 已开启（5556 端口已开启），无需重复操作。」 |
| 可用 + 持久未确认 | `PERSISTENCE_UNVERIFIED` | 「当前可用，持久性未确认」，按钮**保持可点**（再点就是去补持久化） |
| 不可用 | `UNAVAILABLE` / `NOT_INITIALIZED` | 如实说出原因**和下一步**，按钮可重试 |

### 7.4 端口复用：**先检测，能复用就不开**

`AdbShellSession.initializeDedicatedPort()` 的顺序（2026-10-16 重排）：

1. **只读实连** 5556（`acquire`：起本地 adb server + connect + shell 验活；
   **不写属性、不重启 adbd、不请求 adb root**）；
2. 通了 ⇒ **直接复用**（`reuseExistingLivePort`）：不换口、不重启 adbd；
   只在有 root 时 `alignPersistentPort` 把两条回填源对齐并读回（对当前连接零影响），
   没有 root 也**先只读读回**一次（`readPersistentPorts`）——持久口本来对就照样报"重启后可用"；
3. 没通 ⇒ 才走开启流程（写属性 + `ctl.stop/start adbd` + 提权 + 再验）。

### 7.5 命令形态：单命令，不再拼大脚本

| 动作 | 现在的写法 |
|---|---|
| 读属性 | `<prefix>/system/bin/getprop <key>`（一条命令） |
| 写属性 | `<prefix>/system/bin/setprop <key> <value>`（值只在参数位） |
| 换口后重启 adbd | `( sleep 1; setprop ctl.stop adbd; setprop ctl.start adbd ) &`（**脱离当前 shell**：stop 会杀掉挂在 adbd 上的我们自己，写在同一条命令里 `ctl.start` 根本没机会跑） |
| 等 adbd 起来 | 有界轮询 `init.svc.adbd`（8 × 250ms ≈ 2s）；读**成功但为空** = 该 ROM 没这条属性 ⇒ 立刻停；**命令本身失败**（重启期间连不上）⇒ 继续等 |

判断一律取**读回值 + 实连验活**；退出码进 `detail` 作附注。

### 7.6 与热点的关系（**不动热点功能**）

- 自建热点链路（`repairDedicatedPort` 冷却窗口、`CarAdbHotspotManager` 20 步）**未改语义**，
  只是它调用的 `switchToDedicatedPort` 判据变准了；
- 「旧版热点开机自启清理」是**独立事项**：失败只作为 `附注：…与 ADB 5556 通道无关`
  拼在结论之后，**不参与** `CarAdbChannelStatus` 判定，也不再读成"ADB 开失败了"；
- `确保 5556 已可用` 这条路径**不碰** adbd 之外任何热点资源，也不启动/停止热点。

### 7.7 上车仍需验证（未验证项）

- 换口路径的 `restartAdbdDetached` 在**本车**（Flyme/CS11）能否稳定把 adbd 拉回 5556
  （判定只看随后的重连验活，失败会如实报错且保留原端口）；
- 无 root 时 `readPersistentPorts` 的读回是否可读（读不到 = 未验证，不当作 5555/5556）；
- 复用路径在两台不同 ROM 上的状态文案是否与实际一致（`PERSISTENCE_UNVERIFIED` 应当
  只在"确实没写对持久口"时出现）。

