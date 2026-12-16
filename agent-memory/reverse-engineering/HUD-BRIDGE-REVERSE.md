# GeelyHudAdapter 反编译台账（HUD 桥移植依据）

> 当前配套更新：2026-11-13起DBPLAY与Stewie桥使用`com.stewie.carplay.hudbridge.BIND`和`com.stewie.carplay.hudbridge.ICarPlayHudBridge`。下文旧前缀仅记录原样本，不能用于新包接线；见`docs/HUD-Stewie-Protocol-20261113.md`。

> ⚠️ **勘误（2026-10-10，依 smali 逐字复核）** —— 本文件下列内容**已被推翻，勿再参照**：
> - §4：清空车道事务码 **3 → 12**；另新增实测到的 **11 = 发布车道**。
> - §5.3：`writeLegacy` 字段序列为 **12 个写入**（`int 1, long updatedAtMs, int routeMeters, int routeSeconds, int segmentMeters, int 0, int turnKind, int 0, string currentRoad(空→null), string nextRoad, string null, int 0 ×5`），非原文的 7 字段。
> - §6：**不存在**「`lanePublished` 只发一次」的门闩；该字段只被 `clearLanes` 读取，用于判断“是否有车道需要清”。
> - §7.2：`turnKind` 映射更正为 `2/21/23/53→3`、`4/18/26→5`、`10/12/24/25/27→24`、`13→11`、`14→12`、`47→6`、`48→4`、`49→8`、`50→2`、其他→**0**（`3/5→1`、`1/20/22/52→7`、`6/19→9`、`7 与 28..46→10` 与原表一致）。
> - §7.4：`nativeTurnId` 另有 **13→0x95(149)**、**14→0x96(150)**、**19→0x75(117)** 三条分支；隧道特判 0x74(116)、类型 5→0x78(120)；其余走 `oneOsTurnId(turnKind)` 且仅接受 **101..120**，否则回落到 101。
> - 复核**未发现偏差**的部分：事务码 1/2/10 的语义与探测状态机、现代格式（code 10）字段顺序、`oneOsTurnId` 全表、绑定/重连/停止/`transact` 状态机、车道段写入顺序、三条绑定常量（ACTION/DESCRIPTOR/PACKAGE/SERVICE）。
>
> 完整台账与逐条证据见 `.ai/GEELY-CLUSTER-REVERSE.md`。

> 来源：`Geely/GeelyCarPlay-0.3.2-cs11-routed.apk`，baksmali 2.5.2 反编译。
> 文件：`GeelyCarPlay-反编译/geelycarplay_smali/io/dushu/car/geely/GeelyHudAdapter{,$Companion,Payload}.smali`
> 原始 Kotlin 行数约 285 行（见 SMAP 头 `1#1,285`）。
>
> **本文件只记录实证**。凡未在 smali 中直接读到的，一律标注「未确认」。

## 0. 它做什么

把 CarPlay 的导航**转向提示**（下一步动作 + 车道）推给车机仪表/HUD 侧的
**百度导航 hudbridge 服务**。车机仪表因此能在不接管全屏的情况下显示"前方左转"。

协议是**手写 Parcel + IBinder.transact**（不是 AIDL 生成的 Stub），
接口描述符 `com.juyou.carplay.hudbridge.ICarPlayHudBridge`。

## 1. 常量

| 常量 | 值 |
| --- | --- |
| `ACTION` | `com.juyou.carplay.hudbridge.BIND` |
| `DESCRIPTOR` | `com.juyou.carplay.hudbridge.ICarPlayHudBridge` |
| `PACKAGE` | `com.autonavi.amapauto` |
| `SERVICE` | `com.baidu.naviauto.hudbridge.CarPlayHudBridgeService` |
| `TAG` | `GeelyHudAdapter` |
| magic | `0x48445532`（ASCII “HDU2”） |

