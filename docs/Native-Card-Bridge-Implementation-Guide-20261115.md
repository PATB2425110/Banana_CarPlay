# 原车仪表卡片与饺子踏板：完整接入原理、协议、代码与复现手册

**基线：DBPLAY 1.4.1/code374＋饺子踏板0.11/code11，2026-11-15。**

本文面向接手开发者，讲清楚为什么能接入、每一层做什么、Parcel与JSON如何写、源码在哪里、怎样构建和排障。随本文生成的“完整代码附录”直接摘自本轮实际源码，而不是伪造的反编译Java或省略关键字段的演示。

> **必须先明确成功边界。** 同样源码、依赖、签名授权与兼容车机，可以按本文复现构建与协议检查；不能保证任意车型/固件都显示成功。真实渲染依赖车机自己的OneOS导航服务、LBS消费者、供应商选择、卡片渲染器和权限。本工程不替换这些系统组件。最后一层必须实车验收。文档不把“测试通过”“Binder受理”写成“仪表已显示”。

## 目录

1. 名词与适用范围；2. 必备条件与验收闸门；3. 端到端架构；4. 源码职责；5. iAP2数据重建；6. DBPLAY映射与发送；7. HUD Binder完整线序；8. 踏板线程/状态；9. OneOS供应商链；10. 百度LBS与JSON；11. 转向与车道映射；12. 重放、去重、停止；13. 点击入口；14. 管理日志；15. 构建/签名/迁移；16. 测试与实车验收；17. 排障；18. 已知边界；19. 交接清单；附录：逐文件完整代码与校验清单。

## 1. 不要混淆的四件事

| 名称 | 谁画 | 这次接入是否依赖 |
|---|---|---|
| **原车仪表卡片** | 原厂导航/仪表渲染链 | 本文主体：DBPLAY供数据，踏板适配，原车消费 |
| 仪表盘投屏 | iPhone副屏视频＋DBPLAY Presentation | 独立功能，主开关/三指手动控制，不要求跟随路线 |
| DBPLAY自绘导航/音乐卡片 | DBPLAY自己的UI/皮肤 | 与原车卡片不是一个渲染器 |
| DBPLAY主页导航入口 | 应用主页UI | 不是原车仪表卡片的显示开关 |

代码沿用Hud/HUD历史命名，例如GeelyHudBridge；它不代表我们伪造了HUD设备或接管全屏仪表。原车仪表卡片发送的设置字段是`hudGuidanceEnabled`；另外的`hudPushEnabled`、仪表投屏`projectionEnabled`不能混为一谈。产品界面应称“原车仪表卡片”。

## 2. 必备条件：不满足就先停止，不要盲目改码

### 2.1 车辆/系统侧

- 已分析目标为吉利/领克OneOS相关系统，已有Android9/SDK28现场日志；“QUALCOMM机型名”不能证明任意同名设备都兼容。
- 原车系统中实际存在并允许绑定`com.geely.service.oneosapi/com.geely.service.oneosapi.OneOSApiService`；返回接口与本文一致。
- 原车导航链会按百度LBS协议绑定我们的服务，登记回调、PID和订阅，再由原车组件消费JSON。
- 对现有`com.baidu.naviauto`必须先确认其是否占用系统导航包、是否有签名/系统保护。**同包名不等于同证书**，不能为了安装随意卸载原厂地图。
- 对第三方服务绑定、Activity启动、导航供应商选择、后台执行没有额外固件限制，或已具备合法授权的适配方式。

### 2.2 手机/DBPLAY侧

- 完整DBPLAY工程与可运行的CarPlay会话，不只是本接入源码片段；手机确实下发`0x5201/0x5202/0x5204`。
- 平台选择落在Geely实现，`GeelyCarPlatform.hud`实际创建GeelyHudBridge；通用Android平台不能靠安装踏板凭空得到OneOS。
- 原车仪表卡片发送开关允许推送；两端使用同一Stewie接口。
- 时间戳和数据语义正确，不能靠假直行掩盖未解析出机动。

### 2.3 五个独立成功闸门

1. **构建成功**：真正编译并拿到APK。
2. **身份成功**：包名/组件/Action/descriptor/基础身份匹配。
3. **上游数据成功**：手机数据被解析成有效转向、索引和车道。
4. **协议交付成功**：踏板接受、原车已订阅、回调transact受理。
5. **原车显示成功**：实际可见、连续更新、停止清空、第二轮正常。前四项不能代替第五项。

## 3. 端到端架构

```text
iPhone地图
  └─ CarPlay/iAP2：0x5201状态、0x5202机动、0x5204车道
       └─ CarPlayController.onIap2Incoming
            └─ Iap2NavigationAccumulator.update
                 └─ CarPlayNavigationBridge.publish
                      └─ CarPlayNavigationHudClient：订阅/转换/内容判重
                           └─ GeelyHudBridge：有界最新快照/绑定/身份/发送
                                └─ Stewie Binder code3/10/11/12/13/14
                                     └─ 饺子踏板 CarPlayHudBridgeService
                                          └─ a.rawTransact / BridgeRuntime / k状态
                                               ├─ n：OneOS导航供应商登记
                                               └─ FakeBaiduLbsService：百度LBS服务
                                                    └─ 原车回调订阅、查询
                                                         └─ 百度JSON＋IEventListener单向回调
                                                              └─ 原车导航转换/仪表卡片渲染
```

反向点击链是另一条：原车桌面卡片点击→原车MapApiController/open_map或SlashActivity→DbplayLauncher→`io.dushu.car`正常Launcher。**收到导航数据本身不应启动DBPLAY Activity。**

