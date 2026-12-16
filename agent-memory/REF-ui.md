# DBPlay UI 视觉体系（长尾细节，配套 MEMORY.md）

被 `MEMORY.md` 引用。改界面/改视觉前读这里；**唯一视觉依据是仓库根 `DBPlay-UI-DESIGN.md`**
（来源 / 原则 / 色彩 / 间距 / 圆角 / 字体 / 尺寸 / 组件规范 / 差异对照 / 落地表 + 自查命令）。
**改视觉先改设计文档、再改 Token。**

---

## A. Token 与取值来源

- Token 在 `car/ui/.../theme/`：`CarColors` / `CarDimensions` / `CarTypography` / `CarShapes` /
  `CarPlayTheme`。
- **违规判据**：界面里出现 `Color(0xFF…)` 或裸 `16.dp` / `15.sp` 即违规。
  自查：`grep -rn "Color(0x" car/ui/src/main/java | grep -v "/theme/"`
- 取值来源三家（设计文档 §1 的原始论证）：
  - **Arco Design**：`arcoblue` 色阶、`neutral` 中性阶、`size-N = 4×N`
  - **TDesign**：功能色、圆角刻度、层级手段三选一、"不要柔软 SaaS 风"的告诫
  - **Ant Design**：文字层级用**透明度**而非独立灰值、分割线极淡、"色彩克制"

## A2. ⚠️ 文档与代码已经不一致（2026-09-28 发现，未处理）

**浅色板已被改成 Apple HIG 调色板，但 `DBPlay-UI-DESIGN.md` 没跟着改，深色板也没跟着改。**
三者当前各说各话：

| 角色 | 设计文档 §3 | `CarLightColors`（实际生效） | `CarDarkColors`（实际生效） |
| --- | --- | --- | --- |
| `primary` | `#165DFF` | **`#007AFF`** | `#165DFF` |
| `primaryHover` | `#4080FF` | `#3399FF` | `#4080FF` |
| `primaryActive` | `#0E42D2` | `#0056D6` | `#0E42D2` |
| `primaryContainer` | `#E8F3FF` | `#E6F2FF` | `#172445` |
| 页底 `background` | `#F7F8FA` | **`#F5F5F7`** | `#17181C` |
| 一级文字 | `#1D2129` | **`#1D1D1F`** | `#F2F3F5` |
| 次级文字 | — | `#86868B` | `0xA6F2F3F5` |
| 描边 `outline` | — | `#E5E5EA` | `#33363C` |

⇒ **浅色下 `primary` 是 iOS 蓝 `#007AFF`，深色下是 Arco 蓝 `#165DFF`**，两套主题的
主色不同源。要么把文档与深色板一起对齐到 Apple 调色板，要么把浅色板改回 `#165DFF`。
**尚未与用户确认走哪条**——改之前先问。

> 自查命令（代码是唯一事实来源）：
> `grep -n "primary = \|background = \|textPrimary = " car/ui/src/main/java/com/dbtool/carplay/ui/theme/CarColors.kt`

## A3. 其余关键 Token

- 间距 `4/8/12/16/24/32/48`（= `spaceXs..spaceHuge`，4 的倍数）；圆角 `2/4/8/12/16`。
- ⚠️ **控件圆角随自身高度走（约 20%）**：56dp → `radiusL`(12dp)、68dp → `radiusXl`(16dp)。
  两种尺寸共用一个 `radiusM`(8dp) 会让大的那个变成**直角方块**——2026-09-28 现场
  反馈"这按钮太丑了"就是这个。已落到 `CarButton` / `CarChoiceChip` / `CarSettingText`。
  `radiusM`(8dp) 现在只留给小色块与图标预览底衬。
- 字重**只用 400/500**、**全整数 sp**、**中文不设字距**、**不 uppercase**。
- 触控 `56dp`（`touchTargetMin`）、主按钮 `68dp`（`touchTargetLarge`）、行高 `60dp`。
- 深色 `surfaceVariant = #26282D`、`primaryText = #6AA1FF`（填充色 `primary` 深浅同值的原则
  在浅色板被打破后已不成立，见 A2）。
