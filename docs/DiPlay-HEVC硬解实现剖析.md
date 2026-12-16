# DiPlay 的 HEVC 解码（「硬解」）实现剖析 —— 与 DBPlay 对照

> 对照物：`github.com/carlito12345/DiPlay`（fork of `shihabal3amri/DiPlay`，GPL-3.0）
> 我方：DBPlay（`com.dbtool.carplay`，同为 `shilapi/xcertplay` 血脉）
> 分析日期：2026-10-06 ｜ 本地快照：`_scratch/DiPlay-repo`（HEAD `8f53b27`，`--depth 1`）
> ⚠️ 只记录思路与我们已有能力的差距，**不复制其代码**；我方实现一律自行重写。

---

## 〇、先厘清「硬解」这个词在 DiPlay 里的准确含义

代码里**没有** "硬解" 这个词，它对应的是两件事，**必须分开看**：

| 词 | DiPlay 里的实体 | 方向 |
|---|---|---|
| **HEVC 硬解** | 开关「高效视频」（`efficient_video`）**开**时走 HEVC，且 `HEVC 软件解码器` **关** | 用 GPU/DSP 解 H.265 |
| **HEVC 软解** | 上面那个开关 **开** 时，强制 `isSoftwareOnly` 解码器 | 用 CPU 解 H.265（兼容/花屏兜底） |

所以"如何用硬解"的完整答案是：**打开「高效视频」、保持「HEVC 软件解码器」关闭**，让
H.265 走硬件解码器。DiPlay 真正做的事是**把选解码器这件事做对**，而不是发明了硬解。

---

## 一、核心实现：4 个文件

| 文件 | 行数 | 职责 |
|---|---|---|
| `shared/.../media/VideoDecoderSupport.kt` | 31 | **统一能力查询 + 排序**（协商与播放共用同一套顺序） |
| `shared/.../media/MediaCodecSupport.kt` | 193 | 纯字节工具：hvcC→Annex B、AVC SPS/PPS、ADTS、AAC AU |
| `shared/.../media/AndroidMediaSink.kt` | 1725 | `VideoDecoder` 内部类：**逐尝试配置 + 失败回退链** |
| `common/.../CarPlayHostActivity.kt` | — | 分辨率/帧率协商 + HEVC 开关 + 诊断日志 |

---

## 二、VideoDecoderSupport —— 全部逻辑就 31 行

```kotlin
object VideoDecoderSupport {
    // ① 判定是不是硬解
    fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated
        else !info.name.startsWith("OMX.google.", true) &&
            !info.name.startsWith("OMX.ffmpeg.", true) &&
            !info.name.startsWith("c2.android.", true)

    // ② 能否在该尺寸 + 帧率下工作
    fun supportsRate(info, mime, width, height, fps): Boolean =
        runCatching {
            info.getCapabilitiesForType(mime).videoCapabilities
                ?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
        }.getOrDefault(false)

    // ③ 候选列表：先按「是不是硬解」，再按「支不支持当前帧率」
    fun candidates(mime, width, height, fps): List<MediaCodecInfo> =
        MediaCodecList(REGULAR_CODECS).codecInfos.filter {
            !it.isEncoder && info.supportedTypes.any { it.equals(mime, true) } &&
                videoCapabilities?.isSizeSupported(width, height) == true
        }.sortedWith(
            compareBy { !isHardware(it) }               // 硬解排前面
                .thenBy { !supportsRate(it, mime, ...) } // 支持当前帧率的排前面
        )
}
```

**三个关键设计决策**（都在注释里点明了）：

1. **`isHardware` 分 API 分支**：API 29+ 用官方 `isHardwareAccelerated`；
   API 28 及以下**没有这个字段**，只能靠命名前缀排除三个已知软解：
   `OMX.google.`（Google 软解）、`OMX.ffmpeg.`、`c2.android.`（Codec2 软解）。
   —— 这解释了为什么 Android 9 上「HEVC 软件解码器」是隐藏的（见 §六）。
2. **排序是双键**：`compareBy { !isHardware }` **先硬解**，`thenBy { !supportsRate }`
   **再挑支持当前帧率的**。即"硬解里挑能跑满帧率的，都不行才退软解"。
   —— 注释 `Use the same decoder ordering for display negotiation and playback`
   说明**协商与播放必须用同一份排序**，否则会出现"协商说能用 HEVC，播放时选的解码器解不动"。
3. **`supportsRate` 用 `runCatching` 兜住**：`getCapabilitiesForType` 在部分车机
   ROM 上对未初始化格式会抛异常。**拿探测去排序，不能让探测本身变成崩溃点。**

