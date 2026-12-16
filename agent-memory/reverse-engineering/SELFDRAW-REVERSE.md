# GeelySelfDraw 自绘仪表导航 —— 逆向台账（1:1 移植依据）

> 来源：`GeelyCarPlay-反编译/geelycarplay_smali/io/dushu/car/geely/`，baksmali 2.5.2。
> 本文件**只记录 smali 实证**。凡未直接读到的，标「未确认」。
> 建立日期：2026-10-07。对应 DBPlay 侧 PATCH-0017（自绘系统 + 设置界面）。

## 0. 它做什么

把 CarPlay 的导航数据，**自己画在仪表副屏上**：
- **仪表导航卡片**（`card`）—— 转向箭头 + 距离 + 道路名
- **全屏导航卡片**（`fullScreenCard`）—— 加剩余里程/时间
- **HUD 导航区域**（`hud`）—— 转向箭头 + 距离 + 道路
- **车道提示**（`lanes`）—— 车道条
- **旧版自定义区域**（`extension`）

原版还有一个**独立悬浮窗**输出通道（"independent 2038 source window"），
用 `WindowManager` + `LayoutParams` 直接往副屏投窗口（需悬浮窗权限）。

> 与 DBPlay 的关系：这是 §2.5 那个 iAP2 导航解码器（`Iap2RouteState`）的**下游消费者**。
> 我们移植了 HUD 桥（PATCH-0016），但没移植这套**渲染层**，所以本次补齐。

---

## 1. 坐标系（**关键**）

**统一源坐标系 = 1920×1080**。`GeelySelfDrawOverlayView.onDraw` 实测：

```smali
canvas.scale(getWidth()/1920.0f, getHeight()/1080.0f)   # 0x44f00000=1920f, 0x44870000=1080f
```

⇒ 所有 `GeelySourceRect` 坐标都是 **1920×1080 源坐标**，不是物理屏坐标。

### 1.1 预置矩形常量（✅ 全部 smali 实证）

| 常量 | 位置 | x | y | w | h | 十六进制 |
| --- | --- | --- | --- | --- | --- | --- |
| `GeelySourceRect.HUD` | `GeelySourceRect.<clinit>` | 0 | 720 | 728 | 186 | `0x2d8`,`0xba`,`0x2d0` |
| `GeelySelfDrawPainter.MENU_SOURCE` | `GeelySelfDrawPainter.<clinit>` | 720 | 728 | 437 | 360 | `0x1b5`,`0x168` |
| `GeelyClusterSafeArea.DEFAULT` | `GeelyClusterSafeArea.<clinit>` | 0 | 0 | 1865 | 660 | `0x749`,`0x294` |

**HUD 默认** `(0,720,728,186)` —— 与设置界面文案「必须位于源矩形 (0,720) 728×186 内」**完全吻合** ✅

> `GeelySourceRect` 字段声明顺序 `x, y, width, height`；
> `invoke-direct {v0, v3, v4, v1, v2}` ⇒ `x=v3=0, y=v4=720, w=v1=728, h=v2=186`。

---

## 2. `GeelySelfDrawSettings`（✅ 10 个构造参数）

```smali
constructor <init>(ZZZZ GeelySourceRect, GeelySourceRect, GeelySourceRect, Z GeelySourceRect, Integer)
```

| # | 字段 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | `cardEnabled` | Z | `false` | 仪表导航卡片开关 |
| 2 | `hudEnabled` | Z | `false` | HUD 导航区域开关 |
| 3 | `extensionEnabled` | Z | `false` | 旧版自定义区域开关 |
| 4 | `lanesEnabled` | Z | `false` | 车道提示开关 |
| 5 | `card` | `GeelySourceRect` | — | 仪表卡片源坐标 |
| 6 | `hud` | `GeelySourceRect` | `HUD`(0,720,728,186) | HUD 区域源坐标 |
| 7 | `extension` | `GeelySourceRect` | — | 旧版区域源坐标 |
| 8 | `fullScreenCardEnabled` | Z | `false` | 全屏卡片开关 |
| 9 | `fullScreenCard` | `GeelySourceRect` | — | 全屏卡片源坐标 |
| 10 | `laneCardY` | `Integer?` | `null` | 全屏车道条源 Y（可空=不输出） |