- 缩放 `scaleFor(短边) = clamp(短边/720, 0.9, 1.25)`；`CarDimensions.of(scale)`
  **和** `CarTypography.of(scale)` 都乘 scale。模拟器 `1920x1080dp` → `MAX_SCALE = 1.25`。

## B. 视觉规则

- **卡片默认不描边**，靠色差建立层级；描边只用于**选中态**与**输入框聚焦态**。
- **不用阴影**（只给浮层）、**不用 blur**（API<31 静默 no-op）、**无涟漪**
  （按下改底色 `surfaceVariant`）。状态用**语义浅底块**表达。
- **按钮**（`ActionButton.kt`）：
  - `Secondary` **必须是 `surface` 白实底 + 极淡描边**，不能是"透明底 + 描边"——
    在页底色上那样只剩一圈线，读起来是**一个空的输入框**（同一个"太丑"反馈的另一半）。
  - 同屏并排两个按钮：间距 `spaceL`(16dp)、**同尺寸档**。
    间距小于按钮自身水平内边距（16dp）时两者会"粘"成一块；
    一高一矮会被读成"一个按钮 + 一个文字链接"。
- **参数表分栏**（`CarFactsBand(centered = true)`，只被状态页用）：每列自带一条
  1dp×32dp 前导竖线。只靠空白分隔时 `链路/无线` 与 `MFi 认证/远程认证` 会被读成
  "一行四个词"——**空白是最弱的分隔手段**。标签与取值间距 8dp（4dp 看不出是两行）。
- **等宽分段控件**：`Row(fillMaxWidth)` + 每项 `Modifier.weight(1f)`；
  不要 `horizontalScroll` + 内容自适应宽度（比例失调）。
- **缩放**：`CarDimensions.scaleFor(短边) = clamp(短边/720, 0.9, 1.25)`，设计基准 1280x720@160dpi。
  `CarDimensions.of(scale)` **和** `CarTypography.of(scale)` 都乘 scale。
  ⇒ 模拟器 `1920x1080dp` 落在 **MAX_SCALE = 1.25**，56dp 触控 → 实测 70px。

## C. 组件清单（`car/ui/.../components/`）

`CarSurface`（Card/Panel/IconBadge）、`ActionButton`、`SectionHeader`、
`StatusIndicators`（`CarFact` / `indicatorColor` / `indicatorContainerColor` /
`indicatorOnContainerColor` / `CarStatusDot` / `CarStatusPill` / `CarFactsBand` / `CarRowDivider`）、
`StatusView`（`CarStatusView`）、`SettingItem`、`DeviceCard`、`CarDialog`、`CarScaffold`。

⚠️ **已删除，别去找**：`CarIllustration.kt`、`CarAppIcon.kt` + `drawable-nodpi/*.png`、
`ConnectingAnimation.kt`、`ConnectingIllustration.kt`、`ConnectingView.kt`、`StatusCard.kt`；
`CarIcons` 里的 `AppMaps` / `AppMusic` / `AppPhone`。净减约 1900 行 + 430KB 素材。

## D. 主页与导航

- 主页主视觉 = **状态页**（96dp 圆底 + 56dp 图标 + 标题 + 副标题 + 4dp 不定量进度条 + 参数表），
  **不是插画**。理由：插画要解码隐喻、状态靠"看动画"分辨、挤掉真正有用的信息。
- ⚠️ **自动进入画面页的判定在 `CarPlayApp`，不在 `HomeScreen`**：`HomeScreen` 在 `when (current)`
  分支里、导航离开即退出组合，`remember` 守卫被丢弃 ⇒「连上→进画面页→返回→回主页→守卫重置→
  立刻弹回」死循环。现用 App 层 `autoEnterConsumed`：会话结束解除、只在 `current == Home` 时跳。
- ⚠️ **凡"等 A 和 B 都就绪"的判定，都要能对 A、B 各自的变化重新求值**——一次性回调（如旧
  `onAllSettled`）做不到（动画 ~3.9s 走完、无线握手 ~10s 才完成，落位时 `connected` 还是 false，
  之后动画不重播 → 回调永不再来）。