核心原理不是把DBPLAY的自绘View塞进原车卡片，而是以原车已认识的地图供应商协议提供结构化导航数据。踏板同时面向DBPLAY和原车暴露不同协议，不能把两套descriptor/事务号混用。

## 4. 源码职责与移植顺序

DBPLAY路径均相对完整工程根目录；踏板路径相对独立桥工程。

| 文件/目录 | 责任 | 移植时注意 |
|---|---|---|
| `shared/.../iap2/message/Iap2NavigationMessages.kt` | 状态、机动缓存、车道选择、生命周期 | 不只复制单个帧解析函数 |
| `shared/.../orchestration/CarPlayController.kt` | 接收帧、发布、结束计时、诊断 | 保留原CarPlay会话，不重写握手 |
| `shared/.../navigation/CarPlayNavigationBridge.kt` | 状态发布与订阅 | 订阅可能立即回放当前值 |
| `car/api/.../navigation/CarHudBridge.kt` | 零shared依赖契约/Guidance | 原始转向码不是百度kind |
| `car/core-bridge/.../navigation/CarPlayNavigationHudClient.kt` | shared→api转换、生命周期 | 原车卡片订阅与已退役自动投屏订阅不同 |
| `car/platform-geely/.../GeelyHudBridge.kt` | 跨进程发送端 | token、绑定epoch、stop屏障不能删 |
| 同目录`LynkHudNormalizer.kt` | 原始机动→百度kind→期望原车ID | 不靠距离/路名猜转向 |
| `LynkHudWireCodec.kt`/`LynkHudLaneWireCodec.kt` | 完整Parcel写入顺序 | 不能自行排序字段或换成JSON Parcel |
| `HudNavigationState.kt`/`HudStopBarrier.kt`等 | 最新快照、来源期限、停止顺序 | 心跳不能延长来源有效期 |
| 踏板`smali/a.smali` | 三种Binder Stub原始逻辑 | 原类名a是保留混淆名，不是缺失源码 |
| `smali/k.smali`/`h.smali`/`g.smali`/`f.smali` | 导航状态/帧/车道载体 | 不能只编译Java stub代替 |
| `smali/.../CarPlayHudBridgeService.smali` | HUD帧解析、服务入口 | modern格式里保留的字段不等于每个字段都消费 |
| `smali/.../FakeBaiduLbsService.smali` | 百度服务、查询、JSON envelope | result是字符串，不是直接JSON对象 |
| 踏板`src/BridgeRuntime.java` | 串行队列、校验、回放、车道JSON、内容成功记账 | 与原始smali共同构成生产实现 |
| `smali/n.smali`等 | OneOS绑定与供应商调度 | 不把供应商编号当事务号 |
| `src/.../SlashActivity.java`/`DbplayLauncher.java` | 卡片点击回DBPLAY | 不能把MAIN一律当卡片点击 |
| `src/.../BridgeDiagnostics.java`等 | 可选独立日志/偏好/有界IO | 不能在Binder里做HTTP |

按顺序先接手机解析与API，再接DBPLAY发送，随后接踏板双面协议，最后处理原车订阅/供应商和点击。不要从“只改包名、能装上”判断完成。

## 5. iAP2：怎样从分散消息合成可发送快照

### 5.0 先让手机愿意发导航：RGD识别与订阅不可省

只在收到消息列表中写0x5201/0x5202/0x5204并不等于手机一定发导航。本工程`Iap2IdentificationClient`在识别payload追加`RGD_COMPONENT_DECLARATION`：总86字节（0x56）的合法TLV，参数id0x1E，组件id42（0x2A），组件名`RouteGuidanceDisplayComponent`，能力字段完全由实际ByteArray初始化代码给出。附录包含完整构造，不能凭概念说明自己改字段顺序或长度。识别被手机接受才继续正常控制流程；这不替代原CarPlay/MFi会话认证。

`Iap2ControlMessages.subscriptions()`还发送StartRouteGuidanceUpdates（0x5200），正文`u16(0,0x2A)`＋`void(1)`＋`void(2)`＋`void(3)`，分别申请描述/机动/车道。这些void字段是长度4的TLV，不是把值写成一个0字节。附录包含Iap2Messages、Iap2Endpoint、Iap2IdentificationClient和Iap2WiredControlClient完整代码，供核对识别、端点与订阅。接入现有无线/有线流程时复用原控制会话，不另造第二个争抢手机的订阅连接。

### 5.1 TLV与消息

导航消息体用两字节大端长度＋两字节大端id的TLV，长度包括4字节头；这是iAP2消息体格式，**不是Android Parcel的字节布局**。文本按现有解码器处理UTF8/尾零。截断、非法长度不得让CarPlay会话崩溃。

| 消息 | 内容 | 关键字段 |
|---|---|---|
| `0x5201` | route状态与当前选择 | id1 guidanceState；id3当前路；id4终点；id5 ETA(u64)；id6剩余秒(u64)；id7剩余米(u32)；id0xA距机动米(u32)；id0xD机动索引列表；id0x10车道事件选择；id0x13来源；id0x14 clear |
| `0x5202` | 按index缓存的机动 | id1 index(u16)；id2描述；id3原始类型；id4转入路；id8驾驶侧；id9 junctionType；id0xA角度列表；id0xB exitAngle；id0xD exitInfo |
| `0x5204` | 按event缓存的整组车道 | id0=42(u16)；id1 eventId(u16)；重复id2为车道子结构；id3说明 |

车道子结构：id0位置index(u16)，id1推荐状态(u8)，重复id2分支角度，id3高亮角度。角度解释为signed16度。高亮先放入角度序列再去重，保留整个组并按index排序。状态0/1/其它映射NOT_GOOD/GOOD/PREFERRED，不是“显隐位”。

