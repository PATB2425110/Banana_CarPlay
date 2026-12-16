# 领克多车道链修复（2026-11-13）

## 结论与归责

**此前不是“已经做完多车道但用户没显示”。原踏板和本轮之前的 `0.1.0-lynk.1` 只有车道占位，不能显示出完整车道 JSON。**

实际核代码得到：

1. DBPlay 的 iAP2 `0x5204` 解码已经保留完整 lane 列表，含 index、angles、highlightAngle；`CarPlayNavigationHudClient` 将其送入 `CarHudGuidance.lanes`；`GeelyHudBridge.sendLanes` 确实发送 code11。这条源链不是完全没做。
2. 桥的 `CarPlayHudBridgeService.b(Parcel)` 原先读到 index、角度、highlight 后全部丢弃，`f` 是空类；`g` 只留 active/generation/列表。`FakeBaiduLbsService.c()` 只取列表 `size()`，不发事件；BridgeRuntime 的 known/replay 没有 lane listener。这是**桥端实现缺失**，不是“已接收 code11 就能显示”。另已确认DBPlay自己的Snapshot/Canvas同样缺少车道显示，现已补数据转换和真实箭头绘制，包含推荐方向、未知槽位、分叉/回头与清空。
3. DBPlay 发送端还有独立 bug：lane 事务失败也更新 `lastSentLanes`，且内容去重可能挡住重试；换路线但车道内容相同也没有重发新 generation。已在车道局部修复。

此次补齐到“完整 reader → 有界模型 → 领克 LBS lane JSON → 订阅/差分/关闭/重放”。**没有设备安装、Android ART、实际 Binder、真实 NaviService 或 HUD 显示测试；不能宣称实车已显示成功。**

## 接收端证据（完整 Smali 静态代码，不是运行日志）

核对目录：

`C:\Users\17900\Desktop\DBPLAY改\研究结果\盒子_踏板_星越L_分析_20261113\sources\lynk\smali-classes\com\baidu\naviauto`

| 文件/方法 | 已核对事实 |
|---|---|
| `imaplbs/data/DataParserFactory.smali` | `add_on_lane_info_change_listener` 对应 `LaneInfoParam`，存在对应 remove |
| `imaplbs/inner/bean/LaneInfoParam.smali` | Gson SerializedName 为 `status`、`laneInfo` |
| `imaplbs/bean/LaneInfo.smali` | remainDistance、position、itemList |
| `imaplbs/bean/LaneItem.smali` | directionList、laneTypeInfo、laneVariationType |
| `imaplbs/bean/LaneDirection.smali` | direction、validType |
| `imaplbs/bean/LaneTypeInfo.smali` | laneType、isBright |
| `imaplbs/inner/MapAutoAPI$9.smali` | 解码后调用 OnLaneInfoChangeListener.onLaneInfoUpdated(status,laneInfo) |
| `lbsadapter/handler/LBSMapEventHandler$2.smali` | onLaneInfoUpdated → TransformUtil.transformLaneInfo → onLanesInfoChanged |
| `lbsadapter/utils/TransformUtil.smali` | status=2 明确关闭；laneInfo 为 null 会直接报错；itemList 下标成为 laneIndex；方向1/front、2/left、3/right、4/back；validType1/passable、2/impassable；laneType1/normal |
| `lbsadapter/constant/Consts$LaneInfo.smali` | 94项顺序敏感字符串映射；未知 key 返回-1。普通车道没有 `.normal.highlight`；isBright 不是普通车道推荐方向标记 |

未增加普通 `30407` 广播，未把 `3418` 与 `3407` 混用；没有新增 TBT start/stop 或媒体逻辑。

## 双方契约

### 身份及能力

- code13：同步 flags=0，当前配套descriptor `com.stewie.carplay.hudbridge.ICarPlayHudBridge`，无 body；reply `writeNoException` + String `DBPLAY_LYNK_BRIDGE_V1`。本文早期版本使用旧前缀；当前协议见`HUD-Stewie-Protocol-20261113.md`。不因此重新启用扩展车道。
- 新增 code14：同 descriptor/flags/body，reply `writeNoException` + String **`DBPLAY_LYNK_LANES_V1`**，transact 返回 true。
- code13 V1 兼容旧配套版，**不能区分旧占位桥**。主会话已在DBPlay要求code13与code14同时匹配；旧占位桥会明确提示更新至lynk.2，不会默默宣称具备车道能力。

### code11 / code12

code11：sequence long、generation long、group int、timestamp long、active int、count int；每车道 index int、angleCount int、angles int[]、highlight String。既有字段顺序完全保持。