- ⚠️ **`CarPanel` 内部 `Column` 默认 `Top + Start`**，而 `Surface` 的
  `propagateMinConstraints = true` 会把最小高度透传下去 ⇒「指定 minHeight、内容只有一行」时
  **内容贴左上、下方留空**。已给 `CarPanel` 加 `verticalArrangement` / `horizontalAlignment`
  参数；`CarChoiceChip` 用 `Center` / `CenterHorizontally` + `TextAlign.Center`。

## E. 应用图标（2026-09-28 重做）

- `mipmap-anydpi-v26/ic_launcher{,_round}.xml` 两层：
  `<background>` = `@mipmap/ic_launcher_background_dbplay`（多项式重建的圆角底板，铺满画布）、
  `<foreground>` = `@mipmap/ic_launcher_foreground_dbplay`（抠出的 logo，缩到画布 **52%** 居中，
  落进 66dp 安全区）。5 密度 108/162/216/324/432 px。生成脚本 `_scratch/make-icon2.py`。
- ⚠️ 源图 `asset/xcertplay.png` 是**已画好底板 + logo 的整图**，**不能整张当一层**：
  自适应图标 108dp 画布系统只保证中间 **72dp** 可见 ⇒ 直接当 background 必被上下切。
- **零上游足迹**覆盖 `shared/` 的 `@mipmap/ic_launcher`（资源合并优先级 app > lib）；
  minSdk 28 ≥ 26 ⇒ `anydpi-v26` 必定命中，上游 webp 永不被选中。

## F. 文案语言：界面一律中文（2026-09-28 立规）

**规则：凡是会出现在界面上的文案，一律中文；上游的英文原文只进日志。**

- 上游所有 `require { }` / `check { }` / `error()` 文案都是英文，而
  `CarPlaySessionBridge` 会把 `error.message` 原样塞进 `CarSessionState.errorMessage`
  ⇒ 那就是首页「连接失败」的副标题。现场实测读到
  `A server address must be configured for the remote MFi target`。
- 翻译层 `car/core-bridge/.../CarErrorText.kt`，三层：
  **精确匹配** → **前缀匹配**（带参数的文案，保留地址/长度等参数）→ **兜底**
  （一句中文行动指引，**不是**显示英文原文——原文在日志区）。
  上游改文案时条目静默失效并落到兜底：**降级方向是"少一句精确原因"，不是"漏出英文"**。
  只加**确定会冒到界面上**的条目（会话启动路径 / `CarPlayRuntimeConfig` 构造校验 /
  媒体管线），协议内部的不变量不加（否则这张表会烂掉）。
- `CarPlayStatusMapper.detailOf` 也已全部中文。旧版刻意与上游 `describe()` 逐字一致
  （便于对照日志），但 `detail` 会出现在界面（失败页副标题兜底 + 诊断区当前阶段）
  ⇒ **界面一致性优先**；对照能力不丢（上游自己会把原文打进日志）。
- **枚举常量名 / Android API 名不许上界面**：`LOCAL_ONLY_HOTSPOT` 写「本机自建热点」，
  `Wi-Fi P2P` 写「Wi-Fi P2P 直连」。
- 例外（保留英文）：`WPA2`/`WPA3`/`USB`/`H.264`/`HEVC`/`GHz`/`SSID`/`CarPlay`/`iPhone`
  这类通用技术名词与专有名词，翻译反而更难懂。
- 自查（扫界面模块里含 ASCII 字母且无中文的字符串字面量）见 `_scratch` 里的临时脚本思路；
  重点是 `car/ui` + `car/core-bridge` + `car/app`。

## G. 窗口主题与启动画面（2026-09-29 取消 Android 12+ 的 splash logo）

**主题结构**（`car/app/src/main/res/`）：

| 文件 | 内容 |
|---|---|
| `values/themes.xml` | `Theme.DBPlayBase`（公共 5 项，**唯一一份**）+ `Theme.DBPlay` 空壳 |
| `values-v31/themes.xml` | `Theme.DBPlay` = Base + splash 两项覆盖 |
| `drawable/ic_splash_blank.xml` | 全透明 shape，专供 splash 图标占位 |