**不要把0x5201 id0x12当车道显隐开关。** 已分析目标上该推断不成立。id0x10的`0xffff`表示无选中；0是真实eventId，不是空值。

### 5.2 不能用“最新收到哪条”代替当前选择

手机会提前发送未来机动与未来车道；收到`0x5202 index=5`不能自动把当前转向改成5。机动缓存上限32；车道事件最多8；当前可见机动必须按手机给出的索引解引用。无有效机动时保持可观测的拒发，不造直行。

本实现state0进入既有3秒结束宽限/新来源候选边界，state2和clear=0走即时清理（有严格受限的inactive启动候选例外）。正状态不等于“已经成功选中机动”。**state3的官方语义没有在此被证明，不得编成固定“开始导航”定义。**

### 5.3 苹果问题的实际修复

1.4.0现场：先state0→state3＋来源但无索引→6机动6车道→state3＋来源→Apple Maps/state6/空索引→明确index0。旧代码一见正状态＋来源就消费候选，随后source_change把主缓存6/6清空，index0变为selection_missing。这发生在1.8秒内，不是3秒超时。

1.4.1只在**来源＋正状态＋明确索引且已解析出该机动**后消费候选；不改变原候选期限，不把旧路线全部带入新来源。active停止、session reset、stale、结束宽限到期仍清理。初始来源名未在现场展开，测试用显式fixture，不假称完整原始数据包已恢复。

### 5.4 车道不残留的三个规则

- 合法marker＋eventId且无group，作为该事件的空替换；移除该事件普通/候选缓存并刷新可见状态。
- 见过明确lane selection（包括0xffff）后，未来预发组只缓存，不再因“当前null”就擅自选中。
- 机动索引真正改变且没有新lane selection时清掉旧选中组；同一机动普通delta缺少车道字段不等于消失，仍保留。畸形非空数据不部分替换好数据。

## 6. DBPLAY转换、绑定与发送

### 6.1 转换

`CarPlayNavigationHudClient.toGuidance`使用epoch毫秒`System.currentTimeMillis()`，带入routeMeters/routeSeconds/segmentMeters、原始maneuverType、机动描述/几何、session/revision/index、最多16车道/每车道8角度。当前路、转入路与终点分别处理：**终点名不能充当下一段道路名**。契约层不反向依赖shared，转换只能在core-bridge。

内容去重不是来源存活判断。重复完整快照仍可进入有界mailbox以更新来源存活，不能无限堆每帧任务；相同内容不因此每次都重发给原车。

### 6.2 目标与身份

DBPLAY包`io.dushu.car`；当前配套踏板包`com.baidu.naviauto`。目标类`com.baidu.naviauto.hudbridge.CarPlayHudBridgeService`，Action与token均见第7节。

`HudTargetResolver`当前代码候选是高德宿主→百度宿主，同一个百度前缀服务类；历史注释有不同顺序，**以CANDIDATES实际列表为准**。连接成功还必须code13身份匹配。不要只根据“已安装高德/百度”判断连接了本踏板；核对实际ComponentName和identity。

绑定连接中先读取基础身份、启用code3、回放最新有效导航，然后才探测code14车道。code14失败只能禁用可选车道，不能连基础导航一起判死。

### 6.3 三种不同时间

| 用途 | 时钟/窗口 | 禁忌 |
|---|---|---|
| iAP2候选/结束宽限 | monotonic nanoTime，原3秒 | 不因metadata/重复零状态续期 |
| DBPLAY来源新鲜性 | elapsedRealtime，120000ms | 发送心跳不能offer来源并续命 |
| 跨进程HUD帧 | epoch毫秒；踏板拒绝超过30秒或未来超过5秒 | 不用开机毫秒冒充epoch |

GeelyHudBridge更新合并间隔1000ms、当前心跳2000ms；`HudTargetResolver`保留20秒历史常量，但不能据此把当前运行心跳写成20秒。连接退避3000ms；桥收到有效帧按既有过期机制清理，不靠新加重试timer遮住丢帧。

## 7. Stewie HUD Binder：字段顺序是协议的一部分

```text
Action     com.stewie.carplay.hudbridge.BIND
Descriptor com.stewie.carplay.hudbridge.ICarPlayHudBridge
Component  com.baidu.naviauto/com.baidu.naviauto.hudbridge.CarPlayHudBridgeService
```

这是raw Binder/Parcel实现，不是“随便生成一个同名AIDL就能对上”。普通请求先`writeInterfaceToken`；调用`transact(code, data, reply, 0)`；回复先`readException()`。所有Parcel finally recycle。`INTERFACE_TRANSACTION`另按Binder约定返回descriptor。

### 7.1 事务表

| code | 请求体（token后） | 回复（异常头后） | 含义 |
|---:|---|---|---|
| 1 | legacy完整正文 | int bool | 传统导航 |
| 2 | 无 | int 1 | 停止指引，不等于仅清车道 |
| 3 | int enable(1/0) | **无bool，仅异常头** | 使能；通用读bool日志accepted=false不能当拒绝 |
| 10 | modern正文 | int bool | 本配套优先导航格式 |
| 11 | lane正文 | int bool | 可选整组车道 |
| 12 | 无；保留实现可读可选reason字符串 | int 1 | 清车道，不停主导航 |
| 13 | 无 | String `DBPLAY_LYNK_BRIDGE_V1` | 基础身份 |
| 14 | 无 | String `DBPLAY_LYNK_LANES_V1` | 可选车道能力 |

