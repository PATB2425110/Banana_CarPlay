# 用户指定饺子踏板0.12桥接APK核查

## 目标与方法

目标严格为用户提供：
`C:\Users\17900\Desktop\饺子互联\OSNPLAY\本地静音_首快照_三指修复_DBPLAY1.4.2_踏板0.12_20261116\Jiaozi-HudBridge-0.12-12-ready-replay-release.apk`

文件SHA256：`A18550A0AA6E062EAA1CB5943F456E06968480CC7746363D15067635CF0F603F`。

更正此前理解：“踏板”是这个桥接产品，不是Android平板。本轮对该APK静态分析，旁边完整源码仅用于对照，不把目录源码自动视为与APK逐字相同。

REA inspect_android_package因未配置REA_JADX_MCP_JAR返回capability_unavailable，未成功产生APK Evidence；没有伪造REA Evidence ID。按恢复指南使用本机已有JADX1.5.3 CLI，无下载/安装/修改MCP配置。普通反编译exit0/done，少量方法无法正常重构Java；再用--show-bad-code --comments-level debug得到带警告的辅助伪代码，不把其控制流全部当作已验证。两次输出位于本机Temp/opencode/jiaozi012-audit[-debug]-20261120，日志jiaozi012-jadx[-debug].log。本轮不执行APK、不安装、不更改桥源码/产物，也未签名核验或复跑该桥独立测试。

## 已观察到的接收接口

APK包含com.baidu.naviauto.hudbridge.CarPlayHudBridgeService和FakeBaiduLbsService。
Binder descriptor `com.stewie.carplay.hudbridge.ICarPlayHudBridge`，入口onTransact转BridgeRuntime.dispatch串行处理。

辅助反编译a.rawTransact HUD分支：
- code13：返回DBPLAY_LYNK_BRIDGE_V1。
- code14：返回DBPLAY_LYNK_LANES_V1。
- code1：legacy导航帧。
- code10：modern导航帧，header magic0x48445532/version2。
- code2：停止，调用k.c()。
- code11：车道。
- code12：清车道。
- code3：enabled开关，关闭时可停止；普通code2不把enabled永久置false。

对应当前GeelyHudBridge身份/能力探测及code10/11/12/2/3路径。CarPlayHudBridgeService.a/c读入顺序与当前LynkHudWireCodec的modern+legacy顺序相符：请求号/session/generation、legacy字段、revision/leg/index/语义扩展。尚未做ART Parcel逐字段互通运行测试；不能把静态顺序对应当仪表实显证明。

**该桥不直接解析手机5201/5202/5204**，因此不应要求在此APK内按5201字段表寻找全部字段。完整状态/列表等缺口首先发生在CarPlay解析、模型和发送端，桥只收到转换后的数据。

## 再次导航与首快照

从APK普通反编译观察：
- h.a()要求active且turnKind>0，才是有可显示转向的帧。
- k.e()对新有效帧从e=false转true，并执行HUD激活和供应商启动；不是“调用一次stop后永久不能再开始”的直观实现。
- k.c()清当前导航/车道、取消待回放/过期任务并增加内部generation；结束回报request26=17和naviStatus=0。它不会永久关闭enabled。
- BridgeRuntime.replayWhenReady核对当前登记的request26=16、naviStatus=1通道已成功，contentReady边界只补一次最新remain/turn；不要求未订阅通道，不依赖车道可选功能。
- stop/新route scope/订阅变化会失效相应ready与内容去重基线，具有0.12的首快照回放机制。不能仅因用户遇到二次不出卡，就说此机制根本不存在。
- deliverStatus的Java有重构警告；辅助输出与相邻源码均显示one-way callback.transact受理后才记成功，并检查generation/callback/订阅身份。受理不是下游已经消费，更不是仪表已渲染。

## 与本次5201审计相关的实际影响

1. **上游缺有效转向会阻止桥启动**：首次收到active但turnKind=0/不可用的帧时，k.e的无转向分支不会从未导航建立导航；已有导航则有限保留上一有效帧。因此第二轮仅有距离或转向缓存被清时，桥可能仍不出卡。这是可见输入门槛，不能擅改成虚构转向。
2. **上游旧转向残留会被转发**：桥不能知道某turnKind其实来自前一个5202索引，因为它不拥有手机缓存关联；应先修发送端索引/内容一致性。
3. **无新输入不能靠ready回放恢复新路线**：ready只回放已有有效最新快照，不能补出未收到的手机导航信息。百度日志的81秒导航输入空窗仍是独立证据。
4. **字段完善不能只改桥**：主状态0..6、阶段、前台、总数、单位等若需要桥利用，要先扩展模型并明确是否需要兼容版本扩展；不直接在现有Parcel中插字段，否则可能破坏code10读顺序。
5. **车道有generation/sequence约束**：BridgeRuntime.acceptLanes要求enabled、导航活动、车道generation等于当前导航帧generation、时间新鲜以及sequence递增；否则明确拒绝。发送端须先使导航帧受理，再同generation发车道。ID17=0若上游不清，桥不可能读到原始0，需发送code12或空车道。
6. **30秒有效期**：active输入必须时间戳>0、过去小于30秒、未来不超过5秒；保存有效帧后安排过期清理。当前发送端有独立2秒心跳/来源期限，不等同于“手机停止输入后桥一定正好30秒停止”。需看真实输入与每层过期日志。
7. **断绑定也会清导航**：CarPlayHudBridgeService.onUnbind调用stop。是否在现场有非预期解绑/重绑定，必须看服务日志；APK本身不能证明发生过。

## 最新本地卡片改动是否影响踏板

电量/充电解析走独立Power桥，仅传到CarUiModel并画沉浸卡；没有修改GeelyHudBridge/LynkHudWireCodec，也没有发送电池字段到本APK。导航文字/卡片颜色/车道本地绘制不修改原生车道Binder编码。它们不构成该踏板协议升级。

## 未决与下一份车机日志关注点

目前不能定案为“踏板0.12无故障”或“二次出卡故障就在踏板”。需要连续覆盖第一轮结束→第二轮开始：
- CarPlay端navigation.merge、原车仪表卡片input、code10受理、turnKind/index/generation、lane.send/clear/stop。
- 踏板navigation.frame中的accepted/navigatingBefore/After、clear_requested、service.bound/unbound。
- lbs.subscription、lbs.status transportAccepted、lbs.content_ready replay=latest与remain/turn传输结果。
- 车机接收端状态及仪表实际显示时间。

若新导航帧未到踏板，优先查CarPlay上游；若已accepted且navigatingAfter=true但无status/ready，查踏板恢复；若status/内容受理均成功仍无卡，继续查系统消费者/供应商路径。不能把Binder返回成功作为实显。
