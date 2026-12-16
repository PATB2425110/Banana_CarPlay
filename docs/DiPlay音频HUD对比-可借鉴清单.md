# DiPlay(carlito12345) 音频/HUD 实现 vs DBPlay —— 对比与可借鉴清单

> 对照物：`github.com/carlito12345/DiPlay`（fork of `shihabal3amri/DiPlay`，GPL-3.0）
> 我方：`dbplay_078`（`com.dbtool.carplay`，同为 `shilapi/xcertplay` 血脉）
> 分析日期：2026-10-05
> ⚠️ 只记录思路与我们已有能力的差距，**不复制其代码**；我方实现一律自行重写。

---

## 一、总览：音频 / HUD 能力对照表

| 能力 | 它 (carlito DiPlay) | 我们 (DBPlay) | 差距 |
|---|---|---|---|
| **A2DP 抢声道守卫** | `GeelyBluetoothAudioGuard`（600 行级） | ✅ **已有** `EcarxBluetoothAudioGuard`（已照思路重写） | 无 |
| **软件 Opus 解码** | ✅ `SoftwareOpusDecoder`（Concentus 软解） | ❌ **无**（有依赖没用） | **有差距** |
| **音频输出设备选择** | ✅ `AudioOutputDevice` + `setPreferredDevice` | ❌ 无 | **有差距** |
| **导航声道探测/试听** | ✅ `AudioChannelPreview`（按 usage 试听 + 焦点） | ✅ `AudioChannelProbe`（21 流号正弦试听） | 打平 |
| **通话音轨释放后再恢复音乐** | ✅ 有（挂断后不需调 iPhone 音量） | ❌ 无 | **有差距** |
| **HUD 导航投射** | ✅ `GeelyHudProjection` + 转向卡 + 仪表盘 | ❌ 无（有"仪表盘"10 处但非 HUD） | **有差距** |
| **HUD 安全区域/几何** | ✅ `ClusterSafeArea*` 一套 | ❌ 无 | 有差距 |
| **画面解码器排序/协商** | ✅ `VideoDecoderSupport` 统一查询 | ⚠️ 部分（`VideoCodecConfigDiagnostics`） | 部分差距 |
| **多语言** | 6 语言（英阿俄乌西中） | 中文为主 | 视需要 |

---

## 二、重点差距 1：软件 Opus 解码（P0）

### 它做了什么
```kotlin
// 用 Concentus（纯 Java Opus 实现），不依赖系统 codec
internal class SoftwareOpusDecoder(sampleRate: Int, channels: Int) {
    private val decoder = OpusDecoder(sampleRate, channels)
    fun decode(packet: ByteArray): Int { ... }   // 解成 PCM
}
```
**解决的问题**：部分车机 ROM 的 Android codec 列表**不含 Opus**，导致 CarPlay 音频无声或回退到低质量。
**它已有的现成依赖**：`concentus = "1.0.0"`（`com.plasmoverse:concentus`）。

### 我们现状
- **依赖已经在 `gradle/libs.versions.toml` 里**（第 14/33 行，跟上游一起继承来的），
  但**代码里从未使用**（grep 全仓 0 处）。
- 意味着：车机缺 Opus codec 时，我们目前**没有软件兜底**。

### 建议
直接复用已有依赖，按同样思路自写一个软解器（约 40 行），在系统 codec 缺失时兜底。
**成本极低、收益明确**（治"某些车机 CarPlay 没声音"）。

---

## 三、重点差距 2：音频输出设备选择（P0/P1）

### 它做了什么
```kotlin
data class AudioOutputDevice(id, type, address, name) {
    fun resolve(manager): AudioDeviceInfo? {
        // 有地址 → 按 类型+地址 匹配；无地址 → 按 编号+类型+名称 匹配
        // （因为重启后设备编号会变，不能只认 id）
    }
}
// 播放时 AudioTrack.setPreferredDevice(device)
```
**关键洞察**（它写进注释的）：
> "Device IDs alone may change when the audio service restarts."
> preferred device 只是**请求**，最终路由由车机策略决定。

配套还做了：设置页**枚举当前输出设备 + 数值输入框 + 试听按钮**，用户自己试哪个是头枕。

### 我们现状
- 只有**流号(stream)探测**（`AudioChannelProbe` 21 个候选），**没有"物理输出设备"维度**。
- 没有 `setPreferredDevice` 调用。