同一个数字出现在另一套LBS Binder中含义不同。JSON request的id26也不是HUD code26。

### 7.2 Legacy正文（完整有序调用）

| 顺序 | Parcel方法 | 值 |
|---:|---|---|
| 1 | writeInt | active=1 |
| 2 | writeLong | epochMs |
| 3–5 | writeInt各一次 | 全程米、全程秒、距机动米；null转0、非负 |
| 6 | writeInt | 片段秒=0；没有测量，不能拿全程秒冒充 |
| 7 | writeInt | **归一化后的百度turnKind** |
| 8 | writeInt | roadLevel输入12（配套桥映射为百度8） |
| 9 | writeString | 当前道路或空串 |
| 10 | writeString | 转入道路，缺失回退当前路 |
| 11 | writeString | 下一下一段道路为空；不是终点 |
| 12–16 | writeInt五次 | 0，未提供的信号灯/摄像头等字段 |

### 7.3 Modern正文（code10）

严格依次：`int 0x48445532`、`int 2`、`long requestId`、`long(sessionId ?: 0)`、`long generation`、`int 1`、`int 0`；接**完整legacy正文**；再`long(revision ?: 0)`、`int legIndex=0`、`int(maneuverIndex ?: -1)`、`String pointRole`、`String semantic`、`String UNKNOWN`、`String LYNK_NORMALIZED_V1`、`int expectedTurnId`、`int isStraight(1/0)`、`int upcomingCount=0`。

这是Parcel调用序列，不是固定字节偏移表。接收器读取但未保存requestId与部分预留字段；不能从接收日志编造缺失requestId。当前HUD线未携带地图来源、经纬度，踏板无法仅凭它证明帧来自Apple。

### 7.4 Lane正文（code11）

依次：`long sequence`、`long generation`、`int group=0`、`long epochMs`、`int active`、`int laneCount`；逐lane写`int index`、`int angleCount`、各`int signedAngle`、`String label`。label只能空串或`highlight=<signed整数>`，不是自由说明文字。

服务校验：正文≤4096字节，laneCount0..16，angleCount0..8，index0..255且不重复，角度/高亮在signed16范围，高亮须等价于所给角度之一，无尾随字节；active只能0/1，generation/sequence/group非负。接受前还需channel enabled、当前导航active、代次相符、时间新鲜、同代次sequence严格增加。失败不部分更新。

## 8. 踏板不是Java-only工程

生产代码由**保留Smali＋新增Java helper**共同构成。原18类/64方法签名的库存来自保留的Smali重建；原分析临时APK缺失，不声称重新从那个临时APK提取。

`compile-stubs/`是供javac认识原始混淆类和字段的编译签名。**不能把stub编进最终DEX**，否则导航方法会变成return null/false。`tests/host/`中Android类和状态模型也不能进APK。

Binder入口经`BridgeRuntime.dispatch`进入`Lynk-HUD-serial`。最多32个排队/运行同步调用；已入队请求等待真实完成，不在超时后留下继续使用已回收Parcel的任务。串行线程内重入直接执行，避免自等死锁。异常保持传回，不把失败伪装成功。日志入口只写有界内存队列，HTTP/磁盘在独立IO线程。

原始混淆名速查：`a` Binder Stub；`h`导航帧；`k`导航状态；`e`进程状态入口；`g/f`车道帧/项；`n`OneOS客户端；其它runnable/connection类由smali保留。完整定义都在附录，不需要猜这些类型的方法签名。

## 9. OneOS供应商链：为什么原车会来订阅

踏板`n`显式绑定OneOSApiService。获取导航binder时对`com.geely.lib.oneosapi.IServiceManager`发code2，正文int1，读异常头后`readStrongBinder`；再对`com.geely.lib.oneosapi.navi.IServiceBinder`发code1，正文`int vendor`、`int0`、`strongBinder IServerCallback`。

回调descriptor：`com.geely.lib.oneosapi.navi.IServerCallback`。该Stub code1回复包名`com.baidu.naviauto`；code2接收并保存strongBinder；其它分支以完整a.smali为准。

当前继承导航启动调度vendor1/600ms，停止调度vendor6/400ms；这是已分析系统的供应商选择参数，**不是地图来源枚举、不是“苹果供应商”和“百度供应商”、不是Android标准**。0.10/0.11没有通过随意切供应商修首帧。调度代次与close标志防止停止后的迟到注册。

原车组件何时注册LBS消费者仍取决于固件。只有看到实际`FakeBaiduLbsService`绑定、callback登记和订阅，才能说下游通路建立，不能因为“发过vendor1”就判定显示成功。

## 10. 百度LBS面：必须保存原车认识的契约

```text
Service action com.baidu.naviauto.imaplbs.lbsservice
Service class  com.baidu.naviauto.hudbridge.FakeBaiduLbsService
API descriptor com.baidu.naviauto.imaplbs.IMapAutoAPIService
Callback       com.baidu.naviauto.imaplbs.IEventListener
```

API code1读一个JSON字符串，执行/登记后写异常头＋结果字符串；code2读strongBinder与PID字符串并保存，重连时重放；code3读取一个字符串并清callback/PID，**不等于清空订阅Map**。确切读写与异常路径见a.smali，不要混用HUD code2/3。

### 10.1 调用/订阅结构

外层字段包括function、requestId、flag、pid、data。`data`按字符串再解析JSON；不要未经验证把嵌套对象直接塞进去。flag1＋`add_`登记订阅，以函数名与requestId派生marker；flag2＋`remove_`撤销。特殊`request`在data中带`id=26, hasCallback=true`，存为`request:26`；其flag0/1可登记、2移除。PID使用已连接客户端身份，不从外部传入任意道路内容拼装身份。