> 无参构造用 `DefaultConstructorMarker` + 掩码 `0x3ff`(=10 位全默认) ⇒ **全部走默认值**。
> `card` 与 `fullScreenCard` 在构造里有 `checkNotNullParameter` ⇒ **非空**。

---

## 3. `GeelySelfDrawStore` 持久化键（✅ 全部 smali 实证）

`PREFIX = "self_draw_"`，SharedPreferences：

| 键名 | 类型 | 含义 |
| --- | --- | --- |
| `geely_cluster_safe_area` | String | 安全区 `x,y,w,h`（逗号分隔，实测 `const-string ","`） |
| `self_draw_card_enabled` | Bool | 仪表卡片开关 |
| `self_draw_hud_enabled` | Bool | HUD 开关 |
| `self_draw_extension_enabled` | Bool | 旧版区域开关 |
| `self_draw_lanes_enabled` | Bool | 车道开关 |
| `self_draw_fullscreen_card_enabled` | Bool | 全屏卡片开关 |
| `self_draw_lane_card_y` | Int | 全屏车道条 Y |
| `self_draw_hud_cleared` | Bool | HUD 已清空标记 |
| `self_draw_media_strip_enabled` | Bool | 媒体条开关（设置界面未暴露） |

> 区域值用 `"card"` / `"hud"` / `"extension"` / `"fullscreen_card"` 作为**子键**
> （即形如 `self_draw_<区域名>_rect`，具体拼法见 `GeelySelfDrawStore` 的读写方法，**待逐方法核实**）。

---

## 4. `SelfDrawTurn` 枚举（✅ 20 个值，声明顺序）

```
UNKNOWN, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT,
STRAIGHT, FOLLOW_ROAD, UTURN, UTURN_RIGHT, KEEP_LEFT, KEEP_RIGHT,
ROUNDABOUT, ROUNDABOUT_EXIT, ROUNDABOUT_UTURN, TUNNEL, WAYPOINT, START, ARRIVAL
```

---

## 5. ⭐ `GeelySelfDrawContent.Companion.classify()` —— 转向码映射表

**这是本次最重要的发现**。原版用 `GeelyManeuver.getType()` 的数字码分类，
这正是 PATCH-0016 推断字段号的**实证替代品**。

### 5.1 数字码 → 枚举（✅ 从 if-else 链逐条读出）

| 数字码 | 枚举 | 备注 |
| --- | --- | --- |
| `0x00` (0) | `TUNNEL`⚠️ | 见 §5.2 修正 |
| `0x04` (4) | `WAYPOINT` | |
| `0x06` (6) | `FOLLOW_ROAD` | |
| `0x07` (7) | `WAYPOINT` | |
| `0x0b` (11) | `START` | |
| `0x0c` (12) | `WAYPOINT` | |
| `0x0d` (13) | `STRAIGHT` | |
| `0x0e` (14) | `STRAIGHT` | |
| `0x12` (18) | `ROUNDABOUT` | 落在 0x12..0x1a 区间判定 |
| `0x13` (19) | `ROUNDABOUT_UTURN` | |
| `0x14` (20) | `SHARP_LEFT` | |
| `0x15` (21) | `SHARP_LEFT` | |
| `0x16` (22) | `SHARP_LEFT` | |
| `0x17` (23) | `SHARP_LEFT` | |
| `0x18` (24) | `WAYPOINT` | |
| `0x19` (25) | `WAYPOINT` | |
| `0x1a` (26) | `ROUNDABOUT` | |
| `0x1b` (27) | `WAYPOINT` | |
| `0x1c` (28) | `ROUNDABOUT_UTURN` | |
| `0x2f` (47) | `SHARP_LEFT` | |
| `0x30` (48) | `SHARP_RIGHT` | |
| `0x31` (49) | `SHARP_LEFT` | |
| `0x32` (50) | `SHARP_LEFT` | |
| `0x34` (52) | `STRAIGHT` | |
| `0x35` (53) | `STRAIGHT` | |
| `0xb5` (181) | `UTURN_RIGHT` | 与 `0` 一起判，见下 |
| `0x12..0x1a` 之外的 4/6/7/12/24/25/27 | `WAYPOINT` | |
| 其余 | `UNKNOWN` | |