- 最多16项/每项8角度；index 0..255 且唯一；原始角度接受完整signed16，highlight须与本车道某个角度精确canonical等价。仅[-360,360]内按模360归一化，域外值保持未知，不伪造直行。body≤4096字节且无尾随数据。
- 只有 enabled 且导航 active 才受理 code11；generation 必须等于当前 code10；同 generation sequence 严格递增；时间戳>0、严格未满30秒、不超前5秒。
- active=1 但 count=0 归一为关闭，不留下旧车道。code12 无正文，成功返回1；code2/禁用/导航过期一起关闭车道。
- JSON RPC 入站≤32768字符、最多16层，已处理字符串括号/转义不计层数。非法输入不会部分更新 lane 模型。

### LBS JSON

沿用原 Fake 的 IEventListener、function、data 字符串、resultMap/订阅 marker envelope，仅新增 lane data：

```json
{"status":1,"laneInfo":{"remainDistance":0,"itemList":[{"directionList":[{"direction":1,"validType":2},{"direction":2,"validType":1}],"laneTypeInfo":{"laneType":1,"isBright":false},"laneVariationType":0}]}}
```

关闭：

```json
{"status":2,"laneInfo":{"remainDistance":0,"itemList":[]}}
```

按源 index 排序保留左右相对位置，**不因高亮过滤掉其他车道**。0°→front，负45/90/135→left，正45/90/135→right，±180→back；方向按 front/left/right/back 固定顺序；推荐方向 validType=1，其他2。相同接收方向合并，推荐优先。

原始角度及 index 仍保存在 immutable Lane 中；未知离散角度不造为直行，可产生空 directionList/图标-1。普通车道 isBright 固定 false，避免不存在的 `.normal.highlight` key。三车道 fixture 的领克映射图标为 **31、15、3**。

### 状态、差分、回放

- 原18类/64方法签名完整保留；原 reader/accept/Fake.c 方法作为真实 Java helper 包装入口，没有删原类绕审核。
- code10 接受新 generation 立即使旧 lane 不可见；DBPlay 换路线复位 lane 成功缓存，即便 arrows 相同也发新 generation。
- 初次 lane 订阅、真正 remove 后重订阅、callback reconnect、session replay 均能得到最新 lane/关闭状态。执行时读最新状态，不捕获过期快照；每订阅至多一个 pending replay。
- lane 普通 update 和 replay 使用 callback context/订阅 marker/JSON 内容去重，心跳 metadata 不造成重复回调。
- lane 专用 tryLaneEvent 仅在 oneway transact=true 后记 delivered；false/异常可由后续导航 tick 或重放重试。该 true 仍只是传输受理，不是绘制确认。
- stop 取消旧 replay；随后最新关闭状态发送；排队旧任务不会复活车道。同步入站、OneOS 独立线程/flags0/readException、既有身份和 remain/turn/status 去重不改。
- DBPlay `sendLanes/clearLanes` 返回布尔值；只在成功时写 lastSentLanes；导航内容去重还必须确认 lane 已成功。

## 实际验证及产物

桥工程：`C:\Users\17900\dbplay-build\HudBridge-Lynk`。

| 实际执行 | 结果与限制 |
|---|---|
| `tests/test-source-lanes.ps1` | 真实 Kotlin compiler2.2.10/JUnit4.13.2：`OK (7 tests)`；真实iAP2 decoder验证整组/排序/全部推荐方向、未知角度保留、重复位置拒绝、指针哨兵清空；code11验证位置/全部角度/highlight顺序、未知无默认、空列表关闭、数量边界；未替代整体 Gradle |
| `tests/run-host.ps1` | `PASS: 158 assertions on production BridgeRuntime with host platform/state models`；包含有界入站、原状态去重以及 lane reader/update/diff/clear/stop/reconnect/resubscribe/非法输入/失败重试、signed16和等价角度 |
| `tests/test-lane-receiver.ps1 -Target <上述com/baidu/naviauto>` | 生产 Java JSON 经宿主 JSON parser 及原94项映射消费，`ordered icons=31,15,3`；这是静态接收模型，不是运行真实 Android/Gson |
| `tools/apply-patches.ps1` | 已实际从只读原 Smali 重生成，包括 lane 包装脚本，再构建；不是只修改当前副本却无法重建 |
| `build.ps1` / `tools/sign-release.ps1` | Java→D8→完整Smali汇编→aapt2→zipalign→真实apksigner成功；只有Java8 target警告 |
| `tests/verify-static.ps1` | `original 18 classes / 64 method signatures retained; 712 internal DEX member references resolved; total classes=27`；全DEX baksmali→smali roundtrip；签名APK DEX与审计DEX一致。不是ART类型验证 |
| 真实 `apksigner verify --verbose --print-certs` 新旧两个领克包 | 均 `Verifies`；v1/v2/v3=true；相同RSA3072证书SHA256如下 |