- ⚠️ **`values-v31/` 的同名 style 是整体替换，不是逐项合并** ⇒ 公共条目只能放
  `Theme.DBPlayBase`（刻意不带点号，避开 style 名的隐式继承规则）。
- 实测现象：Android 12+ 冷启动出现「紫色圆角方块 logo 居中、浅灰底」一页。
  `dumpsys window windows` 抓到 `Splash Screen com.dbtool.carplay` /
  `ty=APPLICATION_STARTING` ⇒ 系统窗口，**移除不了**，只能让它看起来不存在。
- 成因：`targetSdk = 37 ≥ 31` ⇒ Android 12 起系统必然套一层启动画面。
  图标默认取 `android:icon`（我们的自适应图标），底色默认取 `?android:colorBackground`。
- 改法：图标 → `@drawable/ic_splash_blank`（全透明）；底色 → `@color/car_window_background`
  （与 `windowBackground` 同色 ⇒ 与 Compose 首帧无缝）。
  ⚠️ 图标写 `@null` 会退回应用图标；底色写透明会透出桌面。
- **Android 9 车机（API 28）没有 splash**，本次改动对它零影响。

### ⚠️ 验证手法：设备侧截图**看不到 splash 图标**

`adb screencap` 抓不到 splash 的图标层 —— 在 ishtar(SDK32) 与 vivo(SDK34) 上，
用**系统设置**和**上游 xcertplay** 做对照都抓不到。所以"纯色底截图"**无法区分**
"图标已透明"与"截图不含图标层"。

⇒ 用**探针法**（`_scratch` 思路，用完即删）：

1. 临时把 v31 底色改纯红、图标换成绿色方块 → 构建 → 连拍；
2. 抓到「红底 + 居中绿色圆角方块」⇒ 证明 v31 覆盖生效、图标确实取自
   `windowSplashScreenAnimatedIcon`（顺带解释了你截图里那个**圆角方块**形状：
   自适应图标被系统遮罩后的样子）；
3. 换回正式值重建 → 抓纯底色 ⇒ 闭环；
4. **把 `car/app/version.properties` 回退**，让正式包复用同一版本号（别白花构建次数）。

- vivo 上 splash 只闪 **<200ms**，连拍追不上 ⇒ 先
  `adb shell cmd package compile --reset com.dbtool.carplay` 让它退回解释执行，
  抓完再 `cmd package compile -m speed -f com.dbtool.carplay` 恢复。
- 离线校验：`aapt2 dump resources <apk>` 看 `style/Theme.DBPlay` 的 `(v31)` 变体；
  属性 ID 用 `javap -constants android.R$attr` 换算比对（防 `Background`/`AnimatedIcon` 写反）。
- ⚠️ XML 注释里**不能出现连续两个减号**（`-----` 分隔线、`|---|` 表格都会让
  `packageDebugResources` 直接失败），一律改用等号。

### G.1 ⚠️ 启动页：**不要做**（2026-09-29 用户决定，别再提案）

- **Android 9 没有 `SplashScreen` API**。冷启动到 Compose 首帧之间（本机 ~1.7s）屏幕上
  只有 `windowBackground` 能画东西，而**起始窗口的主题只能来自 Manifest**、在应用进程起来
  之前就创建 ⇒ **一个 Activity 做不到"按设置决定有没有 logo"**。
- 真要做只能靠 `<activity-alias>` 切 Launcher 入口主题，代价是车机 Launcher 图标会
  **短暂消失/需刷新**——风险大于收益。**用户已明确要求"直接移除启动动画"**：
  当前**没有**启动页、没有该开关，冷启动那段就是纯窗口底色（`car_window_background`）。
- 孤儿资产：`car/ui/src/main/res/drawable-nodpi/ic_dbplay_logo.png`（432²，RGBA，launcher
  foreground 的副本）与 `CarSurface.kt` 的 `CarIconBadge(painter, …)` 重载**无调用方**。
  要么接到"关于"页做品牌标识，要么删掉——**别再靠它做启动页**。

## H. 系统栏 / inset（2026-09-29 定的规则，别改回去）