主要订阅：

```text
add_on_engine_init_status_listener
add_on_navi_status_change_listener
add_on_remain_info_change_listener
add_on_turn_info_change_listener
add_on_lane_info_change_listener
request:26
```

主要查询/动作包括`is_engine_init`、`is_map_front`、`is_in_navi`、`is_in_cruise`、`get_navi_type`、`get_speed`、`get_remain_info`、`get_tbtinfo`、`request`、`open_map`。不要把查询返回的默认0速度解释为实际车速；服务没有测量该信号。

### 10.2 回调envelope

外层JSON含`requestId`、`function`、`errorCode=0`、`errorMessage="success"`、`requestMap`、`result`。`requestMap`形如`{"<pid>":["<marker>"]}`；**result是转义后的字符串**，内部才可能是JSON。回调用IEventListener token、writeString(envelope)、`transact(1, data, null, FLAG_ONEWAY)`；不读同步reply。

**所有用户文本必须JSON转义**，不能只替换引号。BridgeRuntime.escape调用JSONObject.quote再去外层引号；不能自己拼坏UTF8道路、反斜杠、换行。

导航状态listener开始`"1"`/停止`"0"`；request26开始`"16"`/停止`"17"`；engine init回放`"1"`。它们属于不同字段，不能统一成同一个数字。

### 10.3 剩余与转向结果

remain包含remainDistance、remainTime以及保留的auxRemainDist/auxRemainTime/auxLabelInfo/remainTrafficLight/auxTollInfo空数组。turn保持原`FakeBaiduLbsService`的数组/结构编码，含remainDistance、distanceToPreTurn、distanceToNextTurn、directionName、roadName、nextRoadName、isStraight、turnKind、roadLevel等。完整生产序列化器在附录；不要根据这一段字段名摘要重写一个“差不多”的JSON。

turn的position原始实现与lane position问题不能混为一谈；本轮位置对象修复针对已证实会在lane消费者toString中空指针的路径，未声称掌握真实车辆坐标。

## 11. 转向/多车道映射与position陷阱

### 11.1 机动映射

| 语义 | 百度kind | 已分析原车期望ID |
|---|---:|---:|
| 直行 | 1 | 109 |
| 沿路行驶（isStraight覆盖） | 1 | 120 |
| 右前/右转/右后 | 2/3/4 | 105/103/107 |
| 掉头 | 5 | 108 |
| 左后/左转/左前 | 6/7/8 | 106/102/104 |
| 进入/驶出环岛 | 9/10 | 111/112 |
| 靠左/靠右 | 11/12 | 147/148 |
| 路线出发 | 23 | **200，不是101** |
| 到达 | 24 | 115 |

原始iAP2值11是路线出发，不是百度kind11。Normalizer先识别family，再结合可用几何/描述；unknown且无依据返回null。右掉头当前仍近似kind5，不冒称支持额外kind100/原车179。ARRIVAL也不声称识别了最终目的地与途经点的完整确认状态。

### 11.2 车道JSON

```json
{"status":1,"laneInfo":{"remainDistance":0,"position":{"lng":0.0,"lat":0.0},"itemList":[{"directionList":[{"direction":1,"validType":1}],"laneTypeInfo":{"laneType":1,"isBright":false},"laneVariationType":0}]}}
```

这只是结构示例，生产必须按真实每条lane/分支生成；不是让所有lane都写直行。显示status1；关闭status2、itemList为空；两种都保留position对象。

角度先canonical到[-180,180)；0→direction1，-45/-90/-135→2，45/90/135→3，±180→4；未知方向不造直行。相同方向合并，高亮匹配角度的validType1，其它2。消费者方向94项对应模型已有验证，但不是在Android中执行原渲染器。

**position为何不能null：** 已检查的原车LaneInfo.toString在判断status前就解引用position。0.8遗漏对象，0.9补齐显示/关闭两条路径。HUD线没有经纬度，0.0只是GeoPoint默认元数据，不是当前位置、更不能回传定位。已检查lane转换只消费status/itemList，不用它计算车辆位置。其它固件若使用该字段必须另行验证。

## 12. 去重、首快照、重连与清理：不要再踩的坑

- DBPLAY只按成功受理更新发送基线，失败可继续发；新连接清基线后重放最新仍有效快照。
- `HudNavigationState`保存stop屏障＋最新完整快照，不为每帧排一个任务；stop必须先于下一路线快照，迟到任务用epoch/token丢弃。
- generation跟随已知(sessionId, revision)变化；两者都未知不硬增。它与requestId/sequence不是同一概念。
- 踏板remain/turn以callback对象身份、PID、marker、完整内容建立ContentReceipt；transact false/异常不记成功。
- 新导航/停止/订阅（含复用marker）/callback重连使内容基线失效；在既有ingress tick上补最新，成功同内容不逐帧洪泛。
- 原100ms订阅回放保留；engine init150ms。执行时读取latest，不把注册时的旧快照捕获进闭包。
- 关闭服务/撤订阅/stop取消pending并推进回放generation；不能把Binder入站队列一起清掉，避免调用者永远等不到回复。
- 车道失败不记delivered；空lanes走code12，最终发带position的status2回调。车道关闭不应停止转向导航。

**三个不同的“已接受”：** HUD code10返回1＝踏板接受输入；IEventListener的transact=true＝Binder接收单向事务；原车显示＝渲染器实际画出。不能混同。下游接受后内部丢失且没有新订阅/重连边界，当前实现不会靠无限重发成功内容掩盖它。

