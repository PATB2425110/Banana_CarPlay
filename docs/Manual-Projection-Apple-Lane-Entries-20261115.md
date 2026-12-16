# 手动投屏、苹果候选、车道清空与踏板入口分离

## 授权范围与基线

用户明确要求：修复最新日志确认的苹果候选生命周期问题；仪表投屏开关开启后直接投屏；取消导航自动投屏机制并隐藏开关；CarPlay画面三指左滑投屏、右滑取消；车道消失不保留旧箭头；应用列表踏板只进管理页，原车桌面卡片点击进DBPLAY。

基线DBPLAY1.4.0/code373、饺子踏板0.10/code10。DBPLAY版本只由成功打包递增，踏板独立0.11/code11目录，不改包名/签名/Stewie协议。

## 苹果：此次现场明确的破坏顺序

20:52:37上传的1.4.0诊断中，20:50:23.262 state0，23.265 state3+sourcePresent（来源文字未展开），23.266–.279收到6机动6车道，23.280再state3+sourcePresent。25.100 Apple Maps/state6/空索引进入时仍缓存6/6，随后clear reason=source_change；25.137明确index0出现时cache0/lanes0，25.142原车仪表卡片drop_no_valid_turn。此时只过约1.8秒，不能归因于三秒到期。去重滚动日志重复后，同类有缓存6/6的source_change清空共5次。

旧代码只要正状态＋来源就clearSourcePrefetch，state3尚未选中机动也提前消费候选窗口，新记录因此没有被暂存，后续来源改变只能清主缓存。新逻辑移除提前消费：必须来源＋正状态＋明确机动索引且确实解出机动才消费；空索引、只有来源或只有状态都不消费。保留原三秒上限、不续期、stop/reset/过期清理和第三来源隔离。没有把所有source_change改成保留旧缓存。

新增3项苹果测试：包含真实state/source/index时序组合、原期限不续、成功明确选择后不泄漏至第三来源；最初版本27项实际2失败，修复后全部通过。初始source名称使用明确标注的fixture，不伪造未展开来源字符串。

## 车道清空

已确认的3个源码缺口：合法空事件被忽略；0xffff明确取消选中后，后续预发组自动选用而复活箭头；新机动索引缺少lane selection时沿用上一机动的箭头。

新增explicitLaneSelectionSeen，收到明确选择（包括0xffff）后，预发组仅入缓存，不擅自选中；合法marker+eventId且无group是该事件的空替换，移除普通及候选缓存并刷新显示；新机动索引变化且没有明确lane selection时取消旧选择，等待新明确选择。相同机动的普通delta保留当前车道，不把每次缺字段误当清空。畸形非空组仍不局部覆盖。iAP2的0x12不猜成显隐开关。

4项新增车道测试在旧代码7项中实际3失败，修复后7项全过。下游原有空lanes→code12→带默认position的关闭回调链保持，桥0.11车道代码与0.10逐字一致。没有实车绘制清屏验收。

## 手动投屏与三指

CarPlaySessionBridge不再实例化CarPlayClusterRouteClient，不再订阅路线显隐、启用自动投屏或安排导航结束收起定时器；旧类保留供历史回归/接口参考但无生产接入。clusterAutoShowOnRoute字段仅兼容旧配置，默认false，旧true也不能启用生产机制。设置页删除该开关及摘要消费，主投屏开关仍默认关闭。

设置页开启主投屏开关沿已有立即apply+setClusterVisible(true)建窗路径执行，不等导航；连接未就绪时，SessionStarted按已开启的开关在主线程请求投屏。连接重建允许按保存开关恢复，这是连接级行为，不是路线自动投屏。三指右滑收起后，本次连接不会因新路线/导航停止或自动恢复重开；左滑或明确手动打开可解除锁。

ThreeFingerProjectionGesture在CarPlay视频TextureView本地识别恰好3个触点，按pointer id跟踪，每个触点都需横向移动至少80dp、纵向偏移不超过横向的0.65，1.5秒内完成；左开右关，每序列至多一次。第三指到达释放已发给手机的两点，之后整段到全部抬手均消费，不改变HID两点描述符。4指、超时、提前抬指、非一致位移、短滑/竖滑不触发。主投屏开关关闭时不会执行投屏动作。重组使用rememberUpdatedState读取最新开关/动作，不捕获初始旧值。

14项纯手势测试＋3项生产接线契约；旧禁止所有多指的断言按用户新要求更新，仍保留手机最多两点、触点释放及完整序列隔离检查。此手势范围是DBPLAY内CarPlay画面，不是对其它应用/系统桌面的全局手势接管；若固件在触摸到达本应用前拦截三指，仍需设备输入验收。

## 踏板入口

保留实际检查的MapApiController.openMap：MAIN+明确SlashActivity+NEW_TASK|REORDER_TO_FRONT（0x10020000），无LAUNCHER/RESET_TASK_IF_NEEDED时按原车卡片入口打开DBPLAY；Binder open_map原样。LAUNCHER分类、cached Slash launcher、普通MAIN/空启动进踏板管理页，原SettingsActivity和HudBridgeStatusActivity入口不变。URI及任意action仍拒绝。

Flags是路由判据不是调用者身份认证；无法声称所有固件都提供可区分的Intent。如果应用列表也发送与卡片完全相同的无分类Intent，单凭它不能区分，此边界不得伪称已实车验证。桥production除SlashActivity与版本标签外，runtime/smali/res/stub/日志管理逐字一致。

## 实际验证与边界

DBPLAY六模块强制重跑：shared392、ecarx62、geely211、core-bridge1307、ui158、app28，合计2158，0失败/错误/跳过，BUILD SUCCESSFUL in37s，172任务全执行。生产Kotlin与测试实际编译，旧默认自动投屏开启测试已按新要求改为默认关闭，而非放宽断言。

踏板660断言：Runtime56＋status141＋content200＋launch47＋管理日志46＋本机HTTP14＋lane114＋consumer42；46范围检查通过；DEX审计及完整重组均保留18原类/64原方法签名、1125内部引用解析、47最终类。均为host/静态，不是ART/Binder/原车卡片显示验收。没有请求生产日志上传测试。

未修改1920×720、底360px排除、安全区重连要求、独立卡片布局、媒体/音频、微信铃声或物理开门接口。保留旧交付、用户原APK和源码；不自动安装、卸载、清数据或远程发布。缺shield流水线，产物只能如实称签名Release未加固，不用protected-signed。最终APK版本、哈希、验签和资源对比以交付清单与验证记录为准。