### 建议
这是一条**互补**能力：流号 + 物理设备两个维度都让用户试，覆盖"流号通了但去了错的喇叭"的情况。

---

## 四、重点差距 3：通话挂断后音乐恢复（P1）

### 它做了什么（针对用户报告的真实问题）
> 用户报告：USB 连接下，**电话挂断后需要手动调整 iPhone 音量**才恢复声音。

它的修法：
- 原代码在 `AudioRenderer.close` 发出**异步** stop 后**立刻**恢复音频模式和焦点，
  但此时通话 AudioTrack **可能还没释放**；
- 改成**等**通话音轨释放 + 退出焦点协调器 + 麦克风关闭 + 全部通话流结束，
  **才**恢复原音频模式并重新申请音乐焦点；
- 使旧焦点回调失效；音乐音轨在**自己线程**里暂停后继续，**保留已缓冲 PCM**；
- 恢复失败**保留待恢复状态**，允许后续关闭路径再次尝试。

### 我们现状
我们的 `CarAudioFocusGuard` 有焦点守卫，但**没有**"等通话流真正结束再恢复"的编排。
**⚠️ 我们之前也收到过蓝牙/HFP 抢声道的现场日志**（d5ddb4312da1），方向相同。

### 建议
这条**很值得抄思路**——它治的是一个用户的真实抱怨，我们的 BT guard 只解了"抢"，没解"通话后恢复"。

---

## 五、重点差距 4：HUD 导航投射（P2，看你要不要）

### 它做了什么（一整套，约 10+ 文件）
| 文件 | 作用 |
|---|---|
| `GeelyHudProjection.kt` | 吉利 HUD 投射 |
| `ClusterTurnCardView.kt` | 转向卡（箭头/距离/路名） |
| `ClusterMapPresentation.kt` | 仪表盘地图呈现 |
| `ClusterSafeArea*.kt` | 安全区域（防被遮挡）几何 |
| `DiLink4ClusterDisplay` / `DiLink51*` | 比亚迪 DiLink 4/5.1 适配 |
| `NavigationWidget.kt` | 桌面导航小组件 |

**它自己的诚实标注**：HUD 功能**只在"已验证固件"上工作**，且需要 ADB 权限（原文："Core CarPlay does not require ADB; optional dashboard, battery, wheel-speed and parked-video features do"）。

### 我们现状
- **完全没有 HUD/仪表盘投射**（"仪表盘"10 处是别的意思）。
- 我们的能力边界目前是：热点 + ADB 自治 + 方控 + 声道。

### 建议
这是**最大的功能缺口**，但也是**最贵的**（需要实车固件验证 + ADB 权限链）。
按你的口径决定要不要做；**不建议盲目照搬**，因为它是 BYD DiLink 专用几何。

---

## 六、它值得学的"工程习惯"（非功能）

1. **诚实标注适用边界**：HUD 明写"仅已验证固件"、抢键明写"无法取消系统处理"。
2. **能力降级链清晰**：硬件解码器 → 兼容配置 → 软件路径，逐级回退并记录。
3. **每个改动都写"为什么"**：它 96 行的 `LOCAL-CHANGES` 记录，逐文件说明原因与合并注意事项。
4. **不预置猜测值**：导航声道明说"没有官方证据就不默认强制通道 14"（**和我们判断一致**）。
5. **诊断页门禁**：七击版本号 + 显式开发者启动，`exported=false`。

---

## 七、建议的落地优先级

| 优先级 | 项 | 成本 | 收益 | 我方做法 |
|---|---|---|---|---|
| **P0** | 软件 Opus 解码兜底 | 极低（依赖已有） | 治某些车机无声 | 自写约 40 行 |
| **P0** | 通话后音乐恢复编排 | 中 | 治真实用户抱怨 | 照思路重写焦点恢复时序 |
| **P1** | 物理输出设备选择 | 中 | 补流号之外的维度 | 枚举 + setPreferredDevice + 试听 |
| **P2** | HUD/仪表盘投射 | 高 | 大功能 | **先评估再定**，不建议照搬 BYD 几何 |

---

## 八、一句话结论

**音频侧**：我们缺 **软件 Opus 兜底**、**物理设备路由**、**通话后恢复** 三块，前两块成本极低且依赖已就位；
**HUD 侧**：它是完整一大块，我们没有——但那是 BYD 专用且需实车验证，建议先评估再决定。