⚠️ 包名与类名**不属于同一个 App**：`PACKAGE = com.autonavi.amapauto`（高德车机版），
但服务类名却挂在 `com.baidu.naviauto.hudbridge` 下。这是原版的写法，
**照抄即可**，不要"顺手修正"。

## 2. 绑定（`bind()`）

```
Intent(ACTION).setComponent(ComponentName(PACKAGE, SERVICE))
context.bindService(intent, connection, BIND_AUTO_CREATE /* = 0x1 */)
```

- 守卫：`binding || bound || closed` 任一为真就直接返回（幂等）。
- `bindService` 包在 `runCatching` 里；失败 ⇒ `bound = false`、`binding = false`（可重试）。
- 成功 ⇒ `bound = true`。

## 3. `transact(code, body)` —— 所有发送的统一入口

```kotlin
private fun transact(code: Int, body: (Parcel) -> Unit): Boolean? {
    val target = binder ?: return null
    val request = Parcel.obtain()
    val reply = Parcel.obtain()
    return try {
        request.writeInterfaceToken(DESCRIPTOR)
        body(request)
        if (!target.transact(code, request, reply, 0)) return null
        reply.readException()
        (reply.dataAvail() >= 4) && reply.readInt() != 0
    } catch (...) {
        null          // 异常一律归为 null
    } finally {
        reply.recycle(); request.recycle()
    }
}
```

返回 `null` = 该事务码不被支持（或 binder 没了）；
返回 `true`/`false` = 服务明确受理/拒绝。

## 4. 事务码（全部实证）

| code | 名称 | 用途 |
| --- | --- | --- |
| `1` | 传统导航 | 正文 = 传统格式（见 §5.2） |
| `2` | 停止/清空 | 正文为空 |
| `3` | 清空车道 | 正文为空（见 §5.3） |
| `10` | 现代导航 | 正文 = 现代格式（magic 开头，见 §5.1） |

### 探测顺序（`send()`）

```
if (modernBridge == false)  ->  只用 code 1
else:
    r = transact(10, modernBody)
    if (r == null && binder != null) {        // 10 不被支持
        modernBridge = false
        accepted = (transact(1, legacyBody) == true)
    } else {
        if (r != null) modernBridge = true
        accepted = (r == true)
    }
```

**为什么**：`transact` 返回 `null` 是"服务没实现这个 code"的信号。原版据此
一次性探测并**记住** `modernBridge`，后续不再重复试 code 10。

## 5. 正文格式（`Parcel` 写入顺序，逐字段实证）

### 5.1 现代格式（code 10）

由 `send$lambda$4` 施加，顺序**严格如下**：

```
writeInt(0x48445532)          // magic "HDU2"
writeInt(2)                   // 版本
writeLong(requestId)          // 自增请求号
writeLong(snapshot.sessionId)
writeLong(generation)         // 路线代次（见 §6）
writeInt(0)                   // 保留 A
writeInt(0)                   // 保留 B
writeLegacy(payload, currentRoad)   // 见 §5.3
writeLong(snapshot.revision)
writeInt(0)                   // 保留 C
writeInt(maneuver?.index ?: -1)
writeString("NORMAL")         // 模式
writeString(semantic(maneuver?.type))          // §7.1
writeString("UNKNOWN")        // 未知字段占位
writeString("TYPE_MAPPING")   // 来源标记
writeInt(nativeTurnId(type, description))      // §7.3
writeInt(if (type == 5) 1 else 0)              // followRoad
writeInt(0)                   // 保留 D
```

### 5.3 `writeLegacy` = 传统片段（现代格式内嵌同一个）

由 `send$lambda$4` 在 magic 段调用的 `writeLegacy(parcel, payload, currentRoad)`：

```
writeLong(payload.updatedAtMs)
writeInt(payload.routeMeters)     // 全程剩余米
writeInt(payload.routeSeconds)    // 全程剩余秒
writeInt(payload.segmentMeters)   // 本段剩余米
writeString(currentRoad ?: "")
writeInt(payload.turnKind)        // §7.2
writeString(payload.nextRoad ?: "")
```