---

## 三、协商阶段：先降帧率、再降编码（CarPlayHostActivity）

`compatibleVideoDisplay()`（3273–3296）——**在告诉 iPhone"我要什么"之前**先把话说圆：

```
若开了 HEVC 软解  → 直接放行（不检查硬解能力）
否则：
  1. 取 HEVC 的硬解候选
  2. 若 HEVC 硬解连 30fps 都不支持 → 看 H.264 硬解能不能跑
     → 能，就把 mime 换成 H.264（useHevc = false）
  3. 帧率：若 >30 且不支持，但支持 30 → 把 fps 降成 30
```

**决策顺序值得记**：**先降帧率（60→30）再降编码（HEVC→H.264）**。
帧率降一半的观感损失，远小于"编码不兼容直接黑屏"。

`decoderCanvasSupport()`（3241–3271）还会为放大画布（30%~160% 分辨率）单独查一次能力，
失败原因被归一化成有限几个字符串，直接进诊断日志：

| reason | 含义 |
|---|---|
| `supported` | 通过 |
| `no_decoder` | 一个能满足尺寸的解码器都没有 |
| `software_decoder` | 只有软解 |
| `software_hevc_selected` | 用户强制软解 HEVC |
| `canvas_dimensions_unsupported` | 解码器不支持这个分辨率 |
| `frame_rate_unsupported` | 支持尺寸但不支持这个帧率 |
| `canvas_4k_limit` | 画布超 4K，直接跳过检测 |

---

## 四、播放阶段：失败回退链（AndroidMediaSink.VideoDecoder）

这是**整个方案里最值得抄的一条**。`configureDecoder()`（623–683）构造的尝试顺序：

```
1. 首选硬解（或用户指定软解）的每个候选：
      ┌ 带调优参数（KEY_MAX_INPUT_SIZE + KEY_PRIORITY + 可用时 KEY_LOW_LATENCY）
      └ 不带调优参数（最小格式）
2. 系统默认解码器（codecName = null，即 createDecoderByType）：
      ┌ 带调优参数
      └ 不带调优参数
3. 其余软解候选（不带调优参数）
   —— 逐个 configure + start，谁先成功用谁
```

对应注释原文：

> Some vendor decoders (e.g. MediaTek `c2.mtk.avc.decoder`) reject the tuned
> parameters with **BAD_VALUE**. Fall back to a minimal format, then to software.

**为什么这个顺序是对的**：

- **"带调优"和"最小格式"各试一遍**：车机 ROM 常出现"不给 `KEY_MAX_INPUT_SIZE`
  就建不起来"或"给了反而 BAD_VALUE"，两种都得试。
- **系统默认兜底放在软解之前**：`createDecoderByType` 返回的是 ROM 自己认的解码器，
  即便我们筛不出来，也该给 ROM 一个机会 —— **不比自己更挑剔**。
  （这与 DBPlay 第 4 条兜底同源，见 §七。）
- **`KEY_LOW_LATENCY` 有条件才加**：API 30+ 且 `isFeatureSupported("low-latency")`，
  不满足就不设，避免又被拒。

---

## 五、配套的"别让解码器白干"细节

| 机制 | 位置 | 要点 |
|---|---|---|
| **hvcC → Annex B** | `MediaCodecSupport.hevcCodecSpecificData` | Android 解码器要求 CSD 是带起始码的 NAL，不是 ISO-BMFF 的 hvcC 记录；要遍历 array/NAL 逐条加 `00 00 00 01` |
| **AVC SPS/PPS 抽取** | `avcParameterSets` | 从 AVCDecoderConfigurationRecord 取第一组 SPS/PPS，各自加起始码 |
| **长度前缀 → Annex B** | `toAnnexB` | CarPlay 下发的是长度前缀 NAL，要转成 Annex B |
| **随机访问点判定** | `isRandomAccess` | H.264 看 NAL type 5(IDR)；H.265 看 `(header>>1)&63 in 16..21`(IRAP) |
| **积压 250ms 就丢帧重来** | `VideoDecoder.run` | `MAX_FRAME_AGE_NS` 超了 ⇒ `discardFrames()` + `recover()`，避免延迟滚雪球 |
| **参考链断裂 → 请求关键帧** | `VideoReferenceChain` | 丢帧后 `requestKeyFrameIfDue()` 让 iPhone 重发 IDR，不显示花屏 |

---