**区间判定**（`UTURN_RIGHT`）：`0 <= type < 0xb5(181)` 或 `type == 0xb5` 时进入，
再判具体 ⇒ 与 `0` 组合。**这条读法不确定，标 ⚠️**。

**区间判定**（`ARRIVAL`）：`0x1c <= type < 0x14`？—— 实测 smali 是
`if-gt v1(0x1c), v8` / `if-ge v8, v14`（v14 此处被复用为其它值），
⇒ **ARRIVAL 的触发条件未坐实**，标 ⚠️。

**区间判定**（`ROUNDABOUT_EXIT`）：`type == 0x1c` 或落在 `0x12..0x1a` ⇒ 见上。

### 5.2 中文描述正则兜底（✅ 完整读出，优先级**高于**数字码）

原版**先**按描述匹配，命中即返回；否则再走数字码。

| 顺序 | 正则 / 字面量 | 枚举 |
| --- | --- | --- |
| 1 | `^(向右前方\|右前)(行驶转入.*)?$` | `SLIGHT_RIGHT` |
| 2 | `^(向左前方\|左前)(行驶转入.*)?$` | `SLIGHT_LEFT` |
| 3 | `^(靠右\|保持右侧\|沿右侧).*$` | `KEEP_RIGHT` |
| 4 | `^(靠左\|保持左侧\|沿左侧).*$` | `KEEP_LEFT` |
| 5 | `继续前行` / `继续行驶` / `沿当前道路继续行驶` | `FOLLOW_ROAD` |
| 6 | `进入隧道` / `驶入隧道` / `通过隧道` | `TUNNEL` |
| 7 | `^(到达\|抵达\|经过\|途经\|通过)(途经点\|途径点\|经由点\|中途点).*$` | `WAYPOINT` |
| 8 | `^(进入\|驶入\|通过).{0,60}隧道(?:[，,。].*\|[0-9]+(\.[0-9]+)?(公里\|米))?$` | `TUNNEL` |
| 9 | `^(继续前行\|保持直行\|继续行驶\|继续直行\|沿当前道路继续行驶)(?:约?[0-9零一二三四五六七八九十百千万]+(\.[0-9]+)?(公里\|千米\|米\|km\|m))?(?:[，,。].*)?$` | `FOLLOW_ROAD` |

⚠️ 注意 8/9 与 5/6 是**两套**（一套严格带距离后缀、一套字面量），
说明 `classify` 里可能调用了两次正则匹配（先 `description`、后 `rawDescription`）。
**具体哪个参数喂哪套未坐实**，标 ⚠️。

### 5.3 归一化

`classify` 开头对描述做 `Regex("\\s+").replace(desc, "")` ⇒ **先去掉全部空白**再匹配。
`const/16 v7, 0xa` = 长度 10 的阈值（短描述跳过某些判定）。

---

## 6. `GeelySelfDrawContent`（✅ 8 个构造参数）

```smali
constructor <init>(SelfDrawTurn, String distance, String road,
                   String remainingDistance, String remainingTime,
                   List lanes, int roundaboutExit, boolean leftHandTraffic)
```

| # | 字段 | 类型 |
| --- | --- | --- |
| 1 | `turn` | `SelfDrawTurn` |
| 2 | `distance` | `String` |
| 3 | `road` | `String` |
| 4 | `remainingDistance` | `String` |
| 5 | `remainingTime` | `String` |
| 6 | `lanes` | `List` |
| 7 | `roundaboutExit` | `int` |
| 8 | `leftHandTraffic` | `boolean` |

由 `Companion.from(GeelyNavigationSnapshot, long nowMs)` 构造（`OverlayView.onDraw` 实测：
`currentTimeMillis()` 传入 ⇒ **内容带时间戳**，用于过期判定）。

---

## 7. `GeelySelfDrawOverlayView`（✅ 方法清单）