## 13. 点击卡片打开DBPLAY，应用列表不跳转

唯一正常MAIN/LAUNCHER入口`com.stewie.hudbridge.SettingsActivity`进入管理页。旧`HudBridgeStatusActivity`转管理页，失败时本页画管理UI后备。

0.11的SlashActivity只对已核实的原车MapApiController调用模式跳DBPLAY：MAIN＋明确组件＋`NEW_TASK|REORDER_TO_FRONT=0x10020000`，无LAUNCHER且无RESET_TASK_IF_NEEDED。普通MAIN、空action、旧缓存LAUNCHER都进管理；URI与未知action拒绝。Binder open_map仍固定正常启动DBPLAY。

DbplayLauncher从application context查询`io.dushu.car`的正常launch intent，保留PackageManager flags并增加NEW_TASK；不硬编码DBPLAY内部Activity、不强制clear task、不猜页面参数。包缺失/无入口/系统拒绝是真失败，不返回假accepted。

**边界：** flags只能分流，不是可信来源认证；若某固件应用列表与卡片给出完全相同Intent，单凭此输入不可区分。必须抓该固件实际入口再补有证据的判据，不能用猜坐标/猜时间延迟代替。

## 14. 日志与管理页：接入时一并带上

首次默认ON，之后遵从已保存选择；私有安装UUID不同于DBPLAY设备ID。每3秒独立IO有界批次，最多512事件、每批64、单条主体512字符，本地spool损坏检查上限1MiB。关闭开关取消任务/清待传、阻止旧恢复任务把已关闭内容带回来；已发送字节无法撤回。

固定HTTPS服务器沿既有DBPLAY端，appId=hudbridge，与DBPLAY的appId=dbplay区分。该地址是当前部署，不是外部接入者天然拥有的长期基础设施。交接者没有服务器授权时应保持手动关闭日志，或由授权维护者同步配置两端的受控服务器并复核隐私。不能把拿到查看链接当作获得管理权限。

网络默认TLS、不跟随重定向，连接/读取各4秒、响应≤8KiB。日志只记桥事件、数量、布尔和异常类型；不读取VIN/电话/其它应用数据、不上传道路/目的地或完整Parcel。当前本地HTTP测试只127.0.0.1，不向生产写测试日志。

## 15. 构建、签名、路径迁移与安装

### 15.1 交接前先辨认材料

本次附录包含**接入相关DBPLAY完整文件**，不是完整DBPLAY仓库的替代；运行DBPLAY Gradle必须有完整工程（car/shared/common等模块、资源与wrapper）。踏板附录保留完整生产Smali/Java、编译stub、host测试，独立源码压缩包另附。不要把“有代码附录”误解成只有本文一个md就包含全部Android SDK、OEM服务、签名私钥和CarPlay授权环境。

本机完整DBPLAY主源在`C:\Users\17900\Desktop\DBPLAY改\DB\DBPlay-dev (2)\DBPlay-dev`，构建镜像`C:\Users\17900\dbplay-build\DBPlay-dev`；踏板独立源`C:\Users\17900\dbplay-build\HudBridge-Jiaozi-0.11-Entries`。转交其它电脑时应另行转交经过授权与脱敏的完整DBPLAY工程，不能把本轮source-delta当完整仓库。

### 15.2 记录的构建环境

- Gradle wrapper9.5.0、AGP9.3.0、Kotlin/Compose插件2.2.10、JUnit4.13.2；以实际libs.versions.toml/wrapper文件为准，不能悄悄降级。
- Android SDK含API34及DBPLAY编译所需API37；build-tools34.0.0/37.0.0；本机使用Android Studio自带JBR。移动到其它JDK时先核对AGP支持版本，不保证任意Java8能运行Gradle。
- 踏板脚本javac `-source 8 -target 8`，API34 android.jar，**SDK37 D8**，Smali3.0.9、Guava33.4.0-jre、相关ANTLR/StringTemplate依赖。Java源目标8不等于构建工具运行时只需JDK8。
- `tools/lib`中实际依赖清单与哈希随源码包；如需取依赖，用已检查的fetch-build-deps.ps1并校验，不下载来源不明的APK工具。

### 15.3 移机必须调整的路径（不是改协议）

踏板build.ps1：`$sdk/$java/$plugins/$guava/$signing`；tests/run-host.ps1：JBR、Gson缓存；tools/sign-release.ps1：签名目录与DPAPI文件。现有脚本含本机绝对路径，别人**不可能原样照抄就找到C:\Users\17900**，必须按本表替换。DPAPI密文绑定原Windows用户/机器，不是可移植密码文件。

DBPLAY配置本机Android SDK路径，不转发local.properties、私钥、密码文件、完整Gradle缓存中的凭据。签名配置由合法维护者提供；本文不含任何私钥或明文密码。没有原签名时可以另签实验包，但不能覆盖原包或冒充原作者签名，必须先评估包冲突和合法分发方式。

### 15.4 DBPLAY实际命令

```powershell
$env:JAVA_HOME = '你的Android Studio JBR路径'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
# 在完整DBPLAY工程根目录，先验证，不消耗版本
.\gradlew.bat :shared:testDebugUnitTest :car:platform-ecarx:testDebugUnitTest :car:platform-geely:testDebugUnitTest :car:core-bridge:testDebugUnitTest :car:ui:testDebugUnitTest :car:app:testDebugUnitTest -PallowRelease=false --rerun-tasks --continue --no-configuration-cache --console=plain
# 明确获准打包后
.\gradlew.bat :car:app:assembleRelease -PallowRelease=true --no-configuration-cache --console=plain
```