- **宿主恒定 edge-to-edge**：`MainActivity.applySystemBars` 里
  `WindowCompat.setDecorFitsSystemWindows(window, false)` 是**写死的 false**。
  旧写法 `!(hideTopBar && hideBottomBar)` 会让"只隐藏一条栏"时由系统做 inset，
  与 Compose 的 `safeDrawing` 叠加成双内边距。
- **inset 只在 `CarPlayApp` 根节点消费一次**：`Modifier.windowInsetsPadding(WindowInsets.safeDrawing)`
  （`safeDrawing` 含 IME，因为 edge-to-edge 下 `adjustResize` 不再自动顶起内容）。
  **不要**在各页面里再各加一遍——六七个页面必然漏，漏掉的那个就复现"按钮被状态栏压住"。
  Surface 底色按目的地切：画面页 `videoBackground`，其余 `background`。
- **「隐藏顶部栏」的语义**：车机状态栏常被厂商钉死，`insets.hide(statusBars())` 只是建议。
  所以 inset 归零 = 隐藏成功（内容铺满）；inset 非零 = 隐藏失败（内容自动避开）。
  **永远不要依赖"隐藏请求一定生效"**。`hideTopBar` 出厂默认 `false`。

## I. 设置页：**自动保存**（PATCH-0103，2026-10-12 起；「保存并重连」已作废）
🔴 **2026-10-12（PATCH-0103）设置页改「自动保存」**，旧口径（草稿态 + 手动点「保存并重连」）
**已作废**。新增设置项**不要**再写"点「保存并重连」后生效"，改成"要点「重连生效」"。

**现状**：

- `SettingsScreen` 仍是草稿态（`var draft by remember(model.settings)`），但 `update(next)` 只改草稿，
  静置 **500ms**（`SETTINGS_AUTOSAVE_DEBOUNCE_MILLIS`）后自动提交
  `applySettings(draft, reconnect = false)` —— **写盘但不重连**。
  - 防抖的原因：数字框/滑条逐帧回调，而每次提交都走 `refreshModel()`（重算停靠栏、当前播放、
    日志快照…），主线程逐帧跑会掉帧。
- 🔴 防抖**必须有** `DisposableEffect(Unit) { onDispose { … } }` 兜底补交：只在防抖窗口内直接返回，
  effect 被取消而新的不会再启动 ⇒ 改动凭空消失，而用户以为"自动保存"早就存好了。
  读草稿必须用 `rememberUpdatedState(draft)`（`DisposableEffect(Unit)` 只注册一次，直接捕获会永远停在首次组合时的值）。
- **「保存并重连」「放弃修改」两个按钮已撤掉**。保存不需要用户动作；已落盘的草稿也没有"放弃"的对象。
- **保存状态提示 = 底部常驻状态行**（`CarScreen(footer = …)`，PATCH-0103 给骨架加了 `footer` 插槽）。
  显示优先级：**保存失败 > 保存中 > 有改动需重连生效 > 已保存 HH:mm:ss**。
  (失败必须压过待重连 —— 失败意味着改动根本没落盘,那时提示"可以重连生效"是在骗人。)

**「必须重连才生效」的判定 = `CarSettingsReconnectPolicy`（`:car:api` 纯判据）**：

- 手法是**白名单**：列"就地生效"的 10 项（`LIVE_FIELDS`：`clusterFlip180` / `dockAppOrder` /
  `keepHotspotAlive` / `safeArea` / `safeAreaDrawOutside` / `debugLogs` / `hideTopBar` /
  `hideBottomBar` / `dockBar` / `fullscreen`），`requiresReconnect(prev, next)` 把这些字段用
  **旧值**覆盖后整体比较。
- ⚠️ **新增设置项默认落"要重连"一侧**（保守方向）。要被当成就地生效必须显式登记进 `LIVE_FIELDS`。
  理由是不对称的失败方向：漏列"就地生效"⇒ 界面多一次提示（无害）；漏列"必须重连"
  ⇒ 不生效却毫无提示，且用户因"已自动保存"根本不会怀疑。