## 六、UI 开关与「Android 9 隐藏」

| 开关 | key | 默认 | 文案（中） |
|---|---|---|---|
| 高效视频 | `hevc_enabled` | `true` | 使用 HEVC。关闭后可兼容更多车机。 |
| HEVC 软件解码器 | `hevc_software_decoder` | `false` | 使用 HEVC 软件解码器 |

**Android 9（API 28）上的两条限制**（`settings_android9_compat`）：

> 以下设置在 Android 9（API 28）上不可用且已隐藏：
> • Wi-Fi P2P（5 GHz）— 将改用 LocalOnlyHotspot。
> • HEVC 软解码器 — 将改用硬件解码。

**原因**：API 28 没有 `isHardwareAccelerated`，判不出"哪个是软解"，
强制软解这条路在 9 上不可靠 ⇒ 干脆藏掉，一律走硬解。

---

## 七、与 DBPlay 逐条对照

> ⚠️ **本节是读完 DBPlay 现有实现后修正过的版本。**
> 初版误判成"DBPlay 没有能力筛选"，实际核对 `CarVideoSizeLimiter.kt`（500 行级）
> 后发现：**DBPlay 在尺寸/帧率能力这一块比 DiPlay 走得更远**。

| 能力 | DiPlay | DBPlay | 判定 |
|---|---|---|---|
| **统一能力查询** | ✅ `VideoDecoderSupport`（31 行） | ✅ `CarVideoSizeLimiter`（分层更细） | **我方更强** |
| **尺寸+帧率联合筛选** | ✅ `areSizeAndRateSupported` | ✅ `areSizeAndRateSupported` + **等比回退 `fit()`** | **我方更强** |
| **能力表缓存** | ❌ 每次现查 | ✅ **进程内缓存**（`cachedVideoCapabilities`，key = 名+mime） | **我方更强** |
| **假能力表识别** | ❌ 无 | ✅ `CREDIBLE_MIN_EDGE` 绝对荒谬阈值，判不可信则**不缩** | **我方更强** |
| **`KEY_LOW_LATENCY` 条件启用** | ✅ `isFeatureSupported("low-latency")` | ✅ **已有**（`AndroidMediaSink.kt:404-407`，同样 API 30+ 门控） | 打平 |
| **SPS 解析真实尺寸 + 色彩元数据** | ❌ 无 | ✅ `VideoParameters.parse` + `KEY_COLOR_STANDARD/RANGE/TRANSFER` | **我方更强** |
| **硬解优先排序** | ✅ `compareBy { !isHardware }` | ✅ `rank()` + `isSoftwareOnlyDecoder()` | 打平 |
| **强制软解 HEVC** | ✅ `preferSoftwareHevcDecoder` | ✅ 同名参数 + 低版本命名回退 | 打平 |
| **失败回退链** | ✅ 硬解(调优/最小) → 默认(调优/最小) → 软解 | ⚠️ `createByCodecName` 逐个试 → `createDecoderByType` 兜底（**只有 1 次尝试，无"最小格式"重试**） | **有差距** |
| **hvcC→Annex B / 随机访问点** | ✅ `MediaCodecSupport` | ✅ 同名文件 | 打平 |
| **诊断 reason 归一化** | ✅ 7 个有限取值 | ✅ `VideoCodecConfigDiagnostics` + 结构化日志 | 打平 |
| **协商期帧率降级** | ✅ 60→30 自动降 | ❌ **无**（`clamp` 收 fps 但不改 fps） | **有差距** |
| **协商期编码降级** | ✅ HEVC→H.264 自动换 | ❌ **无**（`hevc = settings.hevc` 原样传出） | **有差距** |

### DBPlay 已经更强的地方（值得写进记忆，别再照 DiPlay 抄）

`CarVideoSizeLimiter`（`:car:core-bridge`）+ `AndroidMediaSink.configureVideoDecoder`
有四条 DiPlay 没有的东西：

1. **能力查询进程内缓存**：实车（CS11）实测，一次 `clamp` 挨个问解码器能力
   **把连接链堵了 10.7 秒**（`getCapabilitiesForType` 每次都在 ROM 侧重建整张
   `VideoCapabilities`）。缓存 key 用「解码器名 + mime」而非实例——
   `MediaCodecList.codecInfos` 每次都新建实例，用实例当 key 等于没缓存。