每次看exit code、BUILD SUCCESSFUL和JUnit XML实际数量。源码version.properties由成功产物任务自动＋1，末段满60进位、code单调增加；不要手填当前版本再构建导致多跳。最新source继续打包会变成下一个号，不保证重建APK的SHA等于已交付APK。

### 15.5 踏板实际命令与构建步骤

```powershell
# 在踏板工程根目录；先按15.3改成本机路径
powershell -NoProfile -ExecutionPolicy Bypass -File .\tests\run-host.ps1
node .\tests\verify-entry-scope.cjs
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
# 具备原签名与本机正确DPAPI授权时才可使用：
powershell -NoProfile -ExecutionPolicy Bypass -File .\tools\sign-release.ps1
```

scope脚本依赖相邻0.10基线目录；没有该目录只能报告范围比较未运行，不伪称PASS。签名wrapper调用build.ps1 -Sign会重新构建；已存在同名signed release会拒绝覆盖，应独立输出/移存自己的未交付候选，不删除历史交付。

构建流水线：原smali assemble→生产Java与compile-stub一起javac→**只筛选helper类**进D8→helper DEX反汇编→原smali与helper-smali共同assemble最终DEX→aapt2 compile/link资源Manifest→注入classes.dex→zipalign→原证书签名→验签。缺任一步不能叫重建完成。

### 15.6 签名与加固不是同一回事

DBPLAY证书SHA256：`30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e`。

踏板证书SHA256：`f2cedbed94d0090d5ffc4d1686886a0bc0aeed9748942be4c93f9f6a2dc98862`。

DBPLAY1.4.1 APK SHA256：`9FB289573F04CDD34380A7D3C3F609164E39FE5A23CBB99651539B818E6EC5F5`。

踏板0.11 APK SHA256：`FB8D1533D0D1420EF5D30F39F711211D48C2AC964C492102E9BFE5A9AF7B5C70`。

SDK28视角用`apksigner verify --verbose --print-certs --min-sdk-version 28 <apk>`、`zipalign -c -p 4 <apk>`、`aapt dump badging <apk>`和`aapt dump xmltree <apk> AndroidManifest.xml`检查。核对原证书，不只看工具显示Verified。支持的签名scheme由实际报告证明，不能一概写v1/v2/v3全验证。

本机没有shield保护流水线；本轮是**签名Release未加固**。一个classes.dex也不证明加固，当前R8本身能压成一个DEX。不得叫protected-signed、不得假称含壳/MSHD加密块。

### 15.7 Manifest与跨Android版本

踏板Manifest完整代码在附录，两个service exported=true，各自Action不同，INTERNET供日志、BOOT_COMPLETED沿既有行为；queries声明io.dushu.car供启动查询。不能只改manifest package而不保留系统期望的服务类名和LBS协议。

本车Android9无Android11包可见性限制。移到Android11+时，需实测并在宿主Manifest补充必要包可见性，例如下面是**移植建议，不声称当前APK已包含**：

```xml
<queries>
    <package android:name="com.baidu.naviauto" />
    <package android:name="com.autonavi.amapauto" />
    <package android:name="com.geely.service.oneosapi" />
</queries>
```

较新targetSDK的后台服务/后台Activity限制不能靠queries解决，需要新的受控适配。不要套用“Android9可用就所有Android都可用”。

### 15.8 安装仅供有授权的人工操作

先保存旧APK与证书哈希，确认没有同包原厂地图冲突，再手动覆盖两端；不要先卸载清数据。若用ADB，以下是文档示例，本文编写过程没有执行：

```text
adb install -r <DBPLAY签名APK>
adb install -r <饺子踏板签名APK>
adb shell am start -n com.baidu.naviauto/com.stewie.hudbridge.SettingsActivity
```

第三条只验证管理入口可打开；不证明原车卡片已显示。更新后重新建立CarPlay连接。不要用`service call`误当能直接调用Android绑定服务；它查询的是另一套系统ServiceManager命名空间。也不要把硬编码Binder调用冒充真实原车点击验收。

## 16. 测试、证据和逐层验收

已实际运行的DBPLAY基线：2158项、0失败/错误/跳过；shared392、ecarx62、geely211、core-bridge1307、ui158、app28；强制172任务执行，BUILD SUCCESSFUL in37s。Release BUILD SUCCESSFUL in1m32s。新环境的数字可能因新增测试变化，先看实际XML，不能复制本文数字当运行结果。

踏板660断言：Runtime56、status141、content200、launch47、管理日志46、本机HTTP14、lane114、consumer42；46项0.10→0.11范围检查。DEX及完整反汇编重组：18原类/64方法签名保留、1125内部引用解析、最终47类。它们是结构/host测试，不是ART执行原厂consumer。

关键回归文件包括AppleMapsPrefetchCompatibilityTest、Iap2LaneSourceIntegrityTest、LynkHudWireCodecTest、LynkHudLaneWireCodecTest、LynkHudNormalizerTest、HudBridgeCapabilitiesTest、HudNavigationStateTest、HudStopBarrierTest、HudBridgeLaneMappingTest；桥ContentDeliveryTest、StatusDeliveryTest、LaneTest、LaneConsumerContractTest、LaunchTest、DiagnosticsTest、DiagnosticHttpTest。测试中Android/状态模型明确标记，不替代最终smali逻辑的设备验证。

### 实车验收矩阵（接手者逐项记录，不预填通过）