```
<init>(Context)
onConfigurationChanged(Configuration)      # 配置变化重取尺寸
onDetachedFromWindow()                     # 移除 animation / expiry 回调
onDraw(Canvas)                             # 主绘制：scale → Painter.draw
refreshSettings()                          # 重读 Store
setFullScreen(boolean)
setNightMode(boolean)
update(GeelyNavigationSnapshot)            # 喂数据 + 触发 animation/expiry
```

- `animation` = `Runnable`（`animation$lambda$0`）—— 动画帧刷新
- `expiry` = `Runnable`（`expiry$lambda$1`）—— **导航过期自动清空**
  （对应设置文案「导航结束、连接断开或信息过期后自动清空」）

---

## 8. `GeelySelfDrawPainter`（✅ 方法清单 + 常量）

```
arrow(Canvas, SelfDrawTurn, f,f,f, int, boolean, GeelySelfDrawContent)
background(Canvas, GeelySourceRect, GeelySelfDrawPalette, int)
baseCard(Canvas, GeelySelfDrawContent, GeelySelfDrawPalette, long) -> boolean
lanes(Canvas, List, f,f,f,f, int, boolean, f)
measure(String, float) -> float
paintFor(String, float, int) -> TextPaint
region(Canvas, GeelySourceRect, Function0)
textRow(Canvas, String, f,f,f,f, int, long, boolean, boolean, boolean) -> boolean
draw(Canvas, GeelySelfDrawSettings, GeelySelfDrawContent, boolean, long, boolean) -> boolean
drawMenuBackground(Canvas, boolean)
laneCardRect(int, int) -> GeelySourceRect
```

### 8.1 尺寸/字号常量（✅ 实测，float 十六进制）

| 值 | 出现次数 | 用途推测 |
| --- | --- | --- |
| `50.0f` (`0x42480000`) | 4 | 箭头尺寸（文案：「箭头 50×50」✅ 吻合） |
| `10.0f` (`0x41200000`) | 2 | 间隔（文案：「间隔 10」✅ 吻合） |
| `40.0f` (`0x42200000`) | 1 | 两端留白（文案：「两端 40」✅） |
| `93.0f` | — | 高度（文案：「高度 93」✅，未在常量里直接见，可能算出） |
| `364.0f` (`0x43b60000`) | 2 | 源 Y 相关 |
| `228.0f` (`0x43640000`) | 2 | 源 Y 相关 |
| `328.0f` / `80.0f` / `56.0f` | 1 | 布局间距 |
| `145.0f` / `126.0f` / `121.0f` / `113.0f` | 1 | 字号/行距 |
| `26.0f` / `25.0f` / `21.5f` / `19.0f` / `18.0f` / `16.0f` | 1 | 字号梯度 |

> 文案原文（`GeelySelfDrawSettingsActivity`）：
> 「高度93，箭头50×50、间隔10、两端40，整体横向居中」——**与常量一一对上** ✅

### 8.2 `GeelySelfDrawPalette`（3 字段）

```smali
constructor <init>(int background, int foreground, int secondary)
```
明/暗两套由 `setNightMode` 切换（具体色值**未在 Palette 内硬编码**，
应在 `OverlayView.onDraw` 调用点构造，**待补**）。

---

## 9. `GeelySelfDrawOutputWindow`（✅ 独立窗口通道）

```smali
constructor(Context, Display, GeelyDisplaySelection, Function1 diagnostic)
```

- 字段：`manager: WindowManager`、`layoutParams: WindowManager$LayoutParams`、
  `view: GeelySelfDrawOverlayView`、`displayContext: Context`、`shown/closed: Boolean`
- 方法：`show() -> boolean`、`close()`、`refreshSettings()`、`setFullScreen(bool)`、
  `setNightMode(bool)`、`update(snapshot)`、`getLayoutParams()`
- **实测日志字符串**：
  - `"SelfDraw: independent 2038 source window ready"`
  - `"SelfDraw: 2038 unavailable "` + `"; using presentation"`

⇒ **两条输出通道**：优先独立悬浮窗（"2038"），**不可用则回退 Presentation**。
`2038` 疑为窗口类型/显示 ID 常量，标 ⚠️ **未坐实**。

---

## 10. 设置界面（两个 Activity，纯代码构建，**无 layout XML** ✅ 实证）