2. **假能力表识别**：ROM 曾把解码器上限谎报成 `256x256`。
   用**绝对荒谬阈值** `CREDIBLE_MIN_EDGE`（短边 < 720p 短边）判定"整张表不可信"，
   此时**不缩画面**、交回原尺寸让 `MediaCodec.configure` 如实报错，
   而不是把画面悄悄缩成邮票。（用绝对阈值而非缩比：`2314x1080 → 1920x1088`
   是正常硬解上限该缩；`1920 → 256` 才只可能是假表。）
3. **能力表不可信的措辞纪律**：旧日志 `video size clamp exhausted … decoderMax=256x256`
   极易被读成"设备太弱"，改成明确写出"保持原尺寸（不是缩到声明上限）"。
4. **SPS 解析真实尺寸 + 色彩元数据**：`AndroidMediaSink` 用 `VideoParameters.parse`
   从 SPS 里读出真实分辨率建 `MediaFormat`，并**在有值时**才设
   `KEY_COLOR_STANDARD/RANGE/TRANSFER`（注释明确"未指定的 VUI 字段保持未指定，
   不强行声称 full range / BT.709"）。DiPlay 只按请求尺寸建格式，没有这一层。

> 这正是本仓"**参考实现不逐条判、只认最终结果**"的又一次印证：
> DiPlay 的 `VideoDecoderSupport` 看着更整洁，但我方的分层缓存 + 假表防线
> 是**实车事故换来的**，不能因为"参考实现没有"就退回去。
> 属 `REF-rules.md` 第 1 条的镜像：**别把更严的判据当成可精简的复杂度**。

### 差距 1：协商期的"主动降级"（帧率 + 编码）

**DiPlay 有、DBPlay 没有的一条**：`compatibleVideoDisplay()`
在**发 `AirPlayConfig` 之前**就完成降级决策 —— 先降帧率（60→30）、
再降编码（HEVC→H.264）。

DBPlay 现状（已核实）：

- `CarVideoSizeLimiter.clamp(canvas, fps, hevc, softwareDecoder)` **收了 `fps` 与 `hevc`
  两个参数，但只用来选解码器/夹尺寸，返回值只有 `CarVideoCanvas`（宽高）**
  ⇒ **不改 fps、不改 hevc**。
- `CarPlayConfigBuilder` 里 `fps = AirPlayDisplaySettings.sanitizeFps(settings.fps)`
  （只做取值消毒，不查解码器能力）、`hevc = settings.hevc`（**原样透传**）。

⇒ 后果：若车机 HEVC 硬解跑不满用户选的帧率，现场是**当场卡顿/掉帧**，
而不是提前降到 30；若 HEVC 硬解压根不支持，也只会退到软解（更慢）
而不是换成 H.264 硬解。

### 差距 2：失败回退链少了"最小格式重试"

DiPlay 对每个候选解码器**先试调优参数、再试最小格式**（两轮），并在中间插入
"系统默认 `createDecoderByType`"的两次尝试。诱因注释写得很直白：

> Some vendor decoders (e.g. MediaTek `c2.mtk.avc.decoder`) reject the tuned
> parameters with **BAD_VALUE**. Fall back to a minimal format, then to software.

DBPlay 的 `configureVideoDecoder` 是**一次 `configure` + `start`**，
携带 `KEY_MAX_INPUT_SIZE` / `KEY_PRIORITY` / 色彩元数据 / 可能的 `KEY_LOW_LATENCY`。
被 `BAD_VALUE` 拒掉时直接抛异常 → 上层 `releaseDecoder()` + 请求关键帧，
**不会用"最小格式"再试一次**。

⇒ 在"厂商解码器只认最小格式"的机型上，DBPlay 会退到软解（或直接黑屏重试），
而 DiPlay 能靠第二次尝试把它救回来。

---

## 八、可借鉴清单（按性价比排序）

> 已剔除根本不需要做的项：`KEY_LOW_LATENCY`（已有）、能力缓存（已更强）、
> 假表防线（已更强）、SPS 色彩元数据（已更强）。

| # | 项 | 动作 | 归属 | 风险 | 状态 |
|---|---|---|---|---|---|
| ① | **协商期帧率降级** | `clamp()` 返回值扩成「尺寸 + 生效 fps」：硬解跑不满目标帧率时降到 30 | `:car:core-bridge`（**非上游**） | 低 | ✅ **已实现（2026-10-06）** |
| ② | **协商期编码降级** | HEVC 硬解连 30fps 都不支持 ⇒ 自动改用 H.264 硬解 | `:car:core-bridge`（**非上游**） | 低 | ⏳ 待定 |
| ③ | **失败回退链补"最小格式重试"** | `configureVideoDecoder` 被拒后改用最小 `MediaFormat` 再试一次，成功则留用 | `:shared`（**需 PATCH**） | 中 | ⏳ 待定 |
| ④ | **诊断对齐** | 把我方"选解码器结论"收敛成有限取值，便于跨工程比日志 | `:car:core-bridge` | 低 | ⏳ 待定 |