- 界面据此显示「**重连生效**」按钮，走 `applySettings(draft, reconnect = true)`。
- 🔴 **`applySettings` 的短路条件必须带 `!reconnect`**：`if (!reconnect && settings == this.settings) return`。
  `reconnect=true` 不能被短路 —— 否则用户点「重连生效」时草稿恰好已自动保存完，按钮就成了空操作。
- 🔴 **生效基线 `CarAppController.reconnectBaseline` 只在三处推进**：`startSession()` /
  `reconnect()` / `applySettings()` 里**这一次确实发生了重连**。
  **刻意不在**自动重连（会话断了自检重连、画布尺寸上报变化重连）里推进 ——
  在那里推进会"待重连"提示在用户毫无操作时悄悄消失。

**时序（决定了新设置项什么时候生效）**：`CarAppController.applySettings` 的顺序是
`settings = next` → `settingsStore.save` → `session.updateSettings(settings)` →
`if (reconnect || clusterDisplayChanged) session.reconnect()`。
⇒ `updateSettings` **先于** `reconnect` ⇒ 那次重连里的 `startInternal()` 读到的是**新值**
⇒ **要重连的新设置在用户点「重连生效」的那一次就生效**，不需要用户手动停止/再启动。

⚠️ 别把那行 `if (reconnect || clusterDisplayChanged) session.reconnect()` 收进局部变量 ——
`CarHotspotModeInitContractTest` 钉的就是这行的原文（它要证明"热点模式清理排在重连之前"）。

**分区枚举可以插在中间**：`CarSettingsSection` 既没有被持久化、也没有 `.ordinal` 用法
（无 `rememberSaveable` / `savedInstanceState`）⇒ 新增分区插在任意位置都安全。

### I.1 ⚠️ 两条由真机反馈换来的硬规则（2026-10-06）

**① 「选择器」与「选中后的详情」必须分离，选择器永远可见。**
事故：热点模式卡片原本整张写在 `if (sameLan) { … } else { 选择器 + 凭据卡 }` 的 `else` 里
⇒ 用户一点「局域网连接」，**连那排按钮本身都不再渲染**，页面只剩三张只读卡，
没有任何退出路径。用户的原话是"其他连接看不见了"，实际是被**锁死**在那一页。
⇒ 正确结构：选择器 `CarSettingChoice` **无条件渲染、永远在最上面**；
下面再 `if (sameLan) … else …` 只切换**详情**（SAME_LAN 的说明卡 / 其余模式的凭据卡）。
**判据（新增任何 `if/else` 前后问一句）：选完这一支之后，用户还能不能改回别的？**
不能 ⇒ 结构错了。

**② `model` 里的派生结论显示前，必须确认它算的是不是**当前草稿**那一份。**
事故：`hotspotBriefing`（`CarAppController.refreshHotspotHint()`）是用**已保存的
`settings`** 算的、只在 `applySettings` 后刷新；而界面是草稿态 ⇒ 用户点「局域网连接」后，
「本次将使用」那一行仍写着旧的「自建热点「DBPlay」」，与当前选择**自相矛盾**。
⇒ 显示判据不能只看"有没有值"，要加 `draft.xxx == model.settings.xxx`；
不一致就**整行隐藏**（一句矛盾的话比没有这句话糟糕得多）。
⇒ 纯展示用的静态文案（如"这一支是什么"）**只许依赖 draft 本身**，不许读 `model`。

## J. 行图标：只表达「去向」，且**以页为单位统一**（2026-09-30 立规）

用户实机截图指出「隐藏顶部栏/隐藏底部栏前面没有图标，其他页面也有这个问题」。
根因两条，缺一不可：

1. **`CarSettingSlider` 与 `CarSettingText` 根本没有 `icon` 参数**
   （`CarSettingRow` / `Switch` / `Choice` / `Info` / `Action` 都有）
   ⇒ 一张卡里"开关带图标 + 滑杆不带"必然左边缘参差。**混用等于自找不齐。**
2. **统一性以「页」为单位，不是以「卡片」为单位。** 卡片之间各自整齐、页内有的卡带图标
   有的不带，**仍然是参差**（两行文字左边缘差 34dp）。判断只看整页，不看单张卡。