`res/layout/` 只有 18 个系统通知类布局，**无任何设置页布局** ⇒ 全部 `LinearLayout` + `TextView` 手搓。

### 10.1 `GeelyClusterSettingsActivity`（2453 行 smali）

控件统计（实测）：`TextView×44`、`View×34`、`LinearLayout×21`、`Button×16`、
`EditText×12`、`Switch×8`、`ScrollView×5`。

文案（✅ 全部实证，`\uXXXX` 已解码）：

| 原文 | 用途 |
| --- | --- |
| 选择仪表 HDMI 输出 | 分组标题 |
| 未检测到显示器 | 无屏 |
|  · 主屏（不可用于仪表） /  · 副屏 | 屏幕列表后缀 |
| 当前仪表输出 ID 不可用 | 校验失败 |
| 当前车机不支持此仪表输出 | 校验失败 |
| 可用；更改 ID 后下次连接 CarPlay 生效 | 成功提示 |
| 当前版本仅支持 1920×1080 仪表画布 | 约束 |
| 仪表输出 ID ： | 回显 |
| 核心区域 ×，位置 ( , ) | 安全区回显 |
| 仪表地图与安全区域 | 分组标题 |
| 启用仪表全屏地图（默认开启） | Switch |
| 关闭后立即退出仪表全屏地图。若连接时已启用，重新开启可在本次连接生效；若连接时关闭，需重新连接 CarPlay。更换 HDMI 输出 ID 也需重新连接。 | 说明 |
| 拖动矩形或角点调整导航核心内容的位置。仪表输出区域为 1920×1080，上方 720 像素显示地图；调整在下次 CarPlay 连接时生效。 | 说明 |
| 手动输入坐标 | 按钮 |
| 恢复吉利默认安全区域 | 按钮 |
| 在仪表预览／关闭预览 | 按钮 |
| 导航卡片与 HUD | 分组标题 |
| 完成 | 按钮 |
| `Cluster coordinates: x,y,width,height` | 手动输入对话框 hint |
| 校准预览不可用: | 错误 |

### 10.2 `GeelySelfDrawSettingsActivity`（4834 行 smali）

**4 个 tab**（✅ 实证）：

| tab | 内含 |
| --- | --- |
| **显示控制** | 仪表导航卡片 / 全屏导航卡片 / HUD 导航提示 / 车道提示（4 个 Switch） |
| **位置校准** | 仪表卡片、全屏卡片、HUD 区域、全屏车道条的源坐标（x/y/w/h） |
| **效果预览** | 样例展示 + 切换预览明暗主题（`SourcePreview` 内部类） |
| **高级** | 输出权限（悬浮窗）、旧版自定义区域、恢复原厂导航位置 |

关键文案（✅）：

- 「仪表导航卡片」→「普通仪表模式显示转向箭头、距离和道路信息。」
- 「全屏导航卡片」→「全屏地图模式显示导航卡片，并附带剩余里程与时间；剩余信息固定显示。」
- 「HUD 导航提示」→「在 HUD 导航区域显示转向箭头、距离和道路信息。」
- 「车道提示」→「收到车道数据时显示在 HUD 和全屏仪表中。全屏车道位置可在"位置校准"中设置；未收到数据时保持隐藏。」
- 「导航结束、连接断开或信息过期后自动清空。上述开关不控制仪表地图视频；卡片背景与图标跟随车机明暗主题。」
- 「允许悬浮窗权限可提高独立导航输出的兼容性。权限不足时使用兼容方式，是否正常显示需要在车机上确认。」
- 「管理悬浮窗权限」→ `android.settings.action.MANAGE_OVERLAY_PERMISSION` + `package:`
- 「车机未提供此权限页面」
- 「如果同时使用 HUD 桥或 iPhone 绘制的导航卡片，请避免在同一区域重复显示。各输出方式可在上一级仪表设置中管理。」
- 「自定义剩余信息」→「保留已有自定义区域。常规使用建议开启全屏导航卡片，由卡片统一显示剩余信息。」
- 「恢复原厂导航位置？」→「恢复仪表卡片、全屏卡片和 HUD 的位置与大小。显示开关和全屏车道条位置保持当前设置。」
- 「填写源画布坐标和尺寸，不是物理仪表的显示位置。」
- 「填写HUD内导航子区域。必须位于源矩形(0,720)728×186内。」
- 「全屏车道条顶部源Y」→「高度93，箭头50×50、间隔10、两端40，整体横向居中。填写你确认的顶部源坐标；未配置时不输出。」
- 「请输0～627的源Y」 → ⚠️ **627 = 720-93**，即全屏车道条源 Y 的合法上限 ✅ 自洽
- 「请输⼊有效源区域；HUD导航区域必须位于已知HUD取画范围內」