### ① 的实现要点（2026-10-06）

**发现真实 bug 的方式**：顺着"`clamp` 收了 `fps` 却不改 fps"的疑点读进去，
发现 `fit()` **早就会折半帧率**（`candidateFps /= 2`）并把它放进 `FitResult.fps`，
但 `clamp()` 那一行是：

```kotlin
return CarVideoCanvas(fitted.widthPixels, fitted.heightPixels)   // ← fps 丢了
```

⇒ 不是"没有降级能力"，而是**降级算了却没用**。这比"完全没做"更隐蔽：
日志里 `chosen=1920x896@30` 明明写着 30，实际声明给 iPhone 的却是 60。

**改动（3 个文件）**：

1. `CarVideoSizeLimiter`
   - 新增 `data class ClampResult(canvas: CarVideoCanvas, fps: Int)`
   - `clamp()` 返回 `ClampResult`；三条返回路径分别带上
     `requestedFps`（未降级）/ `requestedFps`（假表放弃）/ **`fitted.fps`**（降级成功）
   - **`MINIMUM_FPS` 从 `24` 改为 `AirPlayDisplaySettings.MIN_FPS`（30）** ——
     见下
2. `CarPlayConfigBuilder.airPlayConfig(..., effectiveFps: Int? = null)`
   - `val fps = sanitizeFps(effectiveFps ?: settings.fps)`
   - 仍过 `sanitizeFps`：不能因为"这是解码器算出来的"就跳过取值域校验
3. `CarPlaySessionBridge`：把 `clampResult.fps` 透传进 `airPlayConfig`，
   并在**真的降级时**打一条诊断日志

**⚠️ 为什么必须同时改 `MINIMUM_FPS`**：`fit()` 的折半序列是 60→30→15；
若下限停在 24，它可能返回 **24**，而 `sanitizeFps` 的下限是 **30**
⇒ 24 被顶回 30 ⇒ "解码器只跑得动 24、我们却说 30"，掉帧原样复现。
**两边下限必须同源**，故直接引用 `AirPlayDisplaySettings.MIN_FPS` 常量，
而不是各写一个字面量。

**测试（`CarVideoSizeLimiterTest`，新增 3 例）**：
- `帧率折半不会低于协议下限 30` —— 只接受 20fps 的解码器应返回 null（纯函数可测）
- `clamp 把生效帧率带回去而不是丢掉` —— 源码级断言：返回 `ClampResult`、
  成功路径用 `fitted.fps`、**禁止**旧写法 `return CarVideoCanvas(fitted.widthPixels` 回归
- （原有）`帧率不被接受时降一档帧率重试` 继续覆盖 `fit()` 的折半

> 源码级断言的理由：`clamp()` 依赖 `MediaCodecList` 等 Android 类型，JVM 单测造不出来。
> 而**"把 fps 丢掉"恰恰是这一版要防的回归**，纯函数测试覆盖不到 —— 沿用本文件
> 既有的 `sourceOf` 模式钉死契约。


> ⚠️ **③ 属"改上游行为"**，按本仓纪律**必须先登记 `PATCHES.md` 并问用户**。
> ①②④ 落在 `:car:core-bridge`（我方适配层）⇒ 不需 PATCH，但**动手前仍需问用户**。
> ①② 是本次的实质改进，③ 建议单独排期（它会同时改动 DBPlay 与上游共享的选码路径）。

---

## 九、一句话结论

DiPlay 的"硬解"没有任何黑魔法，**全部价值在于"把选解码器这件事做对"**：

> **硬解优先 + 尺寸/帧率能力筛选 + 逐候选试配（调优/最小各一遍）+
> 系统默认兜底 + 协商期先降帧率再降编码**。

逐条核对后的真实图景是**互有胜负**：

| | 胜方 |
|---|---|
| 能力查询缓存 / 假表防线 / SPS 色彩元数据 / 假表措辞 | **DBPlay** |
| 协商期降级（帧率、编码） / 失败回退链的"最小格式重试" | **DiPlay** |

⇒ DBPlay 不需要"补课"，需要的是**把对方的两个"治未病"机制嫁接过来**，
同时**保住自己那四件实车事故换来的东西**。