**定稿规则**（`DBPlay-UI-DESIGN.md` §8.3.1）：

| 页 | 行图标 |
| --- | --- |
| 设置首页（12 个分区入口 `SectionEntry`） | **保留** —— 全项目**唯一**配行图标的地方 |
| 其余**所有**页面（设置分区详情页各 `*Section` / 开发者页 / 关于页 / 设备页） | **一律不配** |

⚠️ 用户第一轮只说"分区内统一去掉图标"，我按字面只删了设置分区页与开发者页、
把「关于」「设备」留着（它们整页都带图标、内部是齐的）；**用户随后指出
"设备/关于里面都还有图标"** ⇒ 真实意图是**全项目统一**。
教训：这类"统一/一致"类诉求，**先按最大范围理解再确认**，别只按字面最小范围改。

⚠️ **不算行图标、必须保留的四处**（不参与列表左边缘对齐）：
`CarIconBadge` 应用/设备徽标（`AboutScreen` / `CarPlayScreen` / `DeviceCard`）、
`CarScaffold` 的 `CarIcons.ArrowBack` 返回按钮、`HomeScreen` 的 `CarIconButton` 设置按钮、
以及所有 `CarButton(icon = …)`；另有 `CarDialog` / `NoticeCard` 里的告警图标、
`CarSettingAction` 的 `ChevronRight`（右箭头，不是行图标）。

⚠️ 图标库只有 **25 个**语义图标（`AppleLogo ArrowBack Audio Check ChevronRight Close Device
Display Error Home Image Info Link Location Log Media Minus Plus Power Refresh Settings
Steering Success System Warning`），而设置行有 **60+** ⇒ "逐行配一个不重复的图标"
**客观做不到**，硬配必然出现同一图标表达两种意思。

**落地方式**：只删调用处的 `icon = CarIcons.*` 实参，**不改组件签名**
（`icon` 保持 `ImageVector? = null`；`SectionEntry` 仍在用 `CarSettingAction(icon = …)`）。
共删 **70 行**（`SettingsScreen` 35 / `DeveloperScreen` 17 / `AboutScreen` 10 /
`DevicesScreen` 8）；`DevicesScreen` 删完后 `CarIcons` 已无引用 ⇒ **import 一并删掉**
（`AboutScreen` 因顶部徽标仍在用，import 保留）。
删完 grep `icon = CarIcons\.|imageVector = CarIcons\.` 复核，剩下的应当只有：
12 个分区入口 + 7 个 `CarButton` + 3 个 `CarIconBadge` + 1 个 `CarIconButton`
+ 1 个 `CarScaffold` 返回按钮 + 1 个 `Icon(imageVector = …)`（AirPlay 预览）
+ `CarDestination` 的 6 个（**零调用**的死元数据）+ 2 个告警图标 + 1 个 `ChevronRight`。

批量删行用**精确行号 + 逐行断言**（`^\s*icon = CarIcons\.\w+,\s*$`，不符就整体中止不写盘），
并用 `newline=""` 读写以免把 CRLF 文件整体转成 LF。
（注：`DeveloperScreen.kt` 工作区本来就是 LF、`SettingsScreen.kt` 是 CRLF，
两者都已确认是**改动前**的状态，不是本次造成的。）


## K. 分区布局：「仪表导航」——**单列垂直流**（PATCH-0097 起；PATCH-0096 曾试双列）

> 分区名 2026-10-19 由「仪表与HUD」恢复为「仪表导航」（`CarSettingsSection.CLUSTER.title`）。
> HUD 导航推送已于 2026-10-18 独立成 `HUD` 分区，不再挂在本分区名下。

⚠️ **本文档 2026-10-13 订正**：本节原写"**用左右两列**"（PATCH-0096 的口径），
但 PATCH-0097（**同一天**）已按车主反馈**改回单列**，代码与本节描述**长期不一致**。
现按代码现状重写。

**历史（两次反转，别再反转第三次）**：