---

## 10.3 数据链路（✅ 完整打通）

```
Iap2Frame
  → GeelyNavigationOutput.onFrame(long, Iap2Frame)
      → newRoute(): Iap2RouteState          # TLV 解码状态机
          → Iap2Maneuver / Iap2RouteChange / Iap2LaneDecoder
      → publish(long) → GeelyNavigationSnapshot
          → GeelySelfDrawContent.Companion.from(snapshot, nowMs)
              → classify(maneuver) → SelfDrawTurn
          → GeelySelfDrawPainter.draw(canvas, settings, content, fullScreen, now, night)
```

`GeelyNavigationOutput` 方法（✅ 实证）：
```
begin(long) / clear(long) / clearAll()
onFrame(long, Iap2Frame)        # ★ 唯一入口
snapshot(long) -> GeelyNavigationSnapshot
newRoute() -> Iap2RouteState    # private
publish(long) / reportLifecycle(boolean)   # private
```
回调钩子（构造参数，全可空）：`onChange(Snapshot)`、`onRouteActive(Boolean)`、
`onTrace(String)`、`clockMs()`、`nanoTime()`。

### 10.3.1 `GeelyNavigationSnapshot`（✅ 13 字段）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `expiresAtMs` | `long` | **过期时刻**（`from()` 里 `if-ltz` 判 `>=0` 才有效） |
| `maneuver` | `GeelyManeuver?` | 当前机动 |
| `lane` | `GeelyLaneGuidance?` | 车道引导 |
| `currentRoad` | `String` | 当前道路 |
| `destination` | `String` | 目的地 |
| `maneuverIndices` | `List` | 机动序号列表 |
| `maneuverState` | `Integer?` | |
| `routeState` | `Integer?` | |
| `arrivalEpochSeconds` | `Long?` | 到达时刻 |
| `revision` / `sessionId` / `updatedAtMs` | `long` | 版本/会话/更新时间 |
| `source` | `String` | 来源标识 |

### 10.3.2 `GeelyManeuver`（✅ 14 字段，**= iAP2 导航在车机侧的完整模型**）

| 字段 | 类型 | 备注 |
| --- | --- | --- |
| `type` | `int` | ★ **转向码**，喂 §5.1 映射表 |
| `description` | `String` | ★ 中文描述，喂 §5.2 正则 |
| `distanceMeters` | `int` | 到下一动作的距离 |
| `road` | `String` | 道路名 |
| `index` | `int` | 机动序号 |
| `drivingSide` | `int` | 驾驶侧（左/右舵） |
| `remainingMeters` | `Long?` | 剩余里程 |
| `remainingSeconds` | `Long?` | 剩余时间 |
| `exitInfo` | `String` | 出口信息 |
| `exitAngle` | `Integer?` | 出口角 |
| `junctionAngle` | `Integer?` | 路口角 |
| `junctionAngles` | `List` | 路口角列表 |
| `junctionType` | `Integer?` | 路口类型 |
| `arrivalEpochSeconds` | `Long?` | 到达时刻 |

⚠️ `GeelyManeuver` 与 `Iap2Maneuver` **字段一一对应**（多出 `distanceMeters`/`drivingSide`/`index`）。
⇒ **`Iap2Maneuver` 是 iAP2 解码产物，`GeelyManeuver` 是其投影**。

### 10.3.3 `GeelyLaneGuidance` / `GeelyLane`（✅）

```
GeelyLaneGuidance: eventId:int, instruction:String, laneCount:int, lanes:List<GeelyLane>
GeelyLane:         anglesDegrees:List, highlightAngle:Integer?, index:int, status:int, unknownFields:Map
```