⚠️ 顺序必须与实现完全一致；错一个字段后面全部错位。
（原版在 `writeLegacy` 中还对 `currentRoad` 做了取首段/兜底处理，见源码。）

### 5.2 传统格式（code 1）

由 `send$lambda$5` / `send$lambda$6` 施加。字段较少，为 §5.3 的超集/变体，
**以实际实现为准**（本轮移植先做现代格式 + 传统格式两条路径）。

## 6. `send()` 的状态机

```
value = payload(snapshot)            // §8，可能为 null
if (value == null):
    clearLanes("unsupported_maneuver")   // §5.4
    log("context held type=… description=…")
    return

key = (snapshot.sessionId, snapshot.revision)
if (key != routeKey) { generation++; routeKey = key }   // 换路线 ⇒ 代次 +1
request = ++requestId
…探测/发送（§4）…
if (!accepted) { log("navigation rejected request=… session=…"); return }

// 受理后：发车道（仅当车道未发过）
if (!lanePublished && lane != null) → transact(...) 发车道
```

## 7. 映射表（**全部实证**）

### 7.1 `semantic(type: Int?) : String`

| type | semantic |
| --- | --- |
| 1, 20, 22, 52 | `LEFT` |
| 2, 21, 23, 53 | `RIGHT` |
| 3 | `STRAIGHT_AHEAD` |
| 5 | `FOLLOW_ROAD` |
| 51 | `HIGHWAY_CHANGE` |
| 4, 18, 26 | `UTURN_LEFT` |
| 6, 19 | `ENTER_ROUNDABOUT` |
| 7, 28..46 | `EXIT_ROUNDABOUT` |
| 10, 12, 24, 25, 27 | `ARRIVAL` |
| 13 | `KEEP_LEFT` |
| 14 | `KEEP_RIGHT` |
| 11 | `ROUTE_START` |
| 0 或 null | `CONTEXT` |
| 其他 | `UNKNOWN` |

### 7.2 `turnKind(type: Int) : Int`

| type | kind | 说明（推测，未确认） |
| --- | --- | --- |
| 1, 20, 22, 52 | 7 | 左 |
| 2, 21, 23, 53 | 2 | 右 |
| 3, 5 | 1 | 直行/沿路 |
| 4, 18, 26 | 2 | 调头 |
| 6, 19 | 9 | 进入环岛 |
| 7, 10, 12, 24, 25, 27, 28..46 | 10 | 环岛/到达 |
| 11 | 0 | 路线开始 |
| 13 | 7 | 靠左 |
| 14 | 3 | 靠右 |
| 48 | 4 | |
| 49 | 8 | |
| 50 | 2 | |
| 其他 | 3 | 默认 |

⚠️ 上表由 `turnKind` 的 smali 控制流精确还原；"说明"列是我的解读，**仅注释用**。

### 7.3 `oneOsTurnId(kind: Int) : Int`

| kind | oneOsTurnId |
| --- | --- |
| 1 | 0x6d (109) |
| 2 | 0x69 (105) |
| 3 | 0x67 (103) |
| 4 | 0x6b (107) |
| 5 | 0x6c (108) |
| 6 | 0x6a (106) |
| 7 | 0x66 (102) |
| 8 | 0x68 (104) |
| 9 | 0x6f (111) |
| 10 | 0x70 (112) |
| 11 | 0x93 (147) |
| 12 | 0x94 (148) |
| 24 | 0x73 (115) |
| 156 | 0x65 (101) |
| 其他 | -1 |

### 7.4 `nativeTurnId(type: Int?, description: String) : Int`

```
instruction = description.replace(Regex("\\s+"), "")
if (type in listOf(0, 3, 5) && instruction in setOf("进入隧道", "驶入隧道", "通过隧道"))
    return 0x74                                // 隧道特判，优先
if (type == 5) return 0x78                     // 沿路
return oneOsTurnId(turnKind(type))
         .takeIf { it in 0x65..0x78 }          // 101..120
         ?: 0x65                               // 兜底 = 101
```