| 场景 | 必须看见的证据 |
|---|---|
| 首次百度导航 | 手机机动→有效归一化→code10受理→LBS订阅/状态/内容回调→卡片实显 |
| 相同内容第二轮 | stop结束上一轮，新轮首快照重新交付，不等距离变化才出卡 |
| 苹果预发 | 正状态＋来源无索引不消费；明确index能取到新机动；无selection_missing |
| 多车道→无车道 | code12受理、status2带position、原车箭头确实消失 |
| 未来车道预发 | 不覆盖当前组；0xffff取消后不自动复活 |
| 断开/重连 | 不复活旧路线，回调重登记后只放最新有效状态 |
| 无code14的基础兼容桥 | 基础导航不被可选车道探测拖死 |
| 无效turn/过期帧/畸形JSON | 拒绝并有原因，不崩CarPlay、不造直行 |
| 应用列表/桌面卡片 | 前者管理，后者DBPLAY，分别记录实际Intent而不是只看包名 |
| 日志手动OFF后升级/重启 | 不被默认ON覆盖，不恢复旧spool上传 |
| 投屏独立性 | 投屏开关/三指动作不改原车仪表卡片发送开关；导航不自动抢全屏 |

## 17. 故障定位决策表

| 观察 | 优先核查 | 不要做 |
|---|---|---|
| 没收到5201/5202 | 手机是否真导航、RGD端点/CarPlay会话、传输 | 在踏板造导航数据 |
| 有6/6后突然变0/0 | navigation.merge clear reason、source/索引时序 | 把缺帧补造成完整抓包 |
| drop_no_valid_turn | maneuver/index缓存、Normalizer family/几何 | 硬改为直行/任意kind |
| bind失败或目标不符 | 实际ComponentName、导出、身份tag、包可见性 | 随意同时改包名和descriptor |
| code3 accepted=false | 回复是否void；桥channelEnabled真实值 | 直接断言原车拒绝 |
| code10 accepted=false | 解析拒绝、enable、epoch时间、状态/代次 | 改supplier/status碰运气 |
| 桥导航active但没LBS订阅 | OneOS绑定/供应商、FakeBaidu服务生命周期 | 把传输已受理当绘制成功 |
| LBS周期重建/空指针 | lane JSON含position、已分析consumer解引用路径 | 只修改显示JSON、漏关闭JSON |
| lane.callback失败 | callback/PID/marker是否齐、成功后才去重 | 失败也记已发送 |
| 受理但卡片不显示 | 原厂consumer登记/内部状态/渲染、实际供应商 | 无限洪泛成功内容 |
| 关导航后车道残留 | selected sentinel/空组/新机动清空、code12/回调status2 | 用固定秒数清所有车道 |
| 应用列表也开DBPLAY | 是否进Slash、action/categories/flags是否与卡片可区分 | 假设MAIN都是用户点击卡片 |

## 18. 明确未实现/不能保证的部分

- 不提供任意车型通用的原车仪表卡片协议；其它固件需要先核实消费者和服务。
- 不把默认GeoPoint当真实位置，不编造VIEW键码、车门物理信号、导航供应商新编号。
- 没有完成1.4.1苹果候选/车道清空、三指输入、0.11应用列表入口的实车最终验收；百度车道有此前用户显示确认，不外推到全部场景。
- 不修微信第二铃声，不借关闭所有提示音/媒体绕过它。
- 历史源码注释、README/INTEGRATION/PROTOCOL含旧版本口径；与运行代码冲突时，以当前Manifest、codec、状态实现、RELEASE-0.11和本手册基线为准。尤其“无code14”“Slash一律跳DBPLAY”“导航自动投屏默认开”已过时。
- CarHudStatus等历史注释把pushedFrames>0概括为“这一侧全正常”也不够严谨；该计数不能证明下游consumer注册、回调执行或渲染成功。排查始终按五层证据判断。
- 原厂渲染器/系统OneOS不是本工程源文件，缺它们不会靠附录自动生成。再完整的文档也不能承诺不存在的系统依赖会出现。
- 本文不是签名密钥授权、CarPlay认证授权或第三方二进制再分发许可。DBPLAY源项目许可见根LICENSE（GPL-3.0）；涉及桥继承Smali/厂商接口材料应单独确认权利，不能把源工程GPL自动套给全部厂商组件。

## 19. 开发者交接清单

- [ ] 冻结本次APK版本、证书和SHA；保留回退包，不覆盖旧交付。
- [ ] 交接完整DBPLAY工程（经授权/脱敏），不能只交delta；踏板交接Smali＋Java＋stub＋tests＋资源。
- [ ] 确认目标车机OneOS/LBS/渲染链实际存在并允许绑定。
- [ ] 调整本机SDK/JBR/依赖缓存/签名路径，原证书私下授权，不放文档。
- [ ] 按验证脚本校验附录源文件SHA，避免跨版本混搭。
- [ ] 测试实际运行并留原输出；编译stub/host模型不打进APK。
- [ ] 两端Action/descriptor/基础身份精确匹配；车道能力可选，不阻基础导航。
- [ ] 按实车矩阵逐项记录第五层显示证据，失败停在对应层排查。
- [ ] 不把本文中的历史测试数字填成自己机器新跑的结果。

---

## 20. 完整代码附录的读取方式

交付版在此后自动附入逐文件完整代码（含真实相对路径、字节数、SHA256），并提供同路径文件树与校验脚本。DBPLAY收录的是本链路实现及接线/设置上下文的完整文件；踏板收录全部生产Smali/Java、stub、测试与构建文本。二进制工具/资源另随原踏板完整源码zip，不能把图片/JAR伪装成文本代码。

对附录源码有任何修改后，必须重编译/回归并更新哈希；**不能继续把已交付1.4.1/0.11的签名APK说成包含新改动。** 编写本手册没有改生产代码、消耗版本号或安装设备。