**车道有效性校验**（`Companion.from` 实测）：
`1 <= laneCount < 13`（`const/16 v8, 0xd`）**且** `lanes.size == laneCount`
**且** `lanes.map{index}.toSet() == (0 until laneCount).toSet()` ⇒ 否则视为无效、返回空列表。
⇒ 这道校验很严，说明**原版对车道数据不信任**（与我们"车道恒空"的保守做法一致）。

---

## 10.4 `Iap2RouteState` 的 TLV id 常量（✅ 实测统计）

`Iap2RouteState.smali` 中出现 `const/16, 0xNN` 的频次（**已去掉 0x5201/0x5202/0x5204 端点号**）：

| id | 次数 | id | 次数 | id | 次数 |
| --- | --- | --- | --- | --- | --- |
| `0x0` | 16 | `0xa` | 10 | `0x8` | 8 |
| `0xd` | 4 | `0x9` | 4 | `0x6` | 4 |
| `0x10` | 3 | `0x1` | 3 | `0xb`/`0x7` | 2 |
| `0x20` | 2 | `0x14` | 2 | `0x12` | 2 |
| `0xf`/`0xe`/`0xc` | 1 | `0x40` | 1 | `0x18`/`0x17`/`0x13`/`0x11` | 1 |

> ⚠️ **频次 ≠ 字段映射**。`0x0` 出现 16 次多是循环/边界判断。
> **完整 id→字段映射仍需逐段读完 142KB**（§11 第 1 条）。

### 10.4.1 `RouteTlv`（✅ 完整）

```smali
RouteTlv(id: int, value: byte[])
  unsigned()    -> long    # 大端累加：for b: acc = (acc<<8) | (b & 0xff)
  signedAngle() -> int     # = unsigned() 的有符号解释
  text()        -> String  # 逐字节累积，遇 0x00 截断；UTF-8 解码
```

### 10.4.2 `routeTlvs(data)` 解析器（✅ 完整）

```
循环：
  len = u16(data, off)        # 含 4 字节头
  id  = u16(data, off+2)
  value = data[off+4 .. off+len]
约束：len >= 4 且不越界，否则整段放弃
```

---

## 11. 未坐实项（**不要当事实用**）

1. **`ARRIVAL` 的触发区间**：`if-gt v1(0x1c), v8` / `if-ge v8, v14` 两条边界，
   第二操作数被复用，**实际区间未坐实**。
2. **`UTURN_RIGHT` 的 `0xb5` 语义**：与 `0` 组合判定的读法不确定。
3. **`0x00(TUNNEL)`**：`0` 号码出现在多处（含 WAYPOINT 分支），
   **不能简单认定 `0 → TUNNEL`**；实际由 §5.2 的正则先命中。
4. **两套正则分别喂哪个参数**（`description` vs 另一字段）。
5. **`GeelySelfDrawOutputWindow` 的 `2038`** 具体含义（窗口类型？display id？）。
6. **`Palette` 的明/暗色值**：未在 Palette 类内硬编码，在调用点构造。
7. **`GeelySelfDrawStore` 区域值的完整键拼法**（只确认了顶层键名与子键词干）。
8. **`GeelySelfDrawContent.Companion.from` 如何填 9 个字段**（尤其
   `remainingDistance`/`remainingTime`/`leftHandTraffic` 的来源字段号）——
   **这是与 PATCH-0016 iAP2 解码对齐的关键，下一步该做**。

---

## 12. 对 DBPlay 的落地建议

| 优先级 | 事项 |
| --- | --- |
| **P0** | 用 §1 坐标系 + §2 字段 + §3 键名，建 DBPlay 侧 `CarSelfDrawSettings` / `CarSourceRect` |
| **P0** | 用 §5.1/§5.2 的映射表替代 PATCH-0016 的**推断**字段号（含中文描述兜底，容错更强） |
| P1 | 渲染层按 §8 常量复刻（箭头 50、间隔 10、两端 40、横向居中） |
| P1 | §9 的两条输出通道（独立窗口优先、Presentation 回退） |
| P2 | §10 两个设置界面按 DBPlay Design Token 重写 |
| P3 | §11 各未坐实项逐条核实 |