新桥：`release/HudBridge-Lynk-0.1.0-lynk.2-release.apk`，versionCode=3，versionName=0.1.0-lynk.2。

- APK SHA256：`65A9CDFB0AAC7F1FD6FE49A9E05223043D6B702DBF31067D5A00329E75716B9A`
- 相同签名证书 SHA256：`f2cedbed94d0090d5ffc4d1686886a0bc0aeed9748942be4c93f9f6a2dc98862`
- 旧 lynk.1 APK SHA256 仍与原 SHA256.txt 一致：`E88EB7472A4C68E002427966E4CE29FEFED200257B8FCFCBB19E5A1F0548C010`
- 原桥 input.apk 未改变：`9BEA4696CFDDA3A15E031F048E492A263BA0F5E49263486B968D1A50EFB40C2B`
- 新签名/哈希记录使用带0.1.0-lynk.2的不同文件名，旧 release/记录不覆盖；脚本拒绝覆盖已存在release APK。签名secret未进入源码/APK/日志。

## 本任务修改清单

主源码相对根：

1. `car/platform-geely/src/main/java/com/dbtool/carplay/geely/GeelyHudBridge.kt`（仅车道及相关去重条件/注释）
2. `car/platform-geely/src/main/java/com/dbtool/carplay/geely/LynkHudLaneWireCodec.kt`（新增）
3. `car/platform-geely/src/test/java/com/dbtool/carplay/geely/LynkHudLaneWireCodecTest.kt`（新增）
4. `docs/Lane-Bridge-Implementation-20261113.md`（本文）
5. `shared/src/test/java/com/shilapi/xcertplay/iap2/Iap2LaneSourceIntegrityTest.kt`（新增，未改共享解码器生产逻辑）

桥工程相对根：

- `AndroidManifest.xml`, `build.ps1`, `README.md`, `INTEGRATION.md`
- `src/BridgeRuntime.java`
- `compile-stubs/f.java`, `compile-stubs/g.java`（新增）, `compile-stubs/h.java`, `compile-stubs/k.java`, `compile-stubs/com/baidu/naviauto/hudbridge/FakeBaiduLbsService.java`
- `smali/a.smali`, `smali/f.smali`, `smali/g.smali`, `smali/k.smali`, `smali/com/baidu/naviauto/hudbridge/CarPlayHudBridgeService.smali`, `smali/com/baidu/naviauto/hudbridge/FakeBaiduLbsService.smali`
- `tools/apply-patches.ps1`, `tools/apply-lane-wrappers.ps1`（新增）, `tools/sign-release.ps1`
- `tests/run-host.ps1`未改；`tests/host/RuntimeTest.java`, `tests/host/LaneTest.java`（新增）, `tests/host/android/os/Parcel.java`, `tests/verify-static.ps1`, `tests/test-source-lanes.ps1`（新增）, `tests/test-lane-receiver.ps1`（新增）
- `build/`为生成与测试记录；`release/HudBridge-Lynk-0.1.0-lynk.2-release.apk`及同名idsig、新版apksigner-verify/SHA256记录为新增产物。

## 未知边界与主会话后续

1. 没有安装或要求用户上车采集；实车显示、回调订阅是否被平台建立、系统策略/签名冲突/权限、实际 OneOS 阻塞时长仍未知。
2. 接收schema是itemList位置，不含显式index。保存源index并排序能保留相对左右顺序，但不能承诺稀疏源index绝对槽位；角度降维后不支持组合可能映射-1。index>255和非signed16值被拒绝；signed16内未知值保留，不导致其它有效车道整组丢失。自绘可按真实bearing绘制，原车Baidu只支持其4方向/组合映射，二者表达能力不同。
3. 源未提供 lane position GeoPoint、提示点remainDistance、bus/HOV/潮汐/variation；不伪造位置，remainDistance兼容0，normal/variation0只是当前可表示的普通车道。validType是路线推荐显示，不证明交通法规允许。
4. oneway callback事务成功不保证消费/绘制完成；异常失败可重试，没有新增收件确认协议。协议code12没有generation，依赖既有单worker串行发送。
5. 主会话需统一跑 DBPlay 整体编译/单测并决定 code14 的配套要求；本任务不修改版本、不打DBPlay包、不改build副本DBPlay源码、不碰音乐代码。