| 时间 | patch | 布局 | 车主反馈 |
| --- | --- | --- | --- |
| 2026-10-11 | PATCH-0096 | **左右两列** | 「我需要将仪表与HUD版块的布局重新设计过，目前看起比较乱」→ 选「左右两列」+「只改这一个分区」 |
| 2026-10-11 | PATCH-0097 | **改回单列** | 真车用下来两列**更难读**：① 列高天然不等（左列候选 2~4 行、右列三个开关）⇒ 眼睛找不到"下一项在哪"；② 阅读顺序被打断（"左看一半、跳回右上看一半"）；③ 同族被列宽拆开 |

**当初为什么试双列**（记录动机，不是建议）：本车 1920×1080 横屏，`CarScreen` 把内容卡在
`contentMaxWidth`(**1120dp**) 内居中 ⇒ 单列时左右各空出约 260px、纵向却要滚两三屏；
而本分区是全场内容最多的。**结论：留白比滚动好读。**

**当前结构：单列一条线，按车主的决策顺序排，每块只回答一个问题**（顺序即下表顺序）：

| # | 分组 | 回答的问题 | 生效方式 |
| --- | --- | --- | --- |
| 1 | 投屏状态 | 现在投上没有 | 只读（置顶） |
| 2 | 投屏与副屏 | 投不投、投到哪块屏 | 会话级，需重连生效 |
| 3 | 仪表内容 | 让 iPhone 画什么 | 立即生效 |
| 4 | 显示时机 | 什么时候显示 | 立即生效 |
| 5 | 画面 | 画面朝向与安全区外绘制 | 立即生效 |
| 6 | 导航安全区 | 画面摆在哪块区域 | 立即生效 |
| 7 | HUD 导航推送 | 仪表上的转向提示推不推、通没通 | 立即生效（**PATCH-0114**，2026-10-13） |

**五条硬约束**（改这个分区前必读）：

1. **别改 `contentMaxWidth`**：那是全局 token，为一个分区单独放宽会破坏「页面宽度一致」。
2. **`AlertDialog` 放哪都行**：`CarChoiceDialog` 走独立窗口，不参与布局，留在函数末尾即可。
3. **同族按钮并排**：「重新检测 / 逐块试屏」两个 `CarButton` 同一行、`weight(1f)` 等分、
   间距 `spaceL`（§B 的"同尺寸档"规则）。**前置条件不满足要置灰不隐藏**
   （「逐块试屏」候选为空时 `enabled = false`）。
4. **⚠️ 同一个设置项只许出现在一个分区**：曾抓到反例 —— `safeAreaDrawOutside`
   （画面绘制到安全区外）在「显示 → 系统栏与画面」与「仪表导航 → 核心安全区」
   **各渲染一次、绑同一字段**，用户改一边另一边跟着变。
   查重命令：`grep -rn "draft\.<字段名>" car/ui/src/main`，>1 处即重复。
5. **⚠️ 「画面」与「导航安全区」不合并**：前者是"窗口里的画面怎么摆"（朝向 /
   允不允许画到区外），后者是"可画区域是哪个矩形"，判据与出口完全不同
   （前者进 `applySettings` 灌呈现层，后者进 `safeArea` 归一化下发 iPhone）。
   合并会重演 PATCH-0094 那次"改一个地方、另一个地方也跟着变"的困惑。

**第 7 块（HUD 导航推送）为什么单独成组、且排在最后**：本分区前六组讲的都是
**仪表副屏投屏**（向 iPhone 声明第二块屏 → 往那块屏开窗出画）；HUD 是**另一条通道**
（iPhone → 车机 `hudbridge` 服务，只推转向提示、**不接管任何画面**）。
两者互不依赖（关掉 HUD 不影响投屏，反之亦然）⇒ 不混进上面任何一张卡；
排在最后与分区标题「仪表与**HUD**」的语序一致。
内容 = **一个开关 + 三行只读回显**（通道 / 连接 / 推送统计）+ 条件出现的「最近一次失败」。
详细取舍（开关是"闸门"不是"断开"、必须接 `start()` 与 `updateSettings()` 两处、
顺手修的 `closed` 复位 bug）见 `PATCHES.md` 的 **PATCH-0114**。

⚠️ **小屏车机未验证**：1024×600 这类屏上的表现需实车确认。