## 8. `payload(snapshot) : GeelyHudPayload?`

```kotlin
val maneuver = snapshot.maneuver
val mapped = maneuver?.let { turnKind(it.type) } ?: 0
val turn   = if (mapped == 0) 0x9c else mapped      // 0x9c = 156
if (oneOsTurnId(turn) !in 0x65..0xc0) return null    // 不支持的转向 ⇒ 不发
return GeelyHudPayload(
    updatedAtMs   = snapshot.updatedAtMs,
    routeMeters   = maneuver.remainingMeters?.coerceIn(0, Int.MAX_VALUE) ?: 0,
    routeSeconds  = maneuver.remainingSeconds?.coerceIn(0, Int.MAX_VALUE) ?: 0,
    segmentMeters = maneuver.distanceMeters?.coerceIn(0, Int.MAX_VALUE) ?: 0,
    turnKind      = turn,
    nextRoad      = maneuver.road ?: "",
)
```

字段名来源：`GeelyHudPayload(updatedAtMs, routeMeters, routeSeconds, segmentMeters, turnKind, nextRoad)`。

## 9. `clearLanes(reason)`

发一个 code **3** 的空正文事务（清空车道显示）。
原版在 §6 的"不支持转向"分支调用它。

## 10. `stop()` / `close()`

- `stop()`：发停止事务（code **2**），然后若有 `pendingStop` 且无当前快照则解绑。
- `close()`：置 `closed = true`，`onSnapshot(null)`，`mainHandler.post { unbind }`。
- 实现 `AutoCloseable`。

## 11. 车道数据（`GeelyLaneGuidance` / `GeelyLane`）

`send$lambda$11` 实证的写入顺序：

```
writeLong(++requestId)
writeLong(generation)
writeInt(lane.eventId)
writeInt(maneuver?.index ?: -1)
writeLong(snapshot.updatedAtMs)
writeInt(1)                        // 常量（含义未确认）
writeInt(lane.lanes.size)
for (item in lane.lanes) {
    writeInt(item.index)
    writeInt(item.anglesDegrees.size)
    for (a in item.anglesDegrees) writeInt(a)
    writeInt(if (item.highlightAngle != null) 1 else 0)
    item.highlightAngle?.let { writeInt(it) }
    writeString(when (item.status) { 0 -> "NOT_GOOD"; 1 -> "GOOD"; else -> "PREFERRED" })
}
```

## 12. 与 DBPlay 的对接难点（**移植前必须解决**）

原版的数据源是它**自己的** `GeelyNavigationSnapshot`（原版直接从
CarPlay 协议 / 它自己的导航解析里拿）。DBPlay 侧：

1. **上游 `:shared` 是否有等价的导航 turn 数据？** 需核实（本轮未查）。
   若无，HUD 桥只能"架子先行、数据后接"。
2. 本移植**不碰** `:shared`（第 0 条之二：同步上游需用户明确许可；
   且改上游要登记 PATCH）。
3. 因此方案是：`:car:api` 定义 `CarHudBridge` 契约 + `CarHudFrame` 数据类；
   `:car:platform-geely` 实现协议；**数据由上层按现有能力喂**。
   若暂时没有导航源，接口先接好、默认不发送（零副作用）。

## 13. 未确认项（不要当成事实）

- `writeLegacy` 对 `currentRoad` 的**具体加工**（取首段？截断？）—— 只读到"传入前有处理"。
- 传统格式（code 1）的**完整字段表** —— 本轮只读到现代格式全文。
- `writeInt(1)`（车道段）与 `"UNKNOWN"` / `"TYPE_MAPPING"` 的**语义** —— 只知道要照写。
- 各 `turnKind` 数字对应的**中文转向含义** —— §7.2 的"说明"列是解读，非实证。
